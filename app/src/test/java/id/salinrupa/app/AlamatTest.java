package id.salinrupa.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class AlamatTest {
    @Test public void ketikanMenjadiAlamat() {
        assertEquals("https://contoh.com", Alamat.keUrl("contoh.com"));
        assertEquals("https://meet.jit.si/ruang", Alamat.keUrl("  meet.jit.si/ruang "));
        assertEquals("https://contoh.co.id:8443/a?b=1", Alamat.keUrl("contoh.co.id:8443/a?b=1"));
        assertEquals("http://192.168.1.5:8080/kamera", Alamat.keUrl("192.168.1.5:8080/kamera"));
        assertEquals("http://localhost:3000", Alamat.keUrl("localhost:3000"));
        assertEquals("http://contoh.com", Alamat.keUrl("http://contoh.com"));
        assertEquals("HTTPS://Contoh.com/A", Alamat.keUrl("HTTPS://Contoh.com/A"));
        assertNull(Alamat.keUrl("   "));
        assertNull(Alamat.keUrl(null));
    }

    @Test public void ketikanMenjadiPencarian() {
        assertEquals("https://www.google.com/search?q=resep+rendang", Alamat.keUrl("resep rendang"));
        assertEquals("https://www.google.com/search?q=kamera", Alamat.keUrl("kamera"));
        assertEquals("https://www.google.com/search?q=3.14", Alamat.keUrl("3.14"));
        assertEquals("https://www.google.com/search?q=apa+itu+a%26b%3F", Alamat.keUrl("apa itu a&b?"));
        assertTrue(Alamat.pencarian("cuaca besok"));
        assertFalse(Alamat.pencarian("contoh.com"));
        // skema berbahaya tidak pernah dijalankan dari bilah alamat
        assertTrue(Alamat.keUrl("javascript:alert(1)").startsWith("https://www.google.com/search?q="));
        assertTrue(Alamat.keUrl("file:///sdcard/a.html").startsWith("https://www.google.com/search?q="));
        assertTrue(Alamat.keUrl("content://com.x/1").startsWith("https://www.google.com/search?q="));
        assertTrue(Alamat.keUrl("nama@contoh.com").startsWith("https://www.google.com/search?q="));
    }

    @Test public void hostDanAsal() {
        assertEquals("contoh.com", Alamat.host("https://Contoh.com:443/x"));
        assertEquals("contoh.com", Alamat.host("https://orang:rahasia@contoh.com/x"));
        assertEquals("contoh.com", Alamat.host("https://contoh.com/a b|c"));
        assertEquals("", Alamat.host("about:blank"));
        assertEquals("", Alamat.host(null));
        assertEquals("xn--e1afmkfd.com", Alamat.host("https://пример.com/"));
        assertEquals("https://contoh.com", Alamat.asal("https://contoh.com/"));
        assertEquals("https://contoh.com", Alamat.asal("https://contoh.com:443"));
        assertEquals("http://contoh.com:8080", Alamat.asal("http://contoh.com:8080/a?b"));
    }

    @Test public void teksPendek() {
        assertEquals("contoh.com", Alamat.pendek("https://www.contoh.com/a/b"));
        assertEquals("Tes kamera", Alamat.pendek(Alamat.TES));
        assertEquals("", Alamat.pendek("about:blank"));
        assertEquals("contoh.com", Alamat.untukBilah("https://www.contoh.com/a"));
        assertEquals("\u2026akun-google-com.penipu.com", Alamat.untukBilah("https://masuk.akun-google-com.penipu.com/"));
        assertTrue(Alamat.tanpaSkema("contoh.com"));
        assertFalse(Alamat.tanpaSkema("https://contoh.com"));
    }
}
