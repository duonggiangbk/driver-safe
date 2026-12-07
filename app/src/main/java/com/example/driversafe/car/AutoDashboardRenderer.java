package com.example.driversafe.car;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;

import androidx.annotation.Nullable;

import com.example.driversafe.data.Hazard;
import com.example.driversafe.domain.DrivingAlert;
import com.example.driversafe.domain.DrivingState;
import com.example.driversafe.ui.HazardText;

/** Draws the Android Auto "album art" dashboard: limit sign, speed, camera / next-sign distances. */
final class AutoDashboardRenderer {

    static final int SIZE = 512;

    private static final int BG = 0xFF0B1A33;
    private static final int CARD = 0xFF13284A;
    private static final int LIME = 0xFFB6F23C;
    private static final int RED = 0xFFE0262B;
    private static final int AMBER = 0xFFFFB020;
    private static final int WHITE = 0xFFFFFFFF;
    private static final int MUTED = 0xFF9FB0CC;
    // Host scales artwork to fill its slot, so shrink the drawing inside the bitmap instead.
    private static final float CONTENT_SCALE = 0.7f;

    private AutoDashboardRenderer() {}

    static Bitmap render(Context ctx, DrivingState.Snapshot s, @Nullable DrivingAlert alert) {
        Bitmap bmp = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        c.drawColor(BG);
        c.save();
        c.scale(CONTENT_SCALE, CONTENT_SCALE, SIZE / 2f, SIZE / 2f);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        // Current limit sign (top-left)
        drawSign(c, p, 120, 130, 100, s.limitKmh);

        // Speed (top-right)
        p.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        p.setTextAlign(Paint.Align.CENTER);
        p.setColor(s.overSpeed ? RED : (s.underSpeed ? AMBER : WHITE));
        p.setTextSize(150);
        String speed = s.hasFix ? String.valueOf(s.speedKmh) : "--";
        c.drawText(speed, 370, 175, p);
        p.setTypeface(Typeface.DEFAULT);
        p.setTextSize(34);
        p.setColor(MUTED);
        c.drawText("km/h", 370, 220, p);

        // Bottom cards: camera + next sign
        float top = 270, bottom = 420;
        RectF camCard = new RectF(16, top, 250, bottom);
        RectF signCard = new RectF(262, top, 496, bottom);
        p.setColor(CARD);
        c.drawRoundRect(camCard, 24, 24, p);
        c.drawRoundRect(signCard, 24, 24, p);

        Hazard h = s.nextHazard;
        if (h != null) {
            boolean near = s.nextHazardDistanceM <= 300;
            drawCamera(c, p, camCard.centerX(), top + 48, near ? RED : LIME);
            p.setTextAlign(Paint.Align.CENTER);
            p.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            p.setColor(near ? RED : WHITE);
            p.setTextSize(52);
            c.drawText(formatDist(s.nextHazardDistanceM), camCard.centerX(), top + 125, p);
            if (h.limitKmh > 0) {
                drawSign(c, p, camCard.right - 34, top + 34, 24, h.limitKmh);
            }
        } else {
            p.setTextAlign(Paint.Align.CENTER);
            p.setTypeface(Typeface.DEFAULT);
            p.setColor(MUTED);
            p.setTextSize(30);
            drawCamera(c, p, camCard.centerX(), top + 48, MUTED);
            c.drawText("—", camCard.centerX(), top + 120, p);
        }

        if (s.nextLimitKmh > 0) {
            drawSign(c, p, signCard.centerX(), top + 50, 36, s.nextLimitKmh);
            p.setTextAlign(Paint.Align.CENTER);
            p.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            p.setColor(WHITE);
            p.setTextSize(52);
            c.drawText(formatDist(s.nextLimitDistanceM), signCard.centerX(), top + 135, p);
        } else {
            drawSign(c, p, signCard.centerX(), top + 50, 36, 0);
            p.setTextAlign(Paint.Align.CENTER);
            p.setTypeface(Typeface.DEFAULT);
            p.setColor(MUTED);
            p.setTextSize(30);
            c.drawText("—", signCard.centerX(), top + 125, p);
        }

        // Bottom line: alert banner or street name
        RectF banner = new RectF(16, 432, 496, 500);
        if (alert != null) {
            p.setColor(alert.level == DrivingAlert.Level.CRITICAL ? RED : AMBER);
            c.drawRoundRect(banner, 20, 20, p);
            p.setColor(alert.level == DrivingAlert.Level.CRITICAL ? WHITE : 0xFF1A1A1A);
            p.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            p.setTextSize(34);
            p.setTextAlign(Paint.Align.CENTER);
            c.drawText(ellipsize(p, alert.title, banner.width() - 30), banner.centerX(), banner.centerY() + 12, p);
        } else {
            String street = s.streetName;
            if ((street == null || street.isEmpty()) && h != null) street = HazardText.label(ctx, h);
            if (street != null && !street.isEmpty()) {
                p.setColor(LIME);
                p.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
                p.setTextSize(32);
                p.setTextAlign(Paint.Align.CENTER);
                c.drawText(ellipsize(p, street, banner.width() - 20), banner.centerX(), banner.centerY() + 11, p);
            }
        }
        c.restore();
        return bmp;
    }

    private static void drawSign(Canvas c, Paint p, float cx, float cy, float r, int limit) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(RED);
        c.drawCircle(cx, cy, r, p);
        p.setColor(WHITE);
        c.drawCircle(cx, cy, r * 0.78f, p);
        p.setColor(0xFF111111);
        p.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        p.setTextAlign(Paint.Align.CENTER);
        String txt = limit > 0 ? String.valueOf(limit) : "--";
        p.setTextSize(r * (txt.length() >= 3 ? 0.72f : 0.95f));
        Paint.FontMetrics fm = p.getFontMetrics();
        c.drawText(txt, cx, cy - (fm.ascent + fm.descent) / 2f, p);
    }

    private static void drawCamera(Canvas c, Paint p, float cx, float cy, int color) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(color);
        RectF body = new RectF(cx - 42, cy - 22, cx + 30, cy + 24);
        c.drawRoundRect(body, 8, 8, p);
        // lens hood
        android.graphics.Path hood = new android.graphics.Path();
        hood.moveTo(cx + 30, cy - 10);
        hood.lineTo(cx + 52, cy - 22);
        hood.lineTo(cx + 52, cy + 24);
        hood.lineTo(cx + 30, cy + 12);
        hood.close();
        c.drawPath(hood, p);
        p.setColor(BG);
        c.drawCircle(cx - 6, cy + 1, 12, p);
        p.setColor(color);
        c.drawCircle(cx - 6, cy + 1, 6, p);
    }

    private static String formatDist(int m) {
        if (m < 0) return "--";
        if (m >= 1000) return String.format(java.util.Locale.US, "%.1f km", m / 1000f);
        return m + " m";
    }

    private static String ellipsize(Paint p, String s, float max) {
        if (s == null) return "";
        if (p.measureText(s) <= max) return s;
        int n = p.breakText(s, true, max - p.measureText("…"), null);
        return s.substring(0, Math.max(0, n)) + "…";
    }
}
