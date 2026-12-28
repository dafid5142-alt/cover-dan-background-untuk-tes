package id.salinrupa.app;

import android.content.Context;
import android.content.res.AssetManager;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

/** Merangkai skrip kamera untuk halaman situs dan paket tekstur yang dimintanya. Susunannya sama dengan uji/rakit.cjs. */
final class SkripKamera {
    private static final String PENANDA = "/*MESIN*/";
    private static String skrip;
    private static byte[] tekstur;

    private SkripKamera() {}

    static synchronized String isi(Context c) {
        if (skrip == null) {
            AssetManager a = c.getAssets();
            String s = teks(a, "sisip/sisipan.js");
            int i = s.indexOf(PENANDA);
            if (i < 0) throw new IllegalStateException("penanda MESIN hilang");
            skrip = s.substring(0, i) + teks(a, "app/data-pelacak.js") + "\n" + teks(a, "app/pelacak.js") + "\n" + teks(a, "app/filter.js")
                    + s.substring(i + PENANDA.length());
        }
        return skrip;
    }

    /** Tiga panjang (uint32 little endian) diikuti isi keriput, jenggot, dan rambut. */
    static synchronized byte[] tekstur(Context c) {
        if (tekstur == null) {
            AssetManager a = c.getAssets();
            byte[][] b = {bita(a, "app/tekstur/keriput.webp"), bita(a, "app/tekstur/jenggot.webp"), bita(a, "app/tekstur/rambut.webp")};
            ByteBuffer o = ByteBuffer.allocate(12 + b[0].length + b[1].length + b[2].length).order(ByteOrder.LITTLE_ENDIAN);
            for (byte[] x : b) o.putInt(x.length);
            for (byte[] x : b) o.put(x);
            tekstur = o.array();
        }
        return tekstur;
    }

    private static String teks(AssetManager a, String nama) {
        return new String(bita(a, nama), StandardCharsets.UTF_8);
    }

    private static byte[] bita(AssetManager a, String nama) {
        try (InputStream i = a.open(nama)) {
            ByteArrayOutputStream o = new ByteArrayOutputStream(Math.max(1024, i.available()));
            byte[] k = new byte[16384];
            for (int n; (n = i.read(k)) > 0; ) o.write(k, 0, n);
            return o.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException("aset " + nama, e);
        }
    }
}
