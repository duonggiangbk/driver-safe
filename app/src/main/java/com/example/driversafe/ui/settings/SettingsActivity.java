package com.example.driversafe.ui.settings;

import com.example.driversafe.R;
import com.example.driversafe.data.DataUpdater;
import com.example.driversafe.data.Prefs;

import android.content.Context;
import android.os.Bundle;
import android.widget.Button;
import android.widget.SeekBar;
import android.widget.TextView;

import java.text.DateFormat;
import java.util.Date;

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
        setSupportActionBar(findViewById(R.id.settings_toolbar));
        if (getSupportActionBar() != null) getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        vm = new ViewModelProvider(this).get(SettingsViewModel.class);

        bindSwitch(R.id.switch_voice, Prefs.KEY_VOICE, vm.voice());
        bindSwitch(R.id.switch_voice_camera, Prefs.KEY_VOICE_CAMERA, vm.voiceCamera());
        bindSwitch(R.id.switch_voice_overspeed, Prefs.KEY_VOICE_OVERSPEED, vm.voiceOverspeed());
        bindSwitch(R.id.switch_voice_speed_limit, Prefs.KEY_VOICE_SPEED_LIMIT, vm.voiceSpeedLimit());
        bindSwitch(R.id.switch_voice_hazard, Prefs.KEY_VOICE_HAZARD, vm.voiceHazard());
        bindSwitch(R.id.switch_voice_rest, Prefs.KEY_VOICE_REST, vm.voiceRest());
        bindSwitch(R.id.switch_beep, Prefs.KEY_OVERSPEED_BEEP, vm.overspeedBeep());
        bindSwitch(R.id.switch_overlay, Prefs.KEY_OVERLAY, vm.overlay());
        bindSwitch(R.id.switch_alert_popup, Prefs.KEY_ALERT_POPUP, vm.alertPopup());
        bindSwitch(R.id.switch_keep_screen, Prefs.KEY_KEEP_SCREEN, vm.keepScreen());
        bindDataUpdate();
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

    private void bindDataUpdate() {
        Prefs prefs = new Prefs(this);
        SwitchMaterial sw = findViewById(R.id.switch_auto_update);
        sw.setChecked(prefs.autoUpdate());
        sw.setOnCheckedChangeListener((b, checked) -> {
            vm.setBoolean(Prefs.KEY_AUTO_UPDATE, checked);
            DataUpdater.schedule(this, checked);
        });
        TextView status = findViewById(R.id.text_data_status);
        Button check = findViewById(R.id.button_check_data);
        renderDataStatus(status, prefs);
        check.setOnClickListener(v -> {
            check.setEnabled(false);
            status.setText(R.string.data_checking);
            Context app = getApplicationContext();
            new Thread(() -> {
                DataUpdater.checkAndUpdate(app, true);
                runOnUiThread(() -> {
                    if (isDestroyed()) return;
                    renderDataStatus(status, new Prefs(app));
                    check.setEnabled(true);
                });
            }, "DataUpdateManual").start();
        });
    }

    private void renderDataStatus(TextView view, Prefs prefs) {
        long at = prefs.dataLastCheck();
        String s = prefs.dataStatus();
        if (at <= 0 || s == null || s.isEmpty()) {
            view.setText(R.string.data_never_checked);
            return;
        }
        String when = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(new Date(at));
        view.setText(getString(R.string.data_last_check, s, when));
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
