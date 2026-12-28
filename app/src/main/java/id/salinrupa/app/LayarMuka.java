package id.salinrupa.app;

import android.annotation.SuppressLint;
import android.content.Intent;
import android.net.Uri;
import android.util.Base64;
import android.view.View;
import android.webkit.JavascriptInterface;
import android.webkit.PermissionRequest;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;

import androidx.webkit.WebViewAssetLoader;


import java.io.IOException;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;

/** Menu muka dan layar kamera. Halamannya ada di assets/app dan hanya halaman itu yang boleh dimuat di sini. */
final class LayarMuka {
    private static final String ALAMAT = "https://" + Alamat.ASET + "/assets/app/index.html";
    final FrameLayout wadah;
    private final UtamaActivity act;
    private final WebViewAssetLoader aset;
    private WebView web;
    private String gayaJarak = "";
    private boolean kameraMenyala;
    private Consumer<Uri> peminta;       // situs yang menunggu foto dari layar kamera
    private String antre;                // perintah yang datang sebelum halaman siap
    private boolean siap;

    LayarMuka(UtamaActivity act) {
        this.act = act;
        wadah = new FrameLayout(act);
        aset = new WebViewAssetLoader.Builder().addPathHandler("/assets/", new WebViewAssetLoader.AssetsPathHandler(act)).build();
        buat();
    }

    @SuppressLint("SetJavaScriptEnabled")
    private void buat() {
        siap = false;
        web = new WebView(act);
        web.setBackgroundColor(act.getColor(R.color.kertas));
        web.setOverScrollMode(View.OVER_SCROLL_NEVER);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setTextZoom(100);
        web.addJavascriptInterface(new Jembatan(), "Android");
        web.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
                return aset.shouldInterceptRequest(r.getUrl());
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                return !ALAMAT.equals(r.getUrl().toString());
            }

            @Override
            public void onPageFinished(WebView v, String url) {
                siap = true;
                js(gayaJarak);
                if (antre != null) js(antre);
                antre = null;
            }

            @Override
            public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail d) {
                if (v != web) return true;
                wadah.removeAllViews();
                v.destroy();
                selesaiMemilih(null);
                kameraNyala(false);
                buat();
                return true;
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onPermissionRequest(PermissionRequest r) {
                boolean kamera = false, mikrofon = false;
                for (String x : r.getResources()) {
                    if (PermissionRequest.RESOURCE_VIDEO_CAPTURE.equals(x)) kamera = true;
                    if (PermissionRequest.RESOURCE_AUDIO_CAPTURE.equals(x)) mikrofon = true;
                }
                if (!kamera && !mikrofon || !Alamat.asal(r.getOrigin().toString()).equals("https://" + Alamat.ASET)) {
                    r.deny();
                    return;
                }
                act.mintaIzin(ya -> {
                    if (ya) r.grant(r.getResources());
                    else r.deny();
                }, UtamaActivity.izinUntuk(kamera, mikrofon));
            }

            @Override
            public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> hasil, FileChooserParams p) {
                Intent i = new Intent(Intent.ACTION_GET_CONTENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*").putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"image/*", "video/*"});
                act.untukHasil(i, d -> hasil.onReceiveValue(d == null || d.getData() == null ? null : new Uri[]{d.getData()}));
                return true;
            }
        });
        wadah.addView(web, new FrameLayout.LayoutParams(Tampilan.ISI, Tampilan.ISI));
        web.loadUrl(ALAMAT);
    }

    private void js(String s) {
        if (!s.isEmpty()) web.evaluateJavascript(s, null);
    }

    void jarak(int kiri, int atas, int kanan, int bawah) {
        float d = act.getResources().getDisplayMetrics().density;
        gayaJarak = String.format(Locale.ROOT, "(s=>{s.setProperty('--ia','%.1fpx');s.setProperty('--ib','%.1fpx');s.setProperty('--ik','%.1fpx');s.setProperty('--in','%.1fpx')})(document.documentElement.style)", atas / d, bawah / d, kiri / d, kanan / d);
        if (siap) js(gayaJarak);
    }

    void tampil() {
        wadah.setVisibility(View.VISIBLE);
        web.onResume();
        if (siap) js("window.SalinRupa&&SalinRupa.segarkan()");
    }

    void sembunyi() {
        if (siap) js("window.SalinRupa&&SalinRupa.tutup()");
        wadah.setVisibility(View.GONE);
        web.onPause();
    }

    void lanjut() {
        web.onResume();
        if (siap) js("window.SalinRupa&&SalinRupa.lanjut()");
    }

    /** Aplikasi ditinggal: kamera langsung dilepas supaya bisa dipakai aplikasi lain. */
    void jeda() {
        if (siap) js("window.SalinRupa&&SalinRupa.tinggal()");
        web.onPause();
    }

    void hancurkan() {
        wadah.removeAllViews();
        web.destroy();
    }

    /** Tombol kembali: tutup hasil, panel, atau kamera dulu; kalau sudah di menu jalankan f. */
    void kembali(Runnable f) {
        if (!siap) {
            f.run();
            return;
        }
        web.evaluateJavascript("!!(window.SalinRupa&&SalinRupa.kembali())", v -> {
            if (!"true".equals(v)) f.run();
        });
    }

    /** Situs meminta foto atau video lewat kolom unggah: buka kamera, lalu serahkan hasilnya. */
    void ambilUntukSitus(String jenis, Consumer<Uri> f) {
        selesaiMemilih(null);
        peminta = f;
        act.keMenu();
        String s = "SalinRupa.ambilUntukSitus({jenis:'" + jenis + "'})";
        if (siap) js(s);
        else antre = s;
    }

    private void selesaiMemilih(Uri u) {
        if (peminta == null) return;
        Consumer<Uri> f = peminta;
        peminta = null;
        act.bukaBrowser();
        f.accept(u);
    }

    private void kameraNyala(boolean ya) {
        kameraMenyala = ya;
        act.layarMenyala("muka", ya);
        act.bilah(!ya);
    }

    boolean kameraMenyala() {
        return kameraMenyala;
    }

    /** Dipanggil dari aplikasi.js. Berjalan di utas terpisah, jadi semua yang menyentuh layar dilempar ke utas utama. */
    @SuppressWarnings("unused")
    private final class Jembatan {
        private final Map<String, Penyimpan.Berkas> berkas = new HashMap<>();
        private final Map<String, Boolean> untukSitus = new HashMap<>();
        private int nomor;

        @JavascriptInterface
        public String baca() {
            return act.atur.json();
        }

        @JavascriptInterface
        public void tulis(String json) {
            act.atur.ganti(json);
        }

        @JavascriptInterface
        public void browser(String kunci) {
            act.runOnUiThread(() -> {
                act.atur.pilih(kunci);
                act.bukaBrowser();
            });
        }

        @JavascriptInterface
        public void kameraNyala(boolean ya) {
            act.runOnUiThread(() -> LayarMuka.this.kameraNyala(ya));
        }

        @JavascriptInterface
        public void bukaSetelan() {
            act.runOnUiThread(act::bukaSetelan);
        }

        @JavascriptInterface
        public void batalPilih() {
            act.runOnUiThread(() -> selesaiMemilih(null));
        }

        @JavascriptInterface
        public boolean perluIzinSimpan() {
            return Penyimpan.perluIzin(act);
        }

        @JavascriptInterface
        public void mintaIzinSimpan() {
            act.runOnUiThread(() -> act.mintaIzin(ya -> js("SalinRupa.hasilIzin(" + ya + ")"), android.Manifest.permission.WRITE_EXTERNAL_STORAGE));
        }

        @JavascriptInterface
        public synchronized String simpanMulai(String nama, String mime, String ke) {
            try {
                boolean situs = "situs".equals(ke);
                Penyimpan.Berkas b = Penyimpan.mulai(act, nama, mime, situs ? Penyimpan.SITUS : Penyimpan.GALERI);
                String id = "b" + ++nomor;
                berkas.put(id, b);
                untukSitus.put(id, situs);
                return id;
            } catch (IOException | RuntimeException e) {
                return "";
            }
        }

        @JavascriptInterface
        public synchronized boolean simpanIsi(String id, String b64) {
            Penyimpan.Berkas b = berkas.get(id);
            if (b == null) return false;
            try {
                Penyimpan.isi(b, Base64.decode(b64, Base64.DEFAULT));
                return true;
            } catch (IOException | RuntimeException e) {
                return false;
            }
        }

        @JavascriptInterface
        public synchronized String simpanSelesai(String id) {
            Penyimpan.Berkas b = berkas.remove(id);
            if (b == null) return "";
            boolean situs = Boolean.TRUE.equals(untukSitus.remove(id));
            try {
                Uri u = Penyimpan.selesai(act, b);
                if (situs) act.runOnUiThread(() -> selesaiMemilih(u));
                return u.toString();
            } catch (IOException | RuntimeException e) {
                Penyimpan.batal(act, b);
                return "";
            }
        }

        @JavascriptInterface
        public synchronized void simpanBatal(String id) {
            Penyimpan.Berkas b = berkas.remove(id);
            untukSitus.remove(id);
            if (b != null) Penyimpan.batal(act, b);
        }

        @JavascriptInterface
        public void bagikan(String uri, String mime) {
            act.runOnUiThread(() -> act.bagikanBerkas(Uri.parse(uri), mime));
        }
    }
}
