package com.example.driversafe.ui.main;

import com.example.driversafe.R;
import com.example.driversafe.data.Prefs;
import com.example.driversafe.domain.DrivingState;
import com.example.driversafe.service.OverlayService;
import com.example.driversafe.ui.HazardText;
import com.example.driversafe.ui.settings.SettingsActivity;

import android.Manifest;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.net.Uri;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.lifecycle.ViewModelProvider;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class MainActivity extends AppCompatActivity implements SensorEventListener {
    private TextView speedText;
    private LimitSignView limitSign;
    private TextView streetText;
    private TextView minLimitText;
    private CarLanesView carLanes;
    private TextView hazardText;
    private TiltGaugeView slopeGauge;
    private TiltGaugeView tiltGauge;
    private TextView slopeValue;
    private TextView tiltValue;
    private TextView timeText;
    private TextView statusText;
    private TextView batteryText;
    private Button startStop;
    private MainViewModel vm;
    private Prefs prefs;

    private SensorManager sensorManager;
    private float rawPitch;
    private float rawRoll;
    private float smoothPitch;
    private float smoothRoll;
    private boolean hasTilt;
    private long lastTiltUi;

    private final ActivityResultLauncher<String[]> permissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestMultiplePermissions(), this::onPermissions);

    private final ActivityResultLauncher<Intent> overlayLauncher =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), r -> startDriving());

    private final BroadcastReceiver batteryReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            renderBattery(intent);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        vm = new ViewModelProvider(this).get(MainViewModel.class);
        prefs = new Prefs(this);
        com.example.driversafe.data.DataUpdater.schedule(this, prefs.autoUpdate());
        sensorManager = (SensorManager) getSystemService(SENSOR_SERVICE);

        speedText = findViewById(R.id.speed_text);
        limitSign = findViewById(R.id.limit_sign);
        limitSign.setShowPost(false);
        streetText = findViewById(R.id.street_text);
        minLimitText = findViewById(R.id.min_limit_text);
        carLanes = findViewById(R.id.car_lanes);
        hazardText = findViewById(R.id.hazard_text);
        slopeGauge = findViewById(R.id.slope_gauge);
        tiltGauge = findViewById(R.id.tilt_gauge);
        slopeValue = findViewById(R.id.slope_value);
        tiltValue = findViewById(R.id.tilt_value);
        timeText = findViewById(R.id.time_text);
        statusText = findViewById(R.id.status_text);
        batteryText = findViewById(R.id.battery_text);
        startStop = findViewById(R.id.start_stop);

        slopeGauge.setMode(TiltGaugeView.MODE_SLOPE);
        tiltGauge.setMode(TiltGaugeView.MODE_TILT);

        startStop.setOnClickListener(v -> {
            if (vm.isRunning()) {
                vm.stop();
            } else {
                requestPermissionsThenStart();
            }
        });
        findViewById(R.id.settings_btn).setOnClickListener(
                v -> startActivity(new Intent(this, SettingsActivity.class)));
        findViewById(R.id.calibrate_btn).setOnClickListener(v -> calibrate());
        vm.state().observe(this, this::render);
    }

    @Override
    protected void onResume() {
        super.onResume();
        OverlayService.setAppVisible(true);
        WindowInsetsControllerCompat bars = insetsController();
        bars.setSystemBarsBehavior(WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
        bars.hide(WindowInsetsCompat.Type.statusBars());
        applyKeepScreen(vm.isRunning());
        Sensor sensor = sensorManager.getDefaultSensor(Sensor.TYPE_GRAVITY);
        if (sensor == null) sensor = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
        if (sensor != null) {
            sensorManager.registerListener(this, sensor, SensorManager.SENSOR_DELAY_UI);
        }
        Intent sticky = ContextCompat.registerReceiver(this, batteryReceiver,
                new IntentFilter(Intent.ACTION_BATTERY_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED);
        if (sticky != null) renderBattery(sticky);
    }

    @Override
    protected void onPause() {
        super.onPause();
        OverlayService.setAppVisible(false);
        insetsController().show(WindowInsetsCompat.Type.statusBars());
        sensorManager.unregisterListener(this);
        unregisterReceiver(batteryReceiver);
    }

    private WindowInsetsControllerCompat insetsController() {
        return WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
    }

    @Override
    public void onSensorChanged(SensorEvent event) {
        float x = event.values[0];
        float y = event.values[1];
        float z = event.values[2];
        rawPitch = (float) Math.toDegrees(Math.atan2(y, z));
        rawRoll = (float) Math.toDegrees(Math.atan2(x, z));
        if (!hasTilt) {
            smoothPitch = rawPitch;
            smoothRoll = rawRoll;
            hasTilt = true;
        } else {
            smoothPitch += (rawPitch - smoothPitch) * 0.15f;
            smoothRoll += (rawRoll - smoothRoll) * 0.15f;
        }
        long now = SystemClock.uptimeMillis();
        if (now - lastTiltUi < 100) return;
        lastTiltUi = now;
        float pitch = smoothPitch - prefs.pitchOffset();
        float roll = smoothRoll - prefs.rollOffset();
        int slopePct = Math.round((float) Math.tan(Math.toRadians(pitch)) * 100f);
        slopeGauge.setAngle(pitch);
        tiltGauge.setAngle(roll);
        slopeValue.setText(String.format(Locale.US, "%d%%", Math.abs(slopePct)));
        tiltValue.setText(String.format(Locale.US, "%d°", Math.abs(Math.round(roll))));
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {
    }

    private void calibrate() {
        if (!hasTilt) return;
        prefs.putTiltOffset(smoothPitch, smoothRoll);
        Toast.makeText(this, R.string.calibrated, Toast.LENGTH_SHORT).show();
    }

    private void renderBattery(Intent intent) {
        int level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
        int scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
        if (level < 0 || scale <= 0) return;
        batteryText.setText(String.format(Locale.US, "%d%%", level * 100 / scale));
    }

    private void requestPermissionsThenStart() {
        List<String> needed = new ArrayList<>();
        if (!granted(Manifest.permission.ACCESS_FINE_LOCATION)) {
            needed.add(Manifest.permission.ACCESS_FINE_LOCATION);
            needed.add(Manifest.permission.ACCESS_COARSE_LOCATION);
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && !granted(Manifest.permission.POST_NOTIFICATIONS)) {
            needed.add(Manifest.permission.POST_NOTIFICATIONS);
        }
        if (needed.isEmpty()) {
            checkOverlayThenStart();
        } else {
            permissionLauncher.launch(needed.toArray(new String[0]));
        }
    }

    private void onPermissions(Map<String, Boolean> result) {
        if (!granted(Manifest.permission.ACCESS_FINE_LOCATION)) {
            Toast.makeText(this, R.string.location_required, Toast.LENGTH_LONG).show();
            return;
        }
        checkOverlayThenStart();
    }

    private void checkOverlayThenStart() {
        if (vm.overlayEnabled() && !Settings.canDrawOverlays(this)) {
            Toast.makeText(this, R.string.overlay_required, Toast.LENGTH_LONG).show();
            overlayLauncher.launch(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + getPackageName())));
            return;
        }
        startDriving();
    }

    private void startDriving() {
        if (!granted(Manifest.permission.ACCESS_FINE_LOCATION)) return;
        vm.start();
    }

    private boolean granted(String permission) {
        return ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED;
    }

    private void applyKeepScreen(boolean running) {
        if (running && vm.keepScreen()) {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        } else {
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }
    }

    private void render(DrivingState.Snapshot s) {
        boolean active = s.running && s.hasFix;
        speedText.setText(active ? String.valueOf(s.speedKmh) : getString(R.string.limit_none));
        speedText.setContentDescription(active ? getString(R.string.speed_content_description, s.speedKmh)
                : getString(s.running ? R.string.auto_waiting_gps : R.string.status_idle));
        speedText.setTextColor(getColor(!active ? R.color.soft_white : s.overSpeed ? R.color.sign_red
                : s.underSpeed ? R.color.warn_amber : R.color.white));
        limitSign.setLimit(active ? s.limitKmh : 0, active && s.overSpeed);
        carLanes.setState(active && s.overSpeed, active ? s.speedKmh : 0f);
        streetText.setText(!active ? getString(s.running ? R.string.auto_waiting_gps : R.string.trip_ready)
                : s.streetName != null && !s.streetName.isEmpty()
                ? s.streetName : getString(R.string.street_unknown));
        if (active && s.minLimitKmh > 0) {
            minLimitText.setVisibility(View.VISIBLE);
            minLimitText.setText(getString(R.string.min_limit_value, s.minLimitKmh));
            minLimitText.setTextColor(ContextCompat.getColor(this,
                    s.underSpeed ? R.color.warn_amber : R.color.soft_white));
        } else {
            minLimitText.setVisibility(View.GONE);
        }
        boolean hasHazard = active && s.nextHazard != null && s.nextHazardDistanceM >= 0;
        boolean near = hasHazard && s.nextHazardDistanceM <= 300;
        hazardText.setBackgroundResource(near ? R.drawable.bg_alert_amber : R.drawable.bg_card);
        hazardText.setTextColor(getColor(hasHazard ? R.color.warn_amber : R.color.soft_white));
        if (hasHazard) {
            hazardText.setText(getString(R.string.next_hazard, HazardText.label(this, s.nextHazard),
                    s.nextHazardDistanceM));
        } else {
            hazardText.setText(active ? R.string.no_hazard : s.running ? R.string.notif_waiting_gps : R.string.trip_hint);
        }
        long minutes = s.drivingMillis / 60000L;
        timeText.setText(getString(R.string.driving_time,
                String.format(Locale.US, "%d:%02d", minutes / 60, minutes % 60)));
        statusText.setText(!s.running ? R.string.status_idle : !active ? R.string.auto_tile_wait_gps
                : s.overSpeed ? R.string.alert_overspeed_title : s.underSpeed ? R.string.alert_underspeed_title
                : R.string.status_running);
        statusText.setTextColor(getColor(!s.running ? R.color.soft_white : !active ? R.color.warn_amber
                : s.overSpeed ? R.color.sign_red : s.underSpeed ? R.color.warn_amber : R.color.lime));
        startStop.setText(s.running ? R.string.action_stop : R.string.action_start);
        startStop.setActivated(s.running);
        applyKeepScreen(s.running);
    }
}