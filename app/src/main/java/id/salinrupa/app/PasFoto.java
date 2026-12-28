package id.salinrupa.app;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.Build;
import android.view.View;

/** Pas foto muka yang sedang dipakai. Di bilah browser, titik merah menyala selama ada situs yang memakai kamera. */
final class PasFoto extends View {
    private final Paint kuas = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG), garis = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF bidang = new RectF();
    private final Rect sumber = new Rect();
    private final float radius;
    private String kunci = "tua";
    private boolean asli, menyala, terpilih;
    private float denyut = 1;
    private ValueAnimator gerak;

    PasFoto(Context c, float radius) {
        super(c);
        this.radius = Tampilan.dp(c, radius);
        garis.setStyle(Paint.Style.STROKE);
    }

    void pakai(String kunci, boolean asli) {
        this.kunci = kunci;
        this.asli = asli;
        invalidate();
    }

    void pilih(boolean ya) {
        terpilih = ya;
        setSelected(ya);
        invalidate();
    }

    void nyala(boolean ya) {
        if (menyala == ya) return;
        menyala = ya;
        if (gerak != null) gerak.cancel();
        denyut = 1;
        if (ya && (Build.VERSION.SDK_INT < 26 || ValueAnimator.areAnimatorsEnabled())) {
            gerak = ValueAnimator.ofFloat(1, .35f);
            gerak.setDuration(900);
            gerak.setRepeatCount(ValueAnimator.INFINITE);
            gerak.setRepeatMode(ValueAnimator.REVERSE);
            gerak.addUpdateListener(a -> {
                denyut = (float) a.getAnimatedValue();
                invalidate();
            });
            gerak.start();
        }
        invalidate();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        if (gerak != null) gerak.cancel();
    }

    @Override
    protected void onDraw(Canvas k) {
        Context c = getContext();
        float w = getWidth() - getPaddingLeft() - getPaddingRight(), h = getHeight() - getPaddingTop() - getPaddingBottom();
        bidang.set(getPaddingLeft(), getPaddingTop(), getPaddingLeft() + w, getPaddingTop() + h);
        Pengaturan.Muka m = Pengaturan.cari(kunci);
        kuas.setStyle(Paint.Style.FILL);
        kuas.setAlpha(255);
        kuas.setColor(c.getColor(asli ? R.color.isian : m == null ? R.color.biru : m.latar));
        k.drawRoundRect(bidang, radius, radius, kuas);
        if (asli || m == null) {
            // tanpa filter: siluet orang biasa
            float x = bidang.centerX(), s = Math.min(w, h * .8f);
            kuas.setColor(c.getColor(R.color.samar));
            int n = k.save();
            k.clipRect(bidang);
            k.drawCircle(x, bidang.top + h * .40f, s * .20f, kuas);
            k.drawOval(x - s * .36f, bidang.top + h * .66f, x + s * .36f, bidang.top + h * 1.22f, kuas);
            k.restoreToCount(n);
        } else {
            Bitmap b = Tampilan.pasFoto(c, m.kunci);
            // potong bagian atas gambar 3:4 sesuai perbandingan bidang, seperti di menu
            float r = w / h, sw = b.getWidth(), sh = sw / r;
            if (sh > b.getHeight()) {
                sh = b.getHeight();
                sw = sh * r;
            }
            float kiri = (b.getWidth() - sw) / 2;
            sumber.set(Math.round(kiri), 0, Math.round(kiri + sw), Math.round(sh));
            kuas.setColor(0xFF000000);
            k.drawBitmap(b, sumber, bidang, kuas);
        }
        if (terpilih) {
            float t = Tampilan.dp(c, 3);
            garis.setStrokeWidth(t);
            garis.setColor(c.getColor(R.color.tinta));
            k.drawRoundRect(bidang.left + t / 2, bidang.top + t / 2, bidang.right - t / 2, bidang.bottom - t / 2, radius, radius, garis);
        }
        if (menyala) {
            float t = Tampilan.dp(c, 5.5f), x = bidang.right - t * .4f, y = bidang.top + t * .4f;
            kuas.setColor(c.getColor(R.color.kertas));
            k.drawCircle(x, y, t, kuas);
            kuas.setColor(c.getColor(R.color.rekam));
            kuas.setAlpha(Math.round(255 * denyut));
            k.drawCircle(x, y, t * .68f, kuas);
            kuas.setAlpha(255);
        }
    }
}
