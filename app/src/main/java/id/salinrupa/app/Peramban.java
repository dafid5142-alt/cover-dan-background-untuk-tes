package id.salinrupa.app;

import android.annotation.SuppressLint;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.net.ConnectivityManager;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.Message;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.webkit.CookieManager;
import android.webkit.HttpAuthHandler;
import android.webkit.PermissionRequest;
import android.webkit.WebChromeClient;
import android.webkit.WebStorage;
import android.webkit.WebView;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Space;
import android.widget.Switch;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.view.AccessibilityDelegateCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat;

import java.net.URISyntaxException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/** Browser: bilah alamat, tab, halaman awal, izin kamera per situs, dan pilihan muka yang diterima situs. */
final class Peramban {
    final UtamaActivity act;
    final LinearLayout wadah;
    final IzinSitus izin = new IzinSitus();
    final Unduhan unduhan;
    final Unggahan unggahan;
    private final List<Tab> tab = new ArrayList<>();
    private Tab aktif;
    private List<Catatan.Isi> tabLama;

    private final ImageButton gembok, bersih, menu;
    private final EditText kolom;
    private final PasFoto chip;
    private final TextView jumlahTab;
    private final ProgressBar maju;
    private final FrameLayout isi;
    private final ScrollView awal, saran;
    private final LinearLayout awalIsi, saranIsi, galat, cari, infoBuram;
    private final TextView galatJudul, galatIsi, hasilCari;
    private final EditText kolomCari;
    private final PasFoto awalFoto;
    private final TextView awalNama, awalKet;
    private final LinearLayout pintasan;
    private boolean mengetik;
    private final Handler jam = new Handler(Looper.getMainLooper());
    private final Runnable simpanTab = this::simpanTab;
    private WebChromeClient.CustomViewCallback penuh;

    /* izin kamera ditanyakan satu per satu */
    private static final class Tanya {
        Tab t;
        PermissionRequest r;
        String asal;
        boolean kamera, mikrofon;
        int cara;
    }

    private final ArrayDeque<Tanya> antre = new ArrayDeque<>();
    private Tanya ditanya;
    private Lembar lembarIzin;
    private boolean lembarGagal;

    Peramban(UtamaActivity act) {
        this.act = act;
        unduhan = new Unduhan(act);
        unggahan = new Unggahan(act);
        tabLama = act.catatan.tab();
        wadah = new LinearLayout(act);
        wadah.setOrientation(LinearLayout.VERTICAL);
        wadah.setBackgroundColor(act.getColor(R.color.kertas));
        wadah.setFocusableInTouchMode(true);        // supaya kolom alamat tidak merebut fokus sendiri
        wadah.setClickable(true);
        ViewCompat.setAccessibilityDelegate(wadah, new AccessibilityDelegateCompat() {
            @Override
            public void onInitializeAccessibilityNodeInfo(@NonNull View v, @NonNull AccessibilityNodeInfoCompat i) {
                super.onInitializeAccessibilityNodeInfo(v, i);
                i.setClickable(false);          // bagi pembaca layar ini hanya wadah, bukan tombol
                i.setFocusable(false);
            }
        });

        /* bilah atas */
        LinearLayout bilah = new LinearLayout(act);
        bilah.setGravity(Gravity.CENTER_VERTICAL);
        bilah.setPadding(dp(10), dp(6), dp(2), dp(6));
        LinearLayout kotak = new LinearLayout(act);
        kotak.setGravity(Gravity.CENTER_VERTICAL);
        kotak.setBackground(Tampilan.kotak(act, R.color.isian, 3));
        gembok = Tampilan.ikon(act, R.drawable.ic_cari, "Keterangan situs");
        gembok.setOnClickListener(v -> {
            if (mengetik) return;
            if (aktif.kosong()) mulaiMengetik();
            else lembarSitus();
        });
        kotak.addView(gembok, new LinearLayout.LayoutParams(dp(40), dp(44)));
        kolom = new EditText(act);
        kolom.setBackground(null);
        kolom.setPadding(0, 0, dp(8), 0);
        kolom.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16.5f);
        kolom.setTypeface(Tampilan.huruf(act, 550, 100));
        kolom.setTextColor(act.getColor(R.color.tinta));
        kolom.setHintTextColor(act.getColor(R.color.samar));
        kolom.setHint("Cari atau ketik alamat");
        kolom.setSingleLine(true);
        kolom.setSelectAllOnFocus(true);
        kolom.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        kolom.setImeOptions(EditorInfo.IME_ACTION_GO | EditorInfo.IME_FLAG_NO_FULLSCREEN);
        kolom.setOnFocusChangeListener((v, ada) -> {
            if (ada && !mengetik) mulaiMengetik();
        });
        kolom.setOnEditorActionListener((v, aksi, e) -> {
            if (aksi == EditorInfo.IME_ACTION_GO || e != null && e.getAction() == android.view.KeyEvent.ACTION_DOWN && e.getKeyCode() == android.view.KeyEvent.KEYCODE_ENTER) {
                bukaKetikan(kolom.getText().toString());
                return true;
            }
            return false;
        });
        kolom.addTextChangedListener(new Pengamat(() -> {
            if (mengetik) isiSaran(kolom.getText().toString());
        }));
        kotak.addView(kolom, new LinearLayout.LayoutParams(0, dp(44), 1));
        bersih = Tampilan.ikon(act, R.drawable.ic_silang, "Hapus ketikan");
        bersih.setVisibility(View.GONE);
        bersih.setOnClickListener(v -> kolom.setText(""));
        kotak.addView(bersih, new LinearLayout.LayoutParams(dp(42), dp(44)));
        bilah.addView(kotak, new LinearLayout.LayoutParams(0, dp(44), 1));
        chip = new PasFoto(act, 2);
        chip.setPadding(dp(8), dp(3), dp(8), dp(3));
        chip.setClickable(true);
        chip.setFocusable(true);
        chip.setOnClickListener(v -> lembarMuka());
        bilah.addView(chip, new LinearLayout.LayoutParams(dp(46), dp(46)));
        jumlahTab = Tampilan.teks(act, "1", 13.5f, R.color.tinta, 750);
        jumlahTab.setGravity(Gravity.CENTER);
        jumlahTab.setBackground(Tampilan.tepi(act, R.color.tinta, 2, 4));
        FrameLayout tombolTab = new FrameLayout(act);
        tombolTab.addView(jumlahTab, new FrameLayout.LayoutParams(dp(23), dp(23), Gravity.CENTER));
        tombolTab.setBackground(Tampilan.riakBulat(act));
        tombolTab.setClickable(true);
        tombolTab.setFocusable(true);
        tombolTab.setContentDescription("Daftar tab");
        tombolTab.setOnClickListener(v -> lembarTab());
        bilah.addView(tombolTab, new LinearLayout.LayoutParams(dp(42), dp(46)));
        menu = Tampilan.ikon(act, R.drawable.ic_titik, "Menu");
        menu.setOnClickListener(v -> lembarMenu());
        bilah.addView(menu, new LinearLayout.LayoutParams(dp(40), dp(46)));
        wadah.addView(bilah, new LinearLayout.LayoutParams(Tampilan.ISI, dp(56)));
        maju = new ProgressBar(act, null, android.R.attr.progressBarStyleHorizontal);
        maju.setMax(100);
        maju.setProgressDrawable(garisMaju());
        wadah.addView(maju, new LinearLayout.LayoutParams(Tampilan.ISI, dp(2.5f)));

        /* cari di halaman */
        cari = new LinearLayout(act);
        cari.setGravity(Gravity.CENTER_VERTICAL);
        cari.setPadding(dp(16), 0, dp(2), 0);
        cari.setVisibility(View.GONE);
        kolomCari = new EditText(act);
        kolomCari.setBackground(null);
        kolomCari.setHint("Cari di halaman");
        kolomCari.setHintTextColor(act.getColor(R.color.samar));
        kolomCari.setTextColor(act.getColor(R.color.tinta));
        kolomCari.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16.5f);
        kolomCari.setTypeface(Tampilan.huruf(act, 500, 100));
        kolomCari.setSingleLine(true);
        kolomCari.setImeOptions(EditorInfo.IME_ACTION_SEARCH | EditorInfo.IME_FLAG_NO_FULLSCREEN);
        kolomCari.addTextChangedListener(new Pengamat(() -> {
            if (cari.getVisibility() == View.VISIBLE) aktif.web.findAllAsync(kolomCari.getText().toString());
        }));
        kolomCari.setOnEditorActionListener((v, a, e) -> {
            aktif.web.findNext(true);
            act.tutupPapanKetik();
            return true;
        });
        cari.addView(kolomCari, new LinearLayout.LayoutParams(0, dp(48), 1));
        hasilCari = Tampilan.teks(act, "", 14, R.color.samar, 500);
        cari.addView(hasilCari);
        cari.addView(tombolCari(R.drawable.ic_atas, "Sebelumnya", () -> aktif.web.findNext(false)));
        cari.addView(tombolCari(R.drawable.ic_bawah, "Berikutnya", () -> aktif.web.findNext(true)));
        cari.addView(tombolCari(R.drawable.ic_silang, "Tutup pencarian", this::tutupCari));
        wadah.addView(cari, new LinearLayout.LayoutParams(Tampilan.ISI, dp(48)));

        /* pemberitahuan saat situs menerima gambar buram */
        infoBuram = new LinearLayout(act);
        infoBuram.setGravity(Gravity.CENTER_VERTICAL);
        infoBuram.setBackgroundColor(act.getColor(R.color.isian));
        infoBuram.setPadding(dp(16), dp(8), dp(10), dp(8));
        infoBuram.addView(Tampilan.teks(act, "Wajah belum terlihat, jadi situs menerima gambar buram.", 15, R.color.tinta, 500), new LinearLayout.LayoutParams(0, Tampilan.PAS, 1));
        TextView pakaiAsli = Tampilan.tombol(act, "Pakai muka asli", false);
        pakaiAsli.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        pakaiAsli.setOnClickListener(v -> gantiMuka(act.atur::pakaiMukaAsli));
        LinearLayout.LayoutParams jarakAsli = new LinearLayout.LayoutParams(Tampilan.PAS, Tampilan.PAS);
        jarakAsli.setMarginStart(dp(12));
        infoBuram.addView(pakaiAsli, jarakAsli);
        infoBuram.setVisibility(View.GONE);
        wadah.addView(infoBuram, new LinearLayout.LayoutParams(Tampilan.ISI, Tampilan.PAS));

        /* isi */
        isi = new FrameLayout(act);
        wadah.addView(isi, new LinearLayout.LayoutParams(Tampilan.ISI, 0, 1));
        awal = new ScrollView(act);
        awal.setBackgroundColor(act.getColor(R.color.kertas));
        awalIsi = new LinearLayout(act);
        awalIsi.setOrientation(LinearLayout.VERTICAL);
        awal.addView(awalIsi);
        LinearLayout atas = new LinearLayout(act);
        atas.setPadding(dp(18), dp(20), dp(18), dp(4));
        awalFoto = new PasFoto(act, 2);
        atas.addView(awalFoto, new LinearLayout.LayoutParams(dp(108), dp(140)));
        LinearLayout ket = new LinearLayout(act);
        ket.setOrientation(LinearLayout.VERTICAL);
        ket.setPadding(dp(16), 0, 0, 0);
        ket.addView(Tampilan.teks(act, "Kamera di browser ini", 15, R.color.samar, 500));
        awalNama = Tampilan.judul(act, "", 30);
        ket.addView(awalNama);
        ket.addView(new Space(act), new LinearLayout.LayoutParams(1, 0, 1));
        TextView ganti = Tampilan.tombol(act, "Ganti muka", false);
        ganti.setOnClickListener(v -> lembarMuka());
        ket.addView(ganti, new LinearLayout.LayoutParams(Tampilan.PAS, Tampilan.PAS));
        atas.addView(ket, new LinearLayout.LayoutParams(0, Tampilan.ISI, 1));
        awalIsi.addView(atas);
        awalKet = Tampilan.teks(act, "", 16, R.color.tinta, 450);
        awalKet.setLineSpacing(0, 1.12f);
        awalKet.setPadding(dp(18), dp(12), dp(18), dp(14));
        awalIsi.addView(awalKet);
        if (!Tab.didukung()) {
            LinearLayout b = Tampilan.baris(act, R.drawable.ic_awas, "Perbarui Android System WebView", "Versi di HP ini terlalu lama, jadi kamera belum bisa difilter di browser. Ketuk untuk memperbarui.");
            b.setOnClickListener(v -> act.bukaPlayStoreWebView());
            awalIsi.addView(b);
        }
        awalIsi.addView(Tampilan.garis(act));
        pintasan = new LinearLayout(act);
        pintasan.setOrientation(LinearLayout.VERTICAL);
        awalIsi.addView(pintasan);
        isi.addView(awal, new FrameLayout.LayoutParams(Tampilan.ISI, Tampilan.ISI));

        galat = new LinearLayout(act);
        galat.setOrientation(LinearLayout.VERTICAL);
        galat.setGravity(Gravity.CENTER_VERTICAL);
        galat.setBackgroundColor(act.getColor(R.color.kertas));
        galat.setPadding(dp(24), dp(24), dp(24), dp(64));
        galat.setClickable(true);
        galatJudul = Tampilan.judul(act, "", 26);
        galat.addView(galatJudul);
        galatIsi = Tampilan.teks(act, "", 16.5f, R.color.tinta, 450);
        galatIsi.setPadding(0, dp(8), 0, dp(20));
        galatIsi.setLineSpacing(0, 1.12f);
        galat.addView(galatIsi);
        TextView lagi = Tampilan.tombol(act, "Coba lagi", true);
        lagi.setOnClickListener(v -> aktif.muatUlang());
        galat.addView(lagi, new LinearLayout.LayoutParams(Tampilan.PAS, Tampilan.PAS));
        galat.setVisibility(View.GONE);
        isi.addView(galat, new FrameLayout.LayoutParams(Tampilan.ISI, Tampilan.ISI));

        saran = new ScrollView(act);
        saran.setBackgroundColor(act.getColor(R.color.kertas));
        saranIsi = new LinearLayout(act);
        saranIsi.setOrientation(LinearLayout.VERTICAL);
        saran.addView(saranIsi);
        saran.setVisibility(View.GONE);
        isi.addView(saran, new FrameLayout.LayoutParams(Tampilan.ISI, Tampilan.ISI));
    }

    private android.graphics.drawable.Drawable garisMaju() {
        android.graphics.drawable.ClipDrawable isi = new android.graphics.drawable.ClipDrawable(Tampilan.kotak(act, R.color.biru, 0), Gravity.START, android.graphics.drawable.ClipDrawable.HORIZONTAL);
        android.graphics.drawable.LayerDrawable l = new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{Tampilan.kotak(act, R.color.garis, 0), isi});
        l.setId(0, android.R.id.background);
        l.setId(1, android.R.id.progress);
        return l;
    }

    private int dp(float v) {
        return Tampilan.dp(act, v);
    }

    private ImageButton tombolCari(int g, String ket, Runnable f) {
        ImageButton b = Tampilan.ikon(act, g, ket);
        b.setOnClickListener(v -> f.run());
        b.setLayoutParams(new LinearLayout.LayoutParams(dp(44), dp(48)));
        return b;
    }

    /* ---------- tampil dan sembunyi ---------- */

    boolean terlihat() {
        return wadah.getVisibility() == View.VISIBLE;
    }

    void tampil() {
        if (tab.isEmpty()) tampilTab(tambah(null));
        wadah.setVisibility(View.VISIBLE);
        aktif.lanjut();
        segarkanMuka();
        for (Tab t : tab) t.siarkanPengaturan();
        segarkan(aktif);
    }

    void sembunyi() {
        selesaiMengetik();
        tutupCari();
        act.tutupPapanKetik();
        wadah.setVisibility(View.GONE);
        if (aktif != null) aktif.jeda();
    }

    void lanjut() {
        for (Tab t : tab) if (t == aktif || t.kameraMenyala()) t.lanjut();
    }

    void jeda() {
        simpanTab();
        CookieManager.getInstance().flush();
        for (Tab t : tab) if (t == aktif || t.kameraMenyala()) t.tinggal();
    }

    /** Daftar tab disimpan sebentar setelah berubah, jadi tetap ada walau aplikasi ditutup paksa. */
    private void simpanTabNanti() {
        jam.removeCallbacks(simpanTab);
        jam.postDelayed(simpanTab, 1500);
    }

    private void simpanTab() {
        jam.removeCallbacks(simpanTab);
        List<Catatan.Isi> l = new ArrayList<>();
        for (Tab t : tab) if (!t.kosong() && !Alamat.halamanTes(t.alamat)) l.add(new Catatan.Isi(t.alamat, t.judul, 0));
        l.addAll(tabLama);
        while (l.size() > 30) l.remove(l.size() - 1);
        act.catatan.simpanTab(l);
    }

    void hancurkan() {
        jam.removeCallbacksAndMessages(null);
        for (Tab t : tab) t.hancurkan();
        tab.clear();
    }

    void jarak(int kiri, int atas, int kanan, int bawah, boolean papan) {
        wadah.setPadding(kiri, atas, kanan, bawah);
        if (!papan && mengetik && !kolom.hasFocus()) selesaiMengetik();
    }

    /** Tombol kembali HP. */
    void kembali() {
        if (mengetik) selesaiMengetik();
        else if (cari.getVisibility() == View.VISIBLE) tutupCari();
        else if (!aktif.kosong() && aktif.web.canGoBack()) aktif.web.goBack();
        else if (aktif.induk != null && tab.contains(aktif.induk)) {
            Tab i = aktif.induk;
            tutupTab(aktif);
            tampilTab(i);
        } else if (!aktif.kosong() && !aktif.kameraMenyala()) {
            Tab lama = aktif;
            int n = tab.indexOf(lama);
            Tab b = new Tab(this, null);
            tab.add(n, b);
            tampilTab(b);
            tutupTab(lama);
        } else keMenu();
    }

    private void keMenu() {
        Tab pemakai = null;
        for (Tab t : tab) if (t.kameraMenyala()) pemakai = t;
        if (pemakai == null) {
            act.keMenu();
            return;
        }
        Lembar l = new Lembar(act, "Kamera masih dipakai", null);
        l.paragraf(pemakai.asalKamera() + " sedang memakai kamera. Kalau kamu kembali ke menu, kameranya dimatikan.");
        l.tombol("Tetap di sini", null, "Matikan kamera", () -> {
            for (Tab t : tab) if (t.kameraMenyala()) t.matikanKamera();
            act.keMenu();
        });
        act.tampilkan(l);
    }

    /* ---------- tab ---------- */

    private Tab tambah(Tab induk) {
        Tab t = new Tab(this, induk);
        int n = induk == null ? -1 : tab.indexOf(induk);
        if (n < 0) tab.add(t);
        else tab.add(n + 1, t);
        return t;
    }

    /** Jendela baru yang diminta halaman lewat sentuhan. */
    Tab tabDari(Tab induk) {
        Tab t = tambah(induk);
        t.alamat = "about:blank";
        tampilTab(t);
        return t;
    }

    void bukaTabBaru(String url) {
        Tab t = aktif != null && aktif.kosong() ? aktif : tambah(null);
        tampilTab(t);
        t.buka(url, null);
    }

    private void tabBaru() {
        Tab kosong = null;
        for (Tab t : tab) if (t.kosong()) kosong = t;
        tampilTab(kosong == null ? tambah(null) : kosong);
    }

    private void tampilTab(Tab t) {
        selesaiMengetik();
        tutupCari();
        if (t != aktif) {
            Tab lama = aktif;
            aktif = t;
            if (t.wadah.getParent() != null) isi.removeView(t.wadah);
            isi.addView(t.wadah, isi.indexOfChild(awal), new FrameLayout.LayoutParams(Tampilan.ISI, Tampilan.ISI));
            if (lama != null && lama != t) {
                lama.jeda();
                lepasBilaPerlu(lama);
            }
            t.lanjut();
        }
        segarkan(t);
    }

    /** Tab di belakang dilepas dari layar, kecuali kameranya sedang dipakai supaya gambar yang dikirim tetap lancar. */
    private void lepasBilaPerlu(Tab t) {
        if (t != aktif && !t.kameraMenyala() && t.wadah.getParent() == isi) isi.removeView(t.wadah);
    }

    void tutupTab(Tab t) {
        int n = tab.indexOf(t);
        if (n < 0) return;
        tab.remove(n);
        if (t == aktif) {
            aktif = null;
            if (tab.isEmpty()) tambah(null);
            tampilTab(tab.get(Math.min(n, tab.size() - 1)));
        }
        isi.removeView(t.wadah);
        t.hancurkan();
        segarkan(aktif);
    }

    private void lembarTab() {
        selesaiMengetik();
        Lembar l = new Lembar(act, "Tab", null);
        isiTab(l);
        l.tombol(tab.size() > 1 ? "Tutup semua" : null, () -> {
            for (Tab t : new ArrayList<>(tab)) tutupTab(t);
            tabBaru();
        }, "Tab baru", this::tabBaru);
        act.tampilkan(l);
    }

    private void isiTab(Lembar l) {
        l.isi.removeAllViews();
        for (Tab t : new ArrayList<>(tab)) {
            String nama = t.kosong() ? "Tab baru" : Alamat.halamanTes(t.alamat) ? "Tes kamera" : t.judul.isEmpty() ? Alamat.pendek(t.alamat) : t.judul;
            String kecil = t.kameraMenyala() ? "Kamera dipakai " + t.asalKamera() : t.kosong() ? null : Alamat.pendek(t.alamat);
            LinearLayout b = Tampilan.baris(act, t.kameraMenyala() ? R.drawable.ic_kamera : R.drawable.ic_bumi, nama, kecil);
            if (t == aktif) b.setBackground(Tampilan.sentuh(act, Tampilan.kotak(act, R.color.isian, 0), 0));
            b.setOnClickListener(v -> {
                l.tutup(false);
                tampilTab(t);
            });
            b.setPadding(dp(18), dp(7), dp(6), dp(7));
            ImageButton x = Tampilan.ikon(act, R.drawable.ic_silang, "Tutup tab " + nama);
            x.setOnClickListener(v -> {
                tutupTab(t);
                isiTab(l);
            });
            b.addView(x, new LinearLayout.LayoutParams(dp(46), dp(46)));
            l.isi.addView(b);
        }
        if (tabLama.isEmpty()) return;
        l.isi.addView(kepala("Dibuka sebelumnya"));
        for (Catatan.Isi i : new ArrayList<>(tabLama)) {
            LinearLayout b = Tampilan.baris(act, R.drawable.ic_riwayat, i.judul, Alamat.pendek(i.url));
            b.setOnClickListener(v -> {
                l.tutup(false);
                tabLama.remove(i);
                bukaTabBaru(i.url);
            });
            b.setPadding(dp(18), dp(7), dp(6), dp(7));
            ImageButton x = Tampilan.ikon(act, R.drawable.ic_silang, "Hapus " + i.judul);
            x.setOnClickListener(v -> {
                tabLama.remove(i);
                isiTab(l);
            });
            b.addView(x, new LinearLayout.LayoutParams(dp(46), dp(46)));
            l.isi.addView(b);
        }
    }

    private TextView kepala(String s) {
        TextView t = Tampilan.teks(act, s, 15, R.color.samar, 650);
        t.setPadding(dp(18), dp(16), dp(18), dp(4));
        return t;
    }

    /* ---------- bilah alamat ---------- */

    private void mulaiMengetik() {
        if (mengetik) return;
        mengetik = true;
        tutupCari();
        kolom.setText(aktif.kosong() || Alamat.halamanTes(aktif.alamat) ? "" : aktif.alamat);
        kolom.requestFocus();
        kolom.selectAll();
        bersih.setVisibility(View.VISIBLE);
        gembok.setImageResource(R.drawable.ic_cari);
        for (View v : new View[]{chip, (View) jumlahTab.getParent(), menu}) v.setVisibility(View.GONE);
        ((InputMethodManager) act.getSystemService(Context.INPUT_METHOD_SERVICE)).showSoftInput(kolom, 0);
        saran.setVisibility(View.VISIBLE);
        isiSaran("");
    }

    private void selesaiMengetik() {
        if (!mengetik) return;
        mengetik = false;
        act.tutupPapanKetik();
        kolom.clearFocus();
        wadah.requestFocus();
        bersih.setVisibility(View.GONE);
        saran.setVisibility(View.GONE);
        for (View v : new View[]{chip, (View) jumlahTab.getParent(), menu}) v.setVisibility(View.VISIBLE);
        if (aktif != null) segarkan(aktif);
    }

    private void bukaKetikan(String s) {
        String u = Alamat.keUrl(s);
        if (u == null) return;
        selesaiMengetik();
        aktif.buka(u, s);
    }

    private void isiSaran(String s) {
        saranIsi.removeAllViews();
        String q = s.equals(aktif.alamat) ? "" : s.trim();
        if (!q.isEmpty()) {
            boolean p = Alamat.pencarian(q);
            LinearLayout b = Tampilan.baris(act, p ? R.drawable.ic_cari : R.drawable.ic_bumi, q, p ? "Cari di Google" : "Buka alamat ini");
            b.setOnClickListener(v -> bukaKetikan(q));
            saranIsi.addView(b);
        }
        for (Catatan.Isi i : act.catatan.saran(q, 12)) {
            LinearLayout b = Tampilan.baris(act, act.catatan.ditandai(i.url) ? R.drawable.ic_bintang : R.drawable.ic_riwayat, i.judul, Alamat.pendek(i.url));
            b.setOnClickListener(v -> {
                selesaiMengetik();
                aktif.buka(i.url, null);
            });
            saranIsi.addView(b);
        }
    }

    /** Menyamakan bilah dan isi layar dengan keadaan tab yang sedang dibuka. */
    void segarkan(Tab t) {
        simpanTabNanti();
        jumlahTab.setText(String.valueOf(Math.min(99, Math.max(1, tab.size()))));
        ((View) jumlahTab.getParent()).setContentDescription("Daftar tab, " + tab.size() + " terbuka");
        if (t != aktif || aktif == null) return;
        boolean kosong = t.kosong();
        if (!mengetik) {
            kolom.setText(Alamat.untukBilah(t.alamat));
            gembok.setImageResource(kosong ? R.drawable.ic_cari : Alamat.halamanTes(t.alamat) ? R.drawable.ic_kamera : Alamat.aman(t.alamat) ? R.drawable.ic_kunci : R.drawable.ic_awas);
            gembok.setContentDescription(kosong ? "Cari" : Alamat.aman(t.alamat) ? "Sambungan aman, keterangan situs" : "Sambungan tidak aman, keterangan situs");
        }
        awal.setVisibility(kosong ? View.VISIBLE : View.GONE);
        t.wadah.setVisibility(kosong ? View.INVISIBLE : View.VISIBLE);
        boolean salah = !kosong && t.galatJudul != null;
        galat.setVisibility(salah ? View.VISIBLE : View.GONE);
        if (salah) {
            galatJudul.setText(t.galatJudul);
            galatIsi.setText(t.galatIsi);
        }
        if (kosong) isiPintasan();
        infoBuram.setVisibility(!kosong && t.kirimBuram() ? View.VISIBLE : View.GONE);
        kemajuan(t);
        chip.nyala(adaKamera());
    }

    void kemajuan(Tab t) {
        if (t != aktif) return;
        boolean jalan = t.kemajuan < 100 && !t.kosong();
        maju.setProgress(jalan ? Math.max(8, t.kemajuan) : 0);
    }

    private boolean adaKamera() {
        for (Tab t : tab) if (t.kameraMenyala()) return true;
        return false;
    }

    private void isiPintasan() {
        pintasan.removeAllViews();
        LinearLayout tes = Tampilan.baris(act, R.drawable.ic_kamera, "Tes kamera", "Lihat gambar yang diterima situs dari kameramu");
        tes.setOnClickListener(v -> aktif.buka(Alamat.TES, null));
        pintasan.addView(tes);
        List<Catatan.Isi> l = act.catatan.bookmark();
        if (l.isEmpty()) {
            l.add(new Catatan.Isi("https://www.google.com/", "Google", 0));
            l.add(new Catatan.Isi("https://www.youtube.com/", "YouTube", 0));
        }
        for (Catatan.Isi i : l) {
            LinearLayout b = Tampilan.baris(act, act.catatan.ditandai(i.url) ? R.drawable.ic_bintang : R.drawable.ic_bumi, i.judul, Alamat.pendek(i.url));
            b.setOnClickListener(v -> aktif.buka(i.url, null));
            pintasan.addView(b);
        }
    }

    /* ---------- muka ---------- */

    private String namaMuka() {
        return act.atur.tanpaFilter() ? "Muka asli" : act.atur.muka().nama;
    }

    private void segarkanMuka() {
        boolean asli = act.atur.tanpaFilter();
        String k = act.atur.muka().kunci;
        chip.pakai(k, asli);
        awalFoto.pakai(k, asli);
        awalNama.setText(namaMuka());
        awalKet.setText(asli ? "Filter sedang mati. Situs yang membuka kamera akan melihat wajahmu apa adanya." : "Situs yang membuka kamera akan melihat muka ini, bukan wajah aslimu.");
        tandaChip();
    }

    private void tandaChip() {
        boolean k = adaKamera();
        chip.nyala(k);
        chip.setContentDescription("Muka untuk kamera: " + namaMuka() + (k ? ", kamera sedang dipakai" : ""));
    }

    private void gantiMuka(Runnable ubah) {
        ubah.run();
        segarkanMuka();
        for (Tab t : tab) t.siarkanPengaturan();
    }

    private void lembarMuka() {
        selesaiMengetik();
        Lembar l = new Lembar(act, "Muka untuk kamera", null);
        isiMuka(l);
        l.tombol(null, null, "Selesai", null);
        act.tampilkan(l);
    }

    @SuppressLint("UseSwitchCompatOrMaterialCode")
    private void isiMuka(Lembar l) {
        l.isi.removeAllViews();
        for (Tab t : new ArrayList<>(tab)) {
            if (!t.kameraMenyala()) continue;
            LinearLayout b = Tampilan.baris(act, R.drawable.ic_kamera, "Dipakai " + t.asalKamera(), t.kameraAsli() ? "Kamera asli, tanpa filter" : "Menerima muka " + namaMuka());
            b.setClickable(false);
            TextView m = Tampilan.tombol(act, "Matikan", false);
            m.setOnClickListener(v -> {
                t.matikanKamera();
                isiMuka(l);
            });
            b.addView(m);
            l.isi.addView(b);
        }
        boolean asli = act.atur.tanpaFilter();
        Pengaturan.Muka kini = act.atur.muka();
        LinearLayout baris = null;
        for (int n = 0; n < Pengaturan.MUKA.length; n++) {
            Pengaturan.Muka m = Pengaturan.MUKA[n];
            if (n % 3 == 0) {
                baris = new LinearLayout(act);
                baris.setPadding(dp(15), dp(n == 0 ? 6 : 0), dp(15), dp(6));
                l.isi.addView(baris);
            }
            LinearLayout u = new LinearLayout(act);
            u.setOrientation(LinearLayout.VERTICAL);
            u.setPadding(dp(3), 0, dp(3), 0);
            PasFoto f = new PasFoto(act, 2);
            f.pakai(m.kunci, false);
            boolean y = !asli && m == kini;
            f.pilih(y);
            u.addView(f, new LinearLayout.LayoutParams(Tampilan.ISI, dp(118)));
            TextView t = Tampilan.teks(act, m.nama, 15.5f, R.color.tinta, y ? 750 : 550);
            t.setGravity(Gravity.CENTER);
            t.setPadding(0, dp(3), 0, dp(4));
            u.addView(t, new LinearLayout.LayoutParams(Tampilan.ISI, Tampilan.PAS));
            u.setClickable(true);
            u.setFocusable(true);
            u.setContentDescription(m.nama + (y ? ", dipakai" : ""));
            u.setOnClickListener(v -> {
                gantiMuka(() -> act.atur.pilih(m.kunci));
                isiMuka(l);
            });
            baris.addView(u, new LinearLayout.LayoutParams(0, Tampilan.PAS, 1));
        }
        if (!asli) {
            for (String[] b : kini.bagian) {
                Switch s = new Switch(act);
                s.setText(b[1]);
                s.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16.5f);
                s.setTypeface(Tampilan.huruf(act, 550, 100));
                s.setTextColor(act.getColor(R.color.tinta));
                s.setPadding(dp(18), 0, dp(14), 0);
                s.setMinHeight(dp(50));
                s.setChecked(act.atur.bagian(kini.kunci, b[0]));
                s.setOnCheckedChangeListener((v, ya) -> {
                    gantiMuka(() -> act.atur.aturBagian(kini.kunci, b[0], ya));
                    if (b[0].equals("rambut")) isiMuka(l);
                });
                l.isi.addView(s, new LinearLayout.LayoutParams(Tampilan.ISI, Tampilan.PAS));
            }
            if (kini.berwarna && act.atur.bagian(kini.kunci, "rambut")) l.isi.addView(pilihWarna(l));
            LinearLayout k = new LinearLayout(act);
            k.setGravity(Gravity.CENTER_VERTICAL);
            k.setPadding(dp(18), dp(4), dp(6), dp(6));
            k.addView(Tampilan.teks(act, "Kekuatan", 16.5f, R.color.tinta, 550));
            SeekBar g = new SeekBar(act);
            g.setMax(16);
            g.setProgress((act.atur.kuat(kini.kunci) - 20) / 5);
            g.setContentDescription("Kekuatan filter");
            g.setProgressTintList(ColorStateList.valueOf(act.getColor(R.color.biru)));
            g.setThumbTintList(ColorStateList.valueOf(act.getColor(R.color.biru)));
            g.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override
                public void onProgressChanged(SeekBar b, int n, boolean orang) {
                    if (orang) gantiMuka(() -> act.atur.aturKuat(kini.kunci, 20 + n * 5));
                }

                @Override
                public void onStartTrackingTouch(SeekBar b) {}

                @Override
                public void onStopTrackingTouch(SeekBar b) {}
            });
            k.addView(g, new LinearLayout.LayoutParams(0, dp(48), 1));
            l.isi.addView(k);
        }
        l.isi.addView(Tampilan.garis(act));
        LinearLayout a = Tampilan.baris(act, R.drawable.ic_orang, asli ? "Muka asli sedang dipakai" : "Pakai muka asli", asli ? "Ketuk salah satu muka di atas untuk memakai filter lagi" : "Situs akan melihat wajahmu tanpa filter");
        a.setOnClickListener(v -> {
            if (asli) return;
            gantiMuka(act.atur::pakaiMukaAsli);
            isiMuka(l);
        });
        l.isi.addView(a);
    }

    private View pilihWarna(Lembar l) {
        LinearLayout w = new LinearLayout(act);
        w.setPadding(dp(14), 0, dp(14), dp(8));
        for (Pengaturan.Warna x : Pengaturan.WARNA) {
            boolean y = x == act.atur.warna();
            LinearLayout u = new LinearLayout(act);
            u.setOrientation(LinearLayout.VERTICAL);
            u.setGravity(Gravity.CENTER);
            u.setPadding(0, dp(7), 0, dp(6));
            View b = new View(act);
            android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
            g.setShape(android.graphics.drawable.GradientDrawable.OVAL);
            g.setColor(x.contoh);
            b.setBackground(g);
            u.addView(b, new LinearLayout.LayoutParams(dp(28), dp(28)));
            TextView t = Tampilan.teks(act, x.nama, 14, R.color.tinta, y ? 750 : 500);
            t.setPadding(0, dp(3), 0, 0);
            t.setGravity(Gravity.CENTER);
            u.addView(t, new LinearLayout.LayoutParams(Tampilan.ISI, Tampilan.PAS));
            u.setBackground(Tampilan.sentuh(act, y ? Tampilan.tepi(act, R.color.biru, 2.5f, 3) : null, 3));
            u.setClickable(true);
            u.setFocusable(true);
            u.setContentDescription("Rambut " + x.nama + (y ? ", dipakai" : ""));
            u.setOnClickListener(v -> {
                gantiMuka(() -> act.atur.aturWarna(x.kunci));
                isiMuka(l);
            });
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, Tampilan.PAS, 1);
            p.setMargins(dp(3), 0, dp(3), 0);
            w.addView(u, p);
        }
        return w;
    }

    /* ---------- kamera untuk situs ---------- */

    void kameraBerubah(Tab t) {
        act.layarMenyala("situs", adaKamera());
        tandaChip();
        if (t == aktif) infoBuram.setVisibility(!t.kosong() && t.kirimBuram() ? View.VISIBLE : View.GONE);
        lepasBilaPerlu(t);
        if (t != aktif && t.kameraMenyala() && t.wadah.getParent() == null) isi.addView(t.wadah, 0, new FrameLayout.LayoutParams(Tampilan.ISI, Tampilan.ISI));
    }

    void mintaKamera(Tab t, PermissionRequest r, String asal, boolean kamera, boolean mikrofon, int cara) {
        if (t != aktif || !terlihat()) {
            r.deny();
            return;
        }
        Tanya q = new Tanya();
        q.t = t;
        q.r = r;
        q.asal = asal;
        q.kamera = kamera;
        q.mikrofon = mikrofon;
        q.cara = cara;
        // kamera asli yang bukan pilihan pengguna selalu ditanyakan; selain itu jawaban sebelumnya dipakai
        if (cara == Tab.SARING || cara == Tab.ASLI) {
            Boolean j = izin.cek(asal, kamera, mikrofon);
            if (j != null) {
                if (j) beri(q);
                else r.deny();
                return;
            }
        }
        antre.add(q);
        tanyaBerikut();
    }

    void batalMintaKamera(PermissionRequest r) {
        antre.removeIf(q -> q.r == r);
        if (ditanya != null && ditanya.r == r && lembarIzin != null) {
            ditanya = null;
            lembarIzin.tutup(false);
            lembarIzin = null;
            tanyaBerikut();
        }
    }

    private void tanyaBerikut() {
        if (ditanya != null || antre.isEmpty()) return;
        Tanya q = ditanya = antre.poll();
        String situs = Alamat.pendek(q.asal + "/"), halaman = Alamat.pendek(q.t.alamatHalaman()), apa = q.kamera && q.mikrofon ? "kamera dan mikrofon" : q.kamera ? "kamera" : "mikrofon";
        if (q.asal.equals("https://" + Alamat.ASET)) situs = halaman = "Tes kamera";
        boolean asli = q.kamera && (q.cara == Tab.PEKA || q.cara == Tab.TANPA_CATATAN);
        String judul = asli ? "Kirim wajah asli ke " + situs + "?" : "Izinkan " + situs + " memakai " + apa + "?";
        String isiTeks;
        if (!q.kamera) isiTeks = "Suaramu dikirim apa adanya.";
        else {
            if (q.cara == Tab.PEKA) isiTeks = "Situs ini memakai kamera untuk memeriksa identitas, jadi filter tidak dipakai di sini.";
            else if (q.cara == Tab.TANPA_CATATAN) isiTeks = Tab.didukung() ? "Halaman ini mengambil kamera dengan cara yang tidak bisa difilter." : "Filter belum bisa dipakai karena Android System WebView di HP ini terlalu lama.";
            else if (q.cara == Tab.ASLI) isiTeks = "Filter sedang mati. Situs ini akan melihat wajahmu apa adanya.";
            else isiTeks = "Situs ini akan melihat muka " + act.atur.muka().nama + ", bukan wajah aslimu.";
            if (q.mikrofon) isiTeks += " Suaramu dikirim apa adanya.";
        }
        if (!situs.equals(halaman)) isiTeks += " Permintaan ini datang dari dalam halaman " + halaman + ".";
        Lembar l = lembarIzin = new Lembar(act, judul, () -> jawab(q, false));
        LinearLayout b = new LinearLayout(act);
        b.setPadding(dp(18), dp(4), dp(18), dp(12));
        if (q.kamera) {
            PasFoto f = new PasFoto(act, 2);
            f.pakai(act.atur.muka().kunci, asli || q.cara == Tab.ASLI);
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dp(72), dp(92));
            p.setMarginEnd(dp(14));
            b.addView(f, p);
        }
        TextView t = Tampilan.teks(act, isiTeks, 16.5f, R.color.tinta, 450);
        t.setLineSpacing(0, 1.12f);
        b.addView(t, new LinearLayout.LayoutParams(0, Tampilan.PAS, 1));
        l.isi.addView(b);
        l.tombol("Tolak", () -> jawab(q, false), asli ? "Kirim wajah asli" : "Izinkan", () -> jawab(q, true));
        act.tampilkan(l);
    }

    private void jawab(Tanya q, boolean ya) {
        if (ditanya != q) return;
        ditanya = null;
        lembarIzin = null;
        if (q.cara == Tab.SARING || q.cara == Tab.ASLI) izin.catat(q.asal, q.kamera, q.mikrofon, ya);
        if (ya) beri(q);
        else q.r.deny();
        tanyaBerikut();
    }

    private void beri(Tanya q) {
        act.mintaIzin(ya -> {
            if (!ya) {
                izin.lupakan(q.asal);
                q.r.deny();
                act.jelaskanIzin(q.kamera, q.mikrofon);
                return;
            }
            List<String> s = new ArrayList<>();
            if (q.kamera) s.add(PermissionRequest.RESOURCE_VIDEO_CAPTURE);
            if (q.mikrofon) s.add(PermissionRequest.RESOURCE_AUDIO_CAPTURE);
            q.r.grant(s.toArray(new String[0]));
        }, UtamaActivity.izinUntuk(q.kamera, q.mikrofon));
    }

    void filterGagal(Tab t, String sebab) {
        android.util.Log.w("SalinRupa", "filter gagal: " + sebab);
        if (t != aktif || !terlihat() || lembarGagal) return;
        lembarGagal = true;
        Lembar l = new Lembar(act, "Filter tidak bisa dijalankan di sini", () -> lembarGagal = false);
        l.paragraf("Kameranya tidak dibuka supaya wajah aslimu tidak terkirim. Muat ulang halaman, lalu coba lagi.");
        l.tombol("Tutup", () -> lembarGagal = false, "Muat ulang", () -> {
            lembarGagal = false;
            t.muatUlang();
        });
        act.tampilkan(l);
    }

    /* ---------- menu ---------- */

    private void lembarSitus() {
        String asal = Alamat.asal(aktif.alamat);
        Lembar l = new Lembar(act, Alamat.pendek(aktif.alamat), null);
        if (Alamat.halamanTes(aktif.alamat)) l.paragraf("Halaman ini ada di dalam aplikasi dan meminta kamera dengan cara yang sama seperti situs biasa.");
        else l.paragraf(Alamat.aman(aktif.alamat) ? "Sambungan ke situs ini aman (https)." : "Sambungan ke situs ini tidak aman. Jangan mengetik sandi atau data pribadi di sini. Situs tanpa https juga tidak bisa membuka kamera.");
        if (SitusPeka.cek(aktif.alamat, asal)) l.paragraf("Situs ini memeriksa identitas lewat kamera, jadi filter tidak dipakai di sini.");
        boolean k = Boolean.TRUE.equals(izin.cek(asal, true, false)), m = Boolean.TRUE.equals(izin.cek(asal, false, true));
        if (k || m) {
            l.paragraf("Kamu mengizinkan " + (k && m ? "kamera dan mikrofon" : k ? "kamera" : "mikrofon") + " sampai aplikasi ditutup.");
            l.menu(R.drawable.ic_silang, "Cabut izin", null, () -> {
                izin.lupakan(asal);
                if (aktif.kameraMenyala()) aktif.matikanKamera();
            });
        }
        l.menu(R.drawable.ic_salin, "Salin alamat", null, () -> salin(aktif.alamat));
        act.tampilkan(l);
    }

    private void lembarMenu() {
        Tab t = aktif;
        boolean ada = !t.kosong(), tanda = ada && act.catatan.ditandai(t.alamat);
        Lembar l = new Lembar(act, null, null);
        LinearLayout b = new LinearLayout(act);
        b.setPadding(dp(8), 0, dp(8), dp(4));
        ikonMenu(l, b, R.drawable.ic_maju, "Maju", ada && t.web.canGoForward(), t.web::goForward);
        ikonMenu(l, b, tanda ? R.drawable.ic_bintang_isi : R.drawable.ic_bintang, tanda ? "Hapus bookmark" : "Simpan bookmark", ada && !Alamat.halamanTes(t.alamat), () -> {
            act.catatan.tandai(t.alamat, t.judul, !tanda);
            act.pesan(tanda ? "Bookmark dihapus" : "Bookmark disimpan. Ada di halaman tab baru.");
        });
        ikonMenu(l, b, R.drawable.ic_bagi, "Bagikan", ada && !Alamat.halamanTes(t.alamat), () -> act.bagikanTeks(t.alamat));
        ikonMenu(l, b, t.memuat ? R.drawable.ic_silang : R.drawable.ic_muat, t.memuat ? "Hentikan" : "Muat ulang", ada, t.memuat ? t.web::stopLoading : t::muatUlang);
        l.isi.addView(b);
        l.isi.addView(Tampilan.garis(act));
        l.menu(R.drawable.ic_tambah, "Tab baru", null, this::tabBaru);
        l.menu(R.drawable.ic_riwayat, "Bookmark dan riwayat", null, this::lembarCatatan);
        l.menu(R.drawable.ic_unduh, "Unduhan", null, () -> act.bukaLuar(new Intent(android.app.DownloadManager.ACTION_VIEW_DOWNLOADS)));
        if (ada) {
            l.menu(R.drawable.ic_cari, "Cari di halaman", null, this::bukaCari);
            l.menu(R.drawable.ic_layar, t.desktop ? "Pakai versi HP" : "Pakai versi desktop", null, () -> t.modeDesktop(!t.desktop));
            if (!Alamat.halamanTes(t.alamat)) l.menu(R.drawable.ic_luar, "Buka di browser lain", "Di sana kamera tidak difilter", () -> bukaDiLuar(t.alamat));
        }
        l.menu(R.drawable.ic_hapus, "Hapus data browsing", null, this::lembarHapus);
        l.menu(R.drawable.ic_kembali, "Kembali ke menu muka", null, this::keMenu);
        act.tampilkan(l);
    }

    private void ikonMenu(Lembar l, LinearLayout b, int g, String s, boolean bisa, Runnable f) {
        LinearLayout u = new LinearLayout(act);
        u.setOrientation(LinearLayout.VERTICAL);
        u.setGravity(Gravity.CENTER_HORIZONTAL);
        u.setPadding(dp(2), dp(8), dp(2), dp(8));
        android.widget.ImageView i = new android.widget.ImageView(act);
        i.setImageResource(g);
        i.setImageTintList(ColorStateList.valueOf(act.getColor(R.color.tinta)));
        u.addView(i, new LinearLayout.LayoutParams(dp(26), dp(26)));
        TextView t = Tampilan.teks(act, s, 13.5f, R.color.tinta, 550);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, dp(4), 0, 0);
        u.addView(t);
        u.setBackground(Tampilan.sentuh(act, null, 3));
        u.setEnabled(bisa);
        u.setAlpha(bisa ? 1 : .35f);
        if (bisa) {
            u.setFocusable(true);
            u.setOnClickListener(v -> {
                l.tutup(false);
                f.run();
            });
        }
        b.addView(u, new LinearLayout.LayoutParams(0, Tampilan.PAS, 1));
    }

    private void bukaDiLuar(String url) {
        Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE);
        Intent c = Intent.createChooser(i, "Buka dengan");
        c.putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, new android.content.ComponentName[]{act.getComponentName()});
        act.bukaLuar(c);
    }

    private void salin(String s) {
        ((ClipboardManager) act.getSystemService(Context.CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("alamat", s));
        if (android.os.Build.VERSION.SDK_INT < 33) act.pesan("Tersalin");
    }

    private void lembarCatatan() {
        Lembar l = new Lembar(act, "Bookmark", null);
        isiCatatan(l);
        act.tampilkan(l);
    }

    private void isiCatatan(Lembar l) {
        l.isi.removeAllViews();
        List<Catatan.Isi> b = act.catatan.bookmark(), r = act.catatan.riwayat();
        if (b.isEmpty()) l.paragraf("Belum ada. Buka sebuah halaman, lalu pilih Simpan bookmark di menu.");
        for (Catatan.Isi i : b) {
            LinearLayout v = Tampilan.baris(act, R.drawable.ic_bintang, i.judul, Alamat.pendek(i.url));
            v.setOnClickListener(x -> {
                l.tutup(false);
                bukaTabBaru(i.url);
            });
            v.setPadding(dp(18), dp(7), dp(6), dp(7));
            ImageButton h = Tampilan.ikon(act, R.drawable.ic_silang, "Hapus bookmark " + i.judul);
            h.setOnClickListener(x -> {
                act.catatan.tandai(i.url, null, false);
                isiCatatan(l);
                segarkan(aktif);
            });
            v.addView(h, new LinearLayout.LayoutParams(dp(46), dp(46)));
            l.isi.addView(v);
        }
        TextView j = Tampilan.judul(act, "Riwayat", 23);
        j.setPadding(dp(18), dp(20), dp(18), dp(6));
        l.isi.addView(j);
        if (r.isEmpty()) l.paragraf("Belum ada halaman yang dibuka.");
        else l.menu(R.drawable.ic_hapus, "Hapus data browsing", null, this::lembarHapus);
        for (Catatan.Isi i : r.subList(0, Math.min(100, r.size()))) {
            LinearLayout v = Tampilan.baris(act, R.drawable.ic_riwayat, i.judul, Alamat.pendek(i.url));
            v.setOnClickListener(x -> {
                l.tutup(false);
                bukaTabBaru(i.url);
            });
            l.isi.addView(v);
        }
    }

    private void lembarHapus() {
        Lembar l = new Lembar(act, "Hapus data browsing?", null);
        l.paragraf("Riwayat, cookie, dan data situs dihapus. Kamu akan keluar dari akun di semua situs. Bookmark dan pengaturan muka tetap ada.");
        l.tombol("Batal", null, "Hapus", () -> {
            act.catatan.hapusRiwayat();
            tabLama = new ArrayList<>();
            izin.kosongkan();
            CookieManager.getInstance().removeAllCookies(null);
            WebStorage.getInstance().deleteAllData();
            for (Tab t : tab) {
                t.web.clearCache(true);
                t.web.clearFormData();
                t.web.clearHistory();
            }
            act.pesan("Data browsing dihapus");
            segarkan(aktif);
        });
        act.tampilkan(l);
    }

    /* ---------- cari di halaman ---------- */

    private void bukaCari() {
        cari.setVisibility(View.VISIBLE);
        kolomCari.setText("");
        hasilCari.setText("");
        kolomCari.requestFocus();
        ((InputMethodManager) act.getSystemService(Context.INPUT_METHOD_SERVICE)).showSoftInput(kolomCari, 0);
    }

    private void tutupCari() {
        if (cari.getVisibility() != View.VISIBLE) return;
        cari.setVisibility(View.GONE);
        act.tutupPapanKetik();
        wadah.requestFocus();
        if (aktif != null) aktif.web.clearMatches();
    }

    void hasilCari(Tab t, int ke, int jumlah) {
        if (t == aktif) hasilCari.setText(jumlah == 0 ? kolomCari.length() == 0 ? "" : "0" : (ke + 1) + "/" + jumlah);
    }

    /* ---------- layar penuh, tautan ke aplikasi lain, sandi situs, tekan lama ---------- */

    void layarPenuh(View v, WebChromeClient.CustomViewCallback c) {
        if (penuh != null) {
            c.onCustomViewHidden();
            return;
        }
        penuh = c;
        act.masukLayarPenuh(v);
    }

    void keluarLayarPenuh() {
        act.keluarLayarPenuh();
        WebChromeClient.CustomViewCallback c = penuh;
        penuh = null;
        if (c != null) c.onCustomViewHidden();
    }

    void tautanLuar(Tab t, String url, boolean layak) {
        if (!layak || t != aktif || !terlihat()) return;
        Intent i;
        String cadangan = null;
        try {
            if (url.startsWith("intent:")) {
                i = Intent.parseUri(url, Intent.URI_INTENT_SCHEME);
                cadangan = i.getStringExtra("browser_fallback_url");
                // situs tidak boleh menunjuk komponen tertentu di HP
                i.setComponent(null);
                i.setSelector(null);
            } else i = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
        } catch (URISyntaxException e) {
            return;
        }
        i.addCategory(Intent.CATEGORY_BROWSABLE);
        i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        boolean ada = i.resolveActivity(act.getPackageManager()) != null;
        final Intent tujuan = i;
        String c = cadangan;
        if (!ada && c != null && (c.startsWith("https://") || c.startsWith("http://"))) {
            t.buka(c, null);
            return;
        }
        Lembar l = new Lembar(act, "Buka di aplikasi lain?", null);
        l.paragraf(Alamat.pendek(t.alamatHalaman()) + " ingin membuka aplikasi lain di HP ini.");
        l.tombol("Tidak", null, "Buka", () -> act.bukaLuar(tujuan));
        act.tampilkan(l);
    }

    void mintaSandi(HttpAuthHandler h, String host) {
        Lembar l = new Lembar(act, "Masuk ke " + host, h::cancel);
        EditText nama = kolomIsian("Nama pengguna", false), sandi = kolomIsian("Sandi", true);
        for (EditText e : new EditText[]{nama, sandi}) {
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(Tampilan.ISI, dp(50));
            p.setMargins(dp(18), dp(4), dp(18), dp(8));
            l.isi.addView(e, p);
        }
        l.tombol("Batal", h::cancel, "Masuk", () -> h.proceed(nama.getText().toString(), sandi.getText().toString()));
        act.tampilkan(l);
    }

    private EditText kolomIsian(String petunjuk, boolean sandi) {
        EditText e = new EditText(act);
        e.setHint(petunjuk);
        e.setHintTextColor(act.getColor(R.color.samar));
        e.setTextColor(act.getColor(R.color.tinta));
        e.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16.5f);
        e.setSingleLine(true);
        e.setBackground(Tampilan.kotak(act, R.color.isian, 3));
        e.setPadding(dp(14), 0, dp(14), 0);
        e.setInputType(InputType.TYPE_CLASS_TEXT | (sandi ? InputType.TYPE_TEXT_VARIATION_PASSWORD : InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS));
        return e;
    }

    boolean menuTekanLama(Tab t) {
        WebView.HitTestResult h = t.web.getHitTestResult();
        int j = h.getType();
        String x = h.getExtra();
        if (x == null) return false;
        if (j == WebView.HitTestResult.SRC_ANCHOR_TYPE) {
            menuTautan(t, x, null);
            return true;
        }
        if (j == WebView.HitTestResult.IMAGE_TYPE) {
            menuTautan(t, null, x);
            return true;
        }
        if (j == WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE) {
            Handler k = new Handler(Looper.getMainLooper()) {
                @Override
                public void handleMessage(Message m) {
                    menuTautan(t, m.getData().getString("url"), x);
                }
            };
            t.web.requestFocusNodeHref(k.obtainMessage());
            return true;
        }
        return false;
    }

    private void menuTautan(Tab t, String tautan, String gambar) {
        Lembar l = new Lembar(act, null, null);
        TextView a = Tampilan.teks(act, tautan != null ? tautan : gambar.startsWith("data:") ? "Gambar" : gambar, 14.5f, R.color.samar, 450);
        a.setMaxLines(2);
        a.setEllipsize(TextUtils.TruncateAt.END);
        a.setPadding(dp(18), 0, dp(18), dp(10));
        l.isi.addView(a);
        if (tautan != null && (tautan.startsWith("http://") || tautan.startsWith("https://"))) {
            l.menu(R.drawable.ic_tambah, "Buka di tab baru", null, () -> {
                Tab b = tambah(t);
                tampilTab(b);
                b.buka(tautan, null);
            });
            l.menu(R.drawable.ic_salin, "Salin tautan", null, () -> salin(tautan));
            l.menu(R.drawable.ic_bagi, "Bagikan tautan", null, () -> act.bagikanTeks(tautan));
        }
        if (gambar != null) l.menu(R.drawable.ic_unduh, "Unduh gambar", null, () -> unduhan.minta(t, gambar, t.web.getSettings().getUserAgentString(), null, null, -1, null));
        act.tampilkan(l);
    }

    boolean adaInternet() {
        ConnectivityManager c = (ConnectivityManager) act.getSystemService(Context.CONNECTIVITY_SERVICE);
        return c.getActiveNetwork() != null;
    }

    private static final class Pengamat implements TextWatcher {
        private final Runnable f;

        Pengamat(Runnable f) {
            this.f = f;
        }

        @Override
        public void beforeTextChanged(CharSequence s, int a, int b, int c) {}

        @Override
        public void onTextChanged(CharSequence s, int a, int b, int c) {}

        @Override
        public void afterTextChanged(Editable e) {
            f.run();
        }
    }
}
