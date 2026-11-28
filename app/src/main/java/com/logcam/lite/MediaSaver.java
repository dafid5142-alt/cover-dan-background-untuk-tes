package com.logcam.lite;

import android.Manifest;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.media.MediaScannerConnection;
import android.media.ThumbnailUtils;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.ParcelFileDescriptor;
import android.provider.MediaStore;
import android.util.Size;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** Menyimpan foto/video ke galeri: DCIM/LogCam. */
final class MediaSaver {

    static final String ALBUM = "LogCam";

    static final class Saved {
        final Uri uri;
        final String mime;
        final Bitmap thumb;
        boolean filterFailed;

        Saved(Uri uri, String mime, Bitmap thumb) {
            this.uri = uri;
            this.mime = mime;
            this.thumb = thumb;
        }
    }

    static final class VideoTarget {
        String name;
        Uri uri;                 // Android 10+
        ParcelFileDescriptor pfd; // Android 10+
        String path;             // Android 9 ke bawah
    }

    private final Context app;

    MediaSaver(Context c) {
        app = c.getApplicationContext();
    }

    private static String fileName(String prefix, String ext) {
        return prefix + "_" + new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date()) + ext;
    }

    // ------------------------------------------------------------------------------- foto

    /** Simpan foto. lut != null -> filter diterapkan dulu (CPU, resolusi penuh). */
    Saved savePhoto(byte[] jpeg, String prefix, int[] lut, float vignette) throws IOException {
        boolean filterFailed = false;
        if (lut != null) {
            byte[] out = LutPhoto.process(jpeg, lut, vignette);
            if (out != null) {
                jpeg = out;
            } else {
                filterFailed = true; // memori tidak cukup: simpan versi tanpa filter daripada hilang
            }
        }
        String name = fileName(prefix, ".jpg");
        Uri uri;
        if (Build.VERSION.SDK_INT >= 29) {
            ContentResolver cr = app.getContentResolver();
            ContentValues v = new ContentValues();
            v.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
            v.put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg");
            v.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DCIM + "/" + ALBUM);
            v.put(MediaStore.Images.ImageColumns.DATE_TAKEN, System.currentTimeMillis());
            v.put(MediaStore.MediaColumns.IS_PENDING, 1);
            uri = cr.insert(MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), v);
            if (uri == null) throw new IOException("MediaStore insert gagal");
            OutputStream os = null;
            try {
                os = cr.openOutputStream(uri);
                if (os == null) throw new IOException("stream null");
                os.write(jpeg);
                os.close();
                os = null;
            } catch (IOException | RuntimeException e) {
                closeQuietly(os);
                deleteQuietly(cr, uri);
                throw new IOException(e);
            }
            v.clear();
            v.put(MediaStore.MediaColumns.IS_PENDING, 0);
            cr.update(uri, v, null, null);
        } else {
            File f = uniqueFile(albumDir(), name);
            FileOutputStream fos = new FileOutputStream(f);
            try {
                fos.write(jpeg);
            } finally {
                fos.close();
            }
            uri = scan(f, "image/jpeg");
        }
        Saved saved = new Saved(uri, "image/jpeg", Thumbs.fromJpeg(jpeg, 192));
        saved.filterFailed = filterFailed;
        return saved;
    }

    // ------------------------------------------------------------------------------- video

    VideoTarget createVideo(String prefix) throws IOException {
        VideoTarget t = new VideoTarget();
        t.name = fileName(prefix, ".mp4");
        if (Build.VERSION.SDK_INT >= 29) {
            ContentResolver cr = app.getContentResolver();
            ContentValues v = new ContentValues();
            v.put(MediaStore.MediaColumns.DISPLAY_NAME, t.name);
            v.put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4");
            v.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DCIM + "/" + ALBUM);
            v.put(MediaStore.Video.VideoColumns.DATE_TAKEN, System.currentTimeMillis());
            v.put(MediaStore.MediaColumns.IS_PENDING, 1);
            t.uri = cr.insert(MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), v);
            if (t.uri == null) throw new IOException("MediaStore insert gagal");
            try {
                t.pfd = cr.openFileDescriptor(t.uri, "rw");
            } catch (IOException | RuntimeException e) {
                deleteQuietly(cr, t.uri);
                throw new IOException(e);
            }
            if (t.pfd == null) {
                deleteQuietly(cr, t.uri);
                throw new IOException("file descriptor null");
            }
        } else {
            t.path = uniqueFile(albumDir(), t.name).getAbsolutePath();
        }
        return t;
    }

    /** Menyelesaikan file video. ok=false -> file dibuang. Mengembalikan null kalau gagal/dibuang. */
    Saved finishVideo(VideoTarget t, boolean ok) {
        if (t.pfd != null) {
            try {
                t.pfd.close();
            } catch (IOException ignored) {
            }
            t.pfd = null;
        }
        if (Build.VERSION.SDK_INT >= 29) {
            ContentResolver cr = app.getContentResolver();
            if (!ok) {
                deleteQuietly(cr, t.uri);
                return null;
            }
            ContentValues v = new ContentValues();
            v.put(MediaStore.MediaColumns.IS_PENDING, 0);
            try {
                cr.update(t.uri, v, null, null);
            } catch (RuntimeException ignored) {
            }
            Bitmap th = null;
            try {
                th = cr.loadThumbnail(t.uri, new Size(256, 256), null);
            } catch (IOException | RuntimeException ignored) {
            }
            return new Saved(t.uri, "video/mp4", th);
        }
        File f = new File(t.path);
        if (!ok || f.length() == 0) {
            //noinspection ResultOfMethodCallIgnored
            f.delete();
            return null;
        }
        Uri uri = scan(f, "video/mp4");
        Bitmap th = null;
        try {
            th = ThumbnailUtils.createVideoThumbnail(t.path, MediaStore.Images.Thumbnails.MINI_KIND);
        } catch (RuntimeException ignored) {
        }
        return new Saved(uri, "video/mp4", th);
    }

    // ------------------------------------------------------------------------------- util

    private File albumDir() {
        boolean canWrite = Build.VERSION.SDK_INT < 23
                || app.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED;
        if (canWrite) {
            File dir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DCIM), ALBUM);
            if (dir.isDirectory() || dir.mkdirs()) return dir;
        }
        // Cadangan tanpa izin: folder khusus aplikasi (tidak butuh izin penyimpanan).
        File alt = app.getExternalFilesDir(Environment.DIRECTORY_DCIM);
        if (alt != null && (alt.isDirectory() || alt.mkdirs())) return alt;
        return app.getFilesDir();
    }

    private static File uniqueFile(File dir, String name) {
        File f = new File(dir, name);
        if (!f.exists()) return f;
        int dot = name.lastIndexOf('.');
        String base = dot > 0 ? name.substring(0, dot) : name;
        String ext = dot > 0 ? name.substring(dot) : "";
        for (int i = 1; i < 1000; i++) {
            f = new File(dir, base + "_" + i + ext);
            if (!f.exists()) return f;
        }
        return f;
    }

    private Uri scan(File f, String mime) {
        final Uri[] out = new Uri[1];
        final CountDownLatch latch = new CountDownLatch(1);
        try {
            MediaScannerConnection.scanFile(app, new String[]{f.getAbsolutePath()}, new String[]{mime},
                    (path, uri) -> {
                        out[0] = uri;
                        latch.countDown();
                    });
            latch.await(4, TimeUnit.SECONDS);
        } catch (InterruptedException | RuntimeException ignored) {
        }
        return out[0];
    }

    private static void deleteQuietly(ContentResolver cr, Uri uri) {
        if (uri == null) return;
        try {
            cr.delete(uri, null, null);
        } catch (RuntimeException ignored) {
        }
    }

    private static void closeQuietly(OutputStream os) {
        if (os == null) return;
        try {
            os.close();
        } catch (IOException ignored) {
        }
    }

    // ------------------------------------------------------------------------------- thumbnail

    static final class Thumbs {
        private Thumbs() {
        }

        static Bitmap fromJpeg(byte[] data, int target) {
            try {
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inJustDecodeBounds = true;
                BitmapFactory.decodeByteArray(data, 0, data.length, o);
                if (o.outWidth <= 0 || o.outHeight <= 0) return null;
                int sample = 1;
                while (Math.max(o.outWidth, o.outHeight) / (sample * 2) >= target) sample *= 2;
                BitmapFactory.Options d = new BitmapFactory.Options();
                d.inSampleSize = sample;
                Bitmap b = BitmapFactory.decodeByteArray(data, 0, data.length, d);
                if (b == null) return null;
                int rot = exifRotation(data);
                if (rot != 0) {
                    Matrix m = new Matrix();
                    m.postRotate(rot);
                    Bitmap r = Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), m, true);
                    if (r != b) b.recycle();
                    b = r;
                }
                return b;
            } catch (RuntimeException | OutOfMemoryError e) {
                return null;
            }
        }

        /** Membaca tag orientasi EXIF langsung dari byte JPEG (jalan di semua versi Android). */
        static int exifRotation(byte[] d) {
            try {
                int len = d.length;
                if (len < 4 || (d[0] & 0xFF) != 0xFF || (d[1] & 0xFF) != 0xD8) return 0;
                int p = 2;
                while (p + 4 <= len) {
                    if ((d[p] & 0xFF) != 0xFF) return 0;
                    int marker = d[p + 1] & 0xFF;
                    if (marker == 0xD8 || marker == 0x01 || (marker >= 0xD0 && marker <= 0xD7)) {
                        p += 2;
                        continue;
                    }
                    if (marker == 0xDA || marker == 0xD9) return 0;
                    int segLen = ((d[p + 2] & 0xFF) << 8) | (d[p + 3] & 0xFF);
                    if (marker == 0xE1 && segLen >= 16 && p + 10 + 8 <= len
                            && d[p + 4] == 'E' && d[p + 5] == 'x' && d[p + 6] == 'i' && d[p + 7] == 'f'
                            && d[p + 8] == 0 && d[p + 9] == 0) {
                        int tiff = p + 10;
                        boolean le = d[tiff] == 'I';
                        int ifd = tiff + readInt(d, tiff + 4, le);
                        if (ifd + 2 > len) return 0;
                        int count = readShort(d, ifd, le);
                        for (int i = 0; i < count; i++) {
                            int e = ifd + 2 + i * 12;
                            if (e + 12 > len) return 0;
                            if (readShort(d, e, le) == 0x0112) {
                                switch (readShort(d, e + 8, le)) {
                                    case 6:
                                        return 90;
                                    case 3:
                                        return 180;
                                    case 8:
                                        return 270;
                                    default:
                                        return 0;
                                }
                            }
                        }
                        return 0;
                    }
                    p += 2 + segLen;
                }
            } catch (RuntimeException ignored) {
            }
            return 0;
        }

        private static int readShort(byte[] d, int o, boolean le) {
            int a = d[o] & 0xFF;
            int b = d[o + 1] & 0xFF;
            return le ? (b << 8) | a : (a << 8) | b;
        }

        private static int readInt(byte[] d, int o, boolean le) {
            int a = d[o] & 0xFF;
            int b = d[o + 1] & 0xFF;
            int c = d[o + 2] & 0xFF;
            int e = d[o + 3] & 0xFF;
            return le ? (e << 24) | (c << 16) | (b << 8) | a : (a << 24) | (b << 16) | (c << 8) | e;
        }
    }
}
