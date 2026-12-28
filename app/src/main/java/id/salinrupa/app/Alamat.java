package id.salinrupa.app;

import java.net.IDN;
import java.net.URI;
import java.net.URLEncoder;
import java.util.Locale;
import java.util.regex.Pattern;

/** Mengubah ketikan di bilah alamat menjadi URL atau pencarian, dan URL menjadi teks pendek. Tanpa kelas Android supaya bisa diuji langsung. */
final class Alamat {
    static final String ASET = "appassets.androidplatform.net";
    static final String TES = "https://" + ASET + "/assets/tes/kamera.html";
    private static final Pattern SKEMA = Pattern.compile("^[a-zA-Z][a-zA-Z0-9+.\\-]*://.*", Pattern.DOTALL);
    private static final Pattern IP = Pattern.compile("^(\\d{1,3})(\\.\\d{1,3}){3}(:\\d{1,5})?([/?#].*)?$");
    private static final Pattern LOKAL = Pattern.compile("^localhost(:\\d{1,5})?([/?#].*)?$", Pattern.CASE_INSENSITIVE);
    private static final Pattern HOST = Pattern.compile("^([\\p{L}\\p{N}]([\\p{L}\\p{N}\\-]*[\\p{L}\\p{N}])?\\.)+(\\p{L}{2,}|xn--[a-zA-Z0-9\\-]+)\\.?(:\\d{1,5})?([/?#].*)?$");

    private Alamat() {}

    /** Hasil: URL http/https yang siap dibuka, atau null bila ketikan kosong. */
    static String keUrl(String ketikan) {
        String s = ketikan == null ? "" : ketikan.trim();
        if (s.isEmpty()) return null;
        if (SKEMA.matcher(s).matches()) {
            String k = s.substring(0, s.indexOf(':')).toLowerCase(Locale.ROOT);
            return k.equals("http") || k.equals("https") ? s.replace(" ", "%20") : cari(s);
        }
        if (s.indexOf(' ') < 0 && s.indexOf('@') < 0) {
            if (IP.matcher(s).matches() || LOKAL.matcher(s).matches()) return "http://" + s;
            if (HOST.matcher(s).matches()) return "https://" + s;
        }
        return cari(s);
    }

    /** True bila alamat diketik tanpa http(s); bila https gagal, http boleh dicoba. */
    static boolean tanpaSkema(String ketikan) {
        return ketikan != null && !SKEMA.matcher(ketikan.trim()).matches();
    }

    static boolean pencarian(String ketikan) {
        String u = keUrl(ketikan);
        return u != null && u.startsWith(CARI);
    }

    private static final String CARI = "https://www.google.com/search?q=";

    static String cari(String s) {
        try {
            return CARI + URLEncoder.encode(s, "UTF-8");
        } catch (java.io.UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Nama host huruf kecil tanpa port, atau teks kosong. */
    static String host(String url) {
        if (url == null) return "";
        try {
            String h = new URI(url).getHost();
            if (h != null) return rapikan(h);
        } catch (Exception e) {
            // alamat dengan karakter ganjil: ambil manual di bawah
        }
        int a = url.indexOf("://");
        if (a < 0) return "";
        int b = a + 3, c = b;
        while (c < url.length() && "/?#".indexOf(url.charAt(c)) < 0) c++;
        String h = url.substring(b, c);
        int at = h.lastIndexOf('@');
        if (at >= 0) h = h.substring(at + 1);
        if (!h.startsWith("[")) {
            int p = h.indexOf(':');
            if (p >= 0) h = h.substring(0, p);
        }
        return rapikan(h);
    }

    private static String rapikan(String h) {
        h = h.toLowerCase(Locale.ROOT);
        if (h.endsWith(".")) h = h.substring(0, h.length() - 1);
        try {
            // nama dengan huruf non-Latin ditampilkan dalam bentuk xn-- supaya tidak menyaru alamat lain
            return h.startsWith("[") ? h : IDN.toASCII(h, IDN.ALLOW_UNASSIGNED);
        } catch (IllegalArgumentException e) {
            return h;
        }
    }

    /** Asal (skema + host + port) dalam bentuk seragam, supaya bisa dibandingkan. */
    static String asal(String url) {
        if (url == null) return "";
        int a = url.indexOf("://");
        if (a < 0) return url;
        int c = a + 3;
        while (c < url.length() && "/?#".indexOf(url.charAt(c)) < 0) c++;
        String s = url.substring(0, c).toLowerCase(Locale.ROOT);
        if (s.startsWith("https://") && s.endsWith(":443")) s = s.substring(0, s.length() - 4);
        if (s.startsWith("http://") && s.endsWith(":80")) s = s.substring(0, s.length() - 3);
        return s;
    }

    static boolean halamanTes(String url) {
        return url != null && url.startsWith("https://" + ASET + "/assets/tes/");
    }

    /** Teks pendek untuk bilah alamat. */
    static String pendek(String url) {
        if (url == null || url.isEmpty() || url.equals("about:blank")) return "";
        if (halamanTes(url)) return "Tes kamera";
        String h = host(url);
        if (h.isEmpty()) return url;
        return h.startsWith("www.") ? h.substring(4) : h;
    }

    /** Nama situs yang panjang dipotong di depan: bagian belakang menentukan siapa pemiliknya. */
    static String untukBilah(String url) {
        String s = pendek(url);
        return s.length() > 26 ? "\u2026" + s.substring(s.length() - 25) : s;
    }

    static boolean aman(String url) {
        return url != null && url.startsWith("https://");
    }
}
