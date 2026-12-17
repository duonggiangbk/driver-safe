package com.example.driversafe.service;

import com.example.driversafe.R;
import com.example.driversafe.data.Prefs;
import com.example.driversafe.domain.DrivingAlert;
import com.example.driversafe.domain.DrivingState;
import com.example.driversafe.ui.main.LimitSignView;
import com.example.driversafe.ui.main.MainActivity;
import com.example.driversafe.ui.main.SpeedometerView;

import android.annotation.SuppressLint;
import android.app.Service;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.PixelFormat;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowManager;
import android.widget.TextView;

import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.Observer;

/** Small draggable bubble showing the current speed on top of other apps (e.g. a map app). */
public class OverlayService extends Service {
    private static final long POPUP_SHOW_MS = 6000;
    private static final MutableLiveData<Boolean> APP_VISIBLE = new MutableLiveData<>(false);

    /** The app already shows speed and alerts itself, so overlay windows hide while it is in front. */
    public static void setAppVisible(boolean visible) {
        APP_VISIBLE.setValue(visible);
    }

    private final Observer<Boolean> visibleObserver = this::onAppVisibleChanged;
    private final Observer<DrivingState.Snapshot> observer = this::render;
    private final Observer<DrivingAlert> alertObserver = this::showAlert;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable hidePopup = this::removePopup;
    private boolean observing;
    private Prefs prefs;
    private View popup;
    private WindowManager windowManager;
    private View bubble;
    private TextView speedText;
    private TextView unitText;
    private LimitSignView sign;
    private WindowManager.LayoutParams params;
    private int lastOrientation;

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (!Settings.canDrawOverlays(this)) {
            stopSelf();
            return START_NOT_STICKY;
        }
        if (prefs == null) prefs = new Prefs(this);
        if (windowManager == null) windowManager = getSystemService(WindowManager.class);
        if (bubble == null && prefs.overlay()) addBubble();
        if (!observing) {
            observing = true;
            DrivingState.live().observeForever(observer);
            DrivingAlert.live().observeForever(alertObserver);
            APP_VISIBLE.observeForever(visibleObserver);
        }
        return START_NOT_STICKY;
    }

    public static boolean appVisible() {
        return Boolean.TRUE.equals(APP_VISIBLE.getValue());
    }

    private void onAppVisibleChanged(Boolean visible) {
        boolean v = Boolean.TRUE.equals(visible);
        if (v) removePopup();
        if (bubble != null) bubble.setVisibility(v ? View.GONE : View.VISIBLE);
    }

    @SuppressLint("InflateParams")
    private void showAlert(DrivingAlert alert) {
        if (alert == null || !alert.isFresh(5000) || prefs == null || !prefs.alertPopup()
                || appVisible()) return;
        removePopup();
        View v = LayoutInflater.from(this).inflate(R.layout.overlay_alert, null);
        ((TextView) v.findViewById(R.id.alert_title)).setText(alert.title);
        ((TextView) v.findViewById(R.id.alert_text)).setText(alert.text);
        boolean critical = alert.level == DrivingAlert.Level.CRITICAL;
        v.setBackgroundResource(critical ? R.drawable.bg_alert_red : R.drawable.bg_alert_amber);
        ((TextView) v.findViewById(R.id.alert_icon)).setTextColor(getColor(critical ? R.color.sign_red : R.color.warn_amber));
        v.setOnClickListener(x -> removePopup());

        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        int screenH = getResources().getDisplayMetrics().heightPixels;
        int screenW = getResources().getDisplayMetrics().widthPixels;
        int maxW = screenW - Math.round(SpeedometerView.dp(this, 24));
        v.measure(View.MeasureSpec.makeMeasureSpec(maxW, View.MeasureSpec.AT_MOST),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        int popupH = v.getMeasuredHeight();
        int popupW = v.getMeasuredWidth();
        int gap = Math.round(SpeedometerView.dp(this, 12));
        int popupY = Math.round(SpeedometerView.dp(this, 32));
        if (bubble != null && params != null && bubble.getVisibility() == View.VISIBLE
                && bubble.getHeight() > 0) {
            int bubbleTop = params.y;
            int bubbleBottom = bubbleTop + bubble.getHeight();
            int popupLeft = (screenW - popupW) / 2;
            boolean hOverlap = params.x < popupLeft + popupW && params.x + bubble.getWidth() > popupLeft;
            if (hOverlap && popupY < bubbleBottom + gap && popupY + popupH + gap > bubbleTop) {
                popupY = bubbleBottom + gap;
                if (popupY + popupH > screenH - gap) {
                    popupY = Math.max(gap, bubbleTop - gap - popupH);
                }
            }
        }
        lp.y = popupY;
        lp.windowAnimations = android.R.style.Animation_Toast;
        try {
            windowManager.addView(v, lp);
            popup = v;
            handler.postDelayed(hidePopup, POPUP_SHOW_MS);
        } catch (RuntimeException ignored) {
            popup = null;
        }
    }

    private void removePopup() {
        handler.removeCallbacks(hidePopup);
        if (popup != null && windowManager != null) {
            try {
                windowManager.removeView(popup);
            } catch (RuntimeException ignored) {
            }
        }
        popup = null;
    }

    @SuppressLint({"InflateParams", "ClickableViewAccessibility"})
    private void addBubble() {
        lastOrientation = getResources().getConfiguration().orientation;
        bubble = LayoutInflater.from(this).inflate(R.layout.overlay_bubble, null);
        speedText = bubble.findViewById(R.id.bubble_speed);
        unitText = bubble.findViewById(R.id.bubble_unit);
        sign = bubble.findViewById(R.id.bubble_sign);
        sign.setShowPost(false);

        params = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.START;
        params.x = Math.round(SpeedometerView.dp(this, 16));
        params.y = Math.round(getResources().getDisplayMetrics().heightPixels * 0.28f);

        final int touchSlop = ViewConfiguration.get(this).getScaledTouchSlop();
        bubble.setOnTouchListener(new View.OnTouchListener() {
            private int startX, startY;
            private float downX, downY;
            private boolean dragging;

            @Override
            public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        startX = params.x;
                        startY = params.y;
                        downX = e.getRawX();
                        downY = e.getRawY();
                        dragging = false;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        float dx = e.getRawX() - downX;
                        float dy = e.getRawY() - downY;
                        if (!dragging && Math.hypot(dx, dy) > touchSlop) dragging = true;
                        if (dragging) {
                            params.x = startX + (int) dx;
                            params.y = startY + (int) dy;
                            windowManager.updateViewLayout(bubble, params);
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                        if (!dragging) {
                            v.performClick();
                            Intent i = new Intent(OverlayService.this, MainActivity.class)
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                            startActivity(i);
                        }
                        return true;
                    default:
                        return false;
                }
            }
        });
        if (appVisible()) bubble.setVisibility(View.GONE);
        windowManager.addView(bubble, params);
    }

    /** The bubble is larger in portrait (layout-port), so re-inflate it when the orientation flips. */
    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        if (bubble == null || windowManager == null || newConfig.orientation == lastOrientation) return;
        int x = params.x;
        int y = params.y;
        try {
            windowManager.removeView(bubble);
        } catch (RuntimeException ignored) {
        }
        bubble = null;
        addBubble();
        int margin = Math.round(SpeedometerView.dp(this, 60));
        params.x = Math.max(0, Math.min(x, getResources().getDisplayMetrics().widthPixels - margin));
        params.y = Math.max(0, Math.min(y, getResources().getDisplayMetrics().heightPixels - margin));
        windowManager.updateViewLayout(bubble, params);
        DrivingState.Snapshot s = DrivingState.live().getValue();
        if (s != null) render(s);
    }

    private void render(DrivingState.Snapshot s) {
        if (bubble == null) return;
        speedText.setText(s.hasFix ? String.valueOf(s.speedKmh) : "--");
        if (s.limitKmh > 0) {
            sign.setLimit(s.limitKmh, s.overSpeed);
            sign.setVisibility(View.VISIBLE);
        } else {
            sign.setVisibility(View.GONE);
        }
        unitText.setTextColor(s.overSpeed ? 0xFFFF6B60 : getColor(R.color.lime));
        bubble.setBackgroundResource(s.overSpeed ? R.drawable.bg_pip_alert : R.drawable.bg_pip);
    }

    @Override
    public void onDestroy() {
        DrivingState.live().removeObserver(observer);
        DrivingAlert.live().removeObserver(alertObserver);
        APP_VISIBLE.removeObserver(visibleObserver);
        observing = false;
        removePopup();
        if (bubble != null && windowManager != null) {
            windowManager.removeView(bubble);
            bubble = null;
        }
        super.onDestroy();
    }
}
