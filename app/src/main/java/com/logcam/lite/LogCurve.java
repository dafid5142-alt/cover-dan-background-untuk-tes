package com.logcam.lite;

import android.hardware.camera2.params.TonemapCurve;

/**
 * Kurva LOG LogCam v2 - mengikuti rumus transfer L-Log yang dipublikasikan Leica.
 *
 * Diterapkan langsung di ISP kamera lewat Camera2 TONEMAP_CURVE, jadi tidak ada
 * pemrosesan tambahan di GPU/CPU (tidak menambah panas, FPS tidak turun).
 *
 *   s = x * GAIN                       x = cahaya linear sensor (0..1), s = linear adegan (abu-abu 18% = 0.18)
 *   y = 8 * s + 0.09                   untuk s <= 0.006
 *   y = 0.27 * log10(1.3 * s + 0.0115) + 0.6
 *
 *   hitam        -> 0.090
 *   abu-abu 18%  -> 0.435
 *   batas sensor -> 0.753   (~4 stop di atas abu-abu, ~0.08 per stop: datar seperti log kamera sinema)
 *
 * Saat LOG aktif, eksposur otomatis digeser -1.5 EV supaya highlight lebih aman.
 */
final class LogCurve {

    /** Bias eksposur otomatis saat LOG aktif, dalam EV. */
    static final float EV_BIAS = -1.5f;

    /** Linear sensor -> linear adegan (membalik bias EV). */
    static final double GAIN = Math.pow(2.0, -EV_BIAS);

    private static final double CUT = 0.006;
    private static final double CUT_Y = 8.0 * CUT + 0.09;

    /** Kerapatan titik kurva (lebih rapat di area gelap tempat kurva paling melengkung). */
    private static final double SPACING_K = 8.75;

    private LogCurve() {
    }

    /** Linear adegan -> nilai LOG (0..1). */
    static double encodeScene(double s) {
        if (s < 0) s = 0;
        double y = s <= CUT ? 8.0 * s + 0.09 : 0.27 * Math.log10(1.3 * s + 0.0115) + 0.6;
        return Math.max(0.0, Math.min(1.0, y));
    }

    /** Nilai LOG -> linear adegan (abu-abu 18% = 0.18). */
    static double decodeScene(double y) {
        if (y <= CUT_Y) return (y - 0.09) / 8.0;
        return (Math.pow(10.0, (y - 0.6) / 0.27) - 0.0115) / 1.3;
    }

    /** Linear sensor (0..1) -> nilai LOG. */
    static double encode(double x) {
        if (x < 0) x = 0;
        if (x > 1) x = 1;
        return encodeScene(x * GAIN);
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
