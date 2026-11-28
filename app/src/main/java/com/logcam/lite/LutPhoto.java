package com.logcam.lite;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/** Menerapkan LUT grading ke foto JPEG resolusi penuh (CPU, multi-thread), EXIF asli dipertahankan. */
final class LutPhoto {

    private LutPhoto() {
    }

    /** @return JPEG baru, atau null kalau gagal (misal memori tidak cukup). */
    static byte[] process(byte[] jpeg, final int[] lut, final float vignette) {
        Bitmap bmp = null;
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inMutable = true;
            o.inPreferredConfig = Bitmap.Config.ARGB_8888;
            bmp = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.length, o);
            if (bmp == null) return null;
            final int w = bmp.getWidth();
            final int h = bmp.getHeight();
            int strip = Math.max(16, Math.min(h, 1_500_000 / Math.max(1, w)));
            final int[] buf = new int[w * strip];
            int threads = Math.max(1, Math.min(4, Runtime.getRuntime().availableProcessors()));
            ExecutorService pool = threads > 1 ? Executors.newFixedThreadPool(threads) : null;
            try {
                for (int y = 0; y < h; y += strip) {
                    final int rows = Math.min(strip, h - y);
                    bmp.getPixels(buf, 0, w, 0, y, w, rows);
                    if (pool == null) {
                        LutMath.apply(buf, 0, w, y, rows, h, lut, vignette);
                    } else {
                        // Pembagian baris ke beberapa inti CPU; bitmap hanya disentuh thread ini.
                        int per = (rows + threads - 1) / threads;
                        List<Future<?>> jobs = new ArrayList<>();
                        for (int r0 = 0; r0 < rows; r0 += per) {
                            final int start = r0;
                            final int count = Math.min(per, rows - r0);
                            final int y0 = y + r0;
                            jobs.add(pool.submit(() -> LutMath.apply(buf, start * w, w, y0, count, h, lut, vignette)));
                        }
                        for (Future<?> f : jobs) f.get();
                    }
                    bmp.setPixels(buf, 0, w, 0, y, w, rows);
                }
            } finally {
                if (pool != null) pool.shutdown();
            }
            ByteArrayOutputStream bos = new ByteArrayOutputStream(jpeg.length + 256 * 1024);
            if (!bmp.compress(Bitmap.CompressFormat.JPEG, 95, bos)) return null;
            return spliceExif(jpeg, bos.toByteArray());
        } catch (Exception | OutOfMemoryError e) {
            return null;
        } finally {
            if (bmp != null) bmp.recycle();
        }
    }

    /** Salin blok EXIF (APP1) dari JPEG kamera ke JPEG baru supaya orientasi & info kamera tetap ada. */
    static byte[] spliceExif(byte[] orig, byte[] enc) {
        int[] seg = findExif(orig);
        if (seg == null || enc.length < 4 || (enc[0] & 0xFF) != 0xFF || (enc[1] & 0xFF) != 0xD8) return enc;
        int p = 2;
        // Buang APP0 (JFIF) dan APP1 lama dari JPEG baru.
        while (p + 4 <= enc.length && (enc[p] & 0xFF) == 0xFF) {
            int marker = enc[p + 1] & 0xFF;
            if (marker != 0xE0 && marker != 0xE1) break;
            int len = ((enc[p + 2] & 0xFF) << 8) | (enc[p + 3] & 0xFF);
            p += 2 + len;
        }
        if (p > enc.length) return enc;
        byte[] out = new byte[2 + seg[1] + (enc.length - p)];
        out[0] = (byte) 0xFF;
        out[1] = (byte) 0xD8;
        System.arraycopy(orig, seg[0], out, 2, seg[1]);
        System.arraycopy(enc, p, out, 2 + seg[1], enc.length - p);
        return out;
    }

    /** @return {offset, panjang} segmen APP1 Exif, atau null. */
    private static int[] findExif(byte[] d) {
        if (d.length < 4 || (d[0] & 0xFF) != 0xFF || (d[1] & 0xFF) != 0xD8) return null;
        int p = 2;
        while (p + 4 <= d.length) {
            if ((d[p] & 0xFF) != 0xFF) return null;
            int marker = d[p + 1] & 0xFF;
            if (marker == 0xDA || marker == 0xD9) return null;
            int len = ((d[p + 2] & 0xFF) << 8) | (d[p + 3] & 0xFF);
            if (marker == 0xE1 && p + 10 <= d.length && d[p + 4] == 'E' && d[p + 5] == 'x'
                    && d[p + 6] == 'i' && d[p + 7] == 'f') {
                if (p + 2 + len > d.length) return null;
                return new int[]{p, 2 + len};
            }
            p += 2 + len;
        }
        return null;
    }
}
