package com.example.driversafe.ui.settings;

import android.app.Application;

import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;

import com.example.driversafe.data.Prefs;

public class SettingsViewModel extends AndroidViewModel {
    private final Prefs prefs;

    public SettingsViewModel(@NonNull Application application) {
        super(application);
        prefs = new Prefs(application);
    }

    public boolean voice() { return prefs.voice(); }
    public boolean voiceCamera() { return prefs.voiceCamera(); }
    public boolean voiceOverspeed() { return prefs.voiceOverspeed(); }
    public boolean voiceSpeedLimit() { return prefs.voiceSpeedLimit(); }
    public boolean voiceHazard() { return prefs.voiceHazard(); }
    public boolean voiceRest() { return prefs.voiceRest(); }
    public boolean overspeedBeep() { return prefs.overspeedBeep(); }
    public boolean overlay() { return prefs.overlay(); }
    public boolean alertPopup() { return prefs.alertPopup(); }
    public boolean keepScreen() { return prefs.keepScreen(); }
    public int toleranceKmh() { return prefs.toleranceKmh(); }
    public int warnDistanceM() { return prefs.warnDistanceM(); }
    public int restMinutes() { return prefs.restMinutes(); }

    public void setBoolean(String key, boolean value) { prefs.putBoolean(key, value); }
    public void setInt(String key, int value) { prefs.putInt(key, value); }
}
