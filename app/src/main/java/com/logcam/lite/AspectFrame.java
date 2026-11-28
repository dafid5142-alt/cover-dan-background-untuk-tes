package com.logcam.lite;

import android.content.Context;
import android.util.AttributeSet;
import android.widget.FrameLayout;

/** FrameLayout yang ukurannya mengikuti rasio frame kamera (fit, tanpa crop). */
public final class AspectFrame extends FrameLayout {

    private int ratioW;
    private int ratioH;

    public AspectFrame(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    void setAspect(int w, int h) {
        if (w <= 0 || h <= 0 || (w == ratioW && h == ratioH)) return;
        ratioW = w;
        ratioH = h;
        requestLayout();
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int w = MeasureSpec.getSize(widthSpec);
        int h = MeasureSpec.getSize(heightSpec);
        if (ratioW > 0 && ratioH > 0 && w > 0 && h > 0) {
            if ((long) w * ratioH > (long) h * ratioW) {
                w = (int) ((long) h * ratioW / ratioH);
            } else {
                h = (int) ((long) w * ratioH / ratioW);
            }
            widthSpec = MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY);
            heightSpec = MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY);
        }
        super.onMeasure(widthSpec, heightSpec);
    }
}
