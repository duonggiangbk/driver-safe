package com.example.driversafe.ui.main;

import com.example.driversafe.R;
import com.example.driversafe.domain.DrivingState;
import com.example.driversafe.ui.HazardText;
import com.example.driversafe.ui.settings.SettingsActivity;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Menu;
import android.view.MenuItem;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.ViewModelProvider;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class MainActivity extends AppCompatActivity {
    private SpeedometerView speedometer;
    private TextView limitText;
    private TextView minLimitText;
    private TextView hazardText;
    private TextView timeText;
    private TextView statusText;
    private Button startStop;
    private MainViewModel vm;

    private final ActivityResultLauncher<String[]> permissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestMultiplePermissions(), this::onPermissions);

    private final ActivityResultLauncher<Intent> overlayLauncher =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), r -> startDriving());

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        vm = new ViewModelProvider(this).get(MainViewModel.class);
        speedometer = findViewById(R.id.speedometer);
        limitText = findViewById(R.id.limit_text);
        minLimitText = findViewById(R.id.min_limit_text);
        hazardText = findViewById(R.id.hazard_text);
        timeText = findViewById(R.id.time_text);
        statusText = findViewById(R.id.status_text);
        startStop = findViewById(R.id.start_stop);
        startStop.setOnClickListener(v -> {
            if (vm.isRunning()) {
                vm.stop();
            } else {
                requestPermissionsThenStart();
            }
        });
        vm.state().observe(this, this::render);
    }

    @Override
    protected void onResume() {
        super.onResume();
        applyKeepScreen(vm.isRunning());
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        getMenuInflater().inflate(R.menu.main, menu);
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(@NonNull MenuItem item) {
        if (item.getItemId() == R.id.action_settings) {
            startActivity(new Intent(this, SettingsActivity.class));
            return true;
        }
        return super.onOptionsItemSelected(item);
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
        speedometer.setState(s.speedKmh, s.limitKmh, s.overSpeed, s.hasFix);
        limitText.setText(s.limitKmh > 0
                ? getString(R.string.limit_value, s.limitKmh)
                : getString(R.string.limit_unknown));
        if (s.minLimitKmh > 0) {
            minLimitText.setVisibility(android.view.View.VISIBLE);
            minLimitText.setText(getString(R.string.min_limit_value, s.minLimitKmh));
            minLimitText.setTextColor(ContextCompat.getColor(this,
                    s.underSpeed ? R.color.warn_amber : R.color.text_primary));
        } else {
            minLimitText.setVisibility(android.view.View.GONE);
        }
        if (s.nextHazard != null) {
            hazardText.setText(getString(R.string.next_hazard, HazardText.label(this, s.nextHazard),
                    s.nextHazardDistanceM));
        } else {
            hazardText.setText(R.string.no_hazard);
        }
        long minutes = s.drivingMillis / 60000L;
        timeText.setText(getString(R.string.driving_time,
                String.format(Locale.US, "%d:%02d", minutes / 60, minutes % 60)));
        if (!s.running) {
            statusText.setText(R.string.status_idle);
        } else if (!s.hasFix) {
            statusText.setText(R.string.notif_waiting_gps);
        } else {
            statusText.setText(R.string.status_running);
        }
        startStop.setText(s.running ? R.string.action_stop : R.string.action_start);
        applyKeepScreen(s.running);
    }
}
