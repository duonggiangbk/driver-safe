package com.example.driversafe.data;

import android.content.Context;
import android.util.Log;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.MappedByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/**
 * Road speed limits and street names from navbridge's {@code waze_segments.bin} (WZSG v3):
 *  every road segment's polyline, per-direction limit, street and road class. The compressed asset
  * is extracted once to app storage, memory mapped, and a cell index is built in the background.
 */
public final class WazeSegmentSource {
    private static final String TAG = "WazeSegmentSource";
    private static final String ASSET = "waze_segments.bin";
    private static final int CELL_E5 = 500;
    private static final int MAX_CELLS_PER_SEG = 256;
    private static final double M_PER_DEG = 111_320d;
    private static final float MAX_MATCH_M = 25f;
    private static final float KEEP_SLACK_M = 6f;

    public static final class Match {
        public final int limitKmh;
        public final String street;
        public final float distanceM;

        Match(int limitKmh, String street, float distanceM) {
            this.limitKmh = limitKmh;
            this.street = street;
            this.distanceM = distanceM;
        }
    }

    private static volatile WazeSegmentSource instance;

    private ByteBuffer buf;
    private int nSegs, nStreets;
    private int offB, coB, fwdB, revB, ssB, clB, soB, nmB;
    private volatile boolean ready;
    // CSR cell index
    private int gridX0, gridY0, gridW;
    private int[] cellKeys, cellStart, cellSegs;

    public static WazeSegmentSource get(Context context) {
        WazeSegmentSource s = instance;
        if (s == null) {
            synchronized (WazeSegmentSource.class) {
                s = instance;
                if (s == null) {
                    s = new WazeSegmentSource();
                    instance = s;
                    Context app = context.getApplicationContext();
                    WazeSegmentSource src = s;
                    Thread t = new Thread(() -> src.load(app), "wzsg-load");
                    t.setPriority(Thread.MIN_PRIORITY + 1);
                    t.start();
                }
            }
        }
        return s;
    }

    /** Location of a downloaded update; preferred over the bundled asset when it is valid. */
    public static File dataFile(Context context) {
        return new File(new File(context.getNoBackupFilesDir(), DataUpdater.DIR), ASSET);
    }

    /** Loads the current data file into a new instance and swaps it in only if it loads. */
    static boolean reload(Context context) {
        Context app = context.getApplicationContext();
        WazeSegmentSource fresh = new WazeSegmentSource();
        fresh.load(app);
        if (!fresh.ready) return false;
        instance = fresh;
        return true;
    }

    static boolean hasValidHeader(File f) {
        if (!f.isFile() || f.length() < 40) return false;
        try (RandomAccessFile raf = new RandomAccessFile(f, "r")) {
            byte[] h = new byte[8];
            raf.readFully(h);
            ByteBuffer b = ByteBuffer.wrap(h).order(ByteOrder.LITTLE_ENDIAN);
            return h[0] == 'W' && h[1] == 'Z' && h[2] == 'S' && h[3] == 'G' && b.getInt(4) == 3;
        } catch (Exception e) {
            return false;
        }
    }

    public boolean isReady() { return ready; }

    public int segmentCount() { return ready ? nSegs : 0; }

    private void load(Context context) {
        long t0 = System.currentTimeMillis();
        try {
            File downloaded = dataFile(context);
            boolean fromUpdate = hasValidHeader(downloaded);
            File file = fromUpdate ? downloaded : extract(context);
            MappedByteBuffer m;
            try (RandomAccessFile raf = new RandomAccessFile(file, "r");
                 FileChannel ch = raf.getChannel()) {
                m = ch.map(FileChannel.MapMode.READ_ONLY, 0, ch.size());
            }
            m.order(ByteOrder.LITTLE_ENDIAN);
            if (m.get(0) != 'W' || m.get(1) != 'Z' || m.get(2) != 'S' || m.get(3) != 'G' || m.getInt(4) != 3) {
                Log.e(TAG, "Unsupported segment file");
                return;
            }
            int nCB = m.getInt(12);
            nSegs = m.getInt(16);
            nStreets = m.getInt(24);
            offB = 40;
            coB = offB + (nSegs + 1) * 4;
            fwdB = coB + nCB;
            revB = fwdB + nSegs;
            ssB = revB + nSegs;
            clB = ssB + nSegs * 4;
            soB = clB + nSegs;
            nmB = soB + (nStreets + 1) * 4;
            buf = m;
            buildIndex();
            ready = true;
            Log.i(TAG, "Loaded " + nSegs + " segments from " + (fromUpdate ? "update" : "asset")
                    + ", " + cellKeys.length + " cells in "
                    + (System.currentTimeMillis() - t0) + " ms");
        } catch (Exception | OutOfMemoryError e) {
            Log.e(TAG, "Cannot load " + ASSET, e);
        }
    }

    /** The asset ships deflated in the APK; it is copied out once per install so it can be mapped. */
    private static File extract(Context context) throws Exception {
        File dir = context.getNoBackupFilesDir();
        File out = new File(dir, ASSET);
        File marker = new File(dir, ASSET + ".ver");
        String stamp = String.valueOf(context.getPackageManager()
                .getPackageInfo(context.getPackageName(), 0).lastUpdateTime);
        if (out.isFile() && marker.isFile()) {
            try (FileInputStream in = new FileInputStream(marker)) {
                byte[] b = new byte[64];
                int n = in.read(b);
                if (n > 0 && stamp.equals(new String(b, 0, n, StandardCharsets.US_ASCII))) return out;
            }
        }
        File tmp = new File(dir, ASSET + ".tmp");
        try (InputStream in = context.getAssets().open(ASSET);
             FileOutputStream os = new FileOutputStream(tmp)) {
            byte[] b = new byte[1 << 16];
            int n;
            while ((n = in.read(b)) > 0) os.write(b, 0, n);
            os.getFD().sync();
        }
        marker.delete();
        if (!tmp.renameTo(out)) throw new java.io.IOException("rename failed");
        try (FileOutputStream os = new FileOutputStream(marker)) {
            os.write(stamp.getBytes(StandardCharsets.US_ASCII));
        }
        Log.i(TAG, "Extracted " + ASSET + " (" + out.length() + " B)");
        return out;
    }

    private void buildIndex() {
        int[] bx0 = new int[nSegs], by0 = new int[nSegs], bx1 = new int[nSegs], by1 = new int[nSegs];
        int gx0 = Integer.MAX_VALUE, gy0 = Integer.MAX_VALUE, gx1 = Integer.MIN_VALUE, gy1 = Integer.MIN_VALUE;
        int[] pos = new int[1];
        for (int s = 0; s < nSegs; s++) {
            int p = coB + buf.getInt(offB + s * 4);
            int end = coB + buf.getInt(offB + (s + 1) * 4);
            int lat = 0, lng = 0;
            int minLat = Integer.MAX_VALUE, minLng = Integer.MAX_VALUE;
            int maxLat = Integer.MIN_VALUE, maxLng = Integer.MIN_VALUE;
            pos[0] = p;
            while (pos[0] < end) {
                lat += readZigzag(pos);
                lng += readZigzag(pos);
                if (lat < minLat) minLat = lat;
                if (lat > maxLat) maxLat = lat;
                if (lng < minLng) minLng = lng;
                if (lng > maxLng) maxLng = lng;
            }
            if (minLat == Integer.MAX_VALUE) {
                bx0[s] = 1;
                bx1[s] = 0;
                continue;
            }
            bx0[s] = Math.floorDiv(minLng, CELL_E5);
            bx1[s] = Math.floorDiv(maxLng, CELL_E5);
            by0[s] = Math.floorDiv(minLat, CELL_E5);
            by1[s] = Math.floorDiv(maxLat, CELL_E5);
            if ((long) (bx1[s] - bx0[s] + 1) * (by1[s] - by0[s] + 1) > MAX_CELLS_PER_SEG) {
                bx0[s] = 1;
                bx1[s] = 0;
                continue;
            }
            gx0 = Math.min(gx0, bx0[s]);
            gy0 = Math.min(gy0, by0[s]);
            gx1 = Math.max(gx1, bx1[s]);
            gy1 = Math.max(gy1, by1[s]);
        }
        gridX0 = gx0 - 1;
        gridY0 = gy0 - 1;
        gridW = gx1 - gx0 + 3;

        int pairs = 0;
        for (int s = 0; s < nSegs; s++) {
            if (bx1[s] < bx0[s]) continue;
            pairs += (bx1[s] - bx0[s] + 1) * (by1[s] - by0[s] + 1);
        }
        long[] all = new long[pairs];
        int k = 0;
        for (int s = 0; s < nSegs; s++) {
            if (bx1[s] < bx0[s]) continue;
            for (int y = by0[s]; y <= by1[s]; y++) {
                for (int x = bx0[s]; x <= bx1[s]; x++) {
                    long key = (long) (y - gridY0) * gridW + (x - gridX0);
                    all[k++] = (key << 32) | s;
                }
            }
        }
        Arrays.sort(all);
        int unique = 0;
        long prev = -1;
        for (long v : all) {
            long key = v >>> 32;
            if (key != prev) {
                unique++;
                prev = key;
            }
        }
        int[] keys = new int[unique];
        int[] start = new int[unique + 1];
        int[] segs = new int[pairs];
        int u = -1;
        prev = -1;
        for (int i = 0; i < pairs; i++) {
            long key = all[i] >>> 32;
            if (key != prev) {
                u++;
                keys[u] = (int) key;
                start[u] = i;
                prev = key;
            }
            segs[i] = (int) all[i];
        }
        start[unique] = pairs;
        cellKeys = keys;
        cellStart = start;
        cellSegs = segs;
    }

    private int readZigzag(int[] pos) {
        int raw = 0, shift = 0;
        int b;
        do {
            b = buf.get(pos[0]++) & 0xFF;
            raw |= (b & 0x7F) << shift;
            shift += 7;
        } while (b >= 0x80);
        return (raw >>> 1) ^ -(raw & 1);
    }

    /**
     * Finds the road the driver is on.
     *
     * @param headingDeg travel direction, or a negative value when unknown
     * @param keepKmh    the previously matched limit, to avoid flicker between nearby roads
     * @return the best match within 25 m, or null
     */
    public Match query(double lat, double lng, float headingDeg, int keepKmh) {
        if (!ready) return null;
        int cx = (int) Math.floor(lng * 1e5 / CELL_E5) - gridX0;
        int cy = (int) Math.floor(lat * 1e5 / CELL_E5) - gridY0;
        double mLng = M_PER_DEG * Math.cos(Math.toRadians(lat));
        double px = lng * mLng, py = lat * M_PER_DEG;
        boolean useHeading = headingDeg >= 0;

        int[] seen = new int[64];
        int nSeen = 0;
        int[] pos = new int[1];
        int bestSeg = -1, keepSeg = -1;
        double bestScore = Double.MAX_VALUE, bestD = 0, keepD = Double.MAX_VALUE;
        float bestBrg = 0, keepBrg = 0;

        for (int dy = -1; dy <= 1; dy++) {
            for (int dx = -1; dx <= 1; dx++) {
                int x = cx + dx, y = cy + dy;
                if (x < 0 || y < 0 || x >= gridW) continue;
                int ci = Arrays.binarySearch(cellKeys, y * gridW + x);
                if (ci < 0) continue;
                for (int i = cellStart[ci]; i < cellStart[ci + 1]; i++) {
                    int s = cellSegs[i];
                    boolean dup = false;
                    for (int j = 0; j < nSeen; j++) if (seen[j] == s) { dup = true; break; }
                    if (dup) continue;
                    if (nSeen == seen.length) seen = Arrays.copyOf(seen, nSeen * 2);
                    seen[nSeen++] = s;

                    int f = buf.get(fwdB + s) & 0xFF, r = buf.get(revB + s) & 0xFF;
                    pos[0] = coB + buf.getInt(offB + s * 4);
                    int end = coB + buf.getInt(offB + (s + 1) * 4);
                    int la = 0, lo = 0;
                    double ax = 0, ay = 0;
                    boolean first = true;
                    double segBest = Double.MAX_VALUE, segD = 0;
                    float segBrg = 0;
                    while (pos[0] < end) {
                        la += readZigzag(pos);
                        lo += readZigzag(pos);
                        double bx = lo * 1e-5 * mLng, by = la * 1e-5 * M_PER_DEG;
                        if (!first) {
                            double vx = bx - ax, vy = by - ay;
                            double l2 = vx * vx + vy * vy;
                            if (l2 > 0) {
                                double tRaw = ((px - ax) * vx + (py - ay) * vy) / l2;
                                double t = Math.max(0, Math.min(1, tRaw));
                                double qx = ax + t * vx - px, qy = ay + t * vy - py;
                                double d = Math.sqrt(qx * qx + qy * qy);
                                double len = Math.sqrt(l2);
                                float brg = (float) ((Math.toDegrees(Math.atan2(vx, vy)) + 360) % 360);
                                double over = tRaw < 0 ? -tRaw * len : tRaw > 1 ? (tRaw - 1) * len : 0;
                                double score = d;
                                if (useHeading && lineAngle(headingDeg, brg) > 45) score += 26;
                                if (over > 10) score += 26;
                                if (score < segBest) {
                                    segBest = score;
                                    segD = d;
                                    segBrg = brg;
                                }
                            }
                        }
                        ax = bx;
                        ay = by;
                        first = false;
                    }
                    if (segD > MAX_MATCH_M || segBest == Double.MAX_VALUE) continue;
                    if (segBest < bestScore) {
                        bestScore = segBest;
                        bestSeg = s;
                        bestD = segD;
                        bestBrg = segBrg;
                    }
                    if (keepKmh > 0 && segBest < keepD && valueOf(f, r, useHeading, headingDeg, segBrg) == keepKmh) {
                        keepD = segBest;
                        keepSeg = s;
                        keepBrg = segBrg;
                    }
                }
            }
        }
        if (bestSeg < 0) return null;
        if (keepSeg >= 0 && keepD <= bestScore + KEEP_SLACK_M) {
            bestSeg = keepSeg;
            bestBrg = keepBrg;
        }
        int f = buf.get(fwdB + bestSeg) & 0xFF, r = buf.get(revB + bestSeg) & 0xFF;
        return new Match(valueOf(f, r, useHeading, headingDeg, bestBrg), streetOf(bestSeg), (float) bestD);
    }

    private static int valueOf(int f, int r, boolean useHeading, float h, float brg) {
        if (f == 0 && r == 0) return 0;
        if (f == r || f == 0) return r;
        if (r == 0) return f;
        if (!useHeading) return Math.max(f, r);
        float d = Math.abs(((h - brg) % 360f + 360f) % 360f);
        if (d > 180f) d = 360f - d;
        return d <= 90f ? f : r;
    }

    private static float lineAngle(float h, float b) {
        float d = Math.abs(h - b) % 180f;
        return d > 90f ? 180f - d : d;
    }

    private String streetOf(int seg) {
        int s = buf.getInt(ssB + seg * 4);
        if (s < 0 || s >= nStreets) return null;
        int a = nmB + buf.getInt(soB + s * 4);
        int b = nmB + buf.getInt(soB + (s + 1) * 4);
        if (b <= a) return null;
        byte[] bytes = new byte[b - a];
        for (int i = 0; i < bytes.length; i++) bytes[i] = buf.get(a + i);
        String name = new String(bytes, StandardCharsets.UTF_8).replace("\u0000", "").trim();
        return name.isEmpty() ? null : name;
    }
}
