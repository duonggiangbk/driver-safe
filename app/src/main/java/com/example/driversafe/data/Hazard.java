package com.example.driversafe.data;

import com.example.driversafe.R;
import com.example.driversafe.data.*;
import com.example.driversafe.domain.*;
import com.example.driversafe.service.*;
import com.example.driversafe.ui.*;
import com.example.driversafe.ui.main.*;
import com.example.driversafe.ui.settings.*;


public final class Hazard {
    public enum Type {
        CAMERA, SPEED_LIMIT, NO_OVERTAKING_START, NO_OVERTAKING_END, RESIDENTIAL_START,
        RESIDENTIAL_END, TRAFFIC_LIGHT, PEDESTRIAN, RAIL_CROSSING, TUNNEL, TOLL, REST_STOP
    }

    /** What a CAMERA hazard enforces. */
    public enum CameraKind { SPEED, RED_LIGHT, ENFORCEMENT, PHONE, SEATBELT, BUS_LANE, DISTANCE, STOP }

    public final String id;
    public final Type type;
    public final double lat;
    public final double lon;
    /** Speed limit in km/h, 0 when not applicable. */
    public final int limitKmh;
    /** Travel bearing in degrees the hazard applies to, or -1 for any direction. */
    public final float bearing;
    /** Camera kind for CAMERA hazards, otherwise null. */
    public final CameraKind cameraKind;

    public Hazard(String id, Type type, double lat, double lon, int limitKmh, float bearing) {
        this(id, type, lat, lon, limitKmh, bearing, type == Type.CAMERA ? CameraKind.SPEED : null);
    }

    public Hazard(String id, Type type, double lat, double lon, int limitKmh, float bearing, CameraKind cameraKind) {
        this.id = id;
        this.type = type;
        this.lat = lat;
        this.lon = lon;
        this.limitKmh = limitKmh;
        this.bearing = bearing;
        this.cameraKind = cameraKind;
    }
}
