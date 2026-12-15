package com.example.driversafe.data;

import com.example.driversafe.R;
import com.example.driversafe.data.*;
import com.example.driversafe.domain.*;
import com.example.driversafe.service.*;
import com.example.driversafe.ui.*;
import com.example.driversafe.ui.main.*;
import com.example.driversafe.ui.settings.*;


import android.content.Context;
import android.content.SharedPreferences;

public final class Prefs {
    private static final String FILE = "driversafe_prefs";
    public static final String KEY_VOICE = "voice";
    public static final String KEY_VOICE_CAMERA = "voice_camera";
    public static final String KEY_VOICE_OVERSPEED = "voice_overspeed";
    public static final String KEY_VOICE_SPEED_LIMIT = "voice_speed_limit";
    public static final String KEY_VOICE_HAZARD = "voice_hazard";
    public static final String KEY_VOICE_REST = "voice_rest";
    public static final String KEY_OVERSPEED_BEEP = "overspeed_beep";
    public static final String KEY_TOLERANCE = "tolerance";
    public static final String KEY_WARN_DISTANCE = "warn_distance";
    public static final String KEY_OVERLAY = "overlay";
    public static final String KEY_KEEP_SCREEN = "keep_screen";
    public static final String KEY_REST_MINUTES = "rest_minutes";
    public static final String KEY_PITCH_OFFSET = "pitch_offset";
    public static final String KEY_ROLL_OFFSET = "roll_offset";
    public static final String KEY_ALERT_POPUP = "alert_popup";
    public static final String KEY_AUTO_UPDATE = "auto_update_data";
    public static final String KEY_DATA_LAST_CHECK = "data_last_check";
    public static final String KEY_DATA_STATUS = "data_status";

    private final SharedPreferences sp;

    public Prefs(Context context) {
        sp = context.getApplicationContext().getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    public boolean voice() { return sp.getBoolean(KEY_VOICE, true); }
    public boolean voiceCamera() { return sp.getBoolean(KEY_VOICE_CAMERA, true); }
    public boolean voiceOverspeed() { return sp.getBoolean(KEY_VOICE_OVERSPEED, true); }
    public boolean voiceSpeedLimit() { return sp.getBoolean(KEY_VOICE_SPEED_LIMIT, true); }
    public boolean voiceHazard() { return sp.getBoolean(KEY_VOICE_HAZARD, true); }
    public boolean voiceRest() { return sp.getBoolean(KEY_VOICE_REST, true); }
    public boolean overspeedBeep() { return sp.getBoolean(KEY_OVERSPEED_BEEP, true); }
    public int toleranceKmh() { return sp.getInt(KEY_TOLERANCE, 5); }
    public int warnDistanceM() { return sp.getInt(KEY_WARN_DISTANCE, 500); }
    public boolean overlay() { return sp.getBoolean(KEY_OVERLAY, false); }
    public boolean keepScreen() { return sp.getBoolean(KEY_KEEP_SCREEN, true); }
    public int restMinutes() { return sp.getInt(KEY_REST_MINUTES, 120); }
    public float pitchOffset() { return sp.getFloat(KEY_PITCH_OFFSET, 0f); }
    public float rollOffset() { return sp.getFloat(KEY_ROLL_OFFSET, 0f); }
    public void putTiltOffset(float pitch, float roll) {
        sp.edit().putFloat(KEY_PITCH_OFFSET, pitch).putFloat(KEY_ROLL_OFFSET, roll).apply();
    }
    public boolean alertPopup() { return sp.getBoolean(KEY_ALERT_POPUP, true); }

    public boolean autoUpdate() { return sp.getBoolean(KEY_AUTO_UPDATE, true); }
    public long dataLastCheck() { return sp.getLong(KEY_DATA_LAST_CHECK, 0L); }
    public String dataStatus() { return sp.getString(KEY_DATA_STATUS, null); }
    public void putDataStatus(String status, long time) {
        sp.edit().putString(KEY_DATA_STATUS, status).putLong(KEY_DATA_LAST_CHECK, time).apply();
    }

    public void putBoolean(String key, boolean value) { sp.edit().putBoolean(key, value).apply(); }
    public void putInt(String key, int value) { sp.edit().putInt(key, value).apply(); }
}
