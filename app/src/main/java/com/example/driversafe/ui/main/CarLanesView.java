package com.example.driversafe.ui.main;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.View;

/** Top-down car between perspective dashed lanes, animated while moving. */
public class CarLanesView extends View {
    private final Paint lane = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint road = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint body = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glass = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint light = new Paint(Paint.ANTI_ALIAS_FLAG);
    private boolean over;
    private float speed;
    private float phase;

    public CarLanesView(Context c, AttributeSet a) {
        super(c, a);
        lane.setStyle(Paint.Style.STROKE);
        lane.setStrokeCap(Paint.Cap.ROUND);
        glass.setColor(0xFF1B2A44);
        light.setColor(0xFFFFE9A8);
    }

    public void setState(boolean overSpeed, float speedKmh) {
        over = overSpeed;
        speed = speedKmh;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        float d = getResources().getDisplayMetrics().density;
        int laneColor = getContext().getColor(over ? com.example.driversafe.R.color.sign_red
                : com.example.driversafe.R.color.lime);
        road.setShader(new LinearGradient(0, 0, 0, h, 0x00000000,
                laneColor & 0x33FFFFFF, Shader.TileMode.CLAMP));
        Path roadPath = new Path();
        roadPath.moveTo(w * 0.42f, 0);
        roadPath.lineTo(w * 0.58f, 0);
        roadPath.lineTo(w * 0.86f, h);
        roadPath.lineTo(w * 0.14f, h);
        roadPath.close();
        c.drawPath(roadPath, road);

        lane.setColor(laneColor);
        lane.setStrokeWidth(3 * d);
        lane.setPathEffect(new DashPathEffect(new float[]{18 * d, 14 * d}, -phase));
        c.drawLine(w * 0.42f, 0, w * 0.14f, h, lane);
        c.drawLine(w * 0.58f, 0, w * 0.86f, h, lane);

        float cw = Math.min(w * 0.24f, h * 0.36f);
        float ch = cw * 1.9f;
        float cx = w / 2f, top = h - ch - 6 * d;
        body.setColor(over ? 0xFFE0262B : 0xFFECEFF4);
        RectF car = new RectF(cx - cw / 2, top, cx + cw / 2, top + ch);
        c.drawRoundRect(car, cw * 0.38f, cw * 0.45f, body);
        c.drawRoundRect(new RectF(cx - cw * 0.36f, top + ch * 0.2f, cx + cw * 0.36f, top + ch * 0.38f),
                cw * 0.12f, cw * 0.12f, glass);
        c.drawRoundRect(new RectF(cx - cw * 0.34f, top + ch * 0.72f, cx + cw * 0.34f, top + ch * 0.86f),
                cw * 0.1f, cw * 0.1f, glass);
        c.drawCircle(cx - cw * 0.3f, top + ch * 0.05f, cw * 0.08f, light);
        c.drawCircle(cx + cw * 0.3f, top + ch * 0.05f, cw * 0.08f, light);

        if (speed > 1f) {
            phase = (phase + Math.min(speed, 120f) * 0.12f * d) % (32 * d);
            postInvalidateOnAnimation();
        }
    }
}
