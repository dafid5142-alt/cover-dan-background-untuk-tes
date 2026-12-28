package id.salinrupa.pelayan;

import android.app.Instrumentation;
import android.app.UiAutomation;
import android.graphics.Rect;
import android.net.LocalServerSocket;
import android.net.LocalSocket;
import android.os.Bundle;
import android.view.accessibility.AccessibilityNodeInfo;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

/** Menjawab "isi" dengan daftar tulisan dan tombol di layar. Tidak menunggu layar diam, jadi bisa dipakai saat kamera menyala. */
public class Pelayan extends Instrumentation {
    @Override
    public void onCreate(Bundle b) {
        super.onCreate(b);
        start();
    }

    @Override
    public void onStart() {
        UiAutomation u = getUiAutomation();
        try (LocalServerSocket s = new LocalServerSocket("pelayan-salinrupa")) {
            while (true) {
                try (LocalSocket k = s.accept()) {
                    BufferedReader r = new BufferedReader(new InputStreamReader(k.getInputStream(), StandardCharsets.UTF_8));
                    OutputStream o = k.getOutputStream();
                    String p = r.readLine();
                    if ("tutup".equals(p)) break;
                    JSONArray a = new JSONArray();
                    AccessibilityNodeInfo n = u.getRootInActiveWindow();
                    if (n != null) kumpulkan(n, a, 0);
                    o.write((a + "\n").getBytes(StandardCharsets.UTF_8));
                    o.flush();
                } catch (IOException | JSONException e) {
                    // sambungan berikutnya dicoba lagi
                }
            }
        } catch (IOException e) {
            finish(1, new Bundle());
            return;
        }
        finish(0, new Bundle());
    }

    private void kumpulkan(AccessibilityNodeInfo n, JSONArray a, int dalam) throws JSONException {
        if (dalam > 40 || a.length() > 900) return;
        Rect r = new Rect();
        n.getBoundsInScreen(r);
        if (n.isVisibleToUser() && (n.getText() != null || n.getContentDescription() != null || n.isClickable()))
            a.put(new JSONObject().put("t", n.getText() == null ? "" : n.getText().toString()).put("d", n.getContentDescription() == null ? "" : n.getContentDescription().toString())
                    .put("k", String.valueOf(n.getClassName())).put("p", String.valueOf(n.getPackageName())).put("c", n.isClickable()).put("e", n.isEnabled()).put("o", n.isChecked())
                    .put("x", r.left).put("y", r.top).put("w", r.width()).put("h", r.height()));
        for (int i = 0; i < n.getChildCount(); i++) {
            AccessibilityNodeInfo x = n.getChild(i);
            if (x != null) kumpulkan(x, a, dalam + 1);
        }
    }
}
