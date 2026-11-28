# LogCam — kamera Android ringan dengan LOG

Aplikasi kamera sederhana: **hanya mode FOTO dan VIDEO**, dengan fitur unggulan **LOG**.
Ditulis dengan API bawaan Android saja (tanpa library pihak ketiga), jadi APK-nya sangat kecil
dan berjalan di **Android 5.0 ke atas**.

## Fitur

- **LOG** untuk foto dan video, diproses langsung di chip kamera (ISP), bukan di GPU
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

1. Tombol **LOG** (kuning = aktif). Saat aktif, gambar sengaja terlihat **datar dan pucat**. Itu normal:
   detail gelap dan terang disimpan supaya bisa diwarnai nanti.
2. Dalam mode LOG, eksposur otomatis diturunkan **-1 EV** untuk melindungi langit/highlight.
   Geser **EV** kalau perlu (tekan lama tombol EV untuk kembali ke 0).
3. Saat edit, pasang LUT dari folder `LUT/`:
   - `LogCam_LOG_to_Rec709_Natural.cube` — warna kembali normal, highlight lebih lembut
   - `LogCam_LOG_to_Rec709_Vivid.cube` — sedikit lebih kontras dan berwarna

   LUT .cube bisa dipakai di aplikasi edit yang mendukung impor LUT, misalnya DaVinci Resolve,
   Premiere Pro, LumaFusion, atau CapCut versi PC. Pasang LUT dulu, baru atur warna lain.

Kurva LOG LogCam: `out = 0.171091 × log2(x + 0.030356) + 0.942619`
(hitam → 0.08, abu-abu 18% → 0.42, batas sensor → 0.95). Script pembuat LUT ada di
`tools/generate_lut.py` kalau ingin mengubah tampilan LUT.

## Kompatibilitas

- Aplikasi berjalan di semua HP Android 5.0+ yang punya kamera.
- **LOG butuh dukungan "tone curve" manual dari kamera** (umumnya kamera belakang HP kelas menengah
  ke atas). Kalau tidak didukung, tombol LOG tampil redup dan kamera tetap bisa dipakai normal.
  Kamera depan sering tidak mendukung LOG.
- 4K dan 60 fps hanya muncul kalau HP dan encoder-nya sanggup.
- Video disimpan H.264 (MP4) 8-bit dengan bitrate cukup tinggi untuk grading
  (±17 Mbps di 1080p30, maks 60 Mbps di 4K).
- Kalau HP menolak kombinasi ukuran tertentu, aplikasi otomatis turun ke ukuran yang lebih aman.

## Struktur proyek

```
LogCam/
├─ app/src/main/java/com/logcam/lite/
│  ├─ MainActivity.java    UI, izin, gestur, pelindung panas
│  ├─ CameraEngine.java    Camera2: preview, foto, video, LOG
│  ├─ LogCurve.java        rumus kurva LOG
│  ├─ CamInfo.java         kemampuan tiap kamera (resolusi, FPS, LOG, zoom)
│  ├─ Encoders.java        cek kemampuan encoder H.264
│  ├─ MediaSaver.java      simpan ke galeri DCIM/LogCam
│  └─ AspectFrame / OverlayView / ShutterButton   view ringan
├─ app/logcam.keystore     kunci tanda tangan APK
├─ LUT/                    LUT .cube untuk editing
├─ tools/generate_lut.py   pembuat LUT
└─ .github/workflows/build.yml   build APK otomatis di GitHub
```

## Catatan keystore

`app/logcam.keystore` (password `logcam123`) dipakai supaya semua APK hasil build punya tanda tangan
yang sama, jadi bisa di-update tanpa uninstall. Ini cukup untuk pemakaian pribadi. Kalau aplikasi
mau dibagikan ke publik, ganti dengan keystore milikmu sendiri dan simpan repo dalam mode private.
