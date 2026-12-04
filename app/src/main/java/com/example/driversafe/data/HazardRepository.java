package com.example.driversafe.data;

import com.example.driversafe.R;
import com.example.driversafe.data.*;
import com.example.driversafe.domain.*;
import com.example.driversafe.service.*;
import com.example.driversafe.ui.*;
import com.example.driversafe.ui.main.*;
import com.example.driversafe.ui.settings.*;


import android.content.Context;
import android.location.Location;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class HazardRepository {
    private static final String TAG = "HazardRepository";
    private static final float SEGMENT_MATCH_M = 25f;
    private final List<Hazard> hazards;
    private volatile List<Hazard> osmHazards = Collections.emptyList();
    private volatile List<RoadSegment> segments = Collections.emptyList();
    private volatile List<Hazard> merged;

    public HazardRepository(Context context) {
        hazards = Collections.unmodifiableList(load(context));
        merged = hazards;
    }

    public List<Hazard> all() { return merged; }

    public int osmHazardCount() { return osmHazards.size(); }

    public int segmentCount() { return segments.size(); }

    /** Replaces the downloaded OpenStreetMap data around the driver. */
    public void setOsm(List<Hazard> osm, List<RoadSegment> roads) {
        List<Hazard> o = osm == null ? Collections.emptyList() : Collections.unmodifiableList(new ArrayList<>(osm));
        List<RoadSegment> r = roads == null ? Collections.emptyList() : Collections.unmodifiableList(new ArrayList<>(roads));
        List<Hazard> all = new ArrayList<>(hazards.size() + o.size());
        all.addAll(hazards);
        all.addAll(o);
        osmHazards = o;
        segments = r;
        merged = Collections.unmodifiableList(all);
    }

    /**
     * Returns {maxKmh, minKmh} of the nearest mapped road segment within 25 m that matches the
     * travel direction (when known); zeros when unknown.
     */
    public int[] roadLimitsAt(Location here) {
        int[] out = new int[2];
        boolean useBearing = here.hasBearing() && here.getSpeed() > 2f;
        float best = SEGMENT_MATCH_M;
        for (RoadSegment s : segments) {
            float d = s.distanceTo(here.getLatitude(), here.getLongitude());
            if (d > best) continue;
            if (useBearing && !s.matchesDirection(here.getBearing())) continue;
            best = d;
            out[0] = s.maxKmh;
            out[1] = s.minKmh;
        }
        return out;
    }

    /**
     * Returns the nearest hazard ahead of the driver within {@code maxDistanceM}, or null.
     * When a bearing is known, hazards behind the driver or for the opposite direction are skipped.
     */
    public Hazard nearestAhead(Location here, float maxDistanceM, float[] outDistance) {
        Hazard best = null;
        float bestDist = Float.MAX_VALUE;
        float[] result = new float[2];
        for (Hazard h : merged) {
            Location.distanceBetween(here.getLatitude(), here.getLongitude(), h.lat, h.lon, result);
            float dist = result[0];
            if (dist > maxDistanceM || dist >= bestDist) continue;
            if (here.hasBearing() && here.getSpeed() > 2f) {
                if (angleDiff(here.getBearing(), result[1]) > 60f) continue;
                if (h.bearing >= 0 && angleDiff(here.getBearing(), h.bearing) > 45f) continue;
            }
            best = h;
            bestDist = dist;
        }
        if (best != null && outDistance != null && outDistance.length > 0) outDistance[0] = bestDist;
        return best;
    }

    static float angleDiff(float a, float b) {
        float d = Math.abs(((a - b) % 360f + 360f) % 360f);
        return d > 180f ? 360f - d : d;
    }

    private static List<Hazard> load(Context context) {
        List<Hazard> list = new ArrayList<>();
        try (InputStream in = context.getAssets().open("hazards.json")) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            JSONArray arr = new JSONArray(new String(out.toByteArray(), StandardCharsets.UTF_8));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                try {
                    Hazard.Type type = Hazard.Type.valueOf(o.getString("type"));
                    Hazard.CameraKind kind = type == Hazard.Type.CAMERA
                            ? Hazard.CameraKind.valueOf(o.optString("camera", "SPEED")) : null;
                    list.add(new Hazard(
                            o.optString("id", String.valueOf(i)),
                            type,
                            o.getDouble("lat"),
                            o.getDouble("lon"),
                            o.optInt("limit", 0),
                            (float) o.optDouble("bearing", -1),
                            kind));
                } catch (IllegalArgumentException e) {
                    Log.w(TAG, "Skipping hazard with unknown type at index " + i);
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "Failed to load hazards", e);
        }
        return list;
    }
}
