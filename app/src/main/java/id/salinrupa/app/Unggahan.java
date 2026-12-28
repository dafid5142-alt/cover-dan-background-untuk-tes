package id.salinrupa.app;

import android.Manifest;
import android.content.ClipData;
import android.content.Intent;
import android.net.Uri;
import android.provider.MediaStore;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Situs meminta berkas. Bila yang diminta foto atau video, bisa langsung diambil dengan kamera Salin Rupa. */
final class Unggahan {
    private final UtamaActivity act;
    private ValueCallback<Uri[]> menunggu;

    Unggahan(UtamaActivity act) {
        this.act = act;
    }

    void minta(Tab t, ValueCallback<Uri[]> hasil, WebChromeClient.FileChooserParams x) {
        jawab(null);
        menunggu = hasil;
        boolean foto = false, video = false;
        List<String> jenis = new ArrayList<>();
        for (String a : x.getAcceptTypes()) {
            for (String s : a.split(",")) {
                s = s.trim().toLowerCase(Locale.ROOT);
                if (s.isEmpty()) continue;
                if (s.startsWith(".")) {
                    String m = android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(s.substring(1));
                    s = m == null ? "*/*" : m;
                }
                jenis.add(s);
                if (s.startsWith("image/")) foto = true;
                else if (s.startsWith("video/")) video = true;
            }
        }
        boolean banyak = x.getMode() == WebChromeClient.FileChooserParams.MODE_OPEN_MULTIPLE;
        if (!foto && !video && !(jenis.isEmpty() && x.isCaptureEnabled())) {
            pilihBerkas(jenis, banyak);
            return;
        }
        boolean f = foto || jenis.isEmpty(), v = video, peka = SitusPeka.cek(t.alamatHalaman(), t.alamatHalaman());
        Lembar l = new Lembar(act, f && v ? "Kirim foto atau video" : f ? "Kirim foto" : "Kirim video", () -> jawab(null));
        if (peka) l.paragraf("Situs ini memeriksa identitas, jadi kamera dengan filter tidak ditawarkan di sini.");
        else l.menu(R.drawable.ic_kamera, "Kamera Salin Rupa", "Dengan muka " + act.atur.muka().nama, () -> act.muka.ambilUntukSitus(f && v ? "keduanya" : f ? "foto" : "video", u -> jawab(u == null ? null : new Uri[]{u})));
        l.menu(R.drawable.ic_orang, "Kamera HP", "Tanpa filter", () -> kameraHp(f));
        l.menu(R.drawable.ic_gambar, "Galeri atau berkas", null, () -> pilihBerkas(jenis, banyak));
        act.tampilkan(l);
    }

    private void jawab(Uri[] u) {
        ValueCallback<Uri[]> m = menunggu;
        menunggu = null;
        if (m != null) m.onReceiveValue(u);
    }

    private void pilihBerkas(List<String> jenis, boolean banyak) {
        Intent i = new Intent(Intent.ACTION_GET_CONTENT).addCategory(Intent.CATEGORY_OPENABLE);
        if (jenis.size() == 1) i.setType(jenis.get(0));
        else {
            i.setType("*/*");
            if (!jenis.isEmpty() && !jenis.contains("*/*")) i.putExtra(Intent.EXTRA_MIME_TYPES, jenis.toArray(new String[0]));
        }
        i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, banyak);
        act.untukHasil(i, d -> {
            if (d == null) {
                jawab(null);
                return;
            }
            List<Uri> l = new ArrayList<>();
            ClipData c = d.getClipData();
            if (c != null) for (int n = 0; n < c.getItemCount(); n++) l.add(c.getItemAt(n).getUri());
            else if (d.getData() != null) l.add(d.getData());
            jawab(l.isEmpty() ? null : l.toArray(new Uri[0]));
        });
    }

    private void kameraHp(boolean foto) {
        act.mintaIzin(ya -> {
            if (!ya) {
                jawab(null);
                act.jelaskanIzin(true, false);
                return;
            }
            Uri u;
            try {
                u = Penyimpan.tempatFoto(act, "kamera-" + System.currentTimeMillis() + (foto ? ".jpg" : ".mp4"));
            } catch (IOException e) {
                jawab(null);
                return;
            }
            Intent i = new Intent(foto ? MediaStore.ACTION_IMAGE_CAPTURE : MediaStore.ACTION_VIDEO_CAPTURE).putExtra(MediaStore.EXTRA_OUTPUT, u).addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_READ_URI_PERMISSION);
            i.setClipData(ClipData.newRawUri(null, u));
            act.untukHasil(i, d -> jawab(d == null ? null : new Uri[]{u}));
        }, Manifest.permission.CAMERA);
    }
}
