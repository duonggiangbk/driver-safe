package com.example.driversafe.car;

import android.graphics.Bitmap;
import android.os.SystemClock;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.car.app.AppManager;
import androidx.car.app.CarContext;
import androidx.car.app.Screen;
import androidx.car.app.model.Action;
import androidx.car.app.model.Alert;
import androidx.car.app.model.CarIcon;
import androidx.car.app.model.CarText;
import androidx.car.app.model.Pane;
import androidx.car.app.model.PaneTemplate;
import androidx.car.app.model.Row;
import androidx.car.app.model.Template;
import androidx.core.graphics.drawable.IconCompat;
import androidx.lifecycle.DefaultLifecycleObserver;
import androidx.lifecycle.LifecycleOwner;
import androidx.lifecycle.Observer;

import com.example.driversafe.R;
import com.example.driversafe.domain.DrivingAlert;
import com.example.driversafe.domain.DrivingState;
import com.example.driversafe.service.DrivingService;
import com.example.driversafe.ui.HazardText;

/** Android Auto POI screen: live speed/limit/hazard dashboard with start/stop monitoring. */
public class DrivingScreen extends Screen implements DefaultLifecycleObserver {
    private static final String TAG = "DrivingScreen";
    private static final long REFRESH_MS = 1_000;
    private static final long ALERT_FRESH_MS = 5_000;
    private static final long ALERT_DURATION_MS = 6_000;

    private long lastRefresh;
    private boolean lastRunning;
    private int lastAlertId = -1;
    @Nullable private DrivingAlert currentAlert;

    private final Observer<DrivingState.Snapshot> stateObserver = s -> {
        long now = SystemClock.elapsedRealtime();
        boolean runningChanged = s.running != lastRunning;
        lastRunning = s.running;
        if (runningChanged || now - lastRefresh >= REFRESH_MS) {
            lastRefresh = now;
            invalidate();
        }
    };

    private final Observer<DrivingAlert> alertObserver = this::onAlert;

    public DrivingScreen(@NonNull CarContext carContext) {
        super(carContext);
        getLifecycle().addObserver(this);
    }

    @Override
    public void onCreate(@NonNull LifecycleOwner owner) {
        lastRunning = DrivingState.get().running;
        DrivingState.live().observeForever(stateObserver);
        DrivingAlert.live().observeForever(alertObserver);
    }

    @Override
    public void onDestroy(@NonNull LifecycleOwner owner) {
        DrivingState.live().removeObserver(stateObserver);
        DrivingAlert.live().removeObserver(alertObserver);
    }

    private void onAlert(DrivingAlert a) {
        if (a == null || a.id == lastAlertId || !a.isFresh(ALERT_FRESH_MS)) return;
        lastAlertId = a.id;
        currentAlert = a;
        lastRefresh = SystemClock.elapsedRealtime();
        invalidate();
        showHostAlert(a);
    }

    private void showHostAlert(DrivingAlert a) {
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

    @Nullable
    private DrivingAlert freshAlert() {
        DrivingAlert a = currentAlert;
        if (a != null && !a.isFresh(ALERT_FRESH_MS)) currentAlert = a = null;
        return a;
    }

    @NonNull
    @Override
    public Template onGetTemplate() {
        CarContext ctx = getCarContext();
        DrivingState.Snapshot s = DrivingState.get();
        DrivingAlert alert = freshAlert();
        Pane.Builder pane = new Pane.Builder();

        // Hosts without AppManager alerts (API < 5) show the alert inline as the first row.
        if (alert != null && ctx.getCarAppApiLevel() < 5) {
            pane.addRow(new Row.Builder()
                    .setTitle(alert.title)
                    .addText(alert.text)
                    .build());
        }

        if (!s.running) {
            pane.addRow(new Row.Builder()
                    .setTitle(ctx.getString(R.string.status_idle))
                    .addText(ctx.getString(R.string.auto_idle))
                    .build());
        } else if (!s.hasFix) {
            pane.addRow(new Row.Builder().setTitle(ctx.getString(R.string.auto_waiting_gps)).build());
        } else {
            Row.Builder main = new Row.Builder().setTitle(autoTitle(s));
            main.addText(s.limitKmh > 0
                    ? ctx.getString(R.string.limit_value, s.limitKmh)
                    : ctx.getString(R.string.limit_unknown));
            if (s.minLimitKmh > 0) main.addText(ctx.getString(R.string.min_limit_value, s.minLimitKmh));
            pane.addRow(main.build());

            pane.addRow(new Row.Builder().setTitle(s.nextHazard != null
                    ? ctx.getString(R.string.next_hazard, HazardText.label(ctx, s.nextHazard),
                            s.nextHazardDistanceM)
                    : ctx.getString(R.string.no_hazard)).build());

            if (s.nextLimitKmh > 0) {
                pane.addRow(new Row.Builder()
                        .setTitle(ctx.getString(R.string.auto_sign_dist, s.nextLimitKmh,
                                s.nextLimitDistanceM))
                        .build());
            }
        }

        CarIcon dashboard = renderDashboard(s, alert);
        if (dashboard != null) pane.setImage(dashboard);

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

    /** Pane images are supported from Car API level 4; older hosts get rows only. */
    @Nullable
    private CarIcon renderDashboard(DrivingState.Snapshot s, @Nullable DrivingAlert alert) {
        CarContext ctx = getCarContext();
        if (ctx.getCarAppApiLevel() < 4) return null;
        try {
            Bitmap bmp = AutoDashboardRenderer.render(ctx, s, alert, autoTitle(s), autoSubtitle(s));
            return new CarIcon.Builder(IconCompat.createWithBitmap(bmp)).build();
        } catch (RuntimeException e) {
            Log.w(TAG, "dashboard render failed", e);
            return null;
        }
    }

    private String autoTitle(DrivingState.Snapshot s) {
        CarContext ctx = getCarContext();
        if (!s.running) return ctx.getString(R.string.auto_idle);
        if (!s.hasFix) return ctx.getString(R.string.auto_waiting_gps);
        String limit = s.limitKmh > 0 ? String.valueOf(s.limitKmh) : "--";
        return ctx.getString(R.string.auto_speed_title, s.speedKmh, limit);
    }

    private String autoSubtitle(DrivingState.Snapshot s) {
        CarContext ctx = getCarContext();
        if (!s.running || !s.hasFix) return ctx.getString(R.string.app_name);
        StringBuilder sb = new StringBuilder(s.nextHazard != null
                ? ctx.getString(R.string.auto_camera_dist, s.nextHazardDistanceM)
                : ctx.getString(R.string.no_hazard));
        if (s.nextLimitKmh > 0) {
            sb.append(" · ").append(ctx.getString(R.string.auto_sign_dist, s.nextLimitKmh,
                    s.nextLimitDistanceM));
        }
        return sb.toString();
    }
}
