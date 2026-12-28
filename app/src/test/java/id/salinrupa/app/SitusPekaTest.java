package id.salinrupa.app;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class SitusPekaTest {
    private static void peka(String... url) {
        for (String u : url) assertTrue(u, SitusPeka.cek(u, u));
    }

    private static void biasa(String... url) {
        for (String u : url) assertFalse(u, SitusPeka.cek(u, u));
    }

    @Test public void situsPemeriksaIdentitas() {
        peka("https://eu.onfido.app.onfido.com/x", "https://verify.sumsub.com/", "https://inquiry.withpersona.com/verify", "https://api.privy.id/", "https://www.id.me/");
        peka("https://dukcapil.kemendagri.go.id/", "https://www.imigrasi.go.id/", "https://login.gov/", "https://www.gov.uk/x", "https://www.nta.go.jp/", "https://www.service.gov.au/");
        peka("https://www.bankmandiri.co.id/", "https://www.permatabank.com/", "https://klikbca.com/", "https://m.dana.id/", "https://sea-bank.co.id/", "https://contoh.bank/");
        peka("https://getproctorio.com.proctorio.com/", "https://englishtest.duolingo.com/id");
    }

    @Test public void halamanVerifikasiDiSitusBiasa() {
        peka("https://toko.contoh.com/akun/kyc", "https://contoh.com/e-kyc/mulai", "https://contoh.com/ekyc", "https://contoh.com/verifikasi-wajah", "https://contoh.com/verifikasi_identitas/langkah1",
                "https://contoh.com/verify-identity", "https://contoh.com/identity-verification", "https://contoh.com/age-verification", "https://contoh.com/liveness/start", "https://contoh.com/face-verification", "https://contoh.com/exam/proctoring");
    }

    @Test public void iframePemeriksaIdentitasDiSitusBiasa() {
        assertTrue(SitusPeka.cek("https://toko.contoh.com/daftar", "https://id.sumsub.com"));
        assertTrue(SitusPeka.cek("https://www.bni.co.id/", "https://widget.contoh.com"));
    }

    @Test public void situsBiasa() {
        biasa("https://meet.jit.si/ruang", "https://meet.google.com/abc", "https://www.instagram.com/", "https://webcamtests.com/", "https://www.google.com/search?q=cara+kyc+bank", "https://discord.com/", "https://zoom.us/j/1",
                "https://contoh.com/verifikasi-email", "https://contoh.com/image-check", "https://contoh.com/language", "https://www.tokopedia.com/", "https://logo.id/", "https://mango.id/", "https://www.logo.com/", "https://omegle.contoh/", "https://embankment.org/", Alamat.TES);
        assertFalse(SitusPeka.cek("", ""));
        assertFalse(SitusPeka.cek(null, null));
    }
}
