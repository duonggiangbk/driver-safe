package com.example.driversafe.ui.main;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.util.AttributeSet;
import android.view.View;

import com.example.driversafe.R;

/** Round red-ring speed limit sign on a grey post. */
public class LimitSignView extends View {
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint face = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint post = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int limit;
    private boolean alert;
    private boolean showPost = true;

    public LimitSignView(Context c, AttributeSet a) {
        super(c, a);
        ring.setColor(0xFFE0262B);
        face.setColor(Color.WHITE);
        post.setColor(0xFF9AA3AE);
        text.setColor(0xFF111111);
        text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        text.setTextAlign(Paint.Align.CENTER);
        setContentDescription(c.getString(R.string.limit_unknown));
    }

    public void setLimit(int limitKmh, boolean over) {
        if (limitKmh == limit && over == alert) return;
        limit = limitKmh;
        alert = over;
        setContentDescription(limit > 0 ? getContext().getString(R.string.limit_value, limit)
                : getContext().getString(R.string.limit_unknown));
        invalidate();
    }

    public void setShowPost(boolean show) {
        showPost = show;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        float r, cx = w / 2f, cy;
        if (showPost) {
            r = Math.min(w, h * 0.62f) / 2f;
            cy = r + 2;
            float postW = r * 0.14f;
            c.drawRoundRect(cx - postW / 2, cy, cx + postW / 2, h, postW / 2, postW / 2, post);
        } else {
            r = Math.min(w, h) / 2f - 1;
            cy = h / 2f;
        }
        ring.setColor(limit <= 0 ? getContext().getColor(R.color.outline) : alert ? 0xFFFF3B30 : 0xFFE0262B);
        face.setColor(limit <= 0 ? getContext().getColor(R.color.topbar) : Color.WHITE);
        text.setColor(limit <= 0 ? getContext().getColor(R.color.soft_white) : 0xFF111111);
        c.drawCircle(cx, cy, r, ring);
        c.drawCircle(cx, cy, r * 0.78f, face);
        String s = limit > 0 ? String.valueOf(limit) : "--";
        text.setTextSize(r * (s.length() >= 3 ? 0.62f : 0.82f));
        Paint.FontMetrics fm = text.getFontMetrics();
        c.drawText(s, cx, cy - (fm.ascent + fm.descent) / 2f, text);
    }
}
