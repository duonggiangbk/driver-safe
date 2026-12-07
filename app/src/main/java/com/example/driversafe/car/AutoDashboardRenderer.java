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

/** Draws the Android Auto dashboard shown as album art in the media template. */
final class AutoDashboardRenderer {
    /** Logical drawing size; all coordinates below are in this space. */
    static final int SIZE = 512;
    /** Real bitmap size (MediaSession caps metadata art at ~320dp, i.e. ~900px on phones). */
    private static final int OUT_SIZE = 900;

    // The car host always draws a dark scrim over media art, so use a light theme with dark
    // ink: after ~60% darkening light fills stay mid-grey and dark glyphs keep full contrast.
    private static final int BG_TOP = 0xFFFFFFFF;
    private static final int BG_BOTTOM = 0xFFEEF3FA;
    private static final int BG = 0xFFFFFFFF;
    private static final int CARD_TOP = 0xFFFFFFFF;
    private static final int CARD_BOTTOM = 0xFFF1F5FB;
    private static final int CARD_BORDER = 0xFF0B1A33;
    private static final int TRACK = 0xFFC9D3E2;
    private static final int PANEL = 0xFFFFFFFF;
    private static final int LIME = 0xFF0E9F3A;
    private static final int RED = 0xFFE01818;
    private static final int AMBER = 0xFFFFB000;
    private static final int ORANGE = 0xFFE06A00;
    private static final int WHITE = 0xFFFFFFFF;
    private static final int INK = 0xFF0B1A33;
    private static final int MUTED = 0xFF5E6B80;

    private static final float CONTENT_SCALE = 0.7f;
    private static final float TEXT_LEFT = 176f;
    private static final float TEXT_RIGHT = 478f;
    private static final int NEAR_M = 300;
    private static final int BAR_RANGE_M = 1000;

    private AutoDashboardRenderer() {}

    static Bitmap render(Context ctx, DrivingState.Snapshot s, @Nullable DrivingAlert alert,
                         String title, String subtitle) {
        Bitmap bmp = Bitmap.createBitmap(OUT_SIZE, OUT_SIZE, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        c.scale(OUT_SIZE / (float) SIZE, OUT_SIZE / (float) SIZE);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);

        p.setShader(new LinearGradient(0, 0, 0, SIZE, BG_TOP, BG_BOTTOM, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, SIZE, SIZE, p);
        p.setShader(null);

        c.save();
        c.scale(CONTENT_SCALE, CONTENT_SCALE, SIZE / 2f, SIZE / 2f);
        drawLimit(c, p, s);
        drawSpeed(c, p, s);
        drawCameraCard(c, p, ctx, s, new RectF(16, 270, 250, 420));
        drawSignCard(c, p, s, new RectF(262, 270, 496, 420));
        c.restore();

        drawTextPanel(c, p, ctx, s, alert, title, subtitle);
        return bmp;
    }

    private static void drawLimit(Canvas c, Paint p, DrivingState.Snapshot s) {
        int limit = s != null ? s.limitKmh : 0;
        p.setStyle(Paint.Style.FILL);
        p.setColor(RED);
        c.drawCircle(120, 130, 100, p);
        p.clearShadowLayer();
        p.setColor(WHITE);
        c.drawCircle(120, 130, 70, p);
        drawCentered(c, p, limit > 0 ? String.valueOf(limit) : "--", 120, 130,
                limit >= 100 ? 64 : 84, 0xFF111111, true);
    }

    private static void drawSpeed(Canvas c, Paint p, DrivingState.Snapshot s) {
        boolean fix = s != null && s.hasFix;
        int speed = fix ? s.speedKmh : 0;
        int color = !fix ? MUTED : s.overSpeed ? RED : s.underSpeed ? ORANGE : LIME;
        float cx = 370, cy = 140, r = 108;
        RectF ring = new RectF(cx - r, cy - r, cx + r, cy + r);

        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeWidth(26);
        p.setColor(TRACK);
        c.drawArc(ring, 135, 270, false, p);

        int ref = s != null && s.limitKmh > 0 ? s.limitKmh : 120;
        float frac = fix ? Math.min(1f, speed / (float) ref) : 0f;
        if (frac > 0f) {
            p.setColor(color);
            c.drawArc(ring, 135, 270 * frac, false, p);
        }
        p.setStyle(Paint.Style.FILL);

        int numColor = !fix ? MUTED : s.overSpeed ? RED : s.underSpeed ? ORANGE : INK;
        String txt = fix ? String.valueOf(speed) : "--";
        drawCentered(c, p, txt, cx, cy - 6, txt.length() >= 3 ? 96 : 118, numColor, true);
        p.setTypeface(Typeface.DEFAULT_BOLD);
        p.setTextSize(34);
        p.setTextAlign(Paint.Align.CENTER);
        p.setColor(INK);
        c.drawText("km/h", cx, cy + 80, p);
    }

    private static void drawCameraCard(Canvas c, Paint p, Context ctx, DrivingState.Snapshot s,
                                       RectF card) {
        drawCard(c, p, card, "CAMERA");
        Hazard h = s != null ? s.nextHazard : null;
        int dist = s != null ? s.nextHazardDistanceM : -1;
        boolean has = h != null && dist >= 0;
        boolean near = has && dist <= NEAR_M;
        int accent = !has ? MUTED : near ? RED : LIME;

        drawCamera(c, p, card.left + 66, card.top + 70, accent);
        if (has && h.limitKmh > 0) {
            drawSign(c, p, card.right - 42, card.top + 70, 28, h.limitKmh);
        }

        p.setTextAlign(Paint.Align.LEFT);
        p.setTypeface(Typeface.DEFAULT_BOLD);
        p.setTextSize(46);
        p.setColor(has ? (near ? RED : INK) : MUTED);
        c.drawText(has ? formatDist(dist) : "—", card.left + 20, card.top + 128, p);

        float barL = card.left + 20, barR = card.right - 20, barY = card.bottom - 16;
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeWidth(8);
        p.setColor(TRACK);
        c.drawLine(barL, barY, barR, barY, p);
        if (has) {
            float frac = 1f - Math.min(1f, dist / (float) BAR_RANGE_M);
            frac = Math.max(0.04f, frac);
            p.setColor(accent);
            c.drawLine(barL, barY, barL + (barR - barL) * frac, barY, p);
        }
        p.setStyle(Paint.Style.FILL);
    }

    private static void drawSignCard(Canvas c, Paint p, DrivingState.Snapshot s, RectF card) {
        drawCard(c, p, card, "BIỂN TIẾP");
        boolean has = s != null && s.nextLimitKmh > 0;
        float cx = card.centerX();
        if (has) {
            drawSign(c, p, cx, card.top + 74, 32, s.nextLimitKmh);
        } else {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(6);
            p.setColor(MUTED);
            c.drawCircle(cx, card.top + 74, 30, p);
            p.setStyle(Paint.Style.FILL);
        }
        p.setTextAlign(Paint.Align.CENTER);
        p.setTypeface(Typeface.DEFAULT_BOLD);
        p.setTextSize(42);
        p.setColor(has ? INK : MUTED);
        c.drawText(has ? formatDist(s.nextLimitDistanceM) : "—", cx, card.top + 140, p);
    }

    private static void drawCard(Canvas c, Paint p, RectF card, String label) {
        p.setStyle(Paint.Style.FILL);
        p.setShader(new LinearGradient(0, card.top, 0, card.bottom, CARD_TOP, CARD_BOTTOM,
                Shader.TileMode.CLAMP));
        c.drawRoundRect(card, 24, 24, p);
        p.setShader(null);
        p.clearShadowLayer();

        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(4);
        p.setColor(CARD_BORDER);
        c.drawRoundRect(card, 24, 24, p);
        p.setStyle(Paint.Style.FILL);

        p.setTextAlign(Paint.Align.LEFT);
        p.setTypeface(Typeface.DEFAULT_BOLD);
        p.setTextSize(24);
        p.setLetterSpacing(0.08f);
        p.setColor(INK);
        c.drawText(label, card.left + 20, card.top + 30, p);
        p.setLetterSpacing(0f);
    }

    private static void drawTextPanel(Canvas c, Paint p, Context ctx, DrivingState.Snapshot s,
                                      @Nullable DrivingAlert alert, String title, String subtitle) {
        RectF box = new RectF(TEXT_LEFT, 434, TEXT_RIGHT, 502);
        String l1, l2;
        int c1, c2;
        if (alert != null) {
            boolean critical = alert.level == DrivingAlert.Level.CRITICAL;
            p.setColor(critical ? RED : AMBER);
            c.drawRoundRect(box, 16, 16, p);
            p.clearShadowLayer();
            l1 = alert.title;
            l2 = alert.text;
            c1 = critical ? WHITE : 0xFF1A1A1A;
            c2 = c1;
        } else {
            p.setColor(PANEL);
            c.drawRoundRect(box, 16, 16, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(3);
            p.setColor(CARD_BORDER);
            c.drawRoundRect(box, 16, 16, p);
            p.setStyle(Paint.Style.FILL);
            p.setColor(LIME);
            c.drawRoundRect(new RectF(box.left, box.top + 10, box.left + 6, box.bottom - 10),
                    3, 3, p);
            l1 = title;
            l2 = subtitle;
            if (isBlank(l2) && s != null) {
                if (!isBlank(s.streetName)) {
                    l2 = s.streetName;
                } else if (s.nextHazard != null) {
                    l2 = HazardText.label(ctx, s.nextHazard);
                }
            }
            c1 = INK;
            c2 = LIME;
        }

        float x = box.left + 18;
        float w = box.width() - 30;
        boolean two = !isBlank(l1) && !isBlank(l2);
        p.setTextAlign(Paint.Align.LEFT);
        if (!isBlank(l1)) {
            p.setTypeface(Typeface.DEFAULT_BOLD);
            p.setTextSize(28);
            p.setColor(c1);
            c.drawText(ellipsize(p, l1, w), x, two ? box.top + 29 : box.centerY() + 9, p);
        }
        if (!isBlank(l2)) {
            p.setTypeface(Typeface.DEFAULT_BOLD);
            p.setTextSize(23);
            p.setColor(c2);
            c.drawText(ellipsize(p, l2, w), x, two ? box.top + 58 : box.centerY() + 8, p);
        }
    }

    private static void drawSign(Canvas c, Paint p, float cx, float cy, float r, int limit) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(RED);
        c.drawCircle(cx, cy, r, p);
        p.setColor(WHITE);
        c.drawCircle(cx, cy, r * 0.74f, p);
        String t = String.valueOf(limit);
        drawCentered(c, p, t, cx, cy, t.length() >= 3 ? r * 0.66f : r * 0.88f, 0xFF111111, true);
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
        p.setColor(WHITE);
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
