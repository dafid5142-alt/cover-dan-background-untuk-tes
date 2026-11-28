package com.logcam.lite;

/**
 * LUT grading bawaan LogCam. Semua LUT dihitung dari rumus di sini (tidak ada file aset),
 * jadi aplikasi tetap kecil. Kode yang sama dipakai untuk:
 *  - LUT real-time di GPU (preview + video),
 *  - LUT foto di CPU,
 *  - file .cube di folder LUT/ (untuk aplikasi edit).
 *
 * Urutan proses mengikuti urutan node grading yang umum dipakai colorist:
 *   input (LOG LogCam atau video normal) -> linear adegan -> eksposur & white balance
 *   -> warna di OKLCh: saturasi (kulit dilindungi), koreksi per-hue, hue kulit dirapatkan ke skin line,
 *      density (warna pekat dibuat lebih gelap seperti film, bukan neon)
 *   -> kurva film per-channel (toe & shoulder lembut)
 *   -> highlight & bayangan dinetralkan -> split-tone (kulit dilindungi) -> fade / matte.
 */
final class Looks {

    /** Ukuran LUT 3D (33x33x33). */
    static final int N = 33;

    /** Hue kulit manusia di OKLCh (skin line vectorscope), sama untuk semua warna kulit. */
    private static final double SKIN_HUE = 52.0;

    /** Kontras acuan (NATURAL); look yang lebih kontras saturasinya dikoreksi. */
    private static final double REF_SLOPE = 0.165;

    static final class Look {
        final String id;
        final String name;
        final float vignette;

        double exposure;          // stop
        double warm;              // + hangat / - dingin
        double tint;              // + magenta / - hijau
        double sat = 1.0;         // saturasi global
        double[][] bands = {};    // {hue derajat, lebar, kali saturasi, geser hue, kali terang}
        double skinGuard;         // 0..1 kulit dilindungi dari saturasi global & split-tone
        double skinPull;          // 0..1 hue kulit dirapatkan ke skin line (kulit rata & sehat)
        double density;           // warna pekat jadi lebih gelap (film), 0 = mati

        double mid = 0.46;        // abu-abu 18% -> nilai tampilan
        double black = 0.0;
        double white = 1.0;
        double slope = 0.17;      // kontras di sekitar abu-abu (per stop)
        double eMax = 4.0;        // berapa stop di atas abu-abu sampai menyentuh putih
        double eMin = 7.0;        // berapa stop di bawah abu-abu sampai menyentuh hitam

        double hiDesat;           // highlight dinetralkan (0..1)
        double shDesat;           // bayangan pekat dinetralkan, sekaligus meredam noise warna HP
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

    /** LUT grading yang tampil di kamera. */
    static final Look[] CAMERA;

    static {
        NATURAL.slope = REF_SLOPE;
        NATURAL.eMax = 3.6;
        NATURAL.eMin = 7.5;
        NATURAL.hiDesat = 0.15;

        VIVID.slope = 0.19;
        VIVID.sat = 1.12;
        VIVID.skinGuard = 0.5;
        VIVID.density = 0.10;
        VIVID.eMax = 3.6;
        VIVID.eMin = 6.5;
        VIVID.hiDesat = 0.15;

        // KLASIK - warna kamera rangefinder Jerman: hitam pekat, warna padat tapi natural,
        // kulit hangat, hijau sedikit diredam ke zaitun, highlight lembut.
        Look klasik = new Look("klasik", "KLASIK", 0.28f);
        klasik.warm = 0.06;
        klasik.skinGuard = 0.3;
        klasik.skinPull = 0.25;
        klasik.density = 0.10;
        klasik.bands = new double[][]{
                {28, 22, 1.04, 0, 0.97},   // merah lebih pekat
                {135, 40, 0.82, -6, 0.97}, // hijau diredam, sedikit ke zaitun
                {255, 40, 0.92, -3, 0.94}, // biru lebih dalam
        };
        klasik.mid = 0.45;
        klasik.slope = 0.18;
        klasik.eMax = 3.8;
        klasik.eMin = 7.0;
        klasik.white = 0.985;
        klasik.hiDesat = 0.25;
        klasik.shDesat = 0.25;
        klasik.highTint = new double[]{0.008, 0.003, -0.010};
        klasik.fadeBlack = 0.01;

        // SINEMA - print film bioskop (gaya Kodak 2383): hitam pekat, highlight netral, kontras print,
        // hijau condong kuning, langit condong cyan, kulit hangat dengan density.
        Look sinema = new Look("sinema", "SINEMA", 0.22f);
        sinema.exposure = -0.05;
        sinema.warm = 0.06;
        sinema.sat = 0.95;
        sinema.skinGuard = 0.5;
        sinema.skinPull = 0.3;
        sinema.density = 0.14;
        sinema.bands = new double[][]{
                {52, 25, 1.05, 0, 1.0},
                {110, 25, 0.88, -6, 0.98},
                {145, 40, 0.75, -12, 0.92},
                {195, 35, 1.0, 5, 0.95},
                {255, 40, 0.88, -12, 0.90},
        };
        sinema.mid = 0.43;
        sinema.slope = 0.21;
        sinema.eMax = 3.7;
        sinema.eMin = 6.4;
        sinema.white = 0.965;
        sinema.hiDesat = 0.35;
        sinema.shDesat = 0.2;
        sinema.shadowTint = new double[]{-0.018, 0.004, 0.016};
        sinema.highTint = new double[]{0.004, 0.002, -0.004};
        sinema.fadeBlack = 0.012;

        // TEDUH - film sinema gaya Eterna: gradasi datar, warna kalem, bayangan sedikit cyan.
        Look teduh = new Look("teduh", "TEDUH", 0.15f);
        teduh.warm = -0.03;
        teduh.tint = -0.02;
        teduh.sat = 0.76;
        teduh.skinGuard = 0.6;
        teduh.skinPull = 0.2;
        teduh.density = 0.08;
        teduh.bands = new double[][]{
                {25, 25, 0.88, 4, 1.0},
                {52, 25, 1.04, 0, 1.0},
                {140, 45, 0.80, 10, 0.95},
                {250, 40, 0.85, -6, 0.95},
        };
        teduh.mid = 0.45;
        teduh.slope = 0.15;
        teduh.eMax = 3.9;
        teduh.eMin = 7.5;
        teduh.white = 0.96;
        teduh.hiDesat = 0.3;
        teduh.shDesat = 0.2;
        teduh.shadowTint = new double[]{-0.012, 0.006, 0.010};
        teduh.highTint = new double[]{0.004, 0.003, -0.002};
        teduh.fadeBlack = 0.035;
        teduh.fadeWhite = 0.975;

        // TEAL - teal & oranye ala film laga: subjek hangat, latar & bayangan teal, kulit dilindungi.
        Look teal = new Look("teal", "TEAL", 0.18f);
        teal.sat = 0.95;
        teal.skinGuard = 0.8;
        teal.skinPull = 0.35;
        teal.density = 0.12;
        teal.bands = new double[][]{
                {28, 22, 1.05, 8, 1.0},
                {55, 35, 1.0, 0, 1.02},
                {100, 30, 0.80, -15, 1.0},
                {140, 50, 0.55, 45, 0.88},
                {200, 40, 1.15, 8, 0.95},
                {260, 40, 1.05, -30, 0.92},
                {320, 40, 0.60, 0, 1.0},
        };
        teal.mid = 0.43;
        teal.slope = 0.19;
        teal.eMax = 3.8;
        teal.eMin = 6.8;
        teal.white = 0.97;
        teal.hiDesat = 0.2;
        teal.shDesat = 0.15;
        teal.shadowTint = new double[]{-0.040, 0.010, 0.032};
        teal.highTint = new double[]{0.026, 0.010, -0.026};
        teal.fadeBlack = 0.02;

        // HANGAT - film negatif potret gaya Portra: kontras lembut, kulit hangat & creamy,
        // merah terkendali, biru lembut, highlight pastel.
        Look hangat = new Look("hangat", "HANGAT", 0.12f);
        hangat.exposure = 0.12;
        hangat.warm = 0.22;
        hangat.tint = 0.04;
        hangat.sat = 0.9;
        hangat.skinGuard = 0.6;
        hangat.skinPull = 0.3;
        hangat.density = 0.06;
        hangat.bands = new double[][]{
                {25, 22, 0.92, 6, 1.0},
                {52, 30, 1.06, 0, 1.03},
                {135, 45, 0.78, -10, 1.0},
                {250, 45, 0.80, -8, 1.04},
        };
        hangat.mid = 0.48;
        hangat.slope = 0.15;
        hangat.eMax = 3.9;
        hangat.eMin = 7.5;
        hangat.white = 0.975;
        hangat.hiDesat = 0.4;
        hangat.shDesat = 0.15;
        hangat.shadowTint = new double[]{-0.006, 0.006, 0.006};
        hangat.highTint = new double[]{0.018, 0.010, -0.012};
        hangat.fadeBlack = 0.05;
        hangat.fadeWhite = 0.965;

        // CERAH - gaya drama Korea: terang, kontras rendah, lembut, warna pastel, kulit cerah & bersih.
        Look cerah = new Look("cerah", "CERAH", 0f);
        cerah.exposure = 0.25;
        cerah.warm = 0.02;
        cerah.tint = 0.03;
        cerah.sat = 0.88;
        cerah.skinGuard = 0.7;
        cerah.skinPull = 0.35;
        cerah.density = 0.05;
        cerah.bands = new double[][]{
                {25, 22, 0.95, 0, 1.02},
                {52, 28, 0.96, -3, 1.05},
                {135, 45, 0.85, 8, 1.03},
                {245, 45, 0.85, -5, 1.06},
        };
        cerah.mid = 0.52;
        cerah.slope = 0.135;
        cerah.eMax = 4.0;
        cerah.eMin = 7.0;
        cerah.white = 0.98;
        cerah.hiDesat = 0.3;
        cerah.shDesat = 0.15;
        cerah.shadowTint = new double[]{0.0, 0.004, 0.010};
        cerah.highTint = new double[]{0.004, 0.003, 0.002};
        cerah.fadeBlack = 0.045;
        cerah.fadeWhite = 0.985;

        // MALAM - film tungsten gaya Cinestill 800T: keseimbangan dingin, bayangan teal-biru,
        // lampu tetap bersinar hangat, merah neon menyala.
        Look malam = new Look("malam", "MALAM", 0.25f);
        malam.warm = -0.22;
        malam.tint = 0.02;
        malam.sat = 1.0;
        malam.skinGuard = 0.6;
        malam.skinPull = 0.35;
        malam.density = 0.10;
        malam.bands = new double[][]{
                {22, 18, 1.12, 0, 1.0},
                {55, 30, 1.0, -4, 1.02},
                {140, 45, 0.80, 25, 0.90},
                {195, 35, 1.12, 0, 1.0},
                {255, 40, 1.05, -10, 0.92},
        };
        malam.mid = 0.42;
        malam.slope = 0.19;
        malam.eMax = 3.8;
        malam.eMin = 6.6;
        malam.white = 0.97;
        malam.hiDesat = 0.1;
        malam.shDesat = 0.3;
        malam.shadowTint = new double[]{-0.030, 0.012, 0.036};
        malam.highTint = new double[]{0.030, 0.010, -0.020};
        malam.fadeBlack = 0.02;

        // MOODY - dingin, warna diredam, hitam matte; kulit tetap hidup.
        Look moody = new Look("moody", "MOODY", 0.25f);
        moody.exposure = -0.12;
        moody.warm = -0.12;
        moody.sat = 0.66;
        moody.skinGuard = 0.7;
        moody.skinPull = 0.3;
        moody.density = 0.10;
        moody.bands = new double[][]{
                {52, 30, 1.10, 0, 1.0},
                {140, 50, 0.60, 20, 0.85},
                {255, 50, 0.90, -10, 0.88},
        };
        moody.mid = 0.41;
        moody.slope = 0.16;
        moody.eMax = 3.9;
        moody.eMin = 6.5;
        moody.white = 0.94;
        moody.hiDesat = 0.3;
        moody.shDesat = 0.4;
        moody.shadowTint = new double[]{-0.015, 0.0, 0.022};
        moody.highTint = new double[]{0.0, 0.004, 0.008};
        moody.fadeBlack = 0.065;
        moody.fadeWhite = 0.95;

        CAMERA = new Look[]{klasik, sinema, teduh, teal, hangat, cerah, malam, moody};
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
        // 1. Input -> linear adegan (abu-abu 18% = 0.18)
        for (int k = 0; k < 3; k++) c[k] = logInput ? Math.max(0.0, LogCurve.decode(c[k])) : expand709(c[k]);

        // 2. Eksposur + white balance (luminans tetap)
        double gain = Math.pow(2.0, L.exposure);
        double wr = 1.0 + 0.10 * L.warm + 0.02 * L.tint;
        double wg = 1.0 - 0.04 * L.tint;
        double wb = 1.0 - 0.10 * L.warm + 0.02 * L.tint;
        double norm = 0.2126 * wr + 0.7152 * wg + 0.0722 * wb;
        c[0] *= gain * wr / norm;
        c[1] *= gain * wg / norm;
        c[2] *= gain * wb / norm;

        // 3. Warna di OKLCh (saturasi, per-hue, kulit, density)
        double skin = colorAdjust(L, c);

        // 4. Kurva film per-channel
        for (int k = 0; k < 3; k++) c[k] = tone(L, c[k]);

        // 5. Highlight netral & bayangan bersih
        double y = 0.2126 * c[0] + 0.7152 * c[1] + 0.0722 * c[2];
        double d = L.hiDesat * smooth(0.62, 1.0, y) + L.shDesat * (1.0 - smooth(0.02, 0.20, y));
        if (d > 0) {
            d = Math.min(1.0, d);
            for (int k = 0; k < 3; k++) c[k] = y + (c[k] - y) * (1.0 - d);
        }

        // 6. Split tone (bayangan / highlight), kulit dilindungi
        double ws = 1.0 - smooth(0.0, 0.6, y);
        double wh = smooth(0.4, 1.0, y);
        double guard = 1.0 - L.skinGuard * skin;
        for (int k = 0; k < 3; k++) c[k] += (L.shadowTint[k] * ws + L.highTint[k] * wh) * guard;

        // 7. Fade / matte
        for (int k = 0; k < 3; k++) {
            double v = L.fadeBlack + c[k] * (L.fadeWhite - L.fadeBlack);
            c[k] = v < 0 ? 0 : (v > 1 ? 1 : v);
        }
    }

    /** Putih video normal = linear adegan 2.0 (~3.5 stop di atas abu-abu 18%, setara batas sensor). */
    private static final double WHITE_709 = 2.0;
    private static final double EXP_C = (WHITE_709 - 1.0) / (WHITE_709 - 0.18);
    private static final double EXP_A = 1.0 - 0.18 * EXP_C;

    /** Video normal (sRGB) -> linear adegan; highlight dilebarkan supaya setara rentang LOG. */
    static double expand709(double v) {
        double lin = v <= 0.04045 ? v / 12.92 : Math.pow((v + 0.055) / 1.055, 2.4);
        // f(0.18) = 0.18, f(1) = WHITE_709
        return EXP_A * lin / (1.0 - EXP_C * Math.min(lin, 1.0) * 0.999);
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

    private static double wrap(double dh) {
        while (dh > 180) dh -= 360;
        while (dh < -180) dh += 360;
        return dh;
    }

    // ===================================================================================== OKLab

    /** Mengubah warna di OKLCh (in-place, linear). Mengembalikan bobot kulit 0..1. */
    private static double colorAdjust(Look L, double[] c) {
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
        // Saturasi relatif terang (C/L): sama untuk warna yang sama di eksposur berbeda.
        double satur = chroma / Math.max(lab, 0.04);
        double hue = Math.toDegrees(Math.atan2(lb, la));
        if (hue < 0) hue += 360.0;

        // Warna yang hampir abu-abu tidak diwarnai (abu-abu tetap netral).
        double chromaW = smooth(0.0, 0.08, satur);

        // Bobot kulit: hue dekat skin line, saturasi sedang.
        double dhs = wrap(hue - SKIN_HUE);
        double skinBand = Math.exp(-(dhs / 26.0) * (dhs / 26.0));
        double skin = skinBand * smooth(0.02, 0.06, satur) * (1.0 - smooth(0.18, 0.28, satur));

        // Kontras per-channel ikut menaikkan saturasi; diredam supaya look kontras tidak jadi "norak".
        double satMul = Math.min(1.0, Math.pow(REF_SLOPE / L.slope, 0.65))
                * (1.0 + (L.sat - 1.0) * (1.0 - L.skinGuard * skin));
        // Rapatkan hue kulit ke skin line.
        double hueShift = -L.skinPull * dhs * Math.exp(-(dhs / 32.0) * (dhs / 32.0))
                * smooth(0.02, 0.06, satur) * (1.0 - smooth(0.18, 0.28, satur));
        double light = 1.0;
        for (double[] band : L.bands) {
            double dh = wrap(hue - band[0]);
            double w = Math.exp(-(dh / band[1]) * (dh / band[1])) * chromaW;
            satMul *= 1.0 + (band[2] - 1.0) * w;
            hueShift += band[3] * w;
            light *= 1.0 + (band[4] - 1.0) * w;
        }
        double nh = Math.toRadians(hue + hueShift);
        double nc = chroma * satMul;
        double nl = lab * light;
        // Density: warna pekat dibuat lebih gelap (subtractive), bukan makin terang seperti neon.
        // Kulit hanya diberi sedikit density supaya kulit gelap tidak "tenggelam".
        if (L.density > 0) {
            nl *= 1.0 - L.density * (1.0 - 0.7 * skin) * smooth(0.0, 0.45, nc / Math.max(nl, 0.04));
        }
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
        return skin;
    }
}
