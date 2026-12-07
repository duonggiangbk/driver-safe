package com.example.driversafe.ui;

import com.example.driversafe.R;
import com.example.driversafe.data.*;
import com.example.driversafe.domain.*;
import com.example.driversafe.service.*;
import com.example.driversafe.ui.*;
import com.example.driversafe.ui.main.*;
import com.example.driversafe.ui.settings.*;


import android.content.Context;

public final class HazardText {
    private HazardText() {}

    public static String label(Context c, Hazard h) {
        switch (h.type) {
            case CAMERA:
                if (h.cameraKind != null) {
                    switch (h.cameraKind) {
                        case RED_LIGHT: return c.getString(R.string.hz_camera_redlight);
                        case ENFORCEMENT: return c.getString(R.string.hz_camera_enforcement);
                        case PHONE: return c.getString(R.string.hz_camera_phone);
                        case SEATBELT: return c.getString(R.string.hz_camera_seatbelt);
                        case BUS_LANE: return c.getString(R.string.hz_camera_buslane);
                        case DISTANCE: return c.getString(R.string.hz_camera_distance);
                        case STOP: return c.getString(R.string.hz_camera_stop);
                        default: break;
                    }
                }
                return h.limitKmh > 0 ? c.getString(R.string.hz_camera_limit, h.limitKmh) : c.getString(R.string.hz_camera);
            case SPEED_LIMIT: return c.getString(R.string.hz_speed_limit, h.limitKmh);
            case NO_OVERTAKING_START: return c.getString(R.string.hz_no_overtaking_start);
            case NO_OVERTAKING_END: return c.getString(R.string.hz_no_overtaking_end);
            case RESIDENTIAL_START: return c.getString(R.string.hz_residential_start);
            case RESIDENTIAL_END: return c.getString(R.string.hz_residential_end);
            case TRAFFIC_LIGHT: return c.getString(R.string.hz_traffic_light);
            case PEDESTRIAN: return c.getString(R.string.hz_pedestrian);
            case RAIL_CROSSING: return c.getString(R.string.hz_rail_crossing);
            case TUNNEL: return c.getString(R.string.hz_tunnel);
            case TOLL: return c.getString(R.string.hz_toll);
            case REST_STOP: return c.getString(R.string.hz_rest_stop);
            default: return "";
        }
    }

    /** Spoken sentence for an upcoming hazard; distance is rounded to the nearest 50 m. */
    public static String announcement(Context c, Hazard h, float distanceM) {
        int rounded = Math.max(50, Math.round(distanceM / 50f) * 50);
        return c.getString(R.string.announce_ahead, rounded, label(c, h));
    }
}
