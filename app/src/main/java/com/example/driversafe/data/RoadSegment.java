package com.example.driversafe.data;

import com.example.driversafe.R;
import com.example.driversafe.data.*;
import com.example.driversafe.domain.*;
import com.example.driversafe.service.*;
import com.example.driversafe.ui.*;
import com.example.driversafe.ui.main.*;
import com.example.driversafe.ui.settings.*;


import android.location.Location;

/** One straight piece of an OSM way carrying max/min speed tags. */
public final class RoadSegment {
    public final double lat1, lon1, lat2, lon2;
    public final int maxKmh;
    public final int minKmh;
    /** 0 = two-way, 1 = only in drawing direction, -1 = only against it. */
    public final int oneway;
    public final float bearing;

    public RoadSegment(double lat1, double lon1, double lat2, double lon2, int maxKmh, int minKmh, int oneway) {
        this.lat1 = lat1;
        this.lon1 = lon1;
        this.lat2 = lat2;
        this.lon2 = lon2;
        this.maxKmh = maxKmh;
        this.minKmh = minKmh;
        this.oneway = oneway;
        float[] r = new float[2];
        Location.distanceBetween(lat1, lon1, lat2, lon2, r);
        this.bearing = r[1];
    }

    /** Approximate distance in metres from a point to this segment (local equirectangular projection). */
    public float distanceTo(double lat, double lon) {
        double k = Math.cos(Math.toRadians(lat));
        double ax = (lon1 - lon) * k, ay = lat1 - lat;
        double bx = (lon2 - lon) * k, by = lat2 - lat;
        double dx = bx - ax, dy = by - ay;
        double len2 = dx * dx + dy * dy;
        double t = len2 == 0 ? 0 : Math.max(0, Math.min(1, -(ax * dx + ay * dy) / len2));
        double px = ax + t * dx, py = ay + t * dy;
        return (float) (Math.sqrt(px * px + py * py) * 111_320.0);
    }

    /** Whether travelling with {@code travelBearing} matches this road's direction. */
    public boolean matchesDirection(float travelBearing) {
        float d = HazardRepository.angleDiff(travelBearing, bearing);
        if (oneway == 1) return d <= 45f;
        if (oneway == -1) return d >= 135f;
        return d <= 45f || d >= 135f;
    }
}
