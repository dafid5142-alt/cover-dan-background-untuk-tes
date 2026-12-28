package id.salinrupa.app;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Situs yang memakai kamera untuk memastikan siapa orangnya: verifikasi identitas dan umur, bank dan dompet digital,
 * situs pemerintah, dan pengawas ujian. Di situs-situs ini kamera dikirim apa adanya, dan pengguna diberi tahu lebih dulu.
 */
final class SitusPeka {
    private static final Set<String> DOMAIN = new HashSet<>(Arrays.asList(
            // penyedia verifikasi identitas, wajah, dan umur
            "onfido.com", "jumio.com", "netverify.com", "veriff.com", "veriff.me", "sumsub.com", "withpersona.com", "id.me", "trulioo.com",
            "idenfy.com", "shuftipro.com", "getmati.com", "metamap.com", "incode.com", "incodesmile.com", "facetec.com", "iproov.com", "iproov.me",
            "yoti.com", "faceassure.com", "k-id.com", "facia.ai", "socure.com", "au10tix.com", "idnow.io", "idnow.de", "postident.de", "fourthline.com",
            "ondato.com", "hyperverge.co", "signzy.com", "digio.in", "veridas.com", "unico.io", "truora.com", "vida.id", "privy.id", "verihubs.com",
            "asliri.id", "tilaka.id", "tilaka.co.id", "digisign.id", "vouched.id", "berbix.com", "clear.me", "clearme.com",
            // bank, dompet digital, pinjaman, dan bursa
            "klikbca.com", "bca.co.id", "bcadigital.co.id", "blubybcadigital.id", "bri.co.id", "bni.co.id", "btn.co.id", "btpn.com", "jenius.com", "jago.com",
            "cimbniaga.co.id", "octoclicks.co.id", "danamon.co.id", "ocbc.id", "ocbcnisp.com", "maybank.co.id", "panin.co.id", "dbs.id", "dbs.com", "uob.co.id",
            "dana.id", "ovo.id", "gopay.co.id", "linkaja.id", "shopeepay.co.id", "flip.id", "doku.com", "xendit.co", "midtrans.com",
            "kredivo.com", "akulaku.com", "indodana.id", "homecredit.co.id", "adakami.id", "easycash.id",
            "indodax.com", "tokocrypto.com", "pintu.co.id", "ajaib.co.id", "stockbit.com", "bibit.id",
            "binance.com", "bybit.com", "okx.com", "coinbase.com", "kraken.com", "kucoin.com", "bitget.com", "crypto.com",
            "paypal.com", "wise.com", "revolut.com", "monzo.com", "n26.com", "chase.com", "wellsfargo.com", "citi.com", "hsbc.com", "hsbc.co.id",
            "westernunion.com", "moneygram.com", "remitly.com",
            // pengawas ujian dan tes resmi
            "proctorio.com", "proctoru.com", "meazurelearning.com", "examity.com", "honorlock.com", "respondus.com", "examsoft.com", "examplify.com",
            "mettl.com", "talview.com", "proview.io", "proctortrack.com", "verificient.com", "examus.net", "psionline.com", "psiexams.com",
            "pearsonvue.com", "prometric.com", "englishtest.duolingo.com", "ets.org", "ielts.org"));

    /** Akhiran situs pemerintah: go.id, gov, gov.uk, go.jp, gob.mx, gouv.fr, mil, dan sejenisnya. */
    private static final Pattern PEMERINTAH = Pattern.compile("(^|\\.)((gov|mil)(\\.[a-z]{2})?|(go|gob|gub|gouv|govt|gc|mil)\\.[a-z]{2})$");
    /** Nama yang memuat kata bank di awal atau akhir bagian nama: bankmandiri.co.id, permatabank.com, seabank.co.id, nama.bank. */
    private static final Pattern BANK = Pattern.compile("(^|[.\\-])(e?bank[a-z0-9]*|[a-z0-9]+bank)([.\\-]|$)");
    /** Halaman verifikasi di situs mana pun, dikenali dari alamatnya. */
    private static final Pattern VERIFIKASI = Pattern.compile("(^|[^a-z])(e-?|video-?|v)?kyc([^a-z]|$)|liveness|face-?(verif|recog|auth|match)|(verif(y|ication|ikasi)?|konfirmasi|cek|check)-?(your-?)?(wajah|identitas|identity|diri|selfie|ktp|umur|usia|age)([^a-z]|$)|(^|[^a-z])(wajah|identitas|identity|id|selfie|ktp|umur|usia|age)-?(verif|check)|proctor");

    private SitusPeka() {}

    /** halaman: alamat lengkap di bilah alamat; peminta: asal bingkai yang meminta kamera (bisa berbeda bila lewat iframe). */
    static boolean cek(String halaman, String peminta) {
        return hostPeka(Alamat.host(halaman)) || hostPeka(Alamat.host(peminta)) || jalurPeka(halaman);
    }

    static boolean hostPeka(String host) {
        if (host == null || host.isEmpty()) return false;
        String h = host.toLowerCase(Locale.ROOT);
        for (String s = h; ; ) {
            if (DOMAIN.contains(s)) return true;
            int t = s.indexOf('.');
            if (t < 0) break;
            s = s.substring(t + 1);
        }
        return PEMERINTAH.matcher(h).find() || BANK.matcher(h).find();
    }

    static boolean jalurPeka(String url) {
        if (url == null || Alamat.halamanTes(url)) return false;
        int a = url.indexOf("://");
        String s = a < 0 ? url : url.substring(a + 3);
        // hanya nama host dan jalur; isi pencarian (?q=...) tidak dihitung
        int q = s.indexOf('?');
        String j = (q < 0 ? s : s.substring(0, q)).toLowerCase(Locale.ROOT).replace('_', '-').replace("%20", "-").replace('+', '-');
        return VERIFIKASI.matcher(j).find();
    }
}
