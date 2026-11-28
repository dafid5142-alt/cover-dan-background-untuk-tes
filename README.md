# LogCam — kamera Android ringan dengan LOG

Aplikasi kamera sederhana: **hanya mode FOTO dan VIDEO**, dengan fitur unggulan **LOG** (gaya L-Log)
dan **LUT grading sinematik real-time**.
Ditulis dengan API bawaan Android saja (tanpa library pihak ketiga), jadi APK-nya sangat kecil
dan berjalan di **Android 5.0 ke atas**.

## Fitur

- **LOG v3 gaya L-Log** untuk foto dan video: datar seperti log kamera sinema tapi **tidak gelap**,
  diproses langsung di chip kamera (ISP)
- **LUT grading**: 8 LUT bawaan (KLASIK, SINEMA, TEDUH, TEAL, HANGAT, CERAH, MALAM, MOODY) yang langsung
  terlihat di layar dan ikut terekam di video/foto, dengan **slider KEKUATAN** 0–100% per LUT,
  plus **impor LUT .cube** milikmu sendiri
- Penajaman digital dimatikan saat LOG/LUT aktif supaya gambar lembut, tidak "kriuk"
- Video 720p / 1080p / 4K dan 24 / 25 / 30 / 60 fps (yang muncul hanya yang didukung HP)
- Ketuk untuk fokus dan ukur cahaya, tahan lama untuk kembali otomatis
- Cubit untuk zoom, tombol zoom cepat (0.6x / 1x / 2x kalau tersedia)
- EV (kompensasi eksposur), lampu, garis bantu 3x3, stabilisasi (kalau HP mendukung)
- Tombol volume untuk jepret / mulai-berhenti rekam
- Suhu baterai tampil di pojok; rekaman berhenti dan tersimpan otomatis kalau HP sudah kritis panas
- Kamera dijeda otomatis setelah 2 menit tidak disentuh (hemat baterai, HP tetap dingin)
- Hasil tersimpan di galeri: `DCIM/LogCam` (nama file berawalan `LOG_` kalau diambil dengan LOG)

## Kenapa ringan dan tidak panas

| Bagian | Cara LogCam | Efeknya |
|---|---|---|
| Preview | Langsung ke `SurfaceView` (overlay hardware) | Tanpa salinan GPU tiap frame |
| LOG | Kurva tonemap Camera2 (`TONEMAP_CURVE`) di ISP | Tidak ada shader, tidak menambah panas/FPS drop |
| LUT grading | 1 shader LUT ringan di GPU, hanya aktif saat LUT dipilih | Tanpa LUT = jalur hemat tanpa GPU |
| Rekam video | Encoder hardware (`MediaRecorder`) + persistent surface | Mulai rekam instan tanpa preview tersendat |
| Ukuran preview | Dibatasi maksimal ukuran layar / 1080p | Beban memori dan ISP lebih kecil |
| Pemrosesan | Tidak ada AI, HDR, analisis frame, atau efek | CPU/GPU hampir diam |
| Latar belakang | Kamera dilepas penuh saat app ditutup/diminimalkan | Tidak ada panas di latar |
| Build | Release + R8, UI hitam | Lancar, hemat layar OLED |

## Cara build jadi APK

### Pilihan A — dari HP saja (Termux + GitHub Actions)

1. Pasang Termux, lalu jalankan:
   ```sh
   pkg update -y && pkg install -y git gh unzip
   termux-setup-storage
   cd ~ && unzip /sdcard/Download/LogCam.zip && cd LogCam
   git config --global user.name "namamu"
   git config --global user.email "emailmu@contoh.com"
   gh auth login
   git init -b main
   git add .
   git commit -m "LogCam"
   gh repo create LogCam --private --source=. --push
   ```
2. Buka repo **LogCam** di GitHub, tab **Actions**, tunggu proses **Build APK** selesai (sekitar 3–6 menit).
3. Di bagian **Artifacts**, unduh **LogCam-APK**, ekstrak, lalu instal `app-release.apk`.

Setiap kali kamu mengubah kode lalu `git push`, APK baru akan dibuat otomatis.

### Pilihan B — Android Studio di PC

1. Ekstrak zip, lalu **File → Open** folder `LogCam`.
2. Di panel **Build Variants**, pilih **release**.
3. **Build → Build Bundle(s) / APK(s) → Build APK(s)**.
   Hasilnya ada di `app/build/outputs/apk/release/app-release.apk`.

Atau lewat terminal: `./gradlew assembleRelease`

## Cara pakai LOG

1. Tombol **LOG** (kuning = aktif). Saat aktif, gambar sengaja terlihat **sangat datar dan pucat**. Itu normal:
   detail gelap dan terang disimpan supaya leluasa diwarnai nanti.
2. Dalam mode LOG, eksposur otomatis hanya diturunkan **-0.5 EV** (sedikit cadangan highlight).
   Geser **EV** kalau perlu (tekan lama tombol EV untuk kembali ke 0). Untuk log, lebih aman sedikit
   terang daripada gelap: bayangan yang gelap lalu diangkat saat edit akan ber-noise.
3. Saat edit, pasang LUT dari folder `LUT/`:
   - `LogCam_LOG_to_Rec709_Natural.cube` — warna kembali normal, highlight lembut
   - `LogCam_LOG_to_Rec709_Vivid.cube` — sedikit lebih kontras dan berwarna
   - `Look/LogCam_<NAMA>_dari_LOG.cube` — 8 LUT grading yang sama dengan di kamera
   - `Look/LogCam_<NAMA>_dari_Normal.cube` — versi untuk video biasa (LOG mati)

   LUT .cube bisa dipakai di aplikasi edit yang mendukung impor LUT, misalnya DaVinci Resolve,
   Premiere Pro, LumaFusion, atau CapCut versi PC. Pasang LUT dulu, baru atur warna lain.

Kurva LOG LogCam v3 memakai rumus transfer **L-Log** yang dipublikasikan Leica
(`y = 0.27·log10(1.3·s + 0.0115) + 0.6`, bagian bawah linear `8·s + 0.09`), sekitar 0.08 per stop
sehingga tetap datar. Bedanya dengan v2:

| | v2 (lama) | v3 (sekarang) |
|---|---|---|
| Bias eksposur LOG | -1.5 EV | -0.5 EV (sensor dapat 1 stop cahaya lebih banyak) |
| Abu-abu 18% | ±0.38 (gelap) | ±0.48 |
| Batas sensor | ±0.75 | ±0.78 |
| Hitam | 0.09 | 0.09 |

Kenapa v2 gelap: AE HP menargetkan midtone lebih rendah karena biasanya diangkat lagi oleh tone mapping
bawaan HP, padahal tone mapping itu diganti kurva LOG. v3 mengoreksi itu dan menaruh abu-abu tengah
0.6 stop di atas L-Log standar, sesuai kebiasaan merekam log sedikit lebih terang supaya noise rendah.
Semua LUT LogCam sudah disesuaikan dengan LOG v3. Warna tetap ruang Rec.709 HP (bukan gamut lebar),
jadi pakai LUT LogCam di atas supaya hasilnya pas. Footage LOG v2 lama: pakai LUT LogCam versi 1.1.

## Cara pakai LUT grading

1. Ketuk tombol **LUT**, pilih: **KLASIK**, **SINEMA**, **TEDUH**, **TEAL**, **HANGAT**, **CERAH**, **MALAM**,
   **MOODY**, atau **TANPA LUT**.
2. LUT langsung terlihat di layar dan ikut terekam di video maupun foto.
3. Geser **KEKUATAN** (0–100%, tersimpan per LUT) untuk mencampur LUT dengan gambar aslinya,
   sama seperti slider intensity di aplikasi edit. Nama LUT di tombol menampilkan persennya, misal `SINEMA 70%`.
4. LUT bekerja dengan LOG nyala atau mati (ada versi khusus untuk tiap input). Dengan LOG nyala, highlight
   biasanya lebih halus karena dynamic range lebih lebar.
5. **+ IMPOR .cube**: tambahkan LUT .cube milikmu sendiri (3D atau 1D). Tekan lama LUT impor untuk menghapus.
   LUT impor dipakai apa adanya, jadi cocokkan dengan sumbernya: LUT untuk video biasa → LOG mati,
   LUT untuk footage log → LOG nyala.

| LUT | Acuan | Karakter |
|---|---|---|
| KLASIK | Warna kamera rangefinder Jerman | Hitam pekat, warna padat tapi natural, kulit hangat, hijau zaitun, vignette halus |
| SINEMA | Print film bioskop (gaya Kodak 2383) | Kontras print, hitam pekat, highlight netral, hijau condong kuning, langit condong cyan, density |
| TEDUH | Film sinema gaya Fujifilm Eterna | Gradasi datar, warna kalem, bayangan sedikit cyan; enak untuk vlog tenang/dokumenter |
| TEAL | Teal & oranye film laga | Subjek hangat, latar dan bayangan teal, kulit dilindungi supaya tidak ikut biru |
| HANGAT | Film potret gaya Kodak Portra | Kontras lembut, kulit hangat dan creamy, merah terkendali, biru lembut, highlight pastel |
| CERAH | Gaya drama Korea | Terang, kontras rendah, lembut, warna pastel, kulit cerah dan bersih |
| MALAM | Film tungsten gaya Cinestill 800T | Keseimbangan dingin, bayangan teal-biru, lampu tetap hangat, merah neon menyala; untuk malam |
| MOODY | Grading moody | Dingin, warna diredam, hitam matte, kulit tetap hidup |

### Riset di balik LUT

LUT LogCam disusun dari prinsip yang dipakai colorist dan dari karakter film yang paling sering ditiru:

- **Density warna**: warna pekat dibuat sedikit lebih gelap, bukan makin terang seperti neon. Di film,
  warna bisa sangat pekat atau sangat terang, tapi tidak keduanya.
- **Kontras tanpa saturasi berlebih**: kurva kontras per-channel otomatis menaikkan saturasi, jadi
  saturasi dikoreksi supaya LUT yang kontras tetap enak dilihat.
- **Kulit dilindungi**: hue kulit dirapatkan ke *skin line* (garis kulit di vectorscope, sama untuk semua
  warna kulit) dan tidak ikut terkena warna split-tone. Kulit gelap hanya diberi sedikit density supaya
  tidak "tenggelam".
- **Highlight netral dan bayangan bersih**: highlight dinetralkan seperti print film; bayangan pekat
  dinetralkan sekaligus meredam noise warna khas kamera HP.
- **Toe dan shoulder lembut**: tidak ada potongan keras di hitam/putih, jadi tetap halus dan "tidak tajam".

Referensi:
[Kodak VISION 2383](https://www.kodak.com/en/motion/product/post/print-films/vision-color-2383-3383/) ·
[Saturasi & density (Frame.io)](https://blog.frame.io/2023/04/03/cinematic-color-saturation-resolve-hsv/) ·
[Color density dengan Hue vs Lum (Mixing Light)](https://mixinglight.com/color-grading-tutorials/improved-hue-vs-sat-curve/) ·
[Fujifilm ETERNA](https://www.fujifilm-x.com/en-au/products/film-simulation/eterna/) ·
[Kodak Portra 400](https://kelseysmithphotography.squarespace.com/blog/kodak-portra-400-film-review) ·
[Film looks: Portra, CineStill](https://getimg.ai/blog/film-looks-explained) ·
[CineStill 800T](https://help.cinestillfilm.com/hc/en-us/articles/360028874452-What-type-of-light-is-CineStill-800Tungsten-made-for) ·
[Grading drama Korea "Mine"](https://blackmagicdesign.com/media/release/20220215-01) ·
[Merekam log lebih terang (Sony)](https://www.sony.co.uk/electronics/support/cameras-camcorders-digital-cameras/articles/00146204) ·
[Skin tone line (Videomaker)](https://www.videomaker.com/how-to/editing/color-correction/what-are-vectorscopes-and-why-are-they-important/)

Catatan: dengan LUT, video di atas 1080p dibatasi 30 fps supaya GPU tidak panas, dan foto ber-LUT
diproses resolusi penuh (sampai ±16 MP) sehingga butuh sekitar 1 detik untuk tersimpan.

## Kompatibilitas

- Aplikasi berjalan di semua HP Android 5.0+ yang punya kamera.
- **LOG butuh dukungan "tone curve" manual dari kamera** (umumnya kamera belakang HP kelas menengah
  ke atas). Kalau tidak didukung, tombol LOG tampil redup dan kamera tetap bisa dipakai normal.
  Kamera depan sering tidak mendukung LOG.
- 4K dan 60 fps hanya muncul kalau HP dan encoder-nya sanggup.
- LUT real-time butuh OpenGL ES 2.0 (hampir semua HP). Kalau GPU menolak, LUT otomatis dimatikan.
- Video disimpan H.264 (MP4) 8-bit dengan bitrate cukup tinggi untuk grading
  (±17 Mbps di 1080p30, maks 60 Mbps di 4K).
- Kalau HP menolak kombinasi ukuran tertentu, aplikasi otomatis turun ke ukuran yang lebih aman.

## Struktur proyek

```
LogCam/
├─ app/src/main/java/com/logcam/lite/
│  ├─ MainActivity.java    UI, izin, gestur, pelindung panas
│  ├─ CameraEngine.java    Camera2: preview, foto, video, LOG, jalur LUT
│  ├─ LogCurve.java        rumus kurva LOG v3 (gaya L-Log)
│  ├─ Looks.java           8 LUT grading (sumber LUT kamera & file .cube)
│  ├─ GlRenderer.java      LUT real-time di GPU (OpenGL ES 2.0)
│  ├─ LutMath.java         LUT di CPU + pembaca file .cube
│  ├─ LutPhoto.java        LUT untuk foto resolusi penuh
│  ├─ LutStore.java        daftar LUT bawaan + impor + kekuatan
│  ├─ CamInfo.java         kemampuan tiap kamera (resolusi, FPS, LOG, zoom)
│  ├─ Encoders.java        cek kemampuan encoder H.264
│  ├─ MediaSaver.java      simpan ke galeri DCIM/LogCam
│  └─ AspectFrame / OverlayView / ShutterButton   view ringan
├─ app/logcam.keystore     kunci tanda tangan APK
├─ LUT/                    LUT .cube untuk editing (konversi LOG + 8 LUT grading)
└─ .github/workflows/build.yml   build APK otomatis di GitHub
```

## Catatan keystore

`app/logcam.keystore` (password `logcam123`) dipakai supaya semua APK hasil build punya tanda tangan
yang sama, jadi bisa di-update tanpa uninstall. Ini cukup untuk pemakaian pribadi. Kalau aplikasi
mau dibagikan ke publik, ganti dengan keystore milikmu sendiri dan simpan repo dalam mode private.
