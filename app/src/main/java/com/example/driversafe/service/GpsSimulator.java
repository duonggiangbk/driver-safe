package com.example.driversafe.service;

import android.location.Location;
import android.location.LocationManager;
import android.os.Handler;
import android.os.SystemClock;
import android.util.Log;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** Debug-only fake GPS: emits one fix per second moving along a polyline at a chosen speed. */
final class GpsSimulator {
    private static final String TAG = "GpsSimulator";
    private static final long TICK_MS = 1000L;
    private static final double EARTH_R = 6_371_000d;

    private final Handler handler;
    private final Consumer<Location> sink;
    private final List<double[]> route = new ArrayList<>();
    private int segment;
    private double lat, lng;
    private float speedKmh;
    private boolean active;

    private final Runnable onFinished;

    GpsSimulator(Handler handler, Consumer<Location> sink, Runnable onFinished) {
        this.handler = handler;
        this.sink = sink;
        this.onFinished = onFinished;
    }

    boolean isActive() { return active; }

    /** @param points at least two lat/lng pairs; the vehicle drives from the first to the last. */
    void start(List<double[]> points, float speedKmh) {
        stop();
        if (points.size() < 2) return;
        route.clear();
        route.addAll(points);
        segment = 0;
        lat = points.get(0)[0];
        lng = points.get(0)[1];
        this.speedKmh = speedKmh;
        active = true;
        Log.i(TAG, "start " + points.size() + " points @" + speedKmh + " km/h");
        handler.post(tick);
    }

    void setSpeed(float speedKmh) {
        this.speedKmh = speedKmh;
        Log.i(TAG, "speed " + speedKmh + " km/h");
    }

    void stop() {
        if (active) Log.i(TAG, "stop");
        active = false;
        handler.removeCallbacks(tick);
    }

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (!active) return;
            double step = speedKmh / 3.6d * TICK_MS / 1000d;
            double[] target = route.get(segment + 1);
            float bearing = (float) bearing(lat, lng, target[0], target[1]);
            while (step > 0 && active) {
                target = route.get(segment + 1);
                double left = distance(lat, lng, target[0], target[1]);
                if (step < left) {
                    bearing = (float) bearing(lat, lng, target[0], target[1]);
                    double[] p = destination(lat, lng, bearing, step);
                    lat = p[0];
                    lng = p[1];
                    step = 0;
                } else {
                    lat = target[0];
                    lng = target[1];
                    step -= left;
                    if (++segment >= route.size() - 1) active = false;
                }
            }
            sink.accept(fix(bearing));
            if (active) handler.postDelayed(this, TICK_MS);
            else {
                Log.i(TAG, "route finished");
                onFinished.run();
            }
        }
    };

    private Location fix(float bearing) {
        Location l = new Location(LocationManager.GPS_PROVIDER);
        l.setLatitude(lat);
        l.setLongitude(lng);
        l.setSpeed(speedKmh / 3.6f);
        l.setBearing(bearing);
        l.setAccuracy(5f);
        l.setTime(System.currentTimeMillis());
        l.setElapsedRealtimeNanos(SystemClock.elapsedRealtimeNanos());
        return l;
    }

    static double distance(double lat1, double lng1, double lat2, double lng2) {
        float[] out = new float[1];
        Location.distanceBetween(lat1, lng1, lat2, lng2, out);
        return out[0];
    }

    static double bearing(double lat1, double lng1, double lat2, double lng2) {
        double p1 = Math.toRadians(lat1), p2 = Math.toRadians(lat2);
        double dl = Math.toRadians(lng2 - lng1);
        double y = Math.sin(dl) * Math.cos(p2);
        double x = Math.cos(p1) * Math.sin(p2) - Math.sin(p1) * Math.cos(p2) * Math.cos(dl);
        return (Math.toDegrees(Math.atan2(y, x)) + 360d) % 360d;
    }

    static double[] destination(double lat, double lng, double bearingDeg, double meters) {
        double d = meters / EARTH_R, b = Math.toRadians(bearingDeg);
        double p1 = Math.toRadians(lat), l1 = Math.toRadians(lng);
        double p2 = Math.asin(Math.sin(p1) * Math.cos(d) + Math.cos(p1) * Math.sin(d) * Math.cos(b));
        double l2 = l1 + Math.atan2(Math.sin(b) * Math.sin(d) * Math.cos(p1),
                Math.cos(d) - Math.sin(p1) * Math.sin(p2));
        return new double[]{Math.toDegrees(p2), Math.toDegrees(l2)};
    }
}
