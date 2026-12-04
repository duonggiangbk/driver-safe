package com.example.driversafe.ui.main;

import com.example.driversafe.R;
import com.example.driversafe.data.*;
import com.example.driversafe.domain.*;
import com.example.driversafe.service.*;
import com.example.driversafe.ui.*;
import com.example.driversafe.ui.main.*;
import com.example.driversafe.ui.settings.*;


import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.View;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

/** Arc gauge showing the current speed, with the active limit marked on the scale. */
public class SpeedometerView extends View {
    private static final float START_ANGLE = 135f;
    private static final float SWEEP = 270f;
    private static final int MAX_KMH = 180;

    private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint valuePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint limitPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tickPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint speedText = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint unitText = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF arc = new RectF();

    private int speedKmh;
    private int limitKmh;
    private boolean overSpeed;
    private boolean hasFix;

    public SpeedometerView(Context context) { this(context, null); }

    public SpeedometerView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        trackPaint.setStyle(Paint.Style.STROKE);
        trackPaint.setStrokeCap(Paint.Cap.ROUND);
        trackPaint.setColor(ContextCompat.getColor(context, R.color.gauge_track));
        valuePaint.setStyle(Paint.Style.STROKE);
        valuePaint.setStrokeCap(Paint.Cap.ROUND);
        limitPaint.setStyle(Paint.Style.STROKE);
        limitPaint.setColor(ContextCompat.getColor(context, R.color.limit_red));
        tickPaint.setColor(ContextCompat.getColor(context, R.color.text_secondary));
        tickPaint.setTextAlign(Paint.Align.CENTER);
        speedText.setColor(ContextCompat.getColor(context, R.color.text_primary));
        speedText.setTextAlign(Paint.Align.CENTER);
        speedText.setFakeBoldText(true);
        unitText.setColor(ContextCompat.getColor(context, R.color.text_secondary));
        unitText.setTextAlign(Paint.Align.CENTER);
    }

    public void setState(int speedKmh, int limitKmh, boolean overSpeed, boolean hasFix) {
        this.speedKmh = speedKmh;
        this.limitKmh = limitKmh;
        this.overSpeed = overSpeed;
        this.hasFix = hasFix;
        setContentDescription(getContext().getString(R.string.speed_content_description, speedKmh));
        invalidate();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int w = MeasureSpec.getSize(widthMeasureSpec);
        int h = MeasureSpec.getSize(heightMeasureSpec);
        int size = MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.UNSPECIFIED ? w : Math.min(w, h);
        setMeasuredDimension(resolveSize(size, widthMeasureSpec), resolveSize(size, heightMeasureSpec));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float size = Math.min(getWidth(), getHeight());
        if (size <= 0) return;
        float stroke = size * 0.07f;
        float cx = getWidth() / 2f;
        float cy = getHeight() / 2f;
        float r = size / 2f - stroke;
        arc.set(cx - r, cy - r, cx + r, cy + r);

        trackPaint.setStrokeWidth(stroke);
        valuePaint.setStrokeWidth(stroke);
        limitPaint.setStrokeWidth(stroke * 0.35f);
        canvas.drawArc(arc, START_ANGLE, SWEEP, false, trackPaint);

        int colorRes = overSpeed ? R.color.limit_red : (limitKmh > 0 && speedKmh > limitKmh - 5 ? R.color.warn_amber : R.color.gauge_ok);
        valuePaint.setColor(ContextCompat.getColor(getContext(), colorRes));
        float sweep = SWEEP * Math.min(speedKmh, MAX_KMH) / MAX_KMH;
        if (sweep > 0) canvas.drawArc(arc, START_ANGLE, sweep, false, valuePaint);

        if (limitKmh > 0) {
            float a = START_ANGLE + SWEEP * Math.min(limitKmh, MAX_KMH) / MAX_KMH;
            RectF outer = new RectF(arc);
            outer.inset(-stroke * 0.9f, -stroke * 0.9f);
            canvas.drawArc(outer, a - 1.5f, 3f, false, limitPaint);
        }

        tickPaint.setTextSize(size * 0.045f);
        for (int v = 0; v <= MAX_KMH; v += 20) {
            double rad = Math.toRadians(START_ANGLE + SWEEP * v / (float) MAX_KMH);
            float tr = r - stroke * 1.4f;
            float tx = cx + (float) Math.cos(rad) * tr;
            float ty = cy + (float) Math.sin(rad) * tr + tickPaint.getTextSize() / 3f;
            canvas.drawText(String.valueOf(v), tx, ty, tickPaint);
        }

        speedText.setTextSize(size * 0.28f);
        speedText.setColor(ContextCompat.getColor(getContext(), overSpeed ? R.color.limit_red : R.color.text_primary));
        canvas.drawText(hasFix ? String.valueOf(speedKmh) : "--", cx, cy + speedText.getTextSize() * 0.35f, speedText);
        unitText.setTextSize(size * 0.06f);
        canvas.drawText(getContext().getString(R.string.unit_kmh), cx, cy + speedText.getTextSize() * 0.35f + unitText.getTextSize() * 1.6f, unitText);
    }

    public static float dp(Context c, float dp) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, dp, c.getResources().getDisplayMetrics());
    }
}
