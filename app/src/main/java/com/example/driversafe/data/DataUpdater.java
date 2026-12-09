package com.example.driversafe.data;

import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.ComponentName;
import android.content.Context;
import android.net.ConnectivityManager;
import android.util.Log;

import com.example.driversafe.BuildConfig;
import com.example.driversafe.R;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.GZIPInputStream;

/**
 * Keeps the camera and road-segment packs in sync with navbridge's published offline data.
 * The server's version.json maps each pack to the first 16 hex digits of its SHA-256; only
 * changed packs are downloaded, verified, atomically moved into place and hot-reloaded.
 */
public final class DataUpdater {
    private static final String TAG = "DataUpdater";
    public static final String DIR = "offline_data";
    private static final int JOB_ID = 4242;
    private static final long PERIOD_MS = 24L * 60 * 60 * 1000;
    private static final String LOCAL_VERSIONS = "version.json";

    private enum Pack {
        CAMERAS("cameras", "vietnam_cameras.json"),
        SEGMENTS("segments", "waze_segments.bin");

        final String key;
        final String file;

        Pack(String key, String file) {
            this.key = key;
            this.file = file;
        }
    }

    private DataUpdater() {}

    public static void schedule(Context context, boolean enabled) {
        JobScheduler js = context.getSystemService(JobScheduler.class);
        if (js == null) return;
        if (!enabled) {
            js.cancel(JOB_ID);
            return;
        }
        if (js.getPendingJob(JOB_ID) != null) return;
        JobInfo job = new JobInfo.Builder(JOB_ID, new ComponentName(context, DataUpdateJobService.class))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPeriodic(PERIOD_MS)
                .setPersisted(true)
                .build();
        js.schedule(job);
    }

    /** Checks the server and installs any changed pack. Returns a user-facing status line. */
    public static synchronized String checkAndUpdate(Context context, boolean manual) {
        Context app = context.getApplicationContext();
        Prefs prefs = new Prefs(app);
        String status;
        JSONObject remote;
        try {
            remote = new JSONObject(new String(fetch(BuildConfig.DATA_URL + "/" + LOCAL_VERSIONS, 12_000),
                    StandardCharsets.UTF_8));
        } catch (Exception e) {
            Log.w(TAG, "Cannot reach data server", e);
            status = app.getString(R.string.data_status_offline);
            prefs.putDataStatus(status, System.currentTimeMillis());
            return status;
        }

        JSONObject local = readLocalVersions(app);
        List<String> updated = new ArrayList<>();
        int failed = 0, deferred = 0;
        for (Pack pack : Pack.values()) {
            String want = remote.optString(pack.key, null);
            if (want == null || want.isEmpty()) continue;
            String have = local.optString(pack.key, null);
            if (have == null) {
                have = currentHash(app, pack);
                if (want.equals(have)) {
                    put(local, pack.key, have);
                    writeLocalVersions(app, local);
                }
            }
            if (want.equals(have)) continue;
            if (pack == Pack.SEGMENTS && !manual && isMetered(app)) {
                deferred++;
                continue;
            }
            if (install(app, pack, want)) {
                put(local, pack.key, want);
                writeLocalVersions(app, local);
                updated.add(app.getString(pack == Pack.CAMERAS
                        ? R.string.data_pack_cameras : R.string.data_pack_segments));
            } else {
                failed++;
            }
        }

        if (!updated.isEmpty()) {
            status = app.getString(R.string.data_status_updated, String.join(", ", updated));
        } else if (failed > 0) {
            status = app.getString(R.string.data_status_failed);
        } else if (deferred > 0) {
            status = app.getString(R.string.data_status_deferred);
        } else {
            status = app.getString(R.string.data_status_current, Pack.values().length);
        }
        Log.i(TAG, status);
        prefs.putDataStatus(status, System.currentTimeMillis());
        return status;
    }

    private static File target(Context context, Pack pack) {
        return pack == Pack.CAMERAS
                ? NavbridgeCameraSource.dataFile(context)
                : WazeSegmentSource.dataFile(context);
    }

    private static boolean install(Context context, Pack pack, String hash) {
        File dest = target(context, pack);
        File dir = dest.getParentFile();
        if (dir != null && !dir.isDirectory() && !dir.mkdirs()) return false;
        File part = new File(dir, pack.file + ".part");
        try {
            String url = BuildConfig.DATA_URL + "/" + pack.file;
            if (!download(url + ".gz", part, true) && !download(url, part, false)) return false;
            String got = sha16(new FileInputStream(part));
            if (!hash.equals(got)) {
                Log.w(TAG, pack.key + ": hash " + got + " != " + hash);
                return false;
            }
            if (pack == Pack.CAMERAS) {
                try (InputStream in = new FileInputStream(part)) {
                    if (NavbridgeCameraSource.countCameras(in) <= 0) return false;
                }
            } else if (!WazeSegmentSource.hasValidHeader(part)) {
                return false;
            }
            if (!part.renameTo(dest)) return false;
            if (pack == Pack.CAMERAS) {
                NavbridgeCameraSource.reloadAll();
            } else if (!WazeSegmentSource.reload(context)) {
                //noinspection ResultOfMethodCallIgnored
                dest.delete();
                return false;
            }
            Log.i(TAG, pack.key + " updated to " + hash);
            return true;
        } catch (Exception e) {
            Log.w(TAG, "Update of " + pack.key + " failed", e);
            return false;
        } finally {
            //noinspection ResultOfMethodCallIgnored
            part.delete();
        }
    }

    /** Hash of the data currently in use (downloaded file or bundled asset), or null. */
    private static String currentHash(Context context, Pack pack) {
        File f = target(context, pack);
        boolean useFile = pack == Pack.CAMERAS ? f.isFile() : WazeSegmentSource.hasValidHeader(f);
        try {
            return sha16(useFile ? new FileInputStream(f) : context.getAssets().open(pack.file));
        } catch (Exception e) {
            return null;
        }
    }

    private static String sha16(InputStream input) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        byte[] b = new byte[64 * 1024];
        try (InputStream in = input) {
            int n;
            while ((n = in.read(b)) > 0) md.update(b, 0, n);
        }
        byte[] d = md.digest();
        StringBuilder sb = new StringBuilder(16);
        for (int i = 0; i < 8; i++) sb.append(String.format("%02x", d[i]));
        return sb.toString();
    }

    private static HttpURLConnection open(String url, int timeoutMs) throws Exception {
        for (int hop = 0; hop < 6; hop++) {
            HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
            c.setInstanceFollowRedirects(false);
            c.setConnectTimeout(timeoutMs);
            c.setReadTimeout(timeoutMs);
            c.setRequestProperty("User-Agent", "DriverSafe/" + BuildConfig.VERSION_NAME);
            int code = c.getResponseCode();
            if (code >= 300 && code < 400) {
                String loc = c.getHeaderField("Location");
                c.disconnect();
                if (loc == null) throw new Exception("Redirect without location");
                url = new URL(new URL(url), loc).toString();
                continue;
            }
            return c;
        }
        throw new Exception("Too many redirects");
    }

    private static byte[] fetch(String url, int timeoutMs) throws Exception {
        HttpURLConnection c = open(url, timeoutMs);
        try {
            if (c.getResponseCode() != 200) throw new Exception("HTTP " + c.getResponseCode());
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            try (InputStream in = c.getInputStream()) {
                byte[] b = new byte[8192];
                int n;
                while ((n = in.read(b)) > 0) out.write(b, 0, n);
            }
            return out.toByteArray();
        } finally {
            c.disconnect();
        }
    }

    /** Streams url into dest; returns false on HTTP errors (e.g. no .gz variant). */
    private static boolean download(String url, File dest, boolean gzip) {
        HttpURLConnection c = null;
        try {
            c = open(url, 60_000);
            if (c.getResponseCode() != 200) return false;
            try (InputStream raw = c.getInputStream();
                 InputStream in = gzip ? new GZIPInputStream(raw, 64 * 1024) : raw;
                 OutputStream out = new FileOutputStream(dest)) {
                byte[] b = new byte[64 * 1024];
                int n;
                while ((n = in.read(b)) > 0) out.write(b, 0, n);
            }
            return true;
        } catch (Exception e) {
            Log.w(TAG, "Download failed: " + url, e);
            return false;
        } finally {
            if (c != null) c.disconnect();
        }
    }

    private static boolean isMetered(Context context) {
        ConnectivityManager cm = context.getSystemService(ConnectivityManager.class);
        return cm == null || cm.isActiveNetworkMetered();
    }

    private static File localVersionsFile(Context context) {
        return new File(new File(context.getFilesDir(), DIR), LOCAL_VERSIONS);
    }

    private static JSONObject readLocalVersions(Context context) {
        File f = localVersionsFile(context);
        if (f.isFile()) {
            try (InputStream in = new FileInputStream(f)) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] b = new byte[4096];
                int n;
                while ((n = in.read(b)) > 0) out.write(b, 0, n);
                return new JSONObject(out.toString("UTF-8"));
            } catch (Exception e) {
                Log.w(TAG, "Local versions unreadable", e);
            }
        }
        return new JSONObject();
    }

    private static void writeLocalVersions(Context context, JSONObject v) {
        File f = localVersionsFile(context);
        File dir = f.getParentFile();
        if (dir != null && !dir.isDirectory() && !dir.mkdirs()) return;
        File tmp = new File(dir, LOCAL_VERSIONS + ".tmp");
        try (OutputStream out = new FileOutputStream(tmp)) {
            out.write(v.toString().getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            Log.w(TAG, "Cannot save local versions", e);
            return;
        }
        //noinspection ResultOfMethodCallIgnored
        tmp.renameTo(f);
    }

    private static void put(JSONObject o, String k, String v) {
        try {
            o.put(k, v);
        } catch (Exception ignored) {
        }
    }
}
