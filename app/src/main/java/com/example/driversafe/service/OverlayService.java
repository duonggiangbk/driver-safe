package com.example.driversafe.service;

import com.example.driversafe.R;
import com.example.driversafe.data.Prefs;
import com.example.driversafe.domain.DrivingAlert;
import com.example.driversafe.domain.DrivingState;
import com.example.driversafe.ui.main.MainActivity;
import com.example.driversafe.ui.main.SpeedometerView;

import android.annotation.SuppressLint;
import android.app.Service;
import android.content.Intent;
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

import androidx.lifecycle.Observer;

/** Small draggable bubble showing the current speed on top of other apps (e.g. a map app). */
public class OverlayService extends Service {
    private static final long POPUP_SHOW_MS = 6000;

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
    private TextView limitText;
    private WindowManager.LayoutParams params;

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
        }
        return START_NOT_STICKY;
    }

    @SuppressLint("InflateParams")
    private void showAlert(DrivingAlert alert) {
        if (alert == null || !alert.isFresh(5000) || prefs == null || !prefs.alertPopup()) return;
        removePopup();
        View v = LayoutInflater.from(this).inflate(R.layout.overlay_alert, null);
        ((TextView) v.findViewById(R.id.alert_title)).setText(alert.title);
        ((TextView) v.findViewById(R.id.alert_text)).setText(alert.text);
        v.setBackgroundResource(alert.level == DrivingAlert.Level.CRITICAL
                ? R.drawable.bg_alert_red : R.drawable.bg_alert_amber);
        v.setOnClickListener(x -> removePopup());

        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        lp.y = Math.round(SpeedometerView.dp(this, 24));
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
        bubble =  LayoutInflater.from(this).inflate(R.layout.overlay_bubble, null);
        speedText = bubble.findViewById(R.id.bubble_speed);
        limitText = bubble.findViewById(R.id.bubble_limit);

        params = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.START;
        params.x = Math.round(SpeedometerView.dp(this, 16));
        params.y = Math.round(SpeedometerView.dp(this, 120));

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
        windowManager.addView(bubble, params);
    }

    private void render(DrivingState.Snapshot s) {
        if (bubble == null) return;
        speedText.setText(s.hasFix ? String.valueOf(s.speedKmh) : "--");
        if (s.limitKmh > 0) {
            limitText.setVisibility(View.VISIBLE);
            limitText.setText(String.valueOf(s.limitKmh));
        } else {
            limitText.setVisibility(View.GONE);
        }
        bubble.setBackgroundResource(s.overSpeed ? R.drawable.bg_bubble_alert : R.drawable.bg_bubble);
    }

    @Override
    public void onDestroy() {
        DrivingState.live().removeObserver(observer);
        DrivingAlert.live().removeObserver(alertObserver);
        observing = false;
        removePopup();
        if (bubble != null && windowManager != null) {
            windowManager.removeView(bubble);
            bubble = null;
        }
        super.onDestroy();
    }
}

