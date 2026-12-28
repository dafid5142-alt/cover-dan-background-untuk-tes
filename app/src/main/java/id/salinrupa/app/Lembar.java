package id.salinrupa.app;

import android.annotation.SuppressLint;
import android.content.Context;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.core.view.ViewCompat;

/** Lembar yang naik dari bawah layar: pilihan muka, izin kamera, menu, dan pertanyaan singkat. */
@SuppressLint("ViewConstructor")
final class Lembar extends FrameLayout {
    /** Tempat isi; ditambah pemanggil. */
    final LinearLayout isi;
    private final LinearLayout panel;
    private final ScrollView gulir;
    private final Runnable saatBatal;
    private final String nama;
    private boolean selesai;
    /** Diisi UtamaActivity: dijalankan setelah lembar dilepas dari layar. */
    Runnable saatLepas;

    Lembar(Context c, String judul, Runnable saatBatal) {
        super(c);
        this.saatBatal = saatBatal;
        nama = judul == null ? "Menu" : judul;
        setBackgroundColor(0x99000000);
        setOnClickListener(v -> tutup(true));
        setContentDescription("Tutup");
        panel = new LinearLayout(c) {
            @SuppressLint("ClickableViewAccessibility")
            @Override
            public boolean onTouchEvent(MotionEvent e) {
                return true;        // sentuhan di panel tidak menutup lembar
            }

            @Override
            protected void onMeasure(int w, int h) {
                int batas = Math.round(MeasureSpec.getSize(h) * .9f);
                super.onMeasure(w, MeasureSpec.makeMeasureSpec(batas, MeasureSpec.AT_MOST));
            }
        };
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackgroundColor(c.getColor(R.color.kertas));
        panel.setPadding(0, Tampilan.dp(c, 18), 0, 0);
        if (judul != null) {
            TextView t = Tampilan.judul(c, judul, 23);
            t.setPadding(Tampilan.dp(c, 18), 0, Tampilan.dp(c, 18), Tampilan.dp(c, 6));
            panel.addView(t);
        }
        gulir = new ScrollView(c);
        gulir.setOverScrollMode(OVER_SCROLL_IF_CONTENT_SCROLLS);
        isi = new LinearLayout(c);
        isi.setOrientation(LinearLayout.VERTICAL);
        gulir.addView(isi, new ScrollView.LayoutParams(Tampilan.ISI, Tampilan.PAS));
        panel.addView(gulir, new LinearLayout.LayoutParams(Tampilan.ISI, Tampilan.PAS, 1));     // menyusut lebih dulu bila layar pendek, tombol tetap terlihat
        LayoutParams p = new LayoutParams(Tampilan.ISI, Tampilan.PAS, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        addView(panel, p);
    }

    void paragraf(CharSequence s) {
        Context c = getContext();
        TextView t = Tampilan.teks(c, s, 16, R.color.tinta, 450);
        t.setPadding(Tampilan.dp(c, 18), 0, Tampilan.dp(c, 18), Tampilan.dp(c, 12));
        t.setLineSpacing(0, 1.12f);
        isi.addView(t);
    }

    void menu(int ikon, String s, String kecil, Runnable f) {
        LinearLayout b = Tampilan.baris(getContext(), ikon, s, kecil);
        b.setOnClickListener(v -> {
            tutup(false);
            f.run();
        });
        isi.addView(b);
    }

    /** Dua tombol berdampingan di dasar lembar. Tombol utama di kanan. */
    void tombol(String lain, Runnable saatLain, String utama, Runnable saatUtama) {
        Context c = getContext();
        LinearLayout b = new LinearLayout(c);
        b.setPadding(Tampilan.dp(c, 18), Tampilan.dp(c, 6), Tampilan.dp(c, 18), Tampilan.dp(c, 16));
        if (lain != null) {
            View v = Tampilan.tombol(c, lain, false);
            v.setOnClickListener(x -> {
                tutup(false);
                if (saatLain != null) saatLain.run();
            });
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1);
            p.setMarginEnd(Tampilan.dp(c, 10));
            b.addView(v, p);
        }
        View u = Tampilan.tombol(c, utama, true);
        u.setOnClickListener(x -> {
            tutup(false);
            if (saatUtama != null) saatUtama.run();
        });
        b.addView(u, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1));
        panel.addView(b);
    }

    /** Jarak dari bilah navigasi, papan ketik, dan tepi layar. */
    void jarak(int kiri, int kanan, int bawah) {
        Context c = getContext();
        panel.setPadding(kiri, panel.getPaddingTop(), kanan, bawah + (panel.getChildCount() > 0 && panel.getChildAt(panel.getChildCount() - 1) == gulir ? Tampilan.dp(c, 12) : 0));
    }

    void buka(FrameLayout induk) {
        int lebar = induk.getWidth(), maks = Tampilan.dp(getContext(), 560);
        if (lebar > maks) panel.getLayoutParams().width = maks;
        induk.addView(this, new FrameLayout.LayoutParams(Tampilan.ISI, Tampilan.ISI));
        setAlpha(0);
        animate().alpha(1).setDuration(130).start();
        panel.setTranslationY(Tampilan.dp(getContext(), 60));
        // nama lembar dibacakan pembaca layar, dan isi layar yang diingatnya diperbarui, setelah lembar berhenti bergerak
        panel.animate().translationY(0).setDuration(170).withEndAction(() -> ViewCompat.setAccessibilityPaneTitle(panel, nama)).start();
        requestFocus();
    }

    void tutup(boolean batal) {
        if (selesai) return;
        selesai = true;
        animate().cancel();
        ViewGroup p = (ViewGroup) getParent();
        if (p != null) p.removeView(this);
        if (saatLepas != null) saatLepas.run();
        if (batal && saatBatal != null) saatBatal.run();
    }
}
