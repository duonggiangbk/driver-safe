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

/**
 * Renders the Android Auto dashboard image. The host scales PaneTemplate images down a lot,
 * so the layout is mostly graphics: limit sign + arc speedometer on top, two cards
 * (next camera, next speed sign) at the bottom, with as little text as possible.
 */
final class AutoDashboardRenderer {

    static final int SIZE = 1024;
    private static final float U = 512f;

    private static final int BG = 0xFF0A1828;
    private static final int PANEL = 0xFF14293D;
    private static final int PANEL_NEAR = 0xFF421D29;
    private static final int TRACK = 0xFF345067;
    private static final int GREEN = 0xFF53E5BD;
    private static final int RED = 0xFFFF777D;
    private static final int SIGN_RED = 0xFFE0262B;
    private static final int BLUE = 0xFF83CDFF;
    private static final int AMBER = 0xFFFFCA64;
    private static final int WHITE = 0xFFFFFFFF;
    private static final int TEXT = 0xFFF1F4F8;
    private static final int MUTED = 0xFFBCD0E2;
    private static final int SIGN_INK = 0xFF111111;

    private static final int NEAR_M = 300;
    private static final int BAR_RANGE_M = 1000;
    private static final int GAUGE_MAX_KMH = 160;

    private static final RectF BOTTOM = new RectF(8, 290, 504, 504);
    private static final RectF LEFT_CARD = new RectF(8, 290, 252, 504);
    private static final RectF RIGHT_CARD = new RectF(260, 290, 504, 504);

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
        drawLimit(c, p, active ? s.limitKmh : 0, active && s.minLimitKmh > 0 ? s.minLimitKmh : 0);
        drawGauge(c, p, active ? s : null);

        if (alert != null) {
            drawAlert(c, p, alert, BOTTOM);
        } else if (!active) {
            // Status text lives in the pane row; the image only shows a status glyph.
            drawStatus(c, p, s != null && s.running, BOTTOM);
        } else {
            drawCameraCard(c, p, s, LEFT_CARD);
            drawNextSignCard(c, p, s, RIGHT_CARD);
        }
        return bmp;
    }

    // ---- Square grid tiles (GridTemplate, IMAGE_TYPE_LARGE) ----

    static final int TILE = 512;
    private static final float T = 256f;
    private static final RectF TILE_BOX = new RectF(6, 6, 250, 250);

    private static Canvas tileCanvas(Bitmap bmp, Paint p) {
        Canvas c = new Canvas(bmp);
        c.scale(TILE / T, TILE / T);
        p.setColor(BG);
        c.drawRoundRect(new RectF(0, 0, T, T), 24, 24, p);
        return c;
    }

    private static Bitmap newTile() {
        return Bitmap.createBitmap(TILE, TILE, Bitmap.Config.ARGB_8888);
    }

    private static Paint newPaint() {
        return new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    }

    static Bitmap renderLimitTile(int limit, int minLimit) {
        Bitmap bmp = newTile();
        Paint p = newPaint();
        Canvas c = tileCanvas(bmp, p);
        // Sign is drawn at (128,144) r=118 (+ MIN badge below); fit it inside the tile.
        float k = minLimit > 0 ? 0.86f : 0.94f;
        c.translate(T / 2f, T / 2f);
        c.scale(k, k);
        c.translate(-128, minLimit > 0 ? -149 : -144);
        drawLimit(c, p, limit, minLimit);
        return bmp;
    }

    static Bitmap renderSpeedTile(@Nullable DrivingState.Snapshot s) {
        Bitmap bmp = newTile();
        Paint p = newPaint();
        Canvas c = tileCanvas(bmp, p);
        // Gauge is drawn at (384,148) r=104; scale it up a bit and centre it in the tile.
        c.translate(128, 128);
        c.scale(1.05f, 1.05f);
        c.translate(-384, -148);
        drawGauge(c, p, s);
        return bmp;
    }

    static Bitmap renderCameraTile(DrivingState.Snapshot s) {
        Bitmap bmp = newTile();
        Paint p = newPaint();
        Canvas c = tileCanvas(bmp, p);
        drawCameraCard(c, p, s, TILE_BOX);
        return bmp;
    }

    static Bitmap renderNextSignTile(DrivingState.Snapshot s) {
        Bitmap bmp = newTile();
        Paint p = newPaint();
        Canvas c = tileCanvas(bmp, p);
        drawNextSignCard(c, p, s, TILE_BOX);
        return bmp;
    }

    static Bitmap renderAlertTile(DrivingAlert alert) {
        Bitmap bmp = newTile();
        Paint p = newPaint();
        Canvas c = tileCanvas(bmp, p);
        boolean critical = alert.level == DrivingAlert.Level.CRITICAL;
        int bg = critical ? SIGN_RED : AMBER;
        int fg = critical ? WHITE : SIGN_INK;
        drawCard(c, p, TILE_BOX, bg);
        float cx = T / 2f, cy = T / 2f + 6;
        Path tri = new Path();
        tri.moveTo(cx, cy - 92);
        tri.lineTo(cx + 104, cy + 84);
        tri.lineTo(cx - 104, cy + 84);
        tri.close();
        p.setStyle(Paint.Style.FILL);
        p.setColor(fg);
        c.drawPath(tri, p);
        drawCentered(c, p, "!", cx, cy + 22, 120, bg, true);
        return bmp;
    }

    static Bitmap renderStatusTile(boolean running) {
        Bitmap bmp = newTile();
        Paint p = newPaint();
        Canvas c = tileCanvas(bmp, p);
        drawStatus(c, p, running, TILE_BOX);
        return bmp;
    }

    private static void drawLimit(Canvas c, Paint p, int limit, int minLimit) {
        float cx = 128, cy = 144, r = 118;
        if (limit > 0) {
            drawSign(c, p, cx, cy, r, limit);
        } else {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(22);
            p.setColor(TRACK);
            c.drawCircle(cx, cy, r - 11, p);
            p.setStyle(Paint.Style.FILL);
            drawCentered(c, p, "--", cx, cy, 96, MUTED, true);
        }
        if (minLimit > 0) {
            RectF badge = new RectF(cx - 70, cy + r - 32, cx + 70, cy + r + 10);
            p.setStyle(Paint.Style.FILL);
            p.setColor(AMBER);
            c.drawRoundRect(badge, 21, 21, p);
            drawCentered(c, p, "MIN " + minLimit, badge.centerX(), badge.centerY(), 30,
                    SIGN_INK, true);
        }
    }

    /** Arc speedometer (270° sweep, open at the bottom) with the speed in the middle. */
    private static void drawGauge(Canvas c, Paint p, @Nullable DrivingState.Snapshot s) {
        float cx = 384, cy = 148, r = 104;
        RectF arc = new RectF(cx - r, cy - r, cx + r, cy + r);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeWidth(18);
        p.setColor(TRACK);
        c.drawArc(arc, 135, 270, false, p);

        int color = s == null ? MUTED : s.overSpeed ? RED : s.underSpeed ? AMBER : GREEN;
        if (s != null && s.speedKmh > 0) {
            float frac = Math.min(1f, s.speedKmh / (float) GAUGE_MAX_KMH);
            p.setColor(color);
            c.drawArc(arc, 135, Math.max(2f, 270 * frac), false, p);
        }
        if (s != null && s.limitKmh > 0 && s.limitKmh <= GAUGE_MAX_KMH) {
            double a = Math.toRadians(135 + 270.0 * s.limitKmh / GAUGE_MAX_KMH);
            float ri = r - 15, ro = r + 15;
            p.setStrokeWidth(6);
            p.setStrokeCap(Paint.Cap.BUTT);
            p.setColor(WHITE);
            c.drawLine(cx + ri * (float) Math.cos(a), cy + ri * (float) Math.sin(a),
                    cx + ro * (float) Math.cos(a), cy + ro * (float) Math.sin(a), p);
        }
        p.setStyle(Paint.Style.FILL);

        String txt = s != null ? String.valueOf(s.speedKmh) : "--";
        int textColor = s != null && !s.overSpeed && !s.underSpeed ? WHITE : color;
        drawCentered(c, p, txt, cx, cy - 10, fitSize(p, txt, 156, 104), textColor, true);
        drawCentered(c, p, "km/h", cx, cy + 58, 32, color, true);
    }

    private static void drawCameraCard(Canvas c, Paint p, DrivingState.Snapshot s, RectF card) {
        Hazard h = s.nextHazard;
        int dist = s.nextHazardDistanceM;
        boolean has = h != null && dist >= 0;
        boolean near = has && dist <= NEAR_M;
        int bg = near ? PANEL_NEAR : PANEL;
        int accent = !has ? MUTED : near ? RED : GREEN;

        drawCard(c, p, card, bg);
        float cx = card.centerX(), iy = card.top + card.height() * 0.31f;
        if (has && h.limitKmh > 0) {
            drawSign(c, p, cx, iy, 50, h.limitKmh);
        } else if (has && h.type != Hazard.Type.CAMERA) {
            drawCentered(c, p, "!", cx, iy, 96, accent, true);
        } else {
            drawCamera(c, p, cx, iy, 1.5f, accent, bg);
        }

        String d = has ? formatDist(dist) : "--";
        drawCentered(c, p, d, cx, card.top + card.height() * 0.7f, fitSize(p, d, card.width() - 24, 66),
                !has ? MUTED : near ? RED : TEXT, true);
        drawDistanceBar(c, p, card, has ? dist : -1, accent);
    }

    private static void drawDistanceBar(Canvas c, Paint p, RectF card, int dist, int accent) {
        if (dist < 0) return;
        float barL = card.left + 22, barR = card.right - 22, barY = card.bottom - 20;
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeWidth(10);
        p.setColor(TRACK);
        c.drawLine(barL, barY, barR, barY, p);
        float frac = Math.max(0.04f, 1f - Math.min(1f, dist / (float) BAR_RANGE_M));
        p.setColor(accent);
        c.drawLine(barL, barY, barL + (barR - barL) * frac, barY, p);
        p.setStyle(Paint.Style.FILL);
    }

    private static void drawNextSignCard(Canvas c, Paint p, DrivingState.Snapshot s, RectF card) {
        drawCard(c, p, card, PANEL);
        float cx = card.centerX(), iy = card.top + card.height() * 0.31f;
        boolean has = s.nextLimitKmh > 0;
        if (has) {
            drawSign(c, p, cx, iy, 50, s.nextLimitKmh);
        } else {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(12);
            p.setColor(TRACK);
            c.drawCircle(cx, iy, 44, p);
            p.setStyle(Paint.Style.FILL);
        }
        String d = has ? formatDist(s.nextLimitDistanceM) : "--";
        drawCentered(c, p, d, cx, card.top + card.height() * 0.7f, fitSize(p, d, card.width() - 24, 66),
                has ? TEXT : MUTED, true);
        drawDistanceBar(c, p, card, has ? s.nextLimitDistanceM : -1, BLUE);
    }

    private static void drawCard(Canvas c, Paint p, RectF card, int bg) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(bg);
        c.drawRoundRect(card, 24, 24, p);
    }

    private static void drawAlert(Canvas c, Paint p, DrivingAlert alert, RectF box) {
        boolean critical = alert.level == DrivingAlert.Level.CRITICAL;
        int fg = critical ? WHITE : SIGN_INK;
        p.setStyle(Paint.Style.FILL);
        p.setColor(critical ? SIGN_RED : AMBER);
        c.drawRoundRect(box, 24, 24, p);

        // Warning triangle + short title only; the detail text is in the host alert.
        float tx = box.left + 100, ty = box.centerY();
        Path tri = new Path();
        tri.moveTo(tx, ty - 70);
        tri.lineTo(tx + 76, ty + 62);
        tri.lineTo(tx - 76, ty + 62);
        tri.close();
        p.setStyle(Paint.Style.FILL);
        p.setColor(fg);
        c.drawPath(tri, p);
        drawCentered(c, p, "!", tx, ty + 14, 96, critical ? SIGN_RED : AMBER, true);

        float left = box.left + 196, w = box.right - 20 - left;
        String t = isBlank(alert.title) ? "" : alert.title;
        float ts = fitSize(p, t, w, 72);
        if (ts < 40) {
            ts = 40;
            p.setTextSize(ts);
            t = ellipsize(p, t, w);
        }
        drawCentered(c, p, t, left + w / 2f, ty, ts, fg, true);
    }

    /** Idle: grey pause glyph. Running without fix: amber GPS-searching glyph. */
    private static void drawStatus(Canvas c, Paint p, boolean running, RectF box) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(PANEL);
        c.drawRoundRect(box, 24, 24, p);
        float cx = box.centerX(), cy = box.centerY();
        if (!running) {
            p.setColor(MUTED);
            c.drawRoundRect(new RectF(cx - 46, cy - 60, cx - 14, cy + 60), 8, 8, p);
            c.drawRoundRect(new RectF(cx + 14, cy - 60, cx + 46, cy + 60), 8, 8, p);
            return;
        }
        p.setColor(AMBER);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeWidth(14);
        for (int i = 1; i <= 3; i++) {
            float r = 30f * i + 10;
            c.drawArc(new RectF(cx - r, cy + 50 - r, cx + r, cy + 50 + r), 225, 90, false, p);
        }
        p.setStyle(Paint.Style.FILL);
        c.drawCircle(cx, cy + 50, 16, p);
    }

    private static void drawSign(Canvas c, Paint p, float cx, float cy, float r, int limit) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(SIGN_RED);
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

    static String formatDist(int m) {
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
