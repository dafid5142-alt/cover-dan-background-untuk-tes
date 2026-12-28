package id.salinrupa.app;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Muka yang dipilih beserta pengaturannya. Disimpan sebagai satu JSON yang bentuknya sama dengan yang dipakai aplikasi.js,
 * supaya layar kamera dan browser selalu memakai pengaturan yang sama.
 */
final class Pengaturan {
    static final class Muka {
        final String kunci, nama;
        final int latar;
        /** Pasangan {kunci pengaturan, nama yang dibaca pengguna}. */
        final String[][] bagian;
        final boolean berwarna;

        Muka(String kunci, String nama, int latar, boolean berwarna, String[]... bagian) {
            this.kunci = kunci;
            this.nama = nama;
            this.latar = latar;
            this.berwarna = berwarna;
            this.bagian = bagian;
        }
    }

    static final class Warna {
        final String kunci, nama;
        final int contoh;
        final double r, g, b;

        Warna(String kunci, String nama, int contoh, double r, double g, double b) {
            this.kunci = kunci;
            this.nama = nama;
            this.contoh = contoh;
            this.r = r;
            this.g = g;
            this.b = b;
        }
    }

    // daftar ini harus sama dengan MUKA dan WARNA di assets/app/aplikasi.js; diperiksa oleh uji/samakan.cjs
    static final Muka[] MUKA = {
            new Muka("tua", "Tua", R.color.merah, false, new String[]{"uban", "Uban di rambut dan alis"}),
            new Muka("wanita", "Wanita", R.color.biru, true, new String[]{"rambut", "Rambut panjang"}, new String[]{"riasan", "Riasan"}),
            new Muka("kakek", "Kakek", R.color.biru, false, new String[]{"jenggot", "Jenggot putih"}, new String[]{"uban", "Uban di rambut dan alis"}),
            new Muka("nenek", "Nenek", R.color.merah, false, new String[]{"rambut", "Rambut ikal putih"}, new String[]{"riasan", "Riasan tipis"}),
            new Muka("pria", "Pria", R.color.merah, false, new String[]{"jenggot", "Jenggot dan kumis"}),
            new Muka("anak", "Anak", R.color.biru, false, new String[]{"riasan", "Pipi merona"}),
    };
    static final Warna[] WARNA = {
            new Warna("cokelat", "Cokelat", 0xFF5A3524, .235, .140, .098),
            new Warna("hitam", "Hitam", 0xFF1B1718, .078, .066, .066),
            new Warna("pirang", "Pirang", 0xFFC69A58, .70, .52, .30),
            new Warna("merah", "Merah", 0xFF8C2A1C, .44, .115, .075),
    };

    private final SharedPreferences simpanan;
    private JSONObject d;
    /** "Muka asli" di browser. Sengaja tidak disimpan: setiap aplikasi dibuka, browser kembali memakai filter. */
    private boolean tanpaFilter;

    Pengaturan(Context c) {
        simpanan = c.getSharedPreferences("salinrupa", Context.MODE_PRIVATE);
        d = urai(simpanan.getString("atur", "{}"));
    }

    private static JSONObject urai(String s) {
        try {
            return new JSONObject(s);
        } catch (JSONException e) {
            return new JSONObject();
        }
    }

    private void tulis() {
        simpanan.edit().putString("atur", d.toString()).apply();
    }

    static Muka cari(String kunci) {
        for (Muka m : MUKA) if (m.kunci.equals(kunci)) return m;
        return null;
    }

    synchronized String json() {
        return d.toString();
    }

    synchronized void ganti(String json) {
        d = urai(json);
        tulis();
    }

    synchronized Muka muka() {
        Muka m = cari(d.optString("muka"));
        return m == null ? MUKA[0] : m;
    }

    synchronized boolean tanpaFilter() {
        return tanpaFilter;
    }

    synchronized void pakaiMukaAsli() {
        tanpaFilter = true;
    }

    synchronized void pilih(String kunci) {
        tanpaFilter = false;
        if (cari(kunci) != null) taruh(d, "muka", kunci);
        tulis();
    }

    private static void taruh(JSONObject o, String k, Object v) {
        try {
            o.put(k, v);
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    private JSONObject aturan(String muka, boolean buat) {
        JSONObject semua = d.optJSONObject("atur");
        if (semua == null) {
            semua = new JSONObject();
            if (buat) taruh(d, "atur", semua);
        }
        JSONObject a = semua.optJSONObject(muka);
        if (a == null) {
            a = new JSONObject();
            if (buat) taruh(semua, muka, a);
        }
        return a;
    }

    synchronized int kuat(String muka) {
        double k = aturan(muka, false).optDouble("kuat", 1);
        return (int) Math.round(Math.max(.2, Math.min(1, Double.isNaN(k) ? 1 : k)) * 100);
    }

    synchronized void aturKuat(String muka, int persen) {
        taruh(aturan(muka, true), "kuat", persen / 100.0);
        tulis();
    }

    synchronized boolean bagian(String muka, String k) {
        return aturan(muka, false).optInt(k, 1) != 0;
    }

    synchronized void aturBagian(String muka, String k, boolean ya) {
        JSONObject a = aturan(muka, true);
        if (!a.has("kuat")) taruh(a, "kuat", 1);
        taruh(a, k, ya ? 1 : 0);
        tulis();
    }

    synchronized Warna warna() {
        String k = d.optString("warna");
        for (Warna w : WARNA) if (w.kunci.equals(k)) return w;
        return WARNA[0];
    }

    synchronized void aturWarna(String k) {
        taruh(d, "warna", k);
        tulis();
    }

    /** Pengaturan yang dikirim ke skrip kamera di halaman situs. */
    synchronized JSONObject untukSitus() {
        JSONObject o = new JSONObject();
        if (tanpaFilter) {
            taruh(o, "muka", "asli");
            return o;
        }
        Muka m = muka();
        taruh(o, "muka", m.kunci);
        taruh(o, "kuat", kuat(m.kunci) / 100.0);
        for (String[] b : m.bagian) taruh(o, b[0], bagian(m.kunci, b[0]) ? 1 : 0);
        if (m.berwarna) {
            Warna w = warna();
            JSONArray a = new JSONArray();
            try {
                a.put(w.r).put(w.g).put(w.b);
            } catch (JSONException e) {
                throw new IllegalStateException(e);
            }
            taruh(o, "warna", a);
        }
        return o;
    }
}
