package com.logcam.lite;

import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.OpenableColumns;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Daftar LUT grading: look bawaan + LUT .cube yang diimpor pengguna. Aman dipakai dari beberapa thread. */
final class LutStore {

    static final class Item {
        final String id;
        final String name;
        final boolean imported;

        Item(String id, String name, boolean imported) {
            this.id = id;
            this.name = name;
            this.imported = imported;
        }
    }

    private static final int MAGIC = 0x4C434C31; // "LCL1"
    private static final String PREFIX = "u:";

    private final File dir;
    private final Map<String, int[]> cache = new HashMap<>();

    LutStore(Context c) {
        dir = new File(c.getFilesDir(), "luts");
    }

    synchronized List<Item> items() {
        List<Item> out = new ArrayList<>();
        for (Looks.Look l : Looks.CAMERA) out.add(new Item(l.id, l.name, false));
        File[] files = dir.listFiles();
        if (files != null) {
            Arrays.sort(files);
            for (File f : files) {
                if (!f.getName().endsWith(".lut")) continue;
                String name = readName(f);
                if (name != null) out.add(new Item(PREFIX + base(f), name, true));
            }
        }
        return out;
    }

    synchronized String nameOf(String id) {
        if (id == null) return null;
        Looks.Look l = Looks.find(id);
        if (l != null) return l.name;
        if (id.startsWith(PREFIX)) return readName(fileFor(id));
        return null;
    }

    synchronized boolean exists(String id) {
        if (id == null) return false;
        if (Looks.find(id) != null) return true;
        return id.startsWith(PREFIX) && fileFor(id).isFile();
    }

    /** LUT siap pakai. Look bawaan punya varian khusus untuk input LOG dan input normal. */
    synchronized int[] get(String id, boolean logInput) {
        if (id == null) return null;
        Looks.Look l = Looks.find(id);
        String key = l != null ? id + (logInput ? "|log" : "|709") : id;
        int[] lut = cache.get(key);
        if (lut != null) return lut;
        if (l != null) {
            lut = Looks.build(l, logInput);
        } else if (id.startsWith(PREFIX)) {
            lut = readLut(fileFor(id));
        }
        if (lut != null) cache.put(key, lut);
        return lut;
    }

    private String mixKey;
    private int[] mixLut;

    /**
     * LUT dengan kekuatan pct (0..100): campuran antara gambar asli dan hasil LUT, sama seperti
     * slider "intensity" di aplikasi edit. Hasil campuran terakhir disimpan supaya tidak dihitung ulang.
     */
    synchronized int[] get(String id, boolean logInput, int pct) {
        int[] full = get(id, logInput);
        if (full == null || pct >= 100) return full;
        String key = id + (logInput ? "|log|" : "|709|") + Math.max(0, pct);
        if (key.equals(mixKey)) return mixLut;
        int[] m = LutMath.mix(full, Math.max(0, pct) / 100f);
        mixKey = key;
        mixLut = m;
        return m;
    }

    float vignette(String id) {
        Looks.Look l = id == null ? null : Looks.find(id);
        return l != null ? l.vignette : 0f;
    }

    /** Impor file .cube dari pemilih file. Mengembalikan item baru. */
    Item importCube(Context c, Uri uri) throws IOException {
        ContentResolver cr = c.getContentResolver();
        String name = displayName(cr, uri);
        int[] lut;
        InputStream in = cr.openInputStream(uri);
        if (in == null) throw new IOException("file tidak bisa dibuka");
        try {
            lut = LutMath.parseCube(new BufferedInputStream(in));
        } finally {
            in.close();
        }
        synchronized (this) {
            if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("folder LUT gagal dibuat");
            String fileBase = "lut" + System.currentTimeMillis();
            File f = new File(dir, fileBase + ".lut");
            DataOutputStream out = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(f)));
            try {
                out.writeInt(MAGIC);
                out.writeInt(LutMath.N);
                out.writeUTF(name);
                for (int v : lut) {
                    out.writeByte(v >> 16);
                    out.writeByte(v >> 8);
                    out.writeByte(v);
                }
            } finally {
                out.close();
            }
            String id = PREFIX + fileBase;
            cache.put(id, lut);
            return new Item(id, name, true);
        }
    }

    synchronized boolean delete(String id) {
        if (id == null || !id.startsWith(PREFIX)) return false;
        cache.remove(id);
        if (mixKey != null && mixKey.startsWith(id + "|")) {
            mixKey = null;
            mixLut = null;
        }
        return fileFor(id).delete();
    }

    // ------------------------------------------------------------------------------------- file

    private File fileFor(String id) {
        return new File(dir, id.substring(PREFIX.length()) + ".lut");
    }

    private static String base(File f) {
        String n = f.getName();
        return n.substring(0, n.length() - 4);
    }

    private static String readName(File f) {
        DataInputStream in = null;
        try {
            in = new DataInputStream(new BufferedInputStream(new FileInputStream(f)));
            if (in.readInt() != MAGIC || in.readInt() != LutMath.N) return null;
            return in.readUTF();
        } catch (IOException e) {
            return null;
        } finally {
            closeQuietly(in);
        }
    }

    private static int[] readLut(File f) {
        DataInputStream in = null;
        try {
            in = new DataInputStream(new BufferedInputStream(new FileInputStream(f)));
            if (in.readInt() != MAGIC || in.readInt() != LutMath.N) return null;
            in.readUTF();
            int[] lut = new int[LutMath.N * LutMath.N * LutMath.N];
            for (int i = 0; i < lut.length; i++) {
                int r = in.readUnsignedByte();
                int g = in.readUnsignedByte();
                int b = in.readUnsignedByte();
                lut[i] = (r << 16) | (g << 8) | b;
            }
            return lut;
        } catch (IOException e) {
            return null;
        } finally {
            closeQuietly(in);
        }
    }

    private static String displayName(ContentResolver cr, Uri uri) {
        String name = null;
        Cursor c = null;
        try {
            c = cr.query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null);
            if (c != null && c.moveToFirst()) name = c.getString(0);
        } catch (RuntimeException ignored) {
        } finally {
            if (c != null) c.close();
        }
        if (name == null) name = "LUT";
        int dot = name.lastIndexOf('.');
        if (dot > 0) name = name.substring(0, dot);
        name = name.replace('_', ' ').trim().toUpperCase(Locale.US);
        if (name.length() > 14) name = name.substring(0, 14).trim();
        return name.isEmpty() ? "LUT" : name;
    }

    private static void closeQuietly(java.io.Closeable c) {
        if (c == null) return;
        try {
            c.close();
        } catch (IOException ignored) {
        }
    }
}
