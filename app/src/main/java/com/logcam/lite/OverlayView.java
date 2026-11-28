package com.logcam.lite;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.view.View;

/**
 * Lapisan di atas preview: garis bantu 3x3 dan lingkaran fokus.
 * Hanya digambar ulang saat ada perubahan (tidak ada animasi terus-menerus).
 */
public final class OverlayView extends View {

    private static final int RING_NONE = 0;
    private static final int RING_FOCUSING = 1;
    private static final int RING_OK = 2;
    private static final int RING_FAIL = 3;

    private static final long HOLD_MS = 700;
    private static final long FADE_MS = 350;
    private static final long FOCUS_TIMEOUT_MS = 3500;

    private final Paint gridPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ringPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float density;
    private boolean grid;
    private float fx;
    private float fy;
    private int ringState = RING_NONE;
    private long ringStart;

    public OverlayView(Context context, AttributeSet attrs) {
        super(context, attrs);
        density = getResources().getDisplayMetrics().density;
        gridPaint.setStyle(Paint.Style.STROKE);
        gridPaint.setStrokeWidth(Math.max(1f, density * 0.75f));
        gridPaint.setColor(0x73FFFFFF);
        ringPaint.setStyle(Paint.Style.STROKE);
        ringPaint.setStrokeWidth(density * 2f);
        setWillNotDraw(false);
    }

    void setGrid(boolean on) {
        if (grid == on) return;
        grid = on;
        invalidate();
    }

    void showFocus(float x, float y) {
        fx = x;
        fy = y;
        ringState = RING_FOCUSING;
        ringStart = SystemClock.uptimeMillis();
        invalidate();
        postInvalidateDelayed(FOCUS_TIMEOUT_MS + 20);
    }

    void focusResult(boolean ok) {
        if (ringState != RING_FOCUSING) return;
        ringState = ok ? RING_OK : RING_FAIL;
        ringStart = SystemClock.uptimeMillis();
        invalidate();
        postInvalidateDelayed(HOLD_MS);
    }

    void hideFocus() {
        if (ringState == RING_NONE) return;
        ringState = RING_NONE;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        int w = getWidth();
        int h = getHeight();
        if (grid) {
            for (int i = 1; i < 3; i++) {
                float x = w * i / 3f;
                float y = h * i / 3f;
                c.drawLine(x, 0, x, h, gridPaint);
                c.drawLine(0, y, w, y, gridPaint);
            }
        }
        if (ringState == RING_NONE) return;
        long t = SystemClock.uptimeMillis() - ringStart;
        int alpha = 255;
        int color;
        if (ringState == RING_FOCUSING) {
            if (t >= FOCUS_TIMEOUT_MS) {
                ringState = RING_NONE;
                return;
            }
            color = 0xFFFFFFFF;
        } else {
            color = ringState == RING_OK ? 0xFFFFC107 : 0xFFFF7043;
            if (t >= HOLD_MS) {
                float k = (t - HOLD_MS) / (float) FADE_MS;
                if (k >= 1f) {
                    ringState = RING_NONE;
                    return;
                }
                alpha = (int) (255 * (1f - k));
                postInvalidateOnAnimation(); // hanya selama fade singkat
            } else {
                postInvalidateDelayed(HOLD_MS - t + 16);
            }
        }
        ringPaint.setColor(color);
        ringPaint.setAlpha(alpha);
        float radius = density * (ringState == RING_FOCUSING ? 38f : 32f);
        c.drawCircle(fx, fy, radius, ringPaint);
    }
}
