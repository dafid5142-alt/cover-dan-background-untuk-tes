package id.salinrupa.app;

import android.Manifest;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import android.webkit.MimeTypeMap;

import androidx.core.content.FileProvider;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.Locale;

/** Menulis foto, video, dan unduhan: ke galeri, ke folder Download, atau ke berkas sementara untuk diunggah situs. */
final class Penyimpan {
    static final int GALERI = 0, UNDUHAN = 1, SITUS = 2;
    private static final String ALBUM = "Salin Rupa";

    static final class Berkas {
        final String nama, mime;
        private Uri uri;
        private File berkas;
        private OutputStream isi;

        Berkas(String nama, String mime) {
            this.nama = nama;
            this.mime = mime;
        }
    }

    private Penyimpan() {}

    /** Android 9 ke bawah masih memerlukan izin penyimpanan untuk menulis ke galeri dan folder Download. */
    static boolean perluIzin(Context c) {
        return Build.VERSION.SDK_INT < 29 && c.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED;
    }

    static String bersihkanNama(String nama, String mime) {
        String s = nama == null ? "" : nama.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_").trim();
        while (s.startsWith(".")) s = s.substring(1);
        if (s.length() > 120) s = s.substring(s.length() - 120);
        if (s.isEmpty()) s = "unduhan";
        if (s.indexOf('.') < 0 && mime != null) {
            String e = MimeTypeMap.getSingleton().getExtensionFromMimeType(mime);
            if (e != null) s = s + "." + e;
        }
        return s;
    }

    static Berkas mulai(Context c, String nama, String mime, int ke) throws IOException {
        String m = mime == null || mime.isEmpty() ? "application/octet-stream" : mime.split(";")[0].trim().toLowerCase(Locale.ROOT);
        Berkas b = new Berkas(bersihkanNama(nama, m), m);
        boolean video = m.startsWith("video/");
        if (ke == SITUS) {
            File d = new File(c.getCacheDir(), "situs");
            if (!d.isDirectory() && !d.mkdirs()) throw new IOException("folder sementara");
            b.berkas = new File(d, b.nama);
            b.isi = new FileOutputStream(b.berkas);
        } else if (Build.VERSION.SDK_INT >= 29) {
            ContentValues v = new ContentValues();
            v.put(MediaStore.MediaColumns.DISPLAY_NAME, b.nama);
            v.put(MediaStore.MediaColumns.MIME_TYPE, m);
            v.put(MediaStore.MediaColumns.IS_PENDING, 1);
            Uri wadah;
            if (ke == UNDUHAN) {
                v.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);
                wadah = MediaStore.Downloads.EXTERNAL_CONTENT_URI;
            } else {
                v.put(MediaStore.MediaColumns.RELATIVE_PATH, (video ? Environment.DIRECTORY_MOVIES : Environment.DIRECTORY_PICTURES) + "/" + ALBUM);
                wadah = video ? MediaStore.Video.Media.EXTERNAL_CONTENT_URI : MediaStore.Images.Media.EXTERNAL_CONTENT_URI;
            }
            ContentResolver r = c.getContentResolver();
            b.uri = r.insert(wadah, v);
            if (b.uri == null) throw new IOException("galeri menolak");
            b.isi = r.openOutputStream(b.uri);
            if (b.isi == null) throw new IOException("galeri tidak bisa ditulis");
        } else {
            File induk = Environment.getExternalStoragePublicDirectory(ke == UNDUHAN ? Environment.DIRECTORY_DOWNLOADS : video ? Environment.DIRECTORY_MOVIES : Environment.DIRECTORY_PICTURES);
            File d = ke == UNDUHAN ? induk : new File(induk, ALBUM);
            if (!d.isDirectory() && !d.mkdirs()) throw new IOException("folder galeri");
            File f = new File(d, b.nama);
            int t = b.nama.lastIndexOf('.');
            for (int i = 1; f.exists(); i++) f = new File(d, (t < 0 ? b.nama : b.nama.substring(0, t)) + " (" + i + ")" + (t < 0 ? "" : b.nama.substring(t)));
            b.berkas = f;
            b.isi = new FileOutputStream(f);
        }
        return b;
    }

    static void isi(Berkas b, byte[] d) throws IOException {
        b.isi.write(d);
    }

    /** Menutup berkas dan mengembalikan alamat content:// yang bisa dibagikan. */
    @SuppressWarnings("deprecation")
    static Uri selesai(Context c, Berkas b) throws IOException {
        b.isi.close();
        ContentResolver r = c.getContentResolver();
        if (b.uri != null) {
            ContentValues v = new ContentValues();
            v.put(MediaStore.MediaColumns.IS_PENDING, 0);
            r.update(b.uri, v, null, null);
            return b.uri;
        }
        if (b.berkas.getPath().startsWith(c.getCacheDir().getPath())) return FileProvider.getUriForFile(c, c.getPackageName() + ".berkas", b.berkas);
        ContentValues v = new ContentValues();
        v.put(MediaStore.MediaColumns.DATA, b.berkas.getPath());
        v.put(MediaStore.MediaColumns.DISPLAY_NAME, b.berkas.getName());
        v.put(MediaStore.MediaColumns.MIME_TYPE, b.mime);
        v.put(MediaStore.MediaColumns.SIZE, b.berkas.length());
        Uri u = r.insert(b.mime.startsWith("video/") ? MediaStore.Video.Media.EXTERNAL_CONTENT_URI : b.mime.startsWith("image/") ? MediaStore.Images.Media.EXTERNAL_CONTENT_URI : MediaStore.Files.getContentUri("external"), v);
        if (u == null) throw new IOException("galeri menolak");
        return u;
    }

    static void batal(Context c, Berkas b) {
        try {
            if (b.isi != null) b.isi.close();
        } catch (IOException e) {
            // tetap dihapus di bawah
        }
        if (b.uri != null) c.getContentResolver().delete(b.uri, null, null);
        if (b.berkas != null) //noinspection ResultOfMethodCallIgnored
            b.berkas.delete();
    }

    /** Berkas sementara dari unggahan sebelumnya dibuang setiap aplikasi dibuka. */
    static void bersihkanSementara(Context c) {
        File[] f = new File(c.getCacheDir(), "situs").listFiles();
        if (f != null) for (File x : f) //noinspection ResultOfMethodCallIgnored
            x.delete();
    }

    static Uri tempatFoto(Context c, String nama) throws IOException {
        File d = new File(c.getCacheDir(), "situs");
        if (!d.isDirectory() && !d.mkdirs()) throw new IOException("folder sementara");
        return FileProvider.getUriForFile(c, c.getPackageName() + ".berkas", new File(d, nama));
    }
}
