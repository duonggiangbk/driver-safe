package com.example.driversafe.data;

import android.content.Context;
import android.util.JsonReader;
import android.util.JsonToken;
import android.util.Log;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Vietnamese enforcement cameras from the navbridge project (MIT licence,
 * https://github.com/DangLamTung/navbridge), bundled as assets/vietnam_cameras.json.
 * General surveillance cameras ("traffic_camera") are skipped.
 */
public final class NavbridgeCameraSource {
    private static final String TAG = "NavbridgeCameras";
    private static final String ASSET = "vietnam_cameras.json";
    private static final double CELL_DEG = 0.02;

    private static final class Index {
        final Map<Long, List<Hazard>> grid;
        final Map<String, Hazard> byId;
        final Map<String, Float> bonus;

        Index(Map<Long, List<Hazard>> grid, Map<String, Hazard> byId, Map<String, Float> bonus) {
            this.grid = grid;
            this.byId = byId;
            this.bonus = bonus;
        }
    }

    private volatile Index index = new Index(Collections.emptyMap(), Collections.emptyMap(), Collections.emptyMap());

    public NavbridgeCameraSource(Context context) {
        Context app = context.getApplicationContext();
        Thread t = new Thread(() -> load(app != null ? app : context), "navbridge-load");
        t.setDaemon(true);
        t.start();
    }

    public int count() { return index.byId.size(); }

    public Hazard byId(String id) { return index.byId.get(id); }

    /** Urgency bonus in metres (negative = more urgent), added to distance when ranking. */
    public float bonus(String id) {
        Float b = index.bonus.get(id);
        return b == null ? 0f : b;
    }

    /** Cameras in the 3x3 grid cells around the given point. */
    public List<Hazard> candidates(double lat, double lon) {
        Index idx = index;
        if (idx.grid.isEmpty()) return Collections.emptyList();
        long cy = (long) Math.floor(lat / CELL_DEG);
        long cx = (long) Math.floor(lon / CELL_DEG);
        List<Hazard> out = new ArrayList<>();
        for (long dy = -1; dy <= 1; dy++) {
            for (long dx = -1; dx <= 1; dx++) {
                List<Hazard> cell = idx.grid.get(key(cy + dy, cx + dx));
                if (cell != null) out.addAll(cell);
            }
        }
        return out;
    }

    private static long key(long cy, long cx) {
        return (cy << 32) ^ (cx & 0xffffffffL);
    }

    private void load(Context context) {
        Map<Long, List<Hazard>> grid = new HashMap<>();
        Map<String, Hazard> byId = new HashMap<>();
        Map<String, Float> bonus = new HashMap<>();
        int skipped = 0;
        try (InputStream in = context.getAssets().open(ASSET);
             JsonReader r = new JsonReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            r.beginObject();
            while (r.hasNext()) {
                if (!"cameras".equals(r.nextName())) { r.skipValue(); continue; }
                r.beginArray();
                int i = 0;
                while (r.hasNext()) {
                    Hazard h = readCamera(r, "nb-" + i, bonus);
                    i++;
                    if (h == null) { skipped++; continue; }
                    byId.put(h.id, h);
                    long k = key((long) Math.floor(h.lat / CELL_DEG), (long) Math.floor(h.lon / CELL_DEG));
                    List<Hazard> cell = grid.get(k);
                    if (cell == null) grid.put(k, cell = new ArrayList<>());
                    cell.add(h);
                }
                r.endArray();
            }
            r.endObject();
        } catch (Exception e) {
            Log.e(TAG, "Failed to load " + ASSET, e);
        }
        index = new Index(grid, byId, bonus);
        Log.i(TAG, "Loaded " + byId.size() + " cameras (skipped " + skipped + ")");
    }

    private static Hazard readCamera(JsonReader r, String id, Map<String, Float> bonus) throws Exception {
        double lat = Double.NaN, lon = Double.NaN;
        float heading = -1f;
        String type = null, focus = null;
        r.beginObject();
        while (r.hasNext()) {
            String name = r.nextName();
            if (r.peek() == JsonToken.NULL) { r.skipValue(); continue; }
            switch (name) {
                case "lat": lat = r.nextDouble(); break;
                case "lng": lon = r.nextDouble(); break;
                case "heading": heading = (float) r.nextDouble(); break;
                case "type": type = r.nextString(); break;
                case "focus": focus = r.nextString(); break;
                default: r.skipValue();
            }
        }
        r.endObject();
        if (Double.isNaN(lat) || Double.isNaN(lon)) return null;

        Hazard.CameraKind kind;
        float b;
        if (type == null || type.isEmpty()) {
            if ("speed".equals(focus)) { kind = Hazard.CameraKind.SPEED; b = -60f; }
            else if ("red_light".equals(focus)) { kind = Hazard.CameraKind.RED_LIGHT; b = -60f; }
            else if ("violations".equals(focus)) { kind = Hazard.CameraKind.ENFORCEMENT; b = 60f; }
            else return null;
        } else {
            switch (type) {
                case "speed_camera": kind = Hazard.CameraKind.SPEED; b = -150f; break;
                case "red_light_camera": kind = Hazard.CameraKind.RED_LIGHT; b = -150f; break;
                case "penalty_camera": kind = Hazard.CameraKind.ENFORCEMENT; b = -100f; break;
                case "phone_camera": kind = Hazard.CameraKind.PHONE; b = -80f; break;
                case "seatbelt_camera": kind = Hazard.CameraKind.SEATBELT; b = -80f; break;
                case "bus_lane_camera": kind = Hazard.CameraKind.BUS_LANE; b = -30f; break;
                case "distance_camera": kind = Hazard.CameraKind.DISTANCE; b = -30f; break;
                case "stop_camera": kind = Hazard.CameraKind.STOP; b = -30f; break;
                default: return null;
            }
        }
        float bearing = heading >= 0f ? heading % 360f : -1f;
        bonus.put(id, b);
        return new Hazard(id, Hazard.Type.CAMERA, lat, lon, 0, bearing, kind);
    }
}
