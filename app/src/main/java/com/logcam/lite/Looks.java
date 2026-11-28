package com.logcam.lite;

/**
 * Look sinematik bawaan LogCam. Semua LUT dihitung dari rumus di sini (tidak ada file aset),
 * jadi aplikasi tetap kecil. Kode yang sama dipakai untuk:
 *  - LUT real-time di GPU (preview + video),
 *  - LUT foto di CPU,
 *  - file .cube di folder LUT/ (untuk aplikasi edit).
 *
 * Alur warna tiap look:
 *   input (LOG LogCam atau video normal) -> linear adegan -> white balance -> saturasi & warna per-hue
 *   (OKLCh) -> kurva film per-channel (toe & shoulder lembut) -> split-tone -> fade.
 */
final class Looks {

    /** Ukuran LUT 3D (33x33x33). */
    static final int N = 33;

    static final class Look {
        final String id;
        final String name;
        final float vignette;

        double exposure;          // stop
        double warm;              // + hangat / - dingin
        double tint;              // + magenta / - hijau
        double sat = 1.0;         // saturasi global
        double[][] bands = {};    // {hue derajat, lebar, kali saturasi, geser hue, kali terang}

        double mid = 0.46;        // abu-abu 18% -> nilai tampilan
        double black = 0.0;
        double white = 1.0;
        double slope = 0.17;      // kontras di sekitar abu-abu (per stop)
        double eMax = 4.3;        // berapa stop di atas abu-abu sampai menyentuh putih
        double eMin = 7.0;        // berapa stop di bawah abu-abu sampai menyentuh hitam

        double[] shadowTint = {0, 0, 0};
        double[] highTint = {0, 0, 0};
        double fadeBlack = 0.0;
        double fadeWhite = 1.0;

        Look(String id, String name, float vignette) {
            this.id = id;
            this.name = name;
            this.vignette = vignette;
        }
    }

    /** Pengembalian netral LOG -> Rec.709 (dipakai untuk file .cube editing). */
    static final Look NATURAL = new Look("natural", "NATURAL", 0f);
    static final Look VIVID = new Look("vivid", "VIVID", 0f);

    /** Lima look yang tampil di kamera. */
    static final Look[] CAMERA;

    static {
        NATURAL.slope = 0.165;
        NATURAL.eMin = 7.5;

        VIVID.slope = 0.19;
        VIVID.sat = 1.12;
        VIVID.eMin = 6.5;

        // KLASIK - terinspirasi warna kamera rangefinder Jerman: hitam pekat, warna padat & natural,
        // kulit hangat, hijau sedikit diredam, highlight lembut, vignette halus.
        Look klasik = new Look("klasik", "KLASIK", 0.30f);
        klasik.warm = 0.08;
        klasik.sat = 1.0;
        klasik.bands = new double[][]{
                {25, 25, 1.05, 0, 0.96},   // merah lebih pekat
                {55, 32, 1.0, 0, 1.0},     // kulit tetap natural
                {125, 40, 0.80, -8, 0.97}, // hijau diredam, sedikit ke kuning-zaitun
                {260, 40, 0.92, -4, 0.94}, // biru lebih dalam
        };
        klasik.mid = 0.44;
        klasik.slope = 0.19;
        klasik.eMax = 4.1;
        klasik.eMin = 7.0;
        klasik.white = 0.985;
        klasik.highTint = new double[]{0.010, 0.004, -0.012};
        klasik.fadeBlack = 0.012;

        // SINEMA - gaya print film bioskop: bayangan teal, kulit hangat, kontras rapi.
        Look sinema = new Look("sinema", "SINEMA", 0.22f);
        sinema.exposure = -0.10;
        sinema.warm = 0.08;
        sinema.sat = 0.92;
        sinema.bands = new double[][]{
                {55, 35, 1.06, 2, 1.0},
                {105, 25, 0.85, -8, 1.0},
                {140, 45, 0.70, 18, 0.92},
                {255, 45, 0.90, -15, 0.90},
        };
        sinema.mid = 0.42;
        sinema.slope = 0.21;
        sinema.eMax = 4.0;
        sinema.eMin = 6.8;
        sinema.white = 0.965;
        sinema.shadowTint = new double[]{-0.026, 0.005, 0.024};
        sinema.highTint = new double[]{0.025, 0.012, -0.028};
        sinema.fadeBlack = 0.03;

        // TEAL - teal & oranye ala film laga: kulit oranye hangat, langit/bayangan teal.
        Look teal = new Look("teal", "TEAL", 0.18f);
        teal.warm = 0.0;
        teal.sat = 0.95;
        teal.bands = new double[][]{
                {25, 25, 1.05, 8, 1.0},
                {55, 40, 1.12, 0, 1.02},
                {100, 30, 0.80, -15, 1.0},
                {140, 50, 0.55, 45, 0.90},
                {200, 40, 1.15, 8, 0.95},
                {260, 40, 1.05, -30, 0.92},
                {320, 40, 0.60, 0, 1.0},
        };
        teal.mid = 0.43;
        teal.slope = 0.19;
        teal.eMax = 4.0;
        teal.eMin = 7.0;
        teal.white = 0.97;
        teal.shadowTint = new double[]{-0.040, 0.012, 0.035};
        teal.highTint = new double[]{0.030, 0.012, -0.030};
        teal.fadeBlack = 0.02;

        // HANGAT - film negatif hangat: kontras lembut, pastel, highlight krem, hitam sedikit pudar.
        Look hangat = new Look("hangat", "HANGAT", 0.12f);
        hangat.exposure = 0.15;
        hangat.warm = 0.30;
        hangat.tint = 0.05;
        hangat.sat = 0.88;
        hangat.bands = new double[][]{
                {55, 35, 1.08, 0, 1.03},
                {140, 45, 0.75, -10, 1.0},
                {260, 45, 0.80, -10, 1.05},
        };
        hangat.mid = 0.48;
        hangat.slope = 0.15;
        hangat.eMax = 4.5;
        hangat.eMin = 7.5;
        hangat.white = 0.97;
        hangat.shadowTint = new double[]{-0.008, 0.008, 0.006};
        hangat.highTint = new double[]{0.020, 0.012, -0.015};
        hangat.fadeBlack = 0.06;
        hangat.fadeWhite = 0.96;

        // MOODY - dingin, warna diredam, hitam matte; kulit tetap hidup.
        Look moody = new Look("moody", "MOODY", 0.25f);
        moody.exposure = -0.15;
        moody.warm = -0.15;
        moody.sat = 0.68;
        moody.bands = new double[][]{
                {55, 35, 1.25, 0, 1.0},
                {140, 50, 0.60, 20, 0.85},
                {255, 50, 0.90, -10, 0.90},
        };
        moody.mid = 0.41;
        moody.slope = 0.16;
        moody.eMax = 4.2;
        moody.eMin = 6.5;
        moody.white = 0.92;
        moody.shadowTint = new double[]{-0.015, 0.0, 0.025};
        moody.highTint = new double[]{0.0, 0.004, 0.008};
        moody.fadeBlack = 0.07;
        moody.fadeWhite = 0.92;

        CAMERA = new Look[]{klasik, sinema, teal, hangat, moody};
    }

    private Looks() {
    }

    static Look find(String id) {
        for (Look l : CAMERA) {
            if (l.id.equals(id)) return l;
        }
        return null;
    }

    // ===================================================================================== LUT

    /**
     * Membuat LUT 3D (N^3, RGB dikemas 0xRRGGBB, merah paling cepat).
     *
     * @param logInput true = input LOG LogCam, false = video/foto normal.
     */
    static int[] build(Look look, boolean logInput) {
        int[] out = new int[N * N * N];
        double[] rgb = new double[3];
        int i = 0;
        for (int b = 0; b < N; b++) {
            for (int g = 0; g < N; g++) {
                for (int r = 0; r < N; r++) {
                    rgb[0] = r / (double) (N - 1);
                    rgb[1] = g / (double) (N - 1);
                    rgb[2] = b / (double) (N - 1);
                    render(look, logInput, rgb);
                    out[i++] = (q(rgb[0]) << 16) | (q(rgb[1]) << 8) | q(rgb[2]);
                }
            }
        }
        return out;
    }

    private static int q(double v) {
        int x = (int) Math.round(v * 255.0);
        return x < 0 ? 0 : (x > 255 ? 255 : x);
    }

    /** Ubah satu warna input menjadi warna hasil look (in-place, 0..1). */
    static void render(Look L, boolean logInput, double[] c) {
        // 1. Input -> linear adegan (abu-abu 18% = 0.18, putih/klip sensor ~2.8)
        for (int k = 0; k < 3; k++) c[k] = logInput ? Math.max(0.0, LogCurve.decodeScene(c[k])) : expand709(c[k]);

        // 2. Eksposur + white balance (luminans tetap)
        double gain = Math.pow(2.0, L.exposure);
        double wr = 1.0 + 0.10 * L.warm + 0.02 * L.tint;
        double wg = 1.0 - 0.04 * L.tint;
        double wb = 1.0 - 0.10 * L.warm + 0.02 * L.tint;
        double norm = 0.2126 * wr + 0.7152 * wg + 0.0722 * wb;
        c[0] *= gain * wr / norm;
        c[1] *= gain * wg / norm;
        c[2] *= gain * wb / norm;

        // 3. Saturasi & warna per-hue di OKLCh
        colorAdjust(L, c);

        // 4. Kurva film per-channel
        for (int k = 0; k < 3; k++) c[k] = tone(L, c[k]);

        // 5. Split tone (bayangan / highlight)
        double y = 0.2126 * c[0] + 0.7152 * c[1] + 0.0722 * c[2];
        double ws = 1.0 - smooth(0.0, 0.6, y);
        double wh = smooth(0.4, 1.0, y);
        for (int k = 0; k < 3; k++) c[k] += L.shadowTint[k] * ws + L.highTint[k] * wh;

        // 6. Fade / matte
        for (int k = 0; k < 3; k++) {
            double v = L.fadeBlack + c[k] * (L.fadeWhite - L.fadeBlack);
            c[k] = v < 0 ? 0 : (v > 1 ? 1 : v);
        }
    }

    /** Video normal (sRGB) -> linear adegan; highlight dilebarkan supaya setara rentang LOG. */
    static double expand709(double v) {
        double lin = v <= 0.04045 ? v / 12.92 : Math.pow((v + 0.055) / 1.055, 2.4);
        // f(0.18) = 0.18, f(1) = 2.83
        double c = 0.6906;
        double a = 1.0 - 0.18 * c;
        return a * lin / (1.0 - c * Math.min(lin, 1.0) * 0.999);
    }

    /** Kurva film: nilai linear adegan -> nilai tampilan, dengan toe dan shoulder lembut. */
    static double tone(Look L, double x) {
        double e = Math.log(Math.max(x, 1e-7) / 0.18) / Math.log(2.0);
        if (e >= 0) {
            double span = L.white - L.mid;
            double p = Math.max(1.0, L.slope * L.eMax / span);
            double u = Math.min(1.0, e / L.eMax);
            return L.mid + span * (1.0 - Math.pow(1.0 - u, p));
        } else {
            double span = L.mid - L.black;
            double qq = Math.max(1.0, L.slope * L.eMin / span);
            double u = Math.min(1.0, -e / L.eMin);
            return L.mid - span * (1.0 - Math.pow(1.0 - u, qq));
        }
    }

    private static double smooth(double a, double b, double x) {
        double t = Math.max(0.0, Math.min(1.0, (x - a) / (b - a)));
        return t * t * (3.0 - 2.0 * t);
    }

    // ===================================================================================== OKLab

    private static void colorAdjust(Look L, double[] c) {
        double r = Math.max(0.0, c[0]);
        double g = Math.max(0.0, c[1]);
        double b = Math.max(0.0, c[2]);
        double l = Math.cbrt(0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b);
        double m = Math.cbrt(0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b);
        double s = Math.cbrt(0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b);
        double lab = 0.2104542553 * l + 0.7936177850 * m - 0.0040720468 * s;
        double la = 1.9779984951 * l - 2.4285922050 * m + 0.4505937099 * s;
        double lb = 0.0259040371 * l + 0.7827717662 * m - 0.8086757660 * s;

        double chroma = Math.hypot(la, lb);
        double hue = Math.toDegrees(Math.atan2(lb, la));
        if (hue < 0) hue += 360.0;

        double satMul = L.sat;
        double hueShift = 0;
        double light = 1.0;
        // Warna yang hampir abu-abu tidak diwarnai (abu-abu tetap netral).
        double chromaW = smooth(0.0, 0.06, chroma);
        for (double[] band : L.bands) {
            double dh = hue - band[0];
            while (dh > 180) dh -= 360;
            while (dh < -180) dh += 360;
            double w = Math.exp(-(dh / band[1]) * (dh / band[1])) * chromaW;
            satMul *= 1.0 + (band[2] - 1.0) * w;
            hueShift += band[3] * w;
            light *= 1.0 + (band[4] - 1.0) * w;
        }
        double nh = Math.toRadians(hue + hueShift);
        double nc = chroma * satMul;
        double nl = lab * light;
        la = nc * Math.cos(nh);
        lb = nc * Math.sin(nh);

        double l2 = nl + 0.3963377774 * la + 0.2158037573 * lb;
        double m2 = nl - 0.1055613458 * la - 0.0638541728 * lb;
        double s2 = nl - 0.0894841775 * la - 1.2914855480 * lb;
        l2 = l2 * l2 * l2;
        m2 = m2 * m2 * m2;
        s2 = s2 * s2 * s2;
        c[0] = Math.max(0.0, 4.0767416621 * l2 - 3.3077115913 * m2 + 0.2309699292 * s2);
        c[1] = Math.max(0.0, -1.2684380046 * l2 + 2.6097574011 * m2 - 0.3413193965 * s2);
        c[2] = Math.max(0.0, -0.0041960863 * l2 - 0.7034186147 * m2 + 1.7076147010 * s2);
    }
}
