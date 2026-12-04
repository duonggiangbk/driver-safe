package com.example.driversafe.data;

import com.example.driversafe.R;
import com.example.driversafe.data.*;
import com.example.driversafe.domain.*;
import com.example.driversafe.service.*;
import com.example.driversafe.ui.*;
import com.example.driversafe.ui.main.*;
import com.example.driversafe.ui.settings.*;


import android.content.Context;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Downloads speed cameras, enforcement relations, traffic signals and max/min speed ways
 * from OpenStreetMap via the Overpass API, caching the raw response per 0.05° tile.
 * Data © OpenStreetMap contributors (ODbL).
 */
public final class OsmDataSource {
    private static final String TAG = "OsmDataSource";
    private static final String ENDPOINT = "https://overpass-api.de/api/interpreter";
    public static final double TILE_DEG = 0.05;
    private static final long MAX_AGE_MS = 7L * 24 * 60 * 60 * 1000;

    public static final class Result {
        public final List<Hazard> hazards = new ArrayList<>();
        public final List<RoadSegment> segments = new ArrayList<>();
    }

    private final File cacheDir;

    public OsmDataSource(Context context) {
        cacheDir = new File(context.getFilesDir(), "osm");
        //noinspection ResultOfMethodCallIgnored
        cacheDir.mkdirs();
    }

    public static int tileX(double lon) {
        return (int) Math.floor(lon / TILE_DEG);
    }

    public static int tileY(double lat) {
        return (int) Math.floor(lat / TILE_DEG);
    }

    /** Loads one tile: fresh cache, else network, else stale cache. Returns null if nothing available. */
    public Result loadTile(int tx, int ty, boolean allowNetwork) {
        File file = new File(cacheDir, "t_" + tx + "_" + ty + ".json");
        String json = null;
        boolean fresh = file.exists() && System.currentTimeMillis() - file.lastModified() < MAX_AGE_MS;
        if (fresh) json = read(file);
        if (json == null && allowNetwork) {
            try {
                json = fetch(tx, ty);
                write(file, json);
            } catch (IOException e) {
                Log.w(TAG, "fetch failed for tile " + tx + "," + ty + ": " + e.getMessage());
            }
        }
        if (json == null && file.exists()) json = read(file);
        if (json == null) return null;
        try {
            return parse(json);
        } catch (Exception e) {
            Log.w(TAG, "parse failed for tile " + tx + "," + ty, e);
            return null;
        }
    }

    private static String fetch(int tx, int ty) throws IOException {
        double s = ty * TILE_DEG, w = tx * TILE_DEG, n = s + TILE_DEG, e = w + TILE_DEG;
        String bbox = String.format(Locale.US, "(%.5f,%.5f,%.5f,%.5f)", s, w, n, e);
        String query = "[out:json][timeout:25];("
                + "node[highway=speed_camera]" + bbox + ";"
                + "node[highway=traffic_signals]" + bbox + ";"
                + "relation[type=enforcement]" + bbox + ";"
                + ")->.a;"
                + ".a out body;"
                + "node(r.a);out body;"
                + "way[highway][maxspeed]" + bbox + ";out tags geom;"
                + "way[highway][minspeed]" + bbox + ";out tags geom;";
        byte[] body = ("data=" + URLEncoder.encode(query, "UTF-8")).getBytes(StandardCharsets.UTF_8);
        HttpURLConnection conn = (HttpURLConnection) new URL(ENDPOINT).openConnection();
        try {
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(15_000);
            conn.setReadTimeout(40_000);
            conn.setDoOutput(true);
            conn.setRequestProperty("User-Agent", "DriverSafe/1.0 (Android)");
            conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
            try (OutputStream os = conn.getOutputStream()) {
                os.write(body);
            }
            int code = conn.getResponseCode();
            if (code != 200) throw new IOException("HTTP " + code);
            try (InputStream in = conn.getInputStream()) {
                return readAll(in);
            }
        } finally {
            conn.disconnect();
        }
    }

    static Result parse(String json) throws Exception {
        Result out = new Result();
        JSONArray elements = new JSONObject(json).optJSONArray("elements");
        if (elements == null) return out;

        Map<Long, JSONObject> nodes = new HashMap<>();
        List<JSONObject> relations = new ArrayList<>();
        Map<Long, Boolean> seenWays = new HashMap<>();

        for (int i = 0; i < elements.length(); i++) {
            JSONObject el = elements.getJSONObject(i);
            String type = el.optString("type");
            if ("node".equals(type)) nodes.put(el.getLong("id"), el);
            else if ("relation".equals(type)) relations.add(el);
            else if ("way".equals(type)) {
                long id = el.getLong("id");
                if (seenWays.put(id, Boolean.TRUE) == null) addWay(el, out.segments);
            }
        }

        Map<Long, Boolean> usedNodes = new HashMap<>();
        for (JSONObject rel : relations) {
            JSONObject tags = rel.optJSONObject("tags");
            if (tags == null) continue;
            String enforcement = tags.optString("enforcement");
            Hazard.CameraKind kind;
            if ("maxspeed".equals(enforcement) || "mindistance".equals(enforcement) || "average_speed".equals(enforcement)) {
                kind = Hazard.CameraKind.SPEED;
            } else if ("traffic_signals".equals(enforcement)) {
                kind = Hazard.CameraKind.RED_LIGHT;
            } else {
                kind = Hazard.CameraKind.ENFORCEMENT;
            }
            int limit = parseSpeed(tags.optString("maxspeed", null));
            JSONArray members = rel.optJSONArray("members");
            if (members == null) continue;
            for (int m = 0; m < members.length(); m++) {
                JSONObject mem = members.getJSONObject(m);
                if (!"node".equals(mem.optString("type"))) continue;
                String role = mem.optString("role");
                if (!"device".equals(role) && !"from".equals(role)) continue;
                JSONObject node = nodes.get(mem.getLong("ref"));
                if (node == null || usedNodes.containsKey(node.getLong("id"))) continue;
                usedNodes.put(node.getLong("id"), Boolean.TRUE);
                out.hazards.add(new Hazard("osm-n" + node.getLong("id"), Hazard.Type.CAMERA,
                        node.getDouble("lat"), node.getDouble("lon"), limit, directionOf(node), kind));
            }
        }

        for (JSONObject node : nodes.values()) {
            long id = node.getLong("id");
            if (usedNodes.containsKey(id)) continue;
            JSONObject tags = node.optJSONObject("tags");
            if (tags == null) continue;
            String hw = tags.optString("highway");
            if ("speed_camera".equals(hw)) {
                out.hazards.add(new Hazard("osm-n" + id, Hazard.Type.CAMERA,
                        node.getDouble("lat"), node.getDouble("lon"),
                        parseSpeed(tags.optString("maxspeed", null)), directionOf(node), Hazard.CameraKind.SPEED));
            } else if ("traffic_signals".equals(hw)) {
                out.hazards.add(new Hazard("osm-n" + id, Hazard.Type.TRAFFIC_LIGHT,
                        node.getDouble("lat"), node.getDouble("lon"), 0, directionOf(node)));
            }
        }
        return out;
    }

    private static void addWay(JSONObject way, List<RoadSegment> out) throws Exception {
        JSONObject tags = way.optJSONObject("tags");
        JSONArray geom = way.optJSONArray("geometry");
        if (tags == null || geom == null || geom.length() < 2) return;
        int max = parseSpeed(tags.optString("maxspeed", null));
        int min = parseSpeed(tags.optString("minspeed", null));
        if (max <= 0 && min <= 0) return;
        String ow = tags.optString("oneway");
        int oneway = "yes".equals(ow) || "true".equals(ow) || "1".equals(ow) ? 1 : "-1".equals(ow) ? -1 : 0;
        if (oneway == 0 && ("motorway".equals(tags.optString("highway")) || "roundabout".equals(tags.optString("junction")))) {
            oneway = 1;
        }
        for (int i = 1; i < geom.length(); i++) {
            JSONObject a = geom.optJSONObject(i - 1), b = geom.optJSONObject(i);
            if (a == null || b == null) continue;
            out.add(new RoadSegment(a.getDouble("lat"), a.getDouble("lon"),
                    b.getDouble("lat"), b.getDouble("lon"), max, min, oneway));
        }
    }

    /** Parses OSM speed values like "50", "50 mph", "VN:urban". Returns 0 if unknown. */
    static int parseSpeed(String raw) {
        if (raw == null) return 0;
        String v = raw.trim().toLowerCase(Locale.ROOT);
        int semi = v.indexOf(';');
        if (semi > 0) v = v.substring(0, semi).trim();
        if (v.isEmpty() || v.equals("none") || v.equals("signals") || v.equals("variable") || v.equals("walk")) return 0;
        switch (v) {
            case "vn:urban":
                return 50;
            case "vn:rural":
                return 80;
            case "vn:motorway":
                return 120;
            default:
                break;
        }
        boolean mph = v.endsWith("mph");
        StringBuilder digits = new StringBuilder();
        for (int i = 0; i < v.length(); i++) {
            char c = v.charAt(i);
            if (Character.isDigit(c) || c == '.') digits.append(c);
            else if (digits.length() > 0) break;
        }
        if (digits.length() == 0) return 0;
        try {
            double n = Double.parseDouble(digits.toString());
            if (mph) n *= 1.609344;
            int kmh = (int) Math.round(n);
            return kmh > 0 && kmh <= 200 ? kmh : 0;
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static float directionOf(JSONObject node) {
        JSONObject tags = node.optJSONObject("tags");
        if (tags == null) return -1f;
        String d = tags.optString("direction", tags.optString("camera:direction", ""));
        try {
            float f = Float.parseFloat(d.trim());
            return f >= 0 && f < 360 ? f : -1f;
        } catch (NumberFormatException e) {
            return -1f;
        }
    }

    private static String read(File f) {
        try {
            return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
        } catch (IOException e) {
            return null;
        }
    }

    private static void write(File f, String s) {
        File tmp = new File(f.getPath() + ".tmp");
        try (FileOutputStream os = new FileOutputStream(tmp)) {
            os.write(s.getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            return;
        }
        //noinspection ResultOfMethodCallIgnored
        tmp.renameTo(f);
    }

    private static String readAll(InputStream in) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[16384];
        int n;
        while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
        return bos.toString("UTF-8");
    }
}
