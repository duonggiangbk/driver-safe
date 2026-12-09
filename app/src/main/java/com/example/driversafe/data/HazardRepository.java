package com.example.driversafe.data;

import android.content.Context;
import android.location.Location;

import java.util.List;

/**
 * All map data comes from navbridge: traffic cameras ({@code vietnam_cameras.json}) and road
 * speed limits / street names ({@code waze_segments.bin}).
 */
public final class HazardRepository {
    private final NavbridgeCameraSource navbridge;
    private final Context app;

    public HazardRepository(Context context) {
        navbridge = new NavbridgeCameraSource(context);
        app = context.getApplicationContext();
    }

    /** Road under the driver, or null; {@code keepKmh} is the previous limit to stay stable. */
    public WazeSegmentSource.Match roadAt(Location here, int keepKmh) {
        float heading = here.hasBearing() && here.getSpeed() > 1f ? here.getBearing() : -1f;
        return WazeSegmentSource.get(app).query(here.getLatitude(), here.getLongitude(), heading, keepKmh);
    }

    public int roadSegmentCount() { return WazeSegmentSource.get(app).segmentCount(); }

    /**
     * Looks ahead along the travel direction for the point where the posted limit changes.
     *
     * @return the next limit in km/h with its distance in {@code outDist[0]}, or 0 if none within 600 m
     */
    public int nextLimitChange(Location here, int currentLimit, float[] outDist) {
        if (!here.hasBearing() || here.getSpeed() <= 1f || currentLimit <= 0) return 0;
        float bearing = here.getBearing();
        double b = Math.toRadians(bearing);
        double lat = here.getLatitude(), lng = here.getLongitude();
        double cosLat = Math.cos(Math.toRadians(lat));
        for (int d = 50; d <= 600; d += 50) {
            double pLat = lat + d * Math.cos(b) / 111320d;
            double pLng = lng + d * Math.sin(b) / (111320d * cosLat);
            WazeSegmentSource.Match m = WazeSegmentSource.get(app).query(pLat, pLng, bearing, 0);
            if (m == null || m.limitKmh <= 0) continue;
            if (m.limitKmh != currentLimit) {
                outDist[0] = d;
                return m.limitKmh;
            }
        }
        return 0;
    }

    /**
     * Returns the nearest camera ahead of the driver within {@code maxDistanceM}, or null.
     * When a bearing is known, cameras behind the driver or for the opposite direction are skipped.
     */
    public Hazard nearestAhead(Location here, float maxDistanceM, float[] outDistance) {
        Hazard best = null;
        float bestScore = Float.MAX_VALUE;
        float bestDist = 0f;
        float[] result = new float[2];
        boolean useBearing = here.hasBearing() && here.getSpeed() > 2f;
        List<Hazard> cameras = navbridge.candidates(here.getLatitude(), here.getLongitude());
        for (Hazard h : cameras) {
            Location.distanceBetween(here.getLatitude(), here.getLongitude(), h.lat, h.lon, result);
            float dist = result[0];
            if (dist > maxDistanceM) continue;
            float score = dist + navbridge.bonus(h.id);
            if (score >= bestScore) continue;
            if (useBearing) {
                if (angleDiff(here.getBearing(), result[1]) > 60f) continue;
                if (h.bearing >= 0 && angleDiff(here.getBearing(), h.bearing) > 45f) continue;
            }
            best = h;
            bestScore = score;
            bestDist = dist;
        }
        if (best != null && outDistance != null && outDistance.length > 0) outDistance[0] = bestDist;
        return best;
    }

    /** Looks up a navbridge camera by id; null when unknown. */
    public Hazard findById(String id) {
        return id == null ? null : navbridge.byId(id);
    }

    public int navbridgeCameraCount() { return navbridge.count(); }

    static float angleDiff(float a, float b) {
        float d = Math.abs(((a - b) % 360f + 360f) % 360f);
        return d > 180f ? 360f - d : d;
    }
}