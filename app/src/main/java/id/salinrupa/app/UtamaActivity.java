package id.salinrupa.app;

import android.Manifest;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.util.SparseArray;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.widget.FrameLayout;
import android.widget.Toast;

import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

/** Satu layar yang memuat menu muka + kamera (LayarMuka) dan browser (Peramban). */
public final class UtamaActivity extends Activity {
    Pengaturan atur;
    Catatan catatan;
    LayarMuka muka;
    Peramban peramban;
    private FrameLayout akar;
    private final ArrayDeque<Lembar> lembar = new ArrayDeque<>();
    private final SparseArray<Consumer<Boolean>> tungguIzin = new SparseArray<>();
    private final SparseArray<Consumer<Intent>> tungguHasil = new SparseArray<>();
    private int nomor = 100;
    private Insets jarak = Insets.NONE;
    private int papanKetik;
    private View layarPenuh;
    private final Set<String> penyala = new HashSet<>();

    @Override
    protected void onCreate(Bundle lama) {
        super.onCreate(lama);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        if (Build.VERSION.SDK_INT >= 28) {
            WindowManager.LayoutParams p = getWindow().getAttributes();
            p.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            getWindow().setAttributes(p);
        }
        atur = new Pengaturan(this);
        catatan = new Catatan(this);
        Penyimpan.bersihkanSementara(this);
        akar = new FrameLayout(this);
        akar.setBackgroundColor(getColor(R.color.kertas));
        setContentView(akar);
        ViewCompat.setOnApplyWindowInsetsListener(akar, (v, in) -> {
            jarak = in.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            papanKetik = in.getInsets(WindowInsetsCompat.Type.ime()).bottom;
            terapkanJarak();
            return WindowInsetsCompat.CONSUMED;
        });
        try {
            muka = new LayarMuka(this);
            peramban = new Peramban(this);
        } catch (RuntimeException e) {
            // WebView sedang diperbarui atau dimatikan di pengaturan HP
            muka = null;
            tanpaWebView();
            return;
        }
        akar.addView(muka.wadah, new FrameLayout.LayoutParams(Tampilan.ISI, Tampilan.ISI));
        akar.addView(peramban.wadah, new FrameLayout.LayoutParams(Tampilan.ISI, Tampilan.ISI));
        peramban.wadah.setVisibility(View.GONE);
        akar.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);        // tanpa ini pembaca layar bisa tetap mengingat isi layar lama
        ViewCompat.setAccessibilityPaneTitle(muka.wadah, "Menu muka");
        ViewCompat.setAccessibilityPaneTitle(peramban.wadah, "Browser");
        sembunyikanLatar(false);
        bilah(true);
        if (!Tab.didukung()) akar.post(this::webViewLama);
        if (lama == null || !lama.getBoolean("dibuka")) olahIntent(getIntent());
        if (lama != null && lama.getBoolean("browser")) bukaBrowser();
    }

    /** Komponen web yang tidak pernah diperbarui: menu tetap terbuka, tapi pengguna tahu kenapa sebagian fitur tidak jalan. */
    private void webViewLama() {
        android.content.pm.PackageInfo w = androidx.webkit.WebViewCompat.getCurrentWebViewPackage(this);
        String versi = w == null || w.versionName == null ? "" : " (versi " + w.versionName.split("\\.")[0] + ")";
        Lembar l = new Lembar(this, "Perbarui Android System WebView", null);
        l.paragraf("Komponen itu di HP ini terlalu lama" + versi + ". Kamera bisa tidak jalan dan browser belum bisa memakai filter sampai diperbarui lewat Play Store.");
        l.tombol("Nanti saja", null, "Buka Play Store", this::bukaPlayStoreWebView);
        tampilkan(l);
    }

    void bukaPlayStoreWebView() {
        // di Android 7 sampai 9 komponen webnya adalah Chrome
        String paket = Build.VERSION.SDK_INT < 29 ? "com.android.chrome" : "com.google.android.webview";
        bukaLuar(new Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=" + paket)));
    }

    private void tanpaWebView() {
        Lembar l = new Lembar(this, "Android System WebView belum siap", this::finish);
        l.paragraf("Salin Rupa memakai komponen itu untuk kamera dan browser. Perbarui atau nyalakan lewat Play Store, lalu buka lagi aplikasinya.");
        l.tombol("Tutup", this::finish, "Buka Play Store", () -> {
            bukaPlayStoreWebView();
            finish();
        });
        akar.post(() -> tampilkan(l));
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        setIntent(i);
        olahIntent(i);
    }

    /** Tautan yang dibuka dari aplikasi lain dengan Salin Rupa. */
    private void olahIntent(Intent i) {
        if (i == null || !Intent.ACTION_VIEW.equals(i.getAction()) || i.getData() == null || muka == null) return;
        String s = i.getData().getScheme();
        if (!"http".equalsIgnoreCase(s) && !"https".equalsIgnoreCase(s)) return;
        bukaBrowser();
        peramban.bukaTabBaru(i.getData().toString());
    }

    @Override
    protected void onSaveInstanceState(Bundle b) {
        super.onSaveInstanceState(b);
        b.putBoolean("dibuka", true);
        b.putBoolean("browser", peramban != null && peramban.terlihat());
    }

    /* ---------- pindah layar ---------- */

    void bukaBrowser() {
        muka.sembunyi();
        peramban.tampil();
        bilah(true);
    }

    void keMenu() {
        peramban.sembunyi();
        muka.tampil();
        bilah(true);
    }

    /** latarTerang: false saat kamera penuh layar, supaya ikon jam dan baterai tetap terbaca. */
    void bilah(boolean ikutTema) {
        boolean malam = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES, gelap = ikutTema && !malam;
        WindowInsetsControllerCompat c = WindowCompat.getInsetsController(getWindow(), akar);
        c.setAppearanceLightStatusBars(gelap);
        // Android 10 ke atas memberi latar bilah navigasi sendiri; versi lama perlu diberi warna supaya tombolnya terbaca
        if (Build.VERSION.SDK_INT >= 26) c.setAppearanceLightNavigationBars(gelap);
        if (Build.VERSION.SDK_INT >= 26 && Build.VERSION.SDK_INT < 29) getWindow().setNavigationBarColor(ikutTema ? getColor(R.color.kertas) & 0x00FFFFFF | 0xE6000000 : 0x66000000);
    }

    /** Layar tidak meredup selama masih ada yang memakai kamera. */
    void layarMenyala(String siapa, boolean ya) {
        if (ya) penyala.add(siapa);
        else penyala.remove(siapa);
        if (penyala.isEmpty()) getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }

    private void terapkanJarak() {
        int bawah = Math.max(jarak.bottom, papanKetik);
        if (muka != null) muka.jarak(jarak.left, jarak.top, jarak.right, bawah);
        if (peramban != null) peramban.jarak(jarak.left, jarak.top, jarak.right, bawah, papanKetik > 0);
        for (Lembar l : lembar) l.jarak(jarak.left, jarak.right, bawah);
    }

    /* ---------- lembar ---------- */

    void tampilkan(Lembar l) {
        tutupPapanKetik();
        l.saatLepas = () -> {
            lembar.remove(l);
            sembunyikanLatar(!lembar.isEmpty());
        };
        lembar.push(l);
        sembunyikanLatar(true);
        l.jarak(jarak.left, jarak.right, Math.max(jarak.bottom, papanKetik));
        l.buka(akar);
    }

    /** Pembaca layar hanya membaca lembar yang terbuka, bukan halaman di belakangnya. */
    private void sembunyikanLatar(boolean ya) {
        int n = ya ? View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS : View.IMPORTANT_FOR_ACCESSIBILITY_YES;
        if (muka != null) muka.wadah.setImportantForAccessibility(n);
        if (peramban != null) peramban.wadah.setImportantForAccessibility(n);
    }

    void pesan(String s) {
        Toast.makeText(this, s, Toast.LENGTH_LONG).show();
    }

    void tutupPapanKetik() {
        View f = getCurrentFocus();
        InputMethodManager m = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        m.hideSoftInputFromWindow((f == null ? akar : f).getWindowToken(), 0);
    }

    /* ---------- layar penuh (video) ---------- */

    void masukLayarPenuh(View v) {
        keluarLayarPenuh();
        layarPenuh = v;
        v.setBackgroundColor(0xFF000000);
        akar.addView(v, new FrameLayout.LayoutParams(Tampilan.ISI, Tampilan.ISI));
        WindowInsetsControllerCompat c = WindowCompat.getInsetsController(getWindow(), akar);
        c.setSystemBarsBehavior(WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
        c.hide(WindowInsetsCompat.Type.systemBars());
    }

    void keluarLayarPenuh() {
        if (layarPenuh == null) return;
        akar.removeView(layarPenuh);
        layarPenuh = null;
        WindowCompat.getInsetsController(getWindow(), akar).show(WindowInsetsCompat.Type.systemBars());
    }

    /* ---------- izin HP dan hasil dari aplikasi lain ---------- */

    void mintaIzin(Consumer<Boolean> f, String... izin) {
        List<String> kurang = new ArrayList<>();
        for (String s : izin) if (checkSelfPermission(s) != PackageManager.PERMISSION_GRANTED) kurang.add(s);
        if (kurang.isEmpty()) {
            f.accept(true);
            return;
        }
        int k = nomor++;
        tungguIzin.put(k, f);
        requestPermissions(kurang.toArray(new String[0]), k);
    }

    @Override
    public void onRequestPermissionsResult(int k, String[] izin, int[] hasil) {
        super.onRequestPermissionsResult(k, izin, hasil);
        Consumer<Boolean> f = tungguIzin.get(k);
        if (f == null) return;
        tungguIzin.remove(k);
        boolean ya = hasil.length > 0;
        for (int h : hasil) if (h != PackageManager.PERMISSION_GRANTED) ya = false;
        f.accept(ya);
    }

    /** Kamera sudah pernah ditolak permanen: jelaskan dan tawarkan membuka pengaturan. */
    void jelaskanIzin(boolean kamera, boolean mikrofon) {
        String apa = kamera && mikrofon ? "kamera dan mikrofon" : kamera ? "kamera" : "mikrofon";
        Lembar l = new Lembar(this, "Izin " + apa + " belum ada", null);
        l.paragraf("Buka pengaturan HP, pilih Izin, lalu izinkan " + apa + " untuk Salin Rupa.");
        l.tombol("Nanti saja", null, "Buka pengaturan", this::bukaSetelan);
        tampilkan(l);
    }

    void bukaSetelan() {
        bukaLuar(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", getPackageName(), null)));
    }

    void untukHasil(Intent i, Consumer<Intent> f) {
        int k = nomor++;
        tungguHasil.put(k, f);
        try {
            startActivityForResult(i, k);
        } catch (ActivityNotFoundException | SecurityException e) {
            tungguHasil.remove(k);
            pesan("Tidak ada aplikasi yang bisa dipakai untuk ini.");
            f.accept(null);
        }
    }

    @Override
    protected void onActivityResult(int k, int kode, Intent i) {
        super.onActivityResult(k, kode, i);
        Consumer<Intent> f = tungguHasil.get(k);
        if (f == null) return;
        tungguHasil.remove(k);
        f.accept(kode == RESULT_OK ? i == null ? new Intent() : i : null);
    }

    boolean bukaLuar(Intent i) {
        try {
            startActivity(i);
            return true;
        } catch (ActivityNotFoundException | SecurityException e) {
            pesan("Tidak ada aplikasi yang bisa membuka ini.");
            return false;
        }
    }

    void bagikanTeks(String s) {
        bukaLuar(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, s), "Bagikan tautan"));
    }

    void bagikanBerkas(Uri u, String mime) {
        Intent i = new Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        i.setClipData(android.content.ClipData.newRawUri(null, u));
        bukaLuar(Intent.createChooser(i, "Bagikan"));
    }

    static String[] izinUntuk(boolean kamera, boolean mikrofon) {
        if (kamera && mikrofon) return new String[]{Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO};
        return new String[]{kamera ? Manifest.permission.CAMERA : Manifest.permission.RECORD_AUDIO};
    }

    /* ---------- siklus hidup ---------- */

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        if (muka == null) {
            finish();
            return;
        }
        if (layarPenuh != null) {
            peramban.keluarLayarPenuh();
            return;
        }
        if (!lembar.isEmpty()) {
            lembar.peek().tutup(true);
            return;
        }
        if (peramban.terlihat()) {
            peramban.kembali();
            return;
        }
        muka.kembali(() -> moveTaskToBack(true));
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (muka == null) return;
        if (peramban.terlihat()) peramban.lanjut();
        else muka.lanjut();
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (muka == null) return;
        peramban.jeda();
        muka.jeda();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (muka == null) return;
        peramban.hancurkan();
        muka.hancurkan();
    }
}
