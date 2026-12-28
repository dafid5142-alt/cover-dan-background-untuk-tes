package id.salinrupa.app;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Bookmark, riwayat, dan daftar tab terakhir. Semuanya hanya disimpan di HP ini. */
final class Catatan {
    static final class Isi {
        final String url, judul;
        final long waktu;

        Isi(String url, String judul, long waktu) {
            this.url = url;
            this.judul = judul == null || judul.isEmpty() ? Alamat.pendek(url) : judul;
            this.waktu = waktu;
        }
    }

    private static final int BATAS_RIWAYAT = 400;
    private final SharedPreferences p;
    private final List<Isi> bookmark, riwayat;

    Catatan(Context c) {
        p = c.getSharedPreferences("peramban", Context.MODE_PRIVATE);
        bookmark = baca("bookmark");
        riwayat = baca("riwayat");
    }

    private List<Isi> baca(String k) {
        List<Isi> l = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(p.getString(k, "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                l.add(new Isi(o.getString("u"), o.optString("j"), o.optLong("t")));
            }
        } catch (JSONException e) {
            l.clear();
        }
        return l;
    }

    private void tulis(String k, List<Isi> l) {
        JSONArray a = new JSONArray();
        try {
            for (Isi i : l) a.put(new JSONObject().put("u", i.url).put("j", i.judul).put("t", i.waktu));
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
        p.edit().putString(k, a.toString()).apply();
    }

    List<Isi> bookmark() {
        return new ArrayList<>(bookmark);
    }

    List<Isi> riwayat() {
        return new ArrayList<>(riwayat);
    }

    boolean ditandai(String url) {
        for (Isi i : bookmark) if (i.url.equals(url)) return true;
        return false;
    }

    void tandai(String url, String judul, boolean ya) {
        for (int i = bookmark.size() - 1; i >= 0; i--) if (bookmark.get(i).url.equals(url)) bookmark.remove(i);
        if (ya) bookmark.add(new Isi(url, judul, System.currentTimeMillis()));
        tulis("bookmark", bookmark);
    }

    void kunjungi(String url, String judul) {
        if (url == null || !(url.startsWith("http://") || url.startsWith("https://")) || Alamat.halamanTes(url) || url.length() > 2000) return;
        for (int i = 0; i < Math.min(riwayat.size(), 50); i++)
            if (riwayat.get(i).url.equals(url)) {
                riwayat.remove(i);
                break;
            }
        riwayat.add(0, new Isi(url, judul, System.currentTimeMillis()));
        while (riwayat.size() > BATAS_RIWAYAT) riwayat.remove(riwayat.size() - 1);
        tulis("riwayat", riwayat);
    }

    /** Judul halaman biasanya baru diketahui setelah kunjungan dicatat. */
    void beriJudul(String url, String judul) {
        if (judul.isEmpty() || riwayat.isEmpty() || !riwayat.get(0).url.equals(url) || riwayat.get(0).judul.equals(judul)) return;
        riwayat.set(0, new Isi(url, judul, riwayat.get(0).waktu));
        tulis("riwayat", riwayat);
    }

    void hapusRiwayat() {
        riwayat.clear();
        tulis("riwayat", riwayat);
    }

    void simpanTab(List<Isi> tab) {
        tulis("tab", tab);
    }

    List<Isi> tab() {
        return baca("tab");
    }

    /** Saran untuk ketikan di bilah alamat: bookmark dulu, lalu riwayat. */
    List<Isi> saran(String ketikan, int maks) {
        String q = ketikan.trim().toLowerCase(Locale.ROOT);
        List<Isi> l = new ArrayList<>();
        for (List<Isi> sumber : new List[]{bookmark, riwayat})
            for (Isi i : sumber) {
                if (l.size() >= maks) return l;
                if (!q.isEmpty() && !i.url.toLowerCase(Locale.ROOT).contains(q) && !i.judul.toLowerCase(Locale.ROOT).contains(q)) continue;
                boolean ada = false;
                for (Isi x : l) if (x.url.equals(i.url)) ada = true;
                if (!ada) l.add(i);
            }
        return l;
    }
}
