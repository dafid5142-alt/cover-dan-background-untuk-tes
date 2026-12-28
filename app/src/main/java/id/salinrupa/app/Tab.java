package id.salinrupa.app;

import android.annotation.SuppressLint;
import android.graphics.Bitmap;
import android.net.Uri;
import android.net.http.SslError;
import android.os.Handler;
import android.os.Looper;
import android.os.Message;
import android.os.SystemClock;
import android.view.View;
import android.webkit.CookieManager;
import android.webkit.GeolocationPermissions;
import android.webkit.HttpAuthHandler;
import android.webkit.PermissionRequest;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.SslErrorHandler;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.webkit.JavaScriptReplyProxy;
import androidx.webkit.WebMessageCompat;
import androidx.webkit.WebViewAssetLoader;
import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayDeque;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/** Satu tab browser: WebView, skrip kamera yang dipasang di setiap halamannya, dan percakapan dengan skrip itu. */
final class Tab {
    static final int TANPA_CATATAN = 0, SARING = 1, ASLI = 2, PEKA = 3;
    private static final long UMUR_PERMINTAAN = 15_000, UMUR_KABAR = 13_000;
    private static String uaBiasa, uaDesktop;

    private static final class Permintaan {
        final int cara;
        final long waktu = SystemClock.elapsedRealtime();

        Permintaan(int cara) {
            this.cara = cara;
        }
    }

    final Peramban p;
    final Tab induk;
    final FrameLayout wadah;
    WebView web;
    String judul = "", alamat = "", ketikan;
    int kemajuan = 100;
    boolean desktop, memuat;
    String galatJudul, galatIsi;
    private String galatUrl;
    private final UtamaActivity act;
    private final Handler jam = new Handler(Looper.getMainLooper());
    private final Map<String, ArrayDeque<Permintaan>> permintaan = new HashMap<>();       // asal bingkai -> jawaban yang belum dipakai
    private final Map<String, Long> sesi = new HashMap<>();                   // kamera yang menyala di halaman ini
    private final Map<JavaScriptReplyProxy, Boolean> saluran = new LinkedHashMap<>();
    private final Map<String, String> namaUnduhan = new LinkedHashMap<String, String>() {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, String> e) {
            return size() > 20;
        }
    };
    private final Set<String> buram = new HashSet<>();                        // sesi yang sudah lama tidak melihat wajah
    private String asalKamera = "";
    private boolean kameraAsli, tertinggal;
    private final Runnable periksaKabar = this::periksaSesi;

    Tab(Peramban p, Tab induk) {
        this.p = p;
        this.induk = induk;
        act = p.act;
        wadah = new FrameLayout(act);
        buat();
    }

    static boolean didukung() {
        return WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT) && WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER);
    }

    @SuppressLint({"SetJavaScriptEnabled", "RequiresFeature"})
    private void buat() {
        web = new WebView(act);
        web.setBackgroundColor(0xFFFFFFFF);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setUseWideViewPort(true);
        s.setLoadWithOverviewMode(true);
        s.setBuiltInZoomControls(true);
        s.setDisplayZoomControls(false);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setSupportMultipleWindows(true);
        s.setJavaScriptCanOpenWindowsAutomatically(false);      // jendela baru hanya bila pengguna menyentuh sesuatu
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);
        pasangUa();
        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, true);
        if (didukung()) {
            // "*" = semua situs, termasuk iframe. Yang bisa diminta situs lewat jembatan ini hanya kamera terfilter dan teksturnya.
            WebViewCompat.addWebMessageListener(web, "SalinRupaJembatan", Collections.singleton("*"), this::terima);
            WebViewCompat.addDocumentStartJavaScript(web, SkripKamera.isi(act), Collections.singleton("*"));
        }
        web.setWebViewClient(new Klien());
        web.setWebChromeClient(new Krom());
        web.setDownloadListener((url, ua, letak, mime, ukuran) -> p.unduhan.minta(this, url, ua, letak, mime, ukuran, namaUnduhan.get(url)));
        web.setOnLongClickListener(v -> p.menuTekanLama(this));
        web.setFindListener((ke, jumlah, tuntas) -> p.hasilCari(this, ke, jumlah));
        wadah.addView(web, new FrameLayout.LayoutParams(Tampilan.ISI, Tampilan.ISI));
    }

    /** Memperkenalkan diri sebagai browser bernama SalinRupa, bukan sebagai komponen di dalam aplikasi lain. */
    private void pasangUa() {
        if (uaBiasa == null) {
            String u = WebSettings.getDefaultUserAgent(act);
            uaBiasa = u.replaceFirst("; wv\\)", ")").replaceFirst(" Version/4\\.0", "") + " SalinRupa/" + BuildConfig.VERSION_NAME;
            uaDesktop = uaBiasa.replaceFirst("\\([^)]*\\)", "(X11; Linux x86_64)").replace(" Mobile Safari/", " Safari/");
        }
        web.getSettings().setUserAgentString(desktop ? uaDesktop : uaBiasa);
    }

    void modeDesktop(boolean ya) {
        desktop = ya;
        pasangUa();
        web.reload();
    }

    boolean kosong() {
        return alamat.isEmpty();
    }

    void buka(String url, String ketikan) {
        this.ketikan = ketikan;
        hapusGalat();
        alamat = url;
        web.loadUrl(url);
        p.segarkan(this);
    }

    void muatUlang() {
        hapusGalat();
        if (web.getUrl() == null) web.loadUrl(alamat);
        else web.reload();
        p.segarkan(this);
    }

    private void hapusGalat() {
        galatJudul = galatIsi = galatUrl = null;
    }

    /** Pindah tab: tab yang kameranya dipakai tetap jalan di belakang. */
    void jeda() {
        if (!kameraMenyala()) web.onPause();
    }

    /** Aplikasi ditinggal: skrip kamera langsung melepas kamera HP, dan menyambungnya lagi saat kembali. */
    void tinggal() {
        if (kameraMenyala()) {
            tertinggal = true;
            siarkanPesan("tinggal");
        }
        web.onPause();
    }

    /** Tab yang perlu dijalankan lagi saat aplikasi dibuka, walau bukan tab yang sedang dilihat. */
    boolean perluLanjut() {
        return tertinggal || kameraMenyala();
    }

    void lanjut() {
        web.onResume();
        if (tertinggal) {
            tertinggal = false;
            siarkanPesan("lanjut");
        }
    }

    void hancurkan() {
        jam.removeCallbacksAndMessages(null);
        bersihkanSesi();
        wadah.removeAllViews();
        web.stopLoading();
        web.destroy();
    }

    /* ---------- percakapan dengan skrip kamera ---------- */

    boolean kameraMenyala() {
        return !sesi.isEmpty();
    }

    String asalKamera() {
        return asalKamera.equals("https://" + Alamat.ASET) ? "Tes kamera" : Alamat.pendek(asalKamera);
    }

    /** Kamera menyala tetapi wajah belum ketemu, jadi situs menerima gambar buram. */
    boolean kirimBuram() {
        return !buram.isEmpty();
    }

    boolean kameraAsli() {
        return kameraAsli;
    }

    private void terima(@NonNull WebView v, @NonNull WebMessageCompat m, @NonNull Uri asal, boolean utama, @NonNull JavaScriptReplyProxy balas) {
        if (m.getType() != WebMessageCompat.TYPE_STRING || m.getData() == null) return;
        try {
            JSONObject d = new JSONObject(m.getData());
            String id = d.optString("id");
            switch (d.optString("t")) {
                case "buka": {
                    int cara = SitusPeka.cek(alamatHalaman(), asal.toString()) ? PEKA : act.atur.tanpaFilter() ? ASLI : SARING;
                    ArrayDeque<Permintaan> antre = permintaan.computeIfAbsent(Alamat.asal(asal.toString()), k -> new ArrayDeque<>());
                    if (antre.size() >= 8) antre.poll();
                    antre.add(new Permintaan(cara));
                    // "Muka asli" pilihan pengguna tetap lewat skrip supaya bisa diganti ke filter tanpa memuat ulang halaman
                    balas.postMessage(new JSONObject().put("id", id).put("cara", cara == PEKA ? "asli" : "saring").put("atur", act.atur.untukSitus()).toString());
                    break;
                }
                case "tekstur":
                    if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_ARRAY_BUFFER)) {
                        balas.postMessage(new JSONObject().put("id", id).put("biner", true).toString());
                        balas.postMessage(SkripKamera.tekstur(act));
                    } else {
                        balas.postMessage(new JSONObject().put("id", id).put("b64", android.util.Base64.encodeToString(SkripKamera.tekstur(act), android.util.Base64.NO_WRAP)).toString());
                    }
                    break;
                case "nyala":
                    if (id.length() > 40 || sesi.size() > 30) break;
                    saluran.put(balas, true);
                    asalKamera = asal.toString();
                    kameraAsli = d.optBoolean("asli");
                    boolean baru = sesi.put(id, SystemClock.elapsedRealtime()) == null;
                    jam.removeCallbacks(periksaKabar);
                    jam.postDelayed(periksaKabar, UMUR_KABAR);
                    if (baru) p.kameraBerubah(this);
                    break;
                case "buram":
                    if (sesi.containsKey(id) && (d.optBoolean("ya") ? buram.add(id) : buram.remove(id))) p.kameraBerubah(this);
                    break;
                case "mati":
                    buram.remove(id);
                    if (sesi.remove(id) != null) p.kameraBerubah(this);
                    break;
                case "gagal":
                    p.filterGagal(this, d.optString("sebab"));
                    break;
                case "nama":
                    if (d.optString("u").length() < 4000) namaUnduhan.put(d.optString("u"), d.optString("n"));
                    break;
                case "unduh":
                    p.unduhan.terima(d);
                    break;
                default:
            }
        } catch (JSONException e) {
            // pesan yang bukan dari skrip kamera diabaikan
        }
    }

    /** Skrip mengabarkan tiap 5 detik selama kamera menyala; bila berhenti (halaman ditutup paksa), tandanya dipadamkan. */
    private void periksaSesi() {
        long batas = SystemClock.elapsedRealtime() - UMUR_KABAR + 500;
        if (sesi.values().removeIf(t -> t < batas)) {
            buram.retainAll(sesi.keySet());
            p.kameraBerubah(this);
        }
        if (!sesi.isEmpty()) jam.postDelayed(periksaKabar, UMUR_KABAR / 2);
    }

    private void bersihkanSesi() {
        boolean ada = !sesi.isEmpty();
        sesi.clear();
        buram.clear();
        saluran.clear();
        // catatan permintaan tidak dihapus: halaman yang meminta kamera begitu dibuka bisa lebih cepat daripada kabar "halaman dimulai".
        // Catatan itu hanya sekali pakai dan kedaluwarsa sendiri.
        if (ada) p.kameraBerubah(this);
    }

    private void siarkan(JSONObject o) {
        for (JavaScriptReplyProxy b : saluran.keySet()) b.postMessage(o.toString());
    }

    void siarkanPengaturan() {
        try {
            siarkan(new JSONObject().put("t", "atur").put("atur", act.atur.untukSitus()));
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    private void siarkanPesan(String t) {
        try {
            siarkan(new JSONObject().put("t", t));
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    void matikanKamera() {
        siarkanPesan("henti");
        sesi.clear();
        buram.clear();
        p.kameraBerubah(this);
    }

    String alamatHalaman() {
        String u = web.getUrl();
        return u == null ? alamat : u;
    }

    /**
     * Cara kamera akan dikirim ke asal ini. Setiap permintaan yang lewat skrip kamera mencatat diri lebih dulu dan hanya dipakai sekali,
     * jadi permintaan tanpa catatan berarti situs mencoba mengambil kamera di luar skrip.
     */
    private int caraUntuk(String asal) {
        ArrayDeque<Permintaan> a = permintaan.get(asal);
        for (Permintaan x; a != null && (x = a.poll()) != null; )
            if (SystemClock.elapsedRealtime() - x.waktu <= UMUR_PERMINTAAN) return x.cara;
        return TANPA_CATATAN;
    }

    /* ---------- halaman ---------- */

    private final class Klien extends WebViewClient {
        private final WebViewAssetLoader aset = new WebViewAssetLoader.Builder().addPathHandler("/assets/", new WebViewAssetLoader.AssetsPathHandler(act)).build();

        @Override
        public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
            Uri u = r.getUrl();
            // hanya halaman tes kamera dan hurufnya; menu aplikasi tidak bisa dibuka dari browser
            String j = u.getPath();
            if (Alamat.ASET.equals(u.getHost()) && j != null && !j.contains("..") && (j.startsWith("/assets/tes/") || j.startsWith("/assets/app/huruf/"))) return aset.shouldInterceptRequest(u);
            return null;
        }

        @Override
        public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
            Uri u = r.getUrl();
            String s = u.getScheme() == null ? "" : u.getScheme().toLowerCase(java.util.Locale.ROOT);
            switch (s) {
                case "http":
                case "https":
                case "about":
                case "blob":
                case "data":
                case "javascript":
                    return false;
                case "file":
                case "content":
                    return true;
                default:
                    p.tautanLuar(Tab.this, u.toString(), r.hasGesture() || r.isForMainFrame());
                    return true;
            }
        }

        @Override
        public void onPageStarted(WebView v, String url, Bitmap ikon) {
            act.peramban.izin.lupakanTolakan(Alamat.asal(url));
            bersihkanSesi();
            if (galatUrl != null && !galatUrl.equals(url)) hapusGalat();
            alamat = "about:blank".equals(url) && induk == null ? "" : url;
            judul = "";
            memuat = true;
            kemajuan = 5;
            p.segarkan(Tab.this);
        }

        @Override
        public void onPageFinished(WebView v, String url) {
            memuat = false;
            kemajuan = 100;
            if (desktop) v.evaluateJavascript("(()=>{let m=document.querySelector('meta[name=viewport]');if(!m){m=document.createElement('meta');m.name='viewport';document.head&&document.head.append(m)}m.content='width=1100'})()", null);
            p.segarkan(Tab.this);
        }

        @Override
        public void doUpdateVisitedHistory(WebView v, String url, boolean ulang) {
            alamat = "about:blank".equals(url) && induk == null ? "" : url;
            if (!ulang && galatJudul == null) act.catatan.kunjungi(url, v.getTitle());
            p.segarkan(Tab.this);
        }

        @Override
        public void onReceivedError(WebView v, WebResourceRequest r, WebResourceError e) {
            if (!r.isForMainFrame()) return;
            String url = r.getUrl().toString();
            // alamat diketik tanpa https:// dan servernya tidak melayani https: coba http sekali
            if (ketikan != null && Alamat.tanpaSkema(ketikan) && url.startsWith("https://") && e.getErrorCode() != ERROR_HOST_LOOKUP) {
                ketikan = null;
                alamat = "http://" + url.substring(8);
                v.loadUrl(alamat);
                return;
            }
            switch (e.getErrorCode()) {
                case ERROR_HOST_LOOKUP:
                    galatJudul = p.adaInternet() ? "Alamat tidak ditemukan" : "Tidak ada internet";
                    galatIsi = p.adaInternet() ? "Periksa ejaan " + Alamat.pendek(url) + ", lalu coba lagi." : "Nyalakan data seluler atau Wi-Fi, lalu coba lagi.";
                    break;
                case ERROR_CONNECT:
                case ERROR_TIMEOUT:
                case ERROR_IO:
                    galatJudul = p.adaInternet() ? "Situs tidak menjawab" : "Tidak ada internet";
                    galatIsi = p.adaInternet() ? Alamat.pendek(url) + " sedang tidak bisa dihubungi. Coba lagi sebentar lagi." : "Nyalakan data seluler atau Wi-Fi, lalu coba lagi.";
                    break;
                case ERROR_FAILED_SSL_HANDSHAKE:
                    galatJudul = "Sambungan tidak aman";
                    galatIsi = Alamat.pendek(url) + " gagal membuat sambungan yang aman.";
                    break;
                case ERROR_REDIRECT_LOOP:
                    galatJudul = "Situs berputar-putar";
                    galatIsi = Alamat.pendek(url) + " terus mengalihkan halaman. Coba hapus data browsing.";
                    break;
                default:
                    galatJudul = "Halaman tidak bisa dibuka";
                    galatIsi = "Keterangan dari browser: " + e.getDescription();
            }
            alamat = galatUrl = url;
            p.segarkan(Tab.this);
        }

        @Override
        public void onReceivedSslError(WebView v, SslErrorHandler h, SslError e) {
            h.cancel();
            if (!e.getUrl().equals(alamat) && !Alamat.host(e.getUrl()).equals(Alamat.host(alamat))) return;
            galatJudul = "Sertifikat situs tidak bisa dipercaya";
            galatIsi = "Bisa jadi ada yang menyadap sambungan ke " + Alamat.pendek(e.getUrl()) + ", atau jam di HP salah. Halamannya tidak dibuka.";
            alamat = galatUrl = e.getUrl();
            p.segarkan(Tab.this);
        }

        @Override
        public void onReceivedHttpAuthRequest(WebView v, HttpAuthHandler h, String host, String bidang) {
            p.mintaSandi(h, host);
        }

        @Override
        public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail d) {
            if (v != web) return true;
            bersihkanSesi();
            wadah.removeAllViews();
            v.destroy();
            buat();
            memuat = false;
            galatJudul = "Halaman berhenti";
            galatIsi = "Halaman ini mogok atau ditutup Android karena memori hampir habis. Muat ulang untuk membukanya lagi.";
            p.segarkan(Tab.this);
            return true;
        }
    }

    private final class Krom extends WebChromeClient {
        @Override
        public void onProgressChanged(WebView v, int n) {
            kemajuan = n;
            p.kemajuan(Tab.this);
        }

        @Override
        public void onReceivedTitle(WebView v, String s) {
            judul = s == null ? "" : s;
            act.catatan.beriJudul(alamat, judul);
            p.segarkan(Tab.this);
        }

        @Override
        public void onShowCustomView(View v, CustomViewCallback c) {
            p.layarPenuh(v, c);
        }

        @Override
        public void onHideCustomView() {
            p.keluarLayarPenuh();
        }

        @Override
        public boolean onCreateWindow(WebView v, boolean dialog, boolean sentuhan, Message hasil) {
            if (!sentuhan) return false;            // jendela yang muncul sendiri diblokir
            Tab t = p.tabDari(Tab.this);
            ((WebView.WebViewTransport) hasil.obj).setWebView(t.web);
            hasil.sendToTarget();
            return true;
        }

        @Override
        public void onCloseWindow(WebView v) {
            if (induk != null) p.tutupTab(Tab.this);
        }

        @Override
        public void onPermissionRequest(PermissionRequest r) {
            boolean kamera = false, mikrofon = false, lain = false;
            for (String x : r.getResources()) {
                if (PermissionRequest.RESOURCE_VIDEO_CAPTURE.equals(x)) kamera = true;
                else if (PermissionRequest.RESOURCE_AUDIO_CAPTURE.equals(x)) mikrofon = true;
                else if (PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID.equals(x)) lain = true;
            }
            if (!kamera && !mikrofon) {
                if (lain) r.grant(new String[]{PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID});
                else r.deny();
                return;
            }
            String asal = Alamat.asal(r.getOrigin().toString());
            int cara = !kamera ? SARING : caraUntuk(asal);
            p.mintaKamera(Tab.this, r, asal, kamera, mikrofon, cara);
        }

        @Override
        public void onPermissionRequestCanceled(PermissionRequest r) {
            p.batalMintaKamera(r);
        }

        @Override
        public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> hasil, FileChooserParams x) {
            p.unggahan.minta(Tab.this, hasil, x);
            return true;
        }

        @Override
        public void onGeolocationPermissionsShowPrompt(String asal, GeolocationPermissions.Callback c) {
            c.invoke(asal, false, false);           // aplikasi ini tidak meminta izin lokasi
        }
    }
}
