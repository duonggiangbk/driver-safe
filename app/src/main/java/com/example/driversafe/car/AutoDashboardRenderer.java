package com.example.driversafe.car;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;

import androidx.annotation.Nullable;

import com.example.driversafe.data.Hazard;
import com.example.driversafe.domain.DrivingAlert;
import com.example.driversafe.domain.DrivingState;
import com.example.driversafe.ui.HazardText;

/** Draws the dark-themed Android Auto dashboard shown as the image of the POI PaneTemplate. */
final class AutoDashboardRenderer {
    static final int SIZE = 512;

    private static final int BG_TOP = 0xFF1B2230;
    private static final int BG_BOTTOM = 0xFF0F1319;
    private static final int CARD = 0xFF1F2937;
    private static final int CARD_EDGE = 0xFF2C3748;
    private static final int TRACK = 0xFF333C4A;
    private static final int GREEN = 0xFF2ED573;
    private static final int RED = 0xFFFF4757;
    private static final int ORANGE = 0xFFFFA502;
    private static final int AMBER = 0xFFFFC312;
    private static final int WHITE = 0xFFFFFFFF;
    private static final int TEXT = 0xFFE8ECF2;
    private static final int MUTED = 0xFF8A94A6;
    private static final int SIGN_INK = 0xFF111111;

    private static final int NEAR_M = 300;
    private static final int BAR_RANGE_M = 1000;

    private static final RectF LEFT_CARD = new RectF(16, 316, 250, 496);
    private static final RectF RIGHT_CARD = new RectF(262, 316, 496, 496);
    private static final RectF BOTTOM = new RectF(16, 316, 496, 496);

    private AutoDashboardRenderer() {}

    static Bitmap render(Context ctx, DrivingState.Snapshot s, @Nullable DrivingAlert alert,
                         String title, String subtitle) {
        Bitmap bmp = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);

        p.setShader(new LinearGradient(0, 0, 0, SIZE, BG_TOP, BG_BOTTOM, Shader.TileMode.CLAMP));
        c.drawRoundRect(new RectF(0, 0, SIZE, SIZE), 36, 36, p);
        p.setShader(null);

        boolean active = s != null && s.running && s.hasFix;
        drawSpeed(c, p, s);
        drawLimit(c, p, active ? s.limitKmh : 0, active && s.minLimitKmh > 0 ? s.minLimitKmh : 0);

        if (alert != null) {
            drawAlert(c, p, alert);
        } else if (!active) {
            drawMessage(c, p, title, s != null && s.running ? GREEN : MUTED);
        } else {
            drawCameraCard(c, p, ctx, s, LEFT_CARD);
            drawSignCard(c, p, s, RIGHT_CARD);
        }
        return bmp;
    }

    private static void drawSpeed(Canvas c, Paint p, @Nullable DrivingState.Snapshot s) {
        boolean fix = s != null && s.running && s.hasFix;
        int speed = fix ? s.speedKmh : 0;
        int color = !fix ? MUTED : s.overSpeed ? RED : s.underSpeed ? ORANGE : GREEN;
        float cx = 150, cy = 160, r = 120;
        RectF ring = new RectF(cx - r, cy - r, cx + r, cy + r);

        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeWidth(22);
        p.setColor(TRACK);
        c.drawArc(ring, 135, 270, false, p);

        int ref = fix && s.limitKmh > 0 ? s.limitKmh : 120;
        float frac = fix ? Math.min(1f, speed / (float) ref) : 0f;
        if (frac > 0f) {
            p.setColor(color);
            c.drawArc(ring, 135, Math.max(4f, 270 * frac), false, p);
        }
        p.setStyle(Paint.Style.FILL);

        String txt = fix ? String.valueOf(speed) : "--";
        int numColor = !fix ? MUTED : s.overSpeed ? RED : s.underSpeed ? ORANGE : WHITE;
        drawCentered(c, p, txt, cx, cy - 8, txt.length() >= 3 ? 92 : 112, numColor, true);
        drawCentered(c, p, "km/h", cx, cy + 66, 30, MUTED, true);
    }

    private static void drawLimit(Canvas c, Paint p, int limit, int minLimit) {
        float cx = 386, cy = 140;
        if (limit > 0) {
            drawSign(c, p, cx, cy, 96, limit);
        } else {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(10);
            p.setColor(TRACK);
            c.drawCircle(cx, cy, 90, p);
            p.setStyle(Paint.Style.FILL);
            drawCentered(c, p, "--", cx, cy, 72, MUTED, true);
        }
        String label = minLimit > 0 ? "TỐI THIỂU " + minLimit : "GIỚI HẠN";
        drawCentered(c, p, label, cx, cy + 128, 24, minLimit > 0 ? ORANGE : MUTED, true);
    }

    private static void drawCameraCard(Canvas c, Paint p, Context ctx, DrivingState.Snapshot s,
                                       RectF card) {
        Hazard h = s.nextHazard;
        int dist = s.nextHazardDistanceM;
        boolean has = h != null && dist >= 0;
        boolean near = has && dist <= NEAR_M;
        int accent = !has ? MUTED : near ? RED : GREEN;
        drawCard(c, p, card, has ? HazardText.label(ctx, h) : "CAMERA", accent);

        drawCamera(c, p, card.left + 62, card.top + 82, accent);
        if (has && h.limitKmh > 0) drawSign(c, p, card.right - 46, card.top + 82, 30, h.limitKmh);

        p.setTextAlign(Paint.Align.LEFT);
        p.setTypeface(Typeface.DEFAULT_BOLD);
        p.setTextSize(44);
        p.setColor(has ? (near ? RED : TEXT) : MUTED);
        c.drawText(has ? formatDist(dist) : "—", card.left + 20, card.top + 148, p);

        float barL = card.left + 20, barR = card.right - 20, barY = card.bottom - 16;
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeWidth(8);
        p.setColor(TRACK);
        c.drawLine(barL, barY, barR, barY, p);
        if (has) {
            float frac = Math.max(0.04f, 1f - Math.min(1f, dist / (float) BAR_RANGE_M));
            p.setColor(accent);
            c.drawLine(barL, barY, barL + (barR - barL) * frac, barY, p);
        }
        p.setStyle(Paint.Style.FILL);
    }

    private static void drawSignCard(Canvas c, Paint p, DrivingState.Snapshot s, RectF card) {
        boolean has = s.nextLimitKmh > 0;
        drawCard(c, p, card, "BIỂN TIẾP THEO", has ? AMBER : MUTED);
        float cx = card.centerX();
        if (has) {
            drawSign(c, p, cx, card.top + 84, 38, s.nextLimitKmh);
        } else {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(6);
            p.setColor(TRACK);
            c.drawCircle(cx, card.top + 84, 34, p);
            p.setStyle(Paint.Style.FILL);
        }
        drawCentered(c, p, has ? formatDist(s.nextLimitDistanceM) : "—", cx, card.top + 152,
                40, has ? TEXT : MUTED, true);
    }

    private static void drawCard(Canvas c, Paint p, RectF card, String label, int accent) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(CARD);
        c.drawRoundRect(card, 24, 24, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(2);
        p.setColor(CARD_EDGE);
        c.drawRoundRect(card, 24, 24, p);
        p.setStyle(Paint.Style.FILL);

        p.setColor(accent);
        c.drawCircle(card.left + 26, card.top + 28, 6, p);
        p.setTextAlign(Paint.Align.LEFT);
        p.setTypeface(Typeface.DEFAULT_BOLD);
        p.setTextSize(22);
        p.setLetterSpacing(0.06f);
        p.setColor(MUTED);
        c.drawText(ellipsize(p, label.toUpperCase(java.util.Locale.ROOT), card.width() - 60),
                card.left + 42, card.top + 36, p);
        p.setLetterSpacing(0f);
    }

    private static void drawAlert(Canvas c, Paint p, DrivingAlert alert) {
        boolean critical = alert.level == DrivingAlert.Level.CRITICAL;
        int bg = critical ? RED : AMBER;
        int fg = critical ? WHITE : SIGN_INK;
        p.setStyle(Paint.Style.FILL);
        p.setColor(bg);
        c.drawRoundRect(BOTTOM, 24, 24, p);

        float x = BOTTOM.left + 28, w = BOTTOM.width() - 56;
        p.setTextAlign(Paint.Align.LEFT);
        p.setTypeface(Typeface.DEFAULT_BOLD);
        p.setColor(fg);
        p.setTextSize(44);
        c.drawText(ellipsize(p, alert.title, w), x, BOTTOM.top + 74, p);
        p.setTypeface(Typeface.DEFAULT);
        p.setTextSize(32);
        c.drawText(ellipsize(p, alert.text, w), x, BOTTOM.top + 130, p);
    }

    private static void drawMessage(Canvas c, Paint p, String msg, int accent) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(CARD);
        c.drawRoundRect(BOTTOM, 24, 24, p);
        p.setColor(accent);
        c.drawRoundRect(new RectF(BOTTOM.left, BOTTOM.top + 30, BOTTOM.left + 8,
                BOTTOM.bottom - 30), 4, 4, p);
        p.setTextSize(36);
        p.setTypeface(Typeface.DEFAULT_BOLD);
        String t = ellipsize(p, isBlank(msg) ? "" : msg, BOTTOM.width() - 60);
        drawCentered(c, p, t, BOTTOM.centerX(), BOTTOM.centerY(), 36, TEXT, true);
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

    private static void drawCamera(Canvas c, Paint p, float cx, float cy, int color) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(color);
        c.drawRoundRect(new RectF(cx - 42, cy - 22, cx + 30, cy + 24), 10, 10, p);
        Path hood = new Path();
        hood.moveTo(cx + 26, cy - 10);
        hood.lineTo(cx + 46, cy - 22);
        hood.lineTo(cx + 46, cy + 24);
        hood.lineTo(cx + 26, cy + 12);
        hood.close();
        c.drawPath(hood, p);
        p.setColor(CARD);
        c.drawCircle(cx - 6, cy + 1, 12, p);
        p.setColor(color);
        c.drawCircle(cx - 6, cy + 1, 6, p);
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
