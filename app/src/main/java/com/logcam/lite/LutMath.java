package com.logcam.lite;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.Locale;

/** Matematika LUT tanpa ketergantungan Android: terapkan LUT ke piksel, baca file .cube. */
final class LutMath {

    static final int N = Looks.N;

    private static final int[] IDX = new int[256];
    private static final float[] FRAC = new float[256];

    static {
        for (int v = 0; v < 256; v++) {
            float t = v * (N - 1) / 255f;
            int i = (int) t;
            if (i > N - 2) i = N - 2;
            IDX[v] = i;
            FRAC[v] = t - i;
        }
    }

    private LutMath() {
    }

    /**
     * Terapkan LUT (+vignette) ke sebagian baris gambar ARGB, in-place.
     * Rumus vignette sama persis dengan shader GPU supaya foto = preview.
     *
     * @param px   piksel; baris y0 dimulai di indeks off, lebar w
     * @param h    tinggi gambar penuh (untuk posisi vignette)
     */
    static void apply(int[] px, int off, int w, int y0, int rows, int h, int[] lut, float vignette) {
        float maxDim = Math.max(w, h);
        float sx = w / maxDim;
        float sy = h / maxDim;
        for (int yy = 0; yy < rows; yy++) {
            float py = ((y0 + yy + 0.5f) / h * 2f - 1f) * sy;
            float py2 = py * py;
            int base = off + yy * w;
            for (int x = 0; x < w; x++) {
                int p = px[base + x];
                int out = lookup(lut, (p >> 16) & 0xFF, (p >> 8) & 0xFF, p & 0xFF);
                if (vignette > 0f) {
                    float pxv = ((x + 0.5f) / w * 2f - 1f) * sx;
                    float v = 1f - vignette * smooth(0.35f, 1.25f, pxv * pxv + py2);
                    out = scale(out, v);
                }
                px[base + x] = 0xFF000000 | out;
            }
        }
    }

    /** Interpolasi trilinear LUT N^3 (dikemas 0xRRGGBB, merah paling cepat). */
    static int lookup(int[] lut, int r, int g, int b) {
        int ri = IDX[r];
        int gi = IDX[g];
        int bi = IDX[b];
        float fr = FRAC[r];
        float fg = FRAC[g];
        float fb = FRAC[b];
        int i000 = (bi * N + gi) * N + ri;
        int c000 = lut[i000];
        int c100 = lut[i000 + 1];
        int c010 = lut[i000 + N];
        int c110 = lut[i000 + N + 1];
        int c001 = lut[i000 + N * N];
        int c101 = lut[i000 + N * N + 1];
        int c011 = lut[i000 + N * N + N];
        int c111 = lut[i000 + N * N + N + 1];
        int ro = chan(c000, c100, c010, c110, c001, c101, c011, c111, 16, fr, fg, fb);
        int go = chan(c000, c100, c010, c110, c001, c101, c011, c111, 8, fr, fg, fb);
        int bo = chan(c000, c100, c010, c110, c001, c101, c011, c111, 0, fr, fg, fb);
        return (ro << 16) | (go << 8) | bo;
    }

    private static int chan(int c000, int c100, int c010, int c110, int c001, int c101, int c011, int c111,
                            int sh, float fr, float fg, float fb) {
        float a = (c000 >> sh) & 0xFF;
        float x00 = a + (((c100 >> sh) & 0xFF) - a) * fr;
        a = (c010 >> sh) & 0xFF;
        float x10 = a + (((c110 >> sh) & 0xFF) - a) * fr;
        a = (c001 >> sh) & 0xFF;
        float x01 = a + (((c101 >> sh) & 0xFF) - a) * fr;
        a = (c011 >> sh) & 0xFF;
        float x11 = a + (((c111 >> sh) & 0xFF) - a) * fr;
        float y0 = x00 + (x10 - x00) * fg;
        float y1 = x01 + (x11 - x01) * fg;
        int v = (int) (y0 + (y1 - y0) * fb + 0.5f);
        return v < 0 ? 0 : (v > 255 ? 255 : v);
    }

    private static int scale(int rgb, float v) {
        int r = (int) (((rgb >> 16) & 0xFF) * v + 0.5f);
        int g = (int) (((rgb >> 8) & 0xFF) * v + 0.5f);
        int b = (int) ((rgb & 0xFF) * v + 0.5f);
        return (r << 16) | (g << 8) | b;
    }

    /**
     * Campur LUT dengan LUT identitas: k = 0 gambar asli, k = 1 LUT penuh. Karena identitas linear,
     * hasil interpolasinya sama persis dengan mencampur gambar per piksel.
     */
    static int[] mix(int[] lut, float k) {
        int[] out = new int[lut.length];
        float step = 255f / (N - 1);
        int i = 0;
        for (int b = 0; b < N; b++) {
            float ib = b * step;
            for (int g = 0; g < N; g++) {
                float ig = g * step;
                for (int r = 0; r < N; r++, i++) {
                    float ir = r * step;
                    int v = lut[i];
                    int nr = Math.round(ir + (((v >> 16) & 0xFF) - ir) * k);
                    int ng = Math.round(ig + (((v >> 8) & 0xFF) - ig) * k);
                    int nb = Math.round(ib + ((v & 0xFF) - ib) * k);
                    out[i] = (nr << 16) | (ng << 8) | nb;
                }
            }
        }
        return out;
    }

    static float smooth(float a, float b, float x) {
        float t = (x - a) / (b - a);
        t = t < 0f ? 0f : (t > 1f ? 1f : t);
        return t * t * (3f - 2f * t);
    }

    // ===================================================================================== .cube

    /** Baca file .cube (3D atau 1D) lalu sampel ulang ke LUT N^3 LogCam. */
    static int[] parseCube(InputStream in) throws IOException {
        BufferedReader br = new BufferedReader(new InputStreamReader(in, "UTF-8"));
        int size3 = 0;
        int size1 = 0;
        float[] dmin = {0f, 0f, 0f};
        float[] dmax = {1f, 1f, 1f};
        float[] data = null;
        int count = 0;
        String line;
        int lines = 0;
        while ((line = br.readLine()) != null) {
            if (++lines > 400_000) throw new IOException("file terlalu besar");
            line = line.trim();
            if (line.isEmpty() || line.charAt(0) == '#') continue;
            char c0 = line.charAt(0);
            if (Character.isLetter(c0)) {
                String[] t = line.split("\\s+");
                String key = t[0].toUpperCase(Locale.US);
                if (key.equals("LUT_3D_SIZE") && t.length > 1) {
                    size3 = Integer.parseInt(t[1]);
                    if (size3 < 2 || size3 > 129) throw new IOException("ukuran LUT tidak didukung");
                    data = new float[size3 * size3 * size3 * 3];
                } else if (key.equals("LUT_1D_SIZE") && t.length > 1) {
                    size1 = Integer.parseInt(t[1]);
                    if (size1 < 2 || size1 > 65536) throw new IOException("ukuran LUT tidak didukung");
                    data = new float[size1 * 3];
                } else if (key.equals("DOMAIN_MIN") && t.length > 3) {
                    for (int k = 0; k < 3; k++) dmin[k] = Float.parseFloat(t[k + 1]);
                } else if (key.equals("DOMAIN_MAX") && t.length > 3) {
                    for (int k = 0; k < 3; k++) dmax[k] = Float.parseFloat(t[k + 1]);
                } else if ((key.equals("LUT_3D_INPUT_RANGE") || key.equals("LUT_1D_INPUT_RANGE")) && t.length > 2) {
                    float a = Float.parseFloat(t[1]);
                    float b = Float.parseFloat(t[2]);
                    for (int k = 0; k < 3; k++) {
                        dmin[k] = a;
                        dmax[k] = b;
                    }
                }
                continue; // TITLE dan kata kunci lain diabaikan
            }
            if (data == null) continue;
            String[] t = line.split("\\s+");
            if (t.length < 3) continue;
            if (count + 3 > data.length) break;
            data[count++] = Float.parseFloat(t[0]);
            data[count++] = Float.parseFloat(t[1]);
            data[count++] = Float.parseFloat(t[2]);
        }
        if (data == null || count < data.length) throw new IOException("isi LUT tidak lengkap");

        int[] out = new int[N * N * N];
        float[] cIn = new float[3];
        int i = 0;
        for (int b = 0; b < N; b++) {
            for (int g = 0; g < N; g++) {
                for (int r = 0; r < N; r++) {
                    cIn[0] = r / (float) (N - 1);
                    cIn[1] = g / (float) (N - 1);
                    cIn[2] = b / (float) (N - 1);
                    for (int k = 0; k < 3; k++) {
                        float span = dmax[k] - dmin[k];
                        float u = span != 0f ? (cIn[k] - dmin[k]) / span : cIn[k];
                        cIn[k] = u < 0f ? 0f : (u > 1f ? 1f : u);
                    }
                    float ro;
                    float go;
                    float bo;
                    if (size3 > 0) {
                        float[] o = sample3(data, size3, cIn[0], cIn[1], cIn[2]);
                        ro = o[0];
                        go = o[1];
                        bo = o[2];
                    } else {
                        ro = sample1(data, size1, cIn[0], 0);
                        go = sample1(data, size1, cIn[1], 1);
                        bo = sample1(data, size1, cIn[2], 2);
                    }
                    out[i++] = (q(ro) << 16) | (q(go) << 8) | q(bo);
                }
            }
        }
        return out;
    }

    private static int q(float v) {
        int x = Math.round(v * 255f);
        return x < 0 ? 0 : (x > 255 ? 255 : x);
    }

    private static float sample1(float[] d, int n, float u, int ch) {
        float t = u * (n - 1);
        int i = Math.min((int) t, n - 2);
        float f = t - i;
        float a = d[i * 3 + ch];
        return a + (d[(i + 1) * 3 + ch] - a) * f;
    }

    private static float[] sample3(float[] d, int n, float r, float g, float b) {
        float tr = r * (n - 1);
        float tg = g * (n - 1);
        float tb = b * (n - 1);
        int ri = Math.min((int) tr, n - 2);
        int gi = Math.min((int) tg, n - 2);
        int bi = Math.min((int) tb, n - 2);
        float fr = tr - ri;
        float fg = tg - gi;
        float fb = tb - bi;
        float[] o = new float[3];
        for (int ch = 0; ch < 3; ch++) {
            float c000 = d[(((bi) * n + gi) * n + ri) * 3 + ch];
            float c100 = d[(((bi) * n + gi) * n + ri + 1) * 3 + ch];
            float c010 = d[(((bi) * n + gi + 1) * n + ri) * 3 + ch];
            float c110 = d[(((bi) * n + gi + 1) * n + ri + 1) * 3 + ch];
            float c001 = d[(((bi + 1) * n + gi) * n + ri) * 3 + ch];
            float c101 = d[(((bi + 1) * n + gi) * n + ri + 1) * 3 + ch];
            float c011 = d[(((bi + 1) * n + gi + 1) * n + ri) * 3 + ch];
            float c111 = d[(((bi + 1) * n + gi + 1) * n + ri + 1) * 3 + ch];
            float x00 = c000 + (c100 - c000) * fr;
            float x10 = c010 + (c110 - c010) * fr;
            float x01 = c001 + (c101 - c001) * fr;
            float x11 = c011 + (c111 - c011) * fr;
            float y0 = x00 + (x10 - x00) * fg;
            float y1 = x01 + (x11 - x01) * fg;
            o[ch] = y0 + (y1 - y0) * fb;
        }
        return o;
    }
}
