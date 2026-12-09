package com.example.driversafe.car;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;

import androidx.annotation.Nullable;

import com.example.driversafe.data.Hazard;
import com.example.driversafe.domain.DrivingAlert;
import com.example.driversafe.domain.DrivingState;
import com.example.driversafe.ui.HazardText;

/**
 * Renders the Android Auto dashboard image. The host scales PaneTemplate images down a lot,
 * so the layout uses few, very large elements: speed + limit sign on top, one full-width
 * strip (camera / next sign / alert) at the bottom.
 */
final class AutoDashboardRenderer {

    static final int SIZE = 1024;
    private static final float U = 512f;

    private static final int BG = 0xFF12161E;
    private static final int PANEL = 0xFF1E2633;
    private static final int PANEL_NEAR = 0xFF3A1A20;
    private static final int TRACK = 0xFF3A4454;
    private static final int GREEN = 0xFF2ED573;
    private static final int RED = 0xFFFF4757;
    private static final int ORANGE = 0xFFFFA502;
    private static final int AMBER = 0xFFFFC312;
    private static final int WHITE = 0xFFFFFFFF;
    private static final int TEXT = 0xFFF1F4F8;
    private static final int MUTED = 0xFF8A94A6;
    private static final int SIGN_INK = 0xFF111111;

    private static final int NEAR_M = 300;
    private static final int BAR_RANGE_M = 1000;

    private static final RectF STRIP = new RectF(8, 284, 504, 504);

    private AutoDashboardRenderer() {}

    static Bitmap render(Context ctx, DrivingState.Snapshot s, @Nullable DrivingAlert alert,
                         String title, String subtitle) {
        Bitmap bmp = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        c.scale(SIZE / U, SIZE / U);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);

        p.setColor(BG);
        c.drawRoundRect(new RectF(0, 0, U, U), 28, 28, p);

        boolean active = s != null && s.running && s.hasFix;
        drawSpeed(c, p, s);
        drawLimit(c, p, active ? s.limitKmh : 0, active && s.minLimitKmh > 0 ? s.minLimitKmh : 0);

        if (alert != null) {
            drawAlert(c, p, alert);
        } else if (!active) {
            drawMessage(c, p, title, s != null && s.running ? GREEN : MUTED);
        } else {
            drawHazardStrip(c, p, ctx, s);
        }
        return bmp;
    }

    private static void drawSpeed(Canvas c, Paint p, @Nullable DrivingState.Snapshot s) {
        boolean fix = s != null && s.running && s.hasFix;
        String txt = fix ? String.valueOf(s.speedKmh) : "--";
        int color = !fix ? MUTED : s.overSpeed ? RED : s.underSpeed ? ORANGE : WHITE;
        float size = fitSize(p, txt, 244, 190);
        drawCentered(c, p, txt, 130, 120, size, color, true);
        drawCentered(c, p, "km/h", 130, 244, 36, MUTED, true);
    }

    private static void drawLimit(Canvas c, Paint p, int limit, int minLimit) {
        float cx = 384, cy = 136, r = 122;
        if (limit > 0) {
            drawSign(c, p, cx, cy, r, limit);
        } else {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(14);
            p.setColor(TRACK);
            c.drawCircle(cx, cy, r - 7, p);
            p.setStyle(Paint.Style.FILL);
            drawCentered(c, p, "--", cx, cy, 96, MUTED, true);
        }
        if (minLimit > 0) {
            RectF badge = new RectF(cx - 70, cy + r - 34, cx + 70, cy + r + 10);
            p.setStyle(Paint.Style.FILL);
            p.setColor(ORANGE);
            c.drawRoundRect(badge, 22, 22, p);
            drawCentered(c, p, "MIN " + minLimit, badge.centerX(), badge.centerY(), 30,
                    SIGN_INK, true);
        }
    }

    private static void drawHazardStrip(Canvas c, Paint p, Context ctx, DrivingState.Snapshot s) {
        Hazard h = s.nextHazard;
        int dist = s.nextHazardDistanceM;
        boolean has = h != null && dist >= 0;
        boolean near = has && dist <= NEAR_M;
        boolean hasNext = s.nextLimitKmh > 0;

        p.setStyle(Paint.Style.FILL);
        p.setColor(near ? PANEL_NEAR : PANEL);
        c.drawRoundRect(STRIP, 24, 24, p);

        float right = hasNext ? STRIP.right - 152 : STRIP.right - 20;
        if (hasNext) {
            p.setColor(TRACK);
            c.drawRect(right, STRIP.top + 24, right + 2, STRIP.bottom - 24, p);
            float sx = STRIP.right - 76;
            drawSign(c, p, sx, STRIP.top + 80, 56, s.nextLimitKmh);
            String d = formatDist(s.nextLimitDistanceM);
            drawCentered(c, p, d, sx, STRIP.top + 176, fitSize(p, d, 136, 40), TEXT, true);
        }

        if (!has) {
            float cx = (STRIP.left + right) / 2f;
            p.setTypeface(Typeface.DEFAULT_BOLD);
            p.setTextSize(36);
            String msg = ellipsize(p, "Không có camera phía trước", right - STRIP.left - 40);
            drawCentered(c, p, msg, cx, STRIP.centerY(), 36, MUTED, true);
            return;
        }

        int accent = near ? RED : GREEN;
        float ix = STRIP.left + 70, iy = STRIP.top + 92;
        if (h.limitKmh > 0) {
            drawSign(c, p, ix, iy, 52, h.limitKmh);
        } else {
            drawCamera(c, p, ix, iy, 1.45f, accent, near ? PANEL_NEAR : PANEL);
        }

        float tx = STRIP.left + 140;
        float tw = right - tx - 8;
        String d = formatDist(dist);
        p.setTextAlign(Paint.Align.LEFT);
        p.setStyle(Paint.Style.FILL);
        p.setTextSize(fitSize(p, d, tw, 92));
        p.setTypeface(Typeface.DEFAULT_BOLD);
        p.setColor(near ? RED : TEXT);
        Paint.FontMetrics fm = p.getFontMetrics();
        c.drawText(d, tx, iy - (fm.ascent + fm.descent) / 2f, p);

        p.setTextSize(30);
        p.setColor(MUTED);
        String label = HazardText.label(ctx, h);
        c.drawText(ellipsize(p, isBlank(label) ? "" : label, right - STRIP.left - 40),
                STRIP.left + 20, STRIP.top + 176, p);

        float barL = STRIP.left + 20, barR = right - 8, barY = STRIP.bottom - 18;
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeWidth(12);
        p.setColor(TRACK);
        c.drawLine(barL, barY, barR, barY, p);
        float frac = Math.max(0.04f, 1f - Math.min(1f, dist / (float) BAR_RANGE_M));
        p.setColor(accent);
        c.drawLine(barL, barY, barL + (barR - barL) * frac, barY, p);
        p.setStyle(Paint.Style.FILL);
    }

    private static void drawAlert(Canvas c, Paint p, DrivingAlert alert) {
        boolean critical = alert.level == DrivingAlert.Level.CRITICAL;
        int fg = critical ? WHITE : SIGN_INK;
        p.setStyle(Paint.Style.FILL);
        p.setColor(critical ? RED : AMBER);
        c.drawRoundRect(STRIP, 24, 24, p);

        float w = STRIP.width() - 48;
        String t = isBlank(alert.title) ? "" : alert.title;
        float ts = fitSize(p, t, w, 64);
        drawCentered(c, p, t, STRIP.centerX(), STRIP.top + 74, ts, fg, true);

        p.setTypeface(Typeface.DEFAULT);
        p.setTextSize(38);
        String body = ellipsize(p, isBlank(alert.text) ? "" : alert.text, w);
        drawCentered(c, p, body, STRIP.centerX(), STRIP.top + 158, 38, fg, false);
    }

    private static void drawMessage(Canvas c, Paint p, String msg, int accent) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(PANEL);
        c.drawRoundRect(STRIP, 24, 24, p);
        p.setColor(accent);
        c.drawRoundRect(new RectF(STRIP.left, STRIP.top + 30, STRIP.left + 8,
                STRIP.bottom - 30), 4, 4, p);

        String t = isBlank(msg) ? "" : msg;
        float w = STRIP.width() - 60;
        float size = Math.max(38f, fitSize(p, t, w, 52));
        p.setTypeface(Typeface.DEFAULT_BOLD);
        p.setTextSize(size);
        drawCentered(c, p, ellipsize(p, t, w), STRIP.centerX(), STRIP.centerY(), size, TEXT, true);
    }

    private static void drawSign(Canvas c, Paint p, float cx, float cy, float r, int limit) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(RED);
        c.drawCircle(cx, cy, r, p);
        p.setColor(WHITE);
        c.drawCircle(cx, cy, r * 0.76f, p);
        String t = String.valueOf(limit);
        drawCentered(c, p, t, cx, cy, t.length() >= 3 ? r * 0.66f : r * 0.9f, SIGN_INK, true);
    }

    private static void drawCamera(Canvas c, Paint p, float cx, float cy, float k, int color,
                                   int bg) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(color);
        c.drawRoundRect(new RectF(cx - 42 * k, cy - 22 * k, cx + 30 * k, cy + 24 * k),
                10 * k, 10 * k, p);
        Path hood = new Path();
        hood.moveTo(cx + 26 * k, cy - 10 * k);
        hood.lineTo(cx + 46 * k, cy - 22 * k);
        hood.lineTo(cx + 46 * k, cy + 24 * k);
        hood.lineTo(cx + 26 * k, cy + 12 * k);
        hood.close();
        c.drawPath(hood, p);
        p.setColor(bg);
        c.drawCircle(cx - 6 * k, cy + k, 12 * k, p);
        p.setColor(color);
        c.drawCircle(cx - 6 * k, cy + k, 6 * k, p);
    }

    private static float fitSize(Paint p, String t, float width, float max) {
        p.setTypeface(Typeface.DEFAULT_BOLD);
        p.setTextSize(max);
        float m = p.measureText(t == null ? "" : t);
        if (m <= width) return max;
        return Math.max(12f, max * width / m);
    }

    private static void drawCentered(Canvas c, Paint p, String t, float cx, float cy, float size,
                                     int color, boolean bold) {
        p.setStyle(Paint.Style.FILL);
        p.setTypeface(bold ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        p.setTextSize(size);
        p.setTextAlign(Paint.Align.CENTER);
        p.setColor(color);
        Paint.FontMetrics fm = p.getFontMetrics();
        c.drawText(t, cx, cy - (fm.ascent + fm.descent) / 2f, p);
    }

    private static String formatDist(int m) {
        if (m < 0) return "--";
        if (m >= 1000) return String.format(java.util.Locale.US, "%.1f km", m / 1000f);
        return m + " m";
    }

    private static String ellipsize(Paint p, String s, float max) {
        if (s == null) return "";
        if (p.measureText(s) <= max) return s;
        String dots = "…";
        int end = s.length();
        while (end > 0 && p.measureText(s, 0, end) + p.measureText(dots) > max) end--;
        return s.substring(0, end) + dots;
    }

    private static boolean isBlank(String s) {
        return s == null || s.trim().isEmpty();
    }
}
