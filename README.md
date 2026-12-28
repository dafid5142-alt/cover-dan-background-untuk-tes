# Salin Rupa

Aplikasi Android: pilih muka dulu (Tua, Wanita, Kakek, Nenek, Pria, Anak), lalu kamera langsung menyala dengan muka itu. Muka yang sama juga dipakai di browser bawaannya, jadi situs yang membuka kamera menerima gambar yang sudah difilter.

Semua pengolahan wajah terjadi di HP. Tidak ada server dan tidak ada data yang dikirim, kecuali gambar terfilter ke situs yang kamu izinkan sendiri.

## Bagian-bagiannya

| Tempat | Isi |
| --- | --- |
| `app/src/main/assets/app` | Menu dan layar kamera (HTML). `pelacak.js` mencari dan mengikuti wajah, `filter.js` menggambar muka barunya. |
| `app/src/main/assets/sisip/sisipan.js` | Skrip yang dipasang di setiap halaman situs. Mengganti `getUserMedia` supaya situs menerima gambar terfilter. |
| `app/src/main/assets/tes` | Halaman "Tes kamera": situs biasa yang tidak tahu apa-apa tentang filter. |
| `app/src/main/java` | Kerangka aplikasi: browser bertab, izin kamera per situs, unduh, unggah, simpan ke galeri. |
| `uji` | Pengujian di Chrome dan di emulator Android. |

## Kapan filter tidak dipakai

- Situs yang memakai kamera untuk memeriksa identitas (verifikasi KTP dan wajah, bank dan dompet digital, situs pemerintah, pengawas ujian) selalu menerima kamera asli. Daftarnya ada di `SitusPeka.java`. Pengguna ditanya dulu sebelum wajah aslinya dikirim.
- Kalau filter gagal jalan di sebuah halaman, kamera tidak dibuka sama sekali.
- Selama wajah belum ketemu, situs menerima gambar buram. Pengguna diberi tahu dan bisa memilih muka asli.

## Membangun

APK siap pasang: [`rilis/SalinRupa-1.0.apk`](rilis/SalinRupa-1.0.apk).

Setiap push ke cabang `salin-rupa` membangun APK dari sumber ini, memastikan isinya sama persis dengan berkas di `rilis`, lalu menguji berkas rilis itu di emulator Android 9, 13, dan 15 lewat GitHub Actions. Tangkapan layar dan catatannya ada di cabang `salin-rupa-hasil`.

Di komputer: buka folder ini di Android Studio, atau jalankan `./gradlew assembleRelease`. APK hasil GitHub Actions ditandatangani kunci sementara yang berbeda setiap kali. Berkas di `rilis` ditandatangani kunci tetap yang tidak disimpan di repo ini. Kalau sumbernya diubah, naikkan `versionCode`, lalu ganti atau hapus berkas di `rilis`, karena pembangunan sengaja gagal bila isinya tidak lagi sama.

## Menguji

```
node uji/samakan.cjs                 # daftar muka di Java dan JavaScript sama
KAMERA=video.mjpeg node uji/sisipan.cjs   # skrip kamera di Chrome (perlu Playwright)
./gradlew testReleaseUnitTest        # alamat dan daftar situs peka
```

Pakai aplikasi ini untuk bersenang-senang, bukan untuk mengaku sebagai orang lain.

Komponen dari pihak lain tercantum di `PIHAK-KETIGA.md`.
