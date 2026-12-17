package com.example.driversafe.ui.main;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

/** Side-view (slope) or rear-view (tilt) car rotated by the current angle. */
public class TiltGaugeView extends View {
    public static final int MODE_SLOPE = 0;
    public static final int MODE_TILT = 1;

    private final Paint ground = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint body = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint wheel = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glass = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int mode = MODE_SLOPE;
    private float angleDeg;

    public TiltGaugeView(Context c, AttributeSet a) {
        super(c, a);
        ground.setColor(getContext().getColor(com.example.driversafe.R.color.lime));
        ground.setStrokeCap(Paint.Cap.ROUND);
        body.setColor(0xFFECEFF4);
        wheel.setColor(0xFF0B1220);
        glass.setColor(0xFF4A90E2);
    }

    public void setMode(int m) {
        mode = m;
        invalidate();
    }

    /** Angle in degrees, clamped for display. */
    public void setAngle(float deg) {
        float clamped = Math.max(-35f, Math.min(35f, deg));
        if (Math.abs(clamped - angleDeg) < 0.3f) return;
        angleDeg = clamped;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        float h = getHeight(), w = Math.min(getWidth(), h * 1.9f);
        float d = getResources().getDisplayMetrics().density;
        float cx = getWidth() / 2f, cy = h * 0.62f;
        c.save();
        c.rotate(-angleDeg, cx, cy);
        ground.setStrokeWidth(4 * d);
        float half = Math.min(w * 0.42f, h * 0.6f);
        c.drawLine(cx - half, cy, cx + half, cy, ground);
        if (mode == MODE_SLOPE) drawSide(c, cx, cy, w * 0.5f);
        else drawRear(c, cx, cy, w * 0.32f);
        c.restore();
    }

    private void drawSide(Canvas c, float cx, float base, float len) {
        float wr = len * 0.11f;
        float bodyH = len * 0.22f;
        float bottom = base - wr;
        c.drawRoundRect(new RectF(cx - len / 2, bottom - bodyH, cx + len / 2, bottom),
                bodyH * 0.35f, bodyH * 0.35f, body);
        c.drawRoundRect(new RectF(cx - len * 0.28f, bottom - bodyH * 1.75f, cx + len * 0.2f, bottom - bodyH * 0.8f),
                bodyH * 0.4f, bodyH * 0.4f, body);
        c.drawRect(cx - len * 0.22f, bottom - bodyH * 1.55f, cx + len * 0.14f, bottom - bodyH * 0.95f, glass);
        c.drawCircle(cx - len * 0.3f, base - wr, wr, wheel);
        c.drawCircle(cx + len * 0.3f, base - wr, wr, wheel);
    }

    private void drawRear(Canvas c, float cx, float base, float wid) {
        float tyreH = wid * 0.3f, tyreW = wid * 0.16f;
        c.drawRoundRect(new RectF(cx - wid / 2, base - tyreH, cx - wid / 2 + tyreW, base), 4, 4, wheel);
        c.drawRoundRect(new RectF(cx + wid / 2 - tyreW, base - tyreH, cx + wid / 2, base), 4, 4, wheel);
        float bodyBottom = base - tyreH * 0.4f;
        float bodyH = wid * 0.45f;
        c.drawRoundRect(new RectF(cx - wid / 2 - 2, bodyBottom - bodyH, cx + wid / 2 + 2, bodyBottom),
                bodyH * 0.25f, bodyH * 0.25f, body);
        c.drawRoundRect(new RectF(cx - wid * 0.38f, bodyBottom - bodyH * 1.6f, cx + wid * 0.38f, bodyBottom - bodyH * 0.85f),
                bodyH * 0.3f, bodyH * 0.3f, body);
        c.drawRect(cx - wid * 0.32f, bodyBottom - bodyH * 1.45f, cx + wid * 0.32f, bodyBottom - bodyH * 0.98f, glass);
    }
}
