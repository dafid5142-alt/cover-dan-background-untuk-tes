package id.salinrupa.app;

import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.TypedArray;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;

/** Pembuat potongan tampilan yang dipakai di semua layar, supaya jarak, huruf, dan warna seragam dengan menu muka. */
final class Tampilan {
    static final int ISI = LinearLayout.LayoutParams.MATCH_PARENT, PAS = LinearLayout.LayoutParams.WRAP_CONTENT;
    private static final Map<String, Typeface> HURUF = new HashMap<>();
    private static final Map<String, Bitmap> PAS_FOTO = new HashMap<>();

    private Tampilan() {}

    static int dp(Context c, float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, c.getResources().getDisplayMetrics()));
    }

    /** Archivo dengan tebal dan lebar tertentu; Android 7 memakai huruf bawaan. */
    static Typeface huruf(Context c, int tebal, int lebar) {
        String k = tebal + "/" + lebar;
        Typeface t = HURUF.get(k);
        if (t == null) {
            if (Build.VERSION.SDK_INT >= 26) {
                try {
                    t = new Typeface.Builder(c.getAssets(), "app/huruf/archivo.ttf").setFontVariationSettings("'wght' " + tebal + ", 'wdth' " + lebar).build();
                } catch (RuntimeException e) {
                    t = null;
                }
            }
            if (t == null) t = Typeface.create(tebal >= 600 ? "sans-serif-medium" : "sans-serif", Typeface.NORMAL);
            HURUF.put(k, t);
        }
        return t;
    }

    static TextView teks(Context c, CharSequence s, float ukuran, int warna, int tebal) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, ukuran);
        t.setTextColor(c.getColor(warna));
        t.setTypeface(huruf(c, tebal, 100));
        return t;
    }

    static TextView judul(Context c, CharSequence s, float ukuran) {
        TextView t = teks(c, s, ukuran, R.color.tinta, 750);
        t.setTypeface(huruf(c, 750, 110));
        t.setLetterSpacing(-.01f);
        if (Build.VERSION.SDK_INT >= 28) t.setAccessibilityHeading(true);
        return t;
    }

    static GradientDrawable kotak(Context c, int warna, float radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(c.getColor(warna));
        g.setCornerRadius(dp(c, radius));
        return g;
    }

    static GradientDrawable tepi(Context c, int warna, float tebal, float radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(0);
        g.setStroke(Math.max(1, dp(c, tebal)), c.getColor(warna));
        g.setCornerRadius(dp(c, radius));
        return g;
    }

    /** Latar yang memberi tanda saat disentuh. */
    static Drawable sentuh(Context c, Drawable dasar, float radius) {
        return new RippleDrawable(ColorStateList.valueOf(c.getColor(R.color.sentuh)), dasar, kotak(c, R.color.tinta, radius));
    }

    static TextView tombol(Context c, String s, boolean utama) {
        TextView t = teks(c, s, 16, utama ? R.color.putih : R.color.tinta, 650);
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(dp(c, 48));
        t.setPadding(dp(c, 16), dp(c, 10), dp(c, 16), dp(c, 10));
        t.setBackground(sentuh(c, utama ? kotak(c, R.color.biru, 3) : tepi(c, R.color.tinta, 1.5f, 3), 3));
        t.setClickable(true);
        t.setFocusable(true);
        peran(t);
        return t;
    }

    static Drawable riakBulat(Context c) {
        TypedArray a = c.obtainStyledAttributes(new int[]{android.R.attr.selectableItemBackgroundBorderless});
        Drawable d = a.getDrawable(0);
        a.recycle();
        return d;
    }

    static ImageButton ikon(Context c, int gambar, String ket) {
        ImageButton b = new ImageButton(c);
        b.setImageResource(gambar);
        b.setImageTintList(ColorStateList.valueOf(c.getColor(R.color.tinta)));
        b.setScaleType(ImageView.ScaleType.CENTER);
        b.setBackground(riakBulat(c));
        b.setContentDescription(ket);
        if (Build.VERSION.SDK_INT >= 26) b.setTooltipText(ket);
        b.setMinimumWidth(dp(c, 44));
        b.setMinimumHeight(dp(c, 48));
        b.setPadding(0, 0, 0, 0);
        return b;
    }

    /** Baris menu: ikon di kiri, tulisan di kanan. */
    static LinearLayout baris(Context c, int gambar, CharSequence s, CharSequence kecil) {
        LinearLayout l = new LinearLayout(c);
        l.setGravity(Gravity.CENTER_VERTICAL);
        l.setMinimumHeight(dp(c, 54));
        l.setPadding(dp(c, 18), dp(c, 7), dp(c, 18), dp(c, 7));
        if (gambar != 0) {
            ImageView i = new ImageView(c);
            i.setImageResource(gambar);
            i.setImageTintList(ColorStateList.valueOf(c.getColor(R.color.tinta)));
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dp(c, 24), dp(c, 24));
            p.setMarginEnd(dp(c, 16));
            l.addView(i, p);
        }
        LinearLayout k = new LinearLayout(c);
        k.setOrientation(LinearLayout.VERTICAL);
        TextView t = teks(c, s, 16.5f, R.color.tinta, 550);
        t.setMaxLines(2);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        k.addView(t);
        if (kecil != null) {
            TextView u = teks(c, kecil, 14, R.color.samar, 450);
            u.setMaxLines(2);
            u.setEllipsize(android.text.TextUtils.TruncateAt.END);
            k.addView(u);
        }
        l.addView(k, new LinearLayout.LayoutParams(0, PAS, 1));
        l.setBackground(sentuh(c, null, 0));
        l.setClickable(true);
        l.setFocusable(true);
        peran(l);
        return l;
    }

    private static void peran(View v) {
        v.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override
            public void onInitializeAccessibilityNodeInfo(View h, android.view.accessibility.AccessibilityNodeInfo i) {
                super.onInitializeAccessibilityNodeInfo(h, i);
                i.setClassName("android.widget.Button");
            }
        });
    }

    static View garis(Context c) {
        View v = new View(c);
        v.setBackgroundColor(c.getColor(R.color.garis));
        v.setLayoutParams(new LinearLayout.LayoutParams(ISI, Math.max(1, dp(c, 1))));
        return v;
    }

    /** Pas foto dari menu (latar tembus pandang), diperkecil sesuai kebutuhan layar. */
    static Bitmap pasFoto(Context c, String kunci) {
        Bitmap b = PAS_FOTO.get(kunci);
        if (b == null) {
            try (InputStream i = c.getAssets().open("app/menu/" + kunci + ".webp")) {
                b = BitmapFactory.decodeStream(i);
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
            PAS_FOTO.put(kunci, b);
        }
        return b;
    }
}
