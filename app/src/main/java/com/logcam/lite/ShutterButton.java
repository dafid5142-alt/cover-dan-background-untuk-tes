package com.logcam.lite;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

/** Tombol rana digambar sendiri (tanpa gambar bitmap). */
public final class ShutterButton extends View {

    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private boolean video;
    private boolean recording;

    public ShutterButton(Context context, AttributeSet attrs) {
        super(context, attrs);
        ring.setStyle(Paint.Style.STROKE);
        ring.setColor(Color.WHITE);
        fill.setStyle(Paint.Style.FILL);
        setClickable(true);
        setFocusable(true);
    }

    void setState(boolean video, boolean recording) {
        if (this.video == video && this.recording == recording) return;
        this.video = video;
        this.recording = recording;
        invalidate();
    }

    @Override
    protected void drawableStateChanged() {
        super.drawableStateChanged();
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth();
        float h = getHeight();
        float cx = w / 2f;
        float cy = h / 2f;
        float r = Math.min(w, h) / 2f;
        float stroke = r * 0.09f;
        ring.setStrokeWidth(stroke);
        ring.setAlpha(isEnabled() ? 255 : 90);
        c.drawCircle(cx, cy, r - stroke / 2f, ring);

        float inner = r - stroke * 2.2f;
        if (isPressed()) inner *= 0.88f;
        if (!video) {
            fill.setColor(Color.WHITE);
            c.drawCircle(cx, cy, inner, fill);
        } else if (!recording) {
            fill.setColor(0xFFFF3B30);
            c.drawCircle(cx, cy, inner, fill);
        } else {
            fill.setColor(0xFFFF3B30);
            float s = inner * 0.55f;
            rect.set(cx - s, cy - s, cx + s, cy + s);
            c.drawRoundRect(rect, s * 0.28f, s * 0.28f, fill);
        }
    }
}
