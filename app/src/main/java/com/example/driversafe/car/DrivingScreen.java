package com.example.driversafe.car;

import android.graphics.Bitmap;
import android.os.SystemClock;
import android.text.SpannableString;
import android.text.Spanned;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.car.app.AppManager;
import androidx.car.app.CarContext;
import androidx.car.app.Screen;
import androidx.car.app.model.Action;
import androidx.car.app.model.ActionStrip;
import androidx.car.app.model.Alert;
import androidx.car.app.model.CarColor;
import androidx.car.app.model.CarIcon;
import androidx.car.app.model.CarText;
import androidx.car.app.model.ForegroundCarColorSpan;
import androidx.car.app.model.GridItem;
import androidx.car.app.model.GridTemplate;
import androidx.car.app.model.ItemList;
import androidx.car.app.model.Pane;
import androidx.car.app.model.PaneTemplate;
import androidx.car.app.model.Row;
import androidx.car.app.model.Template;
import androidx.core.graphics.drawable.IconCompat;
import androidx.lifecycle.DefaultLifecycleObserver;
import androidx.lifecycle.LifecycleOwner;
import androidx.lifecycle.Observer;

import com.example.driversafe.R;
import com.example.driversafe.data.Hazard;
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

        // Large graphic tiles carry speed, limits, camera and alerts with one short caption each.
        if (ctx.getCarAppApiLevel() >= 4) {
            try {
                return buildGrid(ctx, s, alert);
            } catch (RuntimeException e) {
                Log.w(TAG, "grid build failed", e);
            }
        }

        // Hosts without AppManager alerts (API < 5) show the alert inline as the first row.
        if (alert != null && ctx.getCarAppApiLevel() < 5) {
            CarColor c = alert.level == DrivingAlert.Level.CRITICAL ? CarColor.RED : CarColor.YELLOW;
            pane.addRow(withIcon(new Row.Builder()
                    .setTitle(colored(alert.title, c))
                    .addText(alert.text), R.drawable.ic_stat_driving, c).build());
        }

        if (!s.running) {
            pane.addRow(withIcon(new Row.Builder()
                    .setTitle(ctx.getString(R.string.status_idle))
                    .addText(ctx.getString(R.string.auto_idle)),
                    R.drawable.ic_stat_driving, CarColor.DEFAULT).build());
        } else if (!s.hasFix) {
            pane.addRow(withIcon(new Row.Builder()
                    .setTitle(ctx.getString(R.string.auto_waiting_gps)),
                    R.drawable.ic_stat_driving, CarColor.YELLOW).build());
        } else {
            CarColor speedColor = s.overSpeed ? CarColor.RED
                    : s.underSpeed ? CarColor.YELLOW : CarColor.GREEN;
            Row.Builder main = new Row.Builder()
                    .setTitle(s.overSpeed || s.underSpeed ? colored(autoTitle(s), speedColor)
                            : CarText.create(autoTitle(s)));
            String limits = s.limitKmh > 0
                    ? ctx.getString(R.string.limit_value, s.limitKmh)
                    : ctx.getString(R.string.limit_unknown);
            if (s.minLimitKmh > 0) {
                limits += " · " + ctx.getString(R.string.min_limit_value, s.minLimitKmh);
            }
            main.addText(limits);
            pane.addRow(withIcon(main, R.drawable.ic_stat_driving, speedColor).build());

            boolean near = s.nextHazard != null && s.nextHazardDistanceM <= 300;
            pane.addRow(withIcon(new Row.Builder().setTitle(s.nextHazard != null
                    ? ctx.getString(R.string.next_hazard, HazardText.label(ctx, s.nextHazard),
                            s.nextHazardDistanceM)
                    : ctx.getString(R.string.no_hazard)),
                    R.drawable.ic_camera,
                    s.nextHazard == null ? CarColor.DEFAULT
                            : near ? CarColor.RED : CarColor.YELLOW).build());

            if (s.nextLimitKmh > 0) {
                pane.addRow(withIcon(new Row.Builder()
                        .setTitle(ctx.getString(R.string.auto_sign_dist, s.nextLimitKmh,
                                s.nextLimitDistanceM)),
                        R.drawable.ic_sign, CarColor.BLUE).build());
            }
        }

        pane.addAction(buildToggle(s.running));

        return new PaneTemplate.Builder(pane.build())
                .setTitle(ctx.getString(R.string.app_name))
                .setHeaderAction(Action.APP_ICON)
                .build();
    }

    private Action buildToggle(boolean running) {
        CarContext ctx = getCarContext();
        Action.Builder b = new Action.Builder()
                .setTitle(ctx.getString(running ? R.string.action_stop : R.string.action_start))
                .setIcon(new CarIcon.Builder(IconCompat.createWithResource(ctx,
                        running ? R.drawable.ic_stop : R.drawable.ic_play)).build())
                .setOnClickListener(() -> {
                    if (DrivingState.get().running) DrivingService.stop(ctx);
                    else DrivingService.start(ctx);
                    invalidate();
                });
        try {
            b.setBackgroundColor(running ? CarColor.RED : CarColor.GREEN);
        } catch (RuntimeException e) {
            Log.w(TAG, "Action color unsupported", e);
        }
        if (ctx.getCarAppApiLevel() >= 4) {
            try {
                b.setFlags(Action.FLAG_PRIMARY);
            } catch (RuntimeException e) {
                Log.w(TAG, "Primary flag unsupported", e);
            }
        }
        return b.build();
    }

    private Row.Builder withIcon(Row.Builder row, int iconRes, CarColor tint) {
        CarIcon.Builder icon = new CarIcon.Builder(
                IconCompat.createWithResource(getCarContext(), iconRes));
        if (!CarColor.DEFAULT.equals(tint)) icon.setTint(tint);
        return row.setImage(icon.build(), Row.IMAGE_TYPE_ICON);
    }

    private static CarText colored(String text, CarColor color) {
        SpannableString span = new SpannableString(text);
        span.setSpan(ForegroundCarColorSpan.create(color), 0, text.length(),
                Spanned.SPAN_INCLUSIVE_EXCLUSIVE);
        return CarText.create(span);
    }

    @androidx.annotation.OptIn(markerClass = androidx.car.app.annotations.ExperimentalCarApi.class)
    private Template buildGrid(CarContext ctx, DrivingState.Snapshot s,
            @Nullable DrivingAlert alert) {
        ItemList.Builder items = new ItemList.Builder();
        if (alert != null) {
            items.addItem(tile(AutoDashboardRenderer.renderAlertTile(alert), alert.title));
        }
        if (!s.running || !s.hasFix) {
            items.addItem(tile(AutoDashboardRenderer.renderStatusTile(s.running),
                    ctx.getString(s.running ? R.string.auto_tile_wait_gps : R.string.auto_tile_idle)));
            items.addItem(tile(AutoDashboardRenderer.renderLimitTile(0, 0),
                    ctx.getString(R.string.auto_tile_limit)));
        } else {
            items.addItem(tile(AutoDashboardRenderer.renderLimitTile(s.limitKmh, s.minLimitKmh),
                    ctx.getString(R.string.auto_tile_limit)));
            items.addItem(tile(AutoDashboardRenderer.renderSpeedTile(s),
                    ctx.getString(R.string.auto_tile_speed)));
            String hazardLabel = s.nextHazard == null || s.nextHazard.type == Hazard.Type.CAMERA
                    ? ctx.getString(R.string.auto_tile_camera) : HazardText.label(ctx, s.nextHazard);
            items.addItem(tile(AutoDashboardRenderer.renderCameraTile(s), hazardLabel));
            items.addItem(tile(AutoDashboardRenderer.renderNextSignTile(s),
                    ctx.getString(R.string.auto_tile_next_sign)));
        }

        boolean running = s.running;
        Action toggle = new Action.Builder()
                .setTitle(ctx.getString(running ? R.string.action_stop : R.string.action_start))
                .setIcon(new CarIcon.Builder(IconCompat.createWithResource(ctx,
                        running ? R.drawable.ic_stop : R.drawable.ic_play)).build())
                .setOnClickListener(() -> {
                    if (DrivingState.get().running) DrivingService.stop(ctx);
                    else DrivingService.start(ctx);
                    invalidate();
                })
                .build();

        GridTemplate.Builder grid = new GridTemplate.Builder()
                .setSingleList(items.build())
                .setTitle(ctx.getString(R.string.app_name))
                .setHeaderAction(Action.APP_ICON)
                .setActionStrip(new ActionStrip.Builder().addAction(toggle).build());
        if (ctx.getCarAppApiLevel() >= 7) {
            try {
                grid.setItemSize(GridTemplate.ITEM_SIZE_LARGE);
            } catch (RuntimeException e) {
                Log.w(TAG, "Grid item size unsupported", e);
            }
        }
        return grid.build();
    }

    private static GridItem tile(Bitmap bmp, String title) {
        return new GridItem.Builder()
                .setImage(new CarIcon.Builder(IconCompat.createWithBitmap(bmp)).build(),
                        GridItem.IMAGE_TYPE_LARGE)
                .setTitle(title)
                .build();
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
