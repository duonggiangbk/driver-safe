package com.example.driversafe.ui.settings;

import com.example.driversafe.R;
import com.example.driversafe.data.Prefs;

import android.os.Bundle;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.annotation.IdRes;
import androidx.annotation.StringRes;
import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.ViewModelProvider;

import com.google.android.material.switchmaterial.SwitchMaterial;

public class SettingsActivity extends AppCompatActivity {
    private SettingsViewModel vm;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_settings);
        if (getSupportActionBar() != null) getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        vm = new ViewModelProvider(this).get(SettingsViewModel.class);

        bindSwitch(R.id.switch_voice, Prefs.KEY_VOICE, vm.voice());
        bindSwitch(R.id.switch_beep, Prefs.KEY_OVERSPEED_BEEP, vm.overspeedBeep());
        bindSwitch(R.id.switch_overlay, Prefs.KEY_OVERLAY, vm.overlay());
        bindSwitch(R.id.switch_alert_popup, Prefs.KEY_ALERT_POPUP, vm.alertPopup());
        bindSwitch(R.id.switch_keep_screen, Prefs.KEY_KEEP_SCREEN, vm.keepScreen());
        bindSwitch(R.id.switch_osm, Prefs.KEY_OSM_DOWNLOAD, vm.osmDownload());
        bindSeek(R.id.seek_tolerance, R.id.label_tolerance, R.string.setting_tolerance,
                Prefs.KEY_TOLERANCE, vm.toleranceKmh(), 0, 20, 1);
        bindSeek(R.id.seek_warn_distance, R.id.label_warn_distance, R.string.setting_warn_distance,
                Prefs.KEY_WARN_DISTANCE, vm.warnDistanceM(), 100, 1000, 50);
        bindSeek(R.id.seek_rest, R.id.label_rest, R.string.setting_rest,
                Prefs.KEY_REST_MINUTES, vm.restMinutes(), 0, 240, 15);
    }

    @Override
    public boolean onSupportNavigateUp() {
        finish();
        return true;
    }

    private void bindSwitch(@IdRes int id, String key, boolean value) {
        SwitchMaterial sw = findViewById(id);
        sw.setChecked(value);
        sw.setOnCheckedChangeListener((b, checked) -> vm.setBoolean(key, checked));
    }

    private void bindSeek(@IdRes int seekId, @IdRes int labelId, @StringRes int format, String key,
                          int value, int min, int max, int step) {
        SeekBar seek = findViewById(seekId);
        TextView label = findViewById(labelId);
        seek.setMax((max - min) / step);
        seek.setProgress((Math.max(min, Math.min(max, value)) - min) / step);
        label.setText(getString(format, value));
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar s, int progress, boolean fromUser) {
                int v = min + progress * step;
                label.setText(getString(format, v));
                if (fromUser) vm.setInt(key, v);
            }

            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) {}
        });
    }
}
