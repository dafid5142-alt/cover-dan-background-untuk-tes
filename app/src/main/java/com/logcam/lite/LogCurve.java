package com.logcam.lite;

import android.hardware.camera2.params.TonemapCurve;

/**
 * Kurva LOG LogCam v3 - rumus transfer L-Log (Leica) dengan penempatan eksposur yang lebih terang.
 *
 * Diterapkan langsung di ISP kamera lewat Camera2 TONEMAP_CURVE, jadi tidak ada
 * pemrosesan tambahan di GPU/CPU (tidak menambah panas, FPS tidak turun).
 *
 *   s = x * GAIN                         x = cahaya linear sensor (0..1)
 *   y = 8 * s + 0.09                     untuk s <= 0.006
 *   y = 0.27 * log10(1.3 * s + 0.0115) + 0.6
 *
 * v2 menurunkan eksposur 1.5 EV, hasilnya abu-abu tengah jatuh di ~0.38: gelap dan bayangan noise.
 * v3 hanya -0.5 EV (sensor menerima 1 stop cahaya lebih banyak dari v2) dan abu-abu 18% ditaruh
 * 0.6 stop di atas L-Log standar, seperti kebiasaan merekam log sedikit lebih terang:
 *
 *   hitam        -> 0.090
 *   abu-abu 18%  -> ~0.48   (L-Log standar 0.435)
 *   batas sensor -> ~0.78   (~3.7 stop di atas abu-abu, ~0.08 per stop: tetap datar)
 */
final class LogCurve {

    /** Bias eksposur otomatis saat LOG aktif (EV): kecil, cukup untuk sedikit cadangan highlight. */
    static final float EV_BIAS = -0.5f;

    /**
     * Perkiraan nilai linear sensor untuk abu-abu 18% pada eksposur otomatis HP. Lebih rendah dari 0.18
     * karena AE HP mengandalkan tone mapping bawaan untuk mengangkat midtone, padahal tone mapping itu
     * diganti kurva LOG ini.
     */
    private static final double AE_MID = 0.11;

    /** Abu-abu 18% ditaruh sekian stop di atas L-Log standar. */
    static final double LIFT = 0.6;

    /** Linear sensor (pada bias EV di atas) -> linear L-Log. */
    static final double GAIN = gainFor(EV_BIAS);

    private static final double LIFT_GAIN = Math.pow(2.0, LIFT);

    private static final double CUT = 0.006;
    private static final double CUT_Y = 8.0 * CUT + 0.09;

    /** Kerapatan titik kurva (lebih rapat di area gelap tempat kurva paling melengkung). */
    private static final double SPACING_K = 8.75;

    private LogCurve() {
    }

    /** Linear L-Log -> nilai LOG (0..1). */
    static double encodeScene(double s) {
        if (s < 0) s = 0;
        double y = s <= CUT ? 8.0 * s + 0.09 : 0.27 * Math.log10(1.3 * s + 0.0115) + 0.6;
        return Math.max(0.0, Math.min(1.0, y));
    }

    /** Nilai LOG -> linear L-Log. */
    static double decodeScene(double y) {
        if (y <= CUT_Y) return (y - 0.09) / 8.0;
        return (Math.pow(10.0, (y - 0.6) / 0.27) - 0.0115) / 1.3;
    }

    /**
     * Nilai LOG LogCam -> linear adegan ternormalisasi (abu-abu 18% = 0.18). Dipakai semua LUT
     * supaya eksposur hasil grading kembali normal.
     */
    static double decode(double y) {
        return decodeScene(y) / LIFT_GAIN;
    }

    /** Gain untuk bias EV yang benar-benar terpasang (kamera membulatkan ke langkah EV-nya). */
    static double gainFor(double appliedEv) {
        return (0.18 / AE_MID) * Math.pow(2.0, LIFT - appliedEv);
    }

    /** Jumlah langkah kompensasi EV untuk EV_BIAS pada kamera dengan langkah evStep. */
    static int biasSteps(float evStep) {
        return evStep > 0f ? Math.round(EV_BIAS / evStep) : 0;
    }

    /** Linear sensor (0..1) -> nilai LOG. */
    static double encode(double x) {
        return encode(x, GAIN);
    }

    static double encode(double x, double gain) {
        if (x < 0) x = 0;
        if (x > 1) x = 1;
        return encodeScene(x * gain);
    }

    /**
     * Membuat TonemapCurve dengan jumlah titik maksimal yang didukung kamera (maks 64).
     * Gain mengikuti bias EV yang benar-benar terpasang supaya kecerahan LOG sama di semua HP.
     */
    static TonemapCurve build(int maxPoints, float evStep) {
        double gain = gainFor(biasSteps(evStep) * (double) evStep);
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
            p[2 * i + 1] = (float) encode(x, gain);
        }
        return new TonemapCurve(p, p.clone(), p.clone());
    }
}
