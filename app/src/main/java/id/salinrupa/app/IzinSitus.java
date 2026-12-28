package id.salinrupa.app;

import java.util.HashMap;
import java.util.Map;

/**
 * Jawaban izin kamera dan mikrofon per situs. Berlaku sampai aplikasi ditutup; tidak pernah disimpan ke penyimpanan.
 * Izin memakai muka asli tidak diingat sama sekali: selalu ditanyakan lagi.
 */
final class IzinSitus {
    private final Map<String, Boolean> jawaban = new HashMap<>();

    private static String kunci(String asal, boolean kamera, boolean mikrofon) {
        return asal + (kamera ? "|k" : "") + (mikrofon ? "|m" : "");
    }

    /** true = sudah diizinkan, false = sudah ditolak di halaman ini, null = belum ditanya. */
    Boolean cek(String asal, boolean kamera, boolean mikrofon) {
        Boolean b = jawaban.get(kunci(asal, kamera, mikrofon));
        if (b != null) return b;
        // izin gabungan mencakup masing-masing
        if (Boolean.TRUE.equals(jawaban.get(kunci(asal, true, true)))) return true;
        if (kamera && mikrofon && Boolean.TRUE.equals(jawaban.get(kunci(asal, true, false))) && Boolean.TRUE.equals(jawaban.get(kunci(asal, false, true)))) return true;
        return null;
    }

    void catat(String asal, boolean kamera, boolean mikrofon, boolean ya) {
        jawaban.put(kunci(asal, kamera, mikrofon), ya);
    }

    /** Penolakan hanya berlaku selama halaman yang sama terbuka. */
    void lupakanTolakan(String asal) {
        jawaban.entrySet().removeIf(e -> !e.getValue() && e.getKey().startsWith(asal + "|"));
    }

    void lupakan(String asal) {
        jawaban.keySet().removeIf(k -> k.startsWith(asal + "|"));
    }

    void kosongkan() {
        jawaban.clear();
    }
}
