package com.example.driversafe.car;

import android.os.SystemClock;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.car.app.AppManager;
import androidx.car.app.CarContext;
import androidx.car.app.Screen;
import androidx.car.app.model.Action;
import androidx.car.app.model.Alert;
import androidx.car.app.model.CarText;
import androidx.car.app.model.Pane;
import androidx.car.app.model.PaneTemplate;
import androidx.car.app.model.Row;
import androidx.car.app.model.Template;
import androidx.lifecycle.DefaultLifecycleObserver;
import androidx.lifecycle.LifecycleOwner;
import androidx.lifecycle.Observer;

import com.example.driversafe.R;
import com.example.driversafe.domain.DrivingAlert;
import com.example.driversafe.domain.DrivingState;
import com.example.driversafe.service.DrivingService;
import com.example.driversafe.ui.HazardText;

/** Android Auto / AAOS template screen mirroring the live driving state. */
public class DrivingScreen extends Screen implements DefaultLifecycleObserver {
    private static final String TAG = "DrivingScreen";
    private static final long REFRESH_MS = 1_000;
    private static final long ALERT_FRESH_MS = 5_000;
    private static final long ALERT_DURATION_MS = 6_000;

    private long lastRefresh;
    private int lastAlertId = -1;

    private final Observer<DrivingState.Snapshot> stateObserver = s -> {
        long now = SystemClock.elapsedRealtime();
        if (now - lastRefresh >= REFRESH_MS) {
            lastRefresh = now;
            invalidate();
        }
    };

    private final Observer<DrivingAlert> alertObserver = this::showAlert;

    public DrivingScreen(@NonNull CarContext carContext) {
        super(carContext);
        getLifecycle().addObserver(this);
    }

    @Override
    public void onCreate(@NonNull LifecycleOwner owner) {
        DrivingState.live().observeForever(stateObserver);
        DrivingAlert.live().observeForever(alertObserver);
    }

    @Override
    public void onDestroy(@NonNull LifecycleOwner owner) {
        DrivingState.live().removeObserver(stateObserver);
        DrivingAlert.live().removeObserver(alertObserver);
    }

    private void showAlert(DrivingAlert a) {
        if (a == null || a.id == lastAlertId || !a.isFresh(ALERT_FRESH_MS)) return;
        lastAlertId = a.id;
        CarContext ctx = getCarContext();
        if (ctx.getCarAppApiLevel() < 5) return;
        try {
            Alert alert = new Alert.Builder(a.id, CarText.create(a.title), ALERT_DURATION_MS)
                    .setSubtitle(CarText.create(a.text))
                    .build();
            ctx.getCarService(AppManager.class).showAlert(alert);
        } catch (RuntimeException e) {
            Log.w(TAG, "showAlert failed", e);
        }
    }

    @NonNull
    @Override
    public Template onGetTemplate() {
        CarContext ctx = getCarContext();
        DrivingState.Snapshot s = DrivingState.get();
        Pane.Builder pane = new Pane.Builder();

        if (!s.running) {
            pane.addRow(new Row.Builder().setTitle(ctx.getString(R.string.status_idle)).build());
        } else if (!s.hasFix) {
            pane.addRow(new Row.Builder().setTitle(ctx.getString(R.string.notif_waiting_gps)).build());
        } else {
            pane.addRow(new Row.Builder()
                    .setTitle(ctx.getString(R.string.notif_speed, Math.round(s.speedKmh)))
                    .build());
            Row.Builder limit = new Row.Builder().setTitle(s.limitKmh > 0
                    ? ctx.getString(R.string.limit_value, s.limitKmh)
                    : ctx.getString(R.string.limit_unknown));
            if (s.minLimitKmh > 0) limit.addText(ctx.getString(R.string.min_limit_value, s.minLimitKmh));
            pane.addRow(limit.build());
            pane.addRow(new Row.Builder().setTitle(s.nextHazard != null
                    ? ctx.getString(R.string.next_hazard, HazardText.label(ctx, s.nextHazard),
                            Math.round(s.nextHazardDistanceM))
                    : ctx.getString(R.string.no_hazard)).build());
        }

        Action toggle = new Action.Builder()
                .setTitle(ctx.getString(s.running ? R.string.action_stop : R.string.action_start))
                .setOnClickListener(() -> {
                    if (DrivingState.get().running) DrivingService.stop(ctx);
                    else DrivingService.start(ctx);
                    invalidate();
                })
                .build();
        pane.addAction(toggle);

        return new PaneTemplate.Builder(pane.build())
                .setTitle(ctx.getString(R.string.app_name))
                .setHeaderAction(Action.APP_ICON)
                .build();
    }
}
