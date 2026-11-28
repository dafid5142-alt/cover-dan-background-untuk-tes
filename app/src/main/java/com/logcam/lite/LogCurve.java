package com.logcam.lite;

import android.hardware.camera2.params.TonemapCurve;

/**
 * Kurva LOG LogCam.
 *
 * Diterapkan langsung di ISP kamera lewat Camera2 TONEMAP_CURVE, jadi tidak ada
 * pemrosesan tambahan di GPU/CPU: tidak menambah panas dan tidak menurunkan FPS.
 *
 *   out = A * log2(x + B) + C        x = cahaya linear sensor (0..1)
 *
 *   x = 0     -> 0.08  (hitam diangkat)
 *   x = 0.09  -> 0.42  (abu-abu 18% setelah bias -1 EV)
 *   x = 1     -> 0.95  (batas sensor, sisa sedikit headroom)
 *
 * Saat LOG aktif, eksposur otomatis digeser -1 EV supaya highlight lebih aman
 * (+1 stop dibanding mode normal). LUT di folder LUT/ membalik kurva ini.
 */
final class LogCurve {

    static final double A = 0.171091418;
    static final double B = 0.030356359;
    static final double C = 0.942618536;

    /** Bias eksposur otomatis saat LOG aktif, dalam EV. */
    static final float EV_BIAS = -1.0f;

    /** Kerapatan titik kurva (lebih rapat di area gelap tempat kurva paling melengkung). */
    private static final double SPACING_K = 5.25;

    private LogCurve() {
    }

    static double encode(double x) {
        if (x < 0) x = 0;
        if (x > 1) x = 1;
        double v = A * (Math.log(x + B) / Math.log(2.0)) + C;
        if (v < 0) v = 0;
        if (v > 1) v = 1;
        return v;
    }

    /** Membuat TonemapCurve dengan jumlah titik maksimal yang didukung kamera (maks 64). */
    static TonemapCurve build(int maxPoints) {
        int n = Math.max(2, Math.min(64, maxPoints));
        float[] p = new float[n * 2];
        double denom = Math.pow(2.0, SPACING_K) - 1.0;
        for (int i = 0; i < n; i++) {
            double x;
            if (i == 0) {
                x = 0.0;
            } else if (i == n - 1) {
                x = 1.0;
            } else {
                x = (Math.pow(2.0, SPACING_K * i / (n - 1)) - 1.0) / denom;
            }
            p[2 * i] = (float) x;
            p[2 * i + 1] = (float) encode(x);
        }
        return new TonemapCurve(p, p.clone(), p.clone());
    }
}
