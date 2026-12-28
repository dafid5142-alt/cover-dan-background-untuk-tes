package id.salinrupa.app;

import android.Manifest;
import android.app.DownloadManager;
import android.content.Context;
import android.net.Uri;
import android.os.Environment;
import android.text.format.Formatter;
import android.util.Base64;
import android.webkit.CookieManager;
import android.webkit.URLUtil;

import org.json.JSONObject;

import java.io.IOException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Unduhan dari situs. Selalu ditanyakan dulu; berkasnya masuk ke folder Download. */
final class Unduhan {
    /** Membaca blob: di halaman asalnya lalu mengirimnya sepotong-sepotong lewat jembatan. */
    private static final String AMBIL_BLOB = "(async(u,k)=>{const J=window.SalinRupaJembatan,s=o=>J.postMessage(JSON.stringify(Object.assign({t:'unduh',k},o)));"
            + "try{const b=await(await fetch(u)).blob();s({mulai:1,jenis:b.type});for(let p=0;p<b.size;p+=524288)s({isi:await new Promise((r,j)=>{const f=new FileReader();f.onload=()=>r(String(f.result).split(',')[1]||'');f.onerror=j;f.readAsDataURL(b.slice(p,p+524288))})});s({selesai:1})}catch(e){s({galat:1})}})";

    private final UtamaActivity act;
    /** Hanya unduhan yang disetujui pengguna yang boleh menulis; kuncinya acak dan sekali pakai. */
    private final Map<String, String> disetujui = new HashMap<>();
    private final Map<String, Penyimpan.Berkas> berjalan = new HashMap<>();

    Unduhan(UtamaActivity act) {
        this.act = act;
    }

    void minta(Tab t, String url, String ua, String letak, String mime, long ukuran, String namaHalaman) {
        boolean blob = url.startsWith("blob:"), data = url.startsWith("data:");
        if (!blob && !data && !URLUtil.isNetworkUrl(url)) return;
        String jenis = mime;
        if (data) jenis = url.substring(5, Math.max(5, akhirJenis(url)));
        String nama = Penyimpan.bersihkanNama(namaHalaman != null && !namaHalaman.isEmpty() ? namaHalaman : blob || data ? "unduhan" : URLUtil.guessFileName(url, letak, mime), jenis);
        String m = jenis;
        Lembar l = new Lembar(act, "Unduh berkas?", null);
        l.paragraf(nama + (ukuran > 0 ? " (" + Formatter.formatShortFileSize(act, ukuran) + ")" : "") + "\nDari " + Alamat.pendek(t.alamatHalaman())
                + (nama.toLowerCase(java.util.Locale.ROOT).endsWith(".apk") ? "\n\nIni aplikasi Android. Unduh hanya kalau kamu percaya sumbernya." : ""));
        l.tombol("Batal", null, "Unduh", () -> {
            if (Penyimpan.perluIzin(act)) act.mintaIzin(ya -> {
                if (ya) mulai(t, url, ua, nama, m);
                else act.pesan("Izinkan akses penyimpanan untuk mengunduh.");
            }, Manifest.permission.WRITE_EXTERNAL_STORAGE);
            else mulai(t, url, ua, nama, m);
        });
        act.tampilkan(l);
    }

    private static int akhirJenis(String url) {
        int koma = url.indexOf(','), titik = url.indexOf(';');
        if (koma < 0) return url.length();
        return titik > 0 && titik < koma ? titik : koma;
    }

    private void mulai(Tab t, String url, String ua, String nama, String mime) {
        if (url.startsWith("blob:")) {
            String k = UUID.randomUUID().toString();
            disetujui.put(k, nama);
            t.web.evaluateJavascript(AMBIL_BLOB + "(" + JSONObject.quote(url) + ",'" + k + "')", null);
            return;
        }
        if (url.startsWith("data:")) {
            simpanData(url, nama, mime);
            return;
        }
        try {
            DownloadManager.Request r = new DownloadManager.Request(Uri.parse(url));
            if (mime != null && !mime.isEmpty()) r.setMimeType(mime);
            String c = CookieManager.getInstance().getCookie(url);
            if (c != null) r.addRequestHeader("Cookie", c);
            if (ua != null) r.addRequestHeader("User-Agent", ua);
            String rujukan = t.alamatHalaman();
            if (rujukan.startsWith("http")) r.addRequestHeader("Referer", rujukan);
            r.setTitle(nama);
            r.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
            r.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, nama);
            ((DownloadManager) act.getSystemService(Context.DOWNLOAD_SERVICE)).enqueue(r);
            act.pesan("Mengunduh " + nama);
        } catch (RuntimeException e) {
            act.pesan("Berkas ini tidak bisa diunduh.");
        }
    }

    private void simpanData(String url, String nama, String mime) {
        Penyimpan.Berkas b = null;
        try {
            int koma = url.indexOf(',');
            if (koma < 0) throw new IOException("data kosong");
            String isi = url.substring(koma + 1);
            byte[] d = url.substring(0, koma).endsWith(";base64") ? Base64.decode(isi.indexOf('%') < 0 ? isi : URLDecoder.decode(isi.replace("+", "%2B"), "UTF-8"), Base64.DEFAULT)
                    : URLDecoder.decode(isi.replace("+", "%2B"), "UTF-8").getBytes(StandardCharsets.UTF_8);
            b = Penyimpan.mulai(act, nama, mime, Penyimpan.UNDUHAN);
            Penyimpan.isi(b, d);
            Penyimpan.selesai(act, b);
            act.pesan(nama + " tersimpan di folder Download");
        } catch (IOException | RuntimeException e) {
            if (b != null) Penyimpan.batal(act, b);
            act.pesan("Berkas ini tidak bisa diunduh.");
        }
    }

    /** Potongan blob dari halaman. Kunci yang tidak dikenal berarti bukan unduhan yang disetujui, jadi diabaikan. */
    void terima(JSONObject d) {
        String k = d.optString("k");
        try {
            if (d.has("mulai") && disetujui.containsKey(k)) {
                String jenis = d.optString("jenis"), nama = Penyimpan.bersihkanNama(disetujui.remove(k), jenis.isEmpty() ? null : jenis.split(";")[0]);
                berjalan.put(k, Penyimpan.mulai(act, nama, jenis, Penyimpan.UNDUHAN));
                return;
            }
            if (d.has("galat") && disetujui.remove(k) != null) {
                act.pesan("Berkas ini tidak bisa diunduh.");
                return;
            }
            Penyimpan.Berkas b = berjalan.get(k);
            if (b == null) return;
            if (d.has("isi")) Penyimpan.isi(b, Base64.decode(d.optString("isi"), Base64.DEFAULT));
            else {
                berjalan.remove(k);
                if (d.has("selesai")) {
                    Penyimpan.selesai(act, b);
                    act.pesan(b.nama + " tersimpan di folder Download");
                } else {
                    Penyimpan.batal(act, b);
                    act.pesan("Unduhan terputus.");
                }
            }
        } catch (IOException | RuntimeException e) {
            Penyimpan.Berkas b = berjalan.remove(k);
            if (b != null) Penyimpan.batal(act, b);
            act.pesan("Gagal menyimpan. Periksa sisa penyimpanan HP.");
        }
    }
}
