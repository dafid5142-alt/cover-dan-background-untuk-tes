/* Salin Rupa: alur menu -> kamera atau browser, sumber gambar (kamera, galeri, model contoh), foto, rekaman, dan pengaturan.
   Android = jembatan ke aplikasi (LayarMuka.java); tidak ada bila halaman dibuka di peramban biasa. */
'use strict';
(() => {
  const $ = id => document.getElementById(id), M = window.Muka, A = window.Android || null;
  const MUKA = {
    tua: { nama: 'Tua', bagian: [['uban', 'Uban di rambut dan alis']] },
    wanita: { nama: 'Wanita', bagian: [['rambut', 'Rambut panjang'], ['riasan', 'Riasan']], warna: true },
    kakek: { nama: 'Kakek', bagian: [['jenggot', 'Jenggot putih'], ['uban', 'Uban di rambut dan alis']] },
    nenek: { nama: 'Nenek', bagian: [['rambut', 'Rambut ikal putih'], ['riasan', 'Riasan tipis']] },
    pria: { nama: 'Pria', bagian: [['jenggot', 'Jenggot dan kumis']] },
    anak: { nama: 'Anak', bagian: [['riasan', 'Pipi merona']] },
  };
  const WARNA = { cokelat: ['Cokelat', [.235, .140, .098], '#5a3524'], hitam: ['Hitam', [.078, .066, .066], '#1b1718'], pirang: ['Pirang', [.70, .52, .30], '#c69a58'], merah: ['Merah', [.44, .115, .075], '#8c2a1c'] };
  // pengaturan disimpan aplikasi supaya browser memakai pengaturan yang sama
  const simpanan = A ? (() => { let d = {}; const muat = () => { try { d = JSON.parse(A.baca()) || {}; } catch { d = {}; } }; muat(); return { muat, baca: (k, x) => d[k] === undefined ? x : d[k], tulis(k, v) { d[k] = v; A.tulis(JSON.stringify(d)); } }; })()
    : { muat() {}, baca(k, d) { try { const v = localStorage.getItem('salinrupa.' + k); return v === null ? d : JSON.parse(v); } catch { return d; } }, tulis(k, v) { try { localStorage.setItem('salinrupa.' + k, JSON.stringify(v)); } catch { /* penyimpanan boleh tidak ada */ } } };
  const S = { filter: MUKA[simpanan.baca('muka', '')] ? simpanan.baca('muka', '') : 'tua', tujuan: simpanan.baca('tujuan', '') === 'browser' ? 'browser' : 'kamera', pilih: null, mode: 'foto', hadap: 'user', buka: false, sumber: null, asli: false, jeda: false, skala: 1, atur: simpanan.baca('atur', {}) || {}, buramkan: simpanan.baca('buramkan', true) !== false, suara: simpanan.baca('suara', false) === true, warna: WARNA[simpanan.baca('warna', '')] ? simpanan.baca('warna', '') : 'cokelat' };
  const aturan = f => S.atur[f] || (S.atur[f] = { kuat: 1 });

  /* ---------- mesin ---------- */
  const layar = $('layar'), kecil = document.createElement('canvas'), kc = kecil.getContext('2d', { willReadFrequently: true }), kal = document.createElement('canvas'); kal.width = M.KW; kal.height = M.KH; const kx = kal.getContext('2d', { willReadFrequently: true });
  const video = document.createElement('video'); video.muted = true; video.playsInline = true; video.setAttribute('playsinline', ''); video.setAttribute('muted', ''); video.tabIndex = -1; video.setAttribute('aria-hidden', 'true'); $('kamera').append(video);
  const L = new M.Pelacak(); let R = null, mesinJanji = null;
  function siapkanMesin() { return mesinJanji || (mesinJanji = (async () => { R = new window.Penyaring(layar); await R.muat(window.TEKSTUR); pasangFilter(); })().catch(e => { mesinJanji = null; R = null; throw e; })); }
  function pasangFilter() { const a = aturan(S.filter); if (R) R.pilih(S.filter, { uban: a.uban, rambut: a.rambut, riasan: a.riasan, jenggot: a.jenggot, warna: S.filter === 'wanita' ? WARNA[S.warna][1] : null }); perluGambar = true; }

  let rek = null, tetap = null;                     // perekam yang aktif dan ukuran gambar yang dikunci selama merekam
  let perluGambar = true, mintaFoto = false, akhir = null, tLihat = -1e9, tBuka = 0, alfa = 0, buram = 1, tLalu = 0, jam = null, terang = 120, iterasi = 0, bukti = { n: 0, t: 0, lambat: 0 };
  function mulaiUlangLacak() { L.ulang(); L.polaLama = null; L.bentuk = null; L.potret.kosong(); akhir = null; tLihat = -1e9; alfa = 0; buram = S.buramkan ? 1 : 0; tBuka = performance.now(); iterasi = 0; perluGambar = true; }
  const ukuranSumber = () => { const e = S.sumber.el; return e === video ? [video.videoWidth, video.videoHeight] : [e.width, e.height]; };

  function lacak(el, w, h, W, H) {
    const f = Math.sqrt(43200 / (w * h)), a = Math.max(48, Math.round(w * f)), b = Math.max(48, Math.round(h * f)); if (kecil.width !== a || kecil.height !== b) { kecil.width = a; kecil.height = b; kc.imageSmoothingQuality = 'medium'; }
    kc.drawImage(el, 0, 0, a, b); const d = kc.getImageData(0, 0, a, b).data, fx = a / w, fy = b / h;
    if ((iterasi & 15) === 0) { let s = 0, n = 0; for (let i = 0; i < d.length; i += 388) { s += d[i] * .3 + d[i + 1] * .59 + d[i + 2] * .11; n++; } terang = s / n; }
    const P = L.langkah(d, a, b, T => { kx.setTransform(T.a * fx, T.b * fx, T.c * fy, T.d * fy, T.e + .5 - .5 * (T.a + T.c), T.f + .5 - .5 * (T.b + T.d)); kx.imageSmoothingQuality = 'medium'; kx.drawImage(el, 0, 0); kx.setTransform(1, 0, 0, 1, 0, 0); return kx.getImageData(0, 0, M.KW, M.KH).data; }); iterasi++;
    if (!P || !(L.koreksi.pasti || L.koreksi.lumayan) || !L.bentuk) return null;
    // kecerahan di sekitar kepala: bila latar gelap, uban dibatasi dekat rambut
    if ((iterasi & 15) === 1 && L.bentuk) { const o = [], v = []; for (const [x, y] of [[-2.1, -1], [2.1, -1], [-1.5, -2.5], [1.5, -2.5], [0, -2.9]]) { M.proyeksi(P, x, y, -1, o); const u = Math.round(o[0]), t = Math.round(o[1]); if (u >= 0 && t >= 0 && u < a && t < b) v.push(L.abu[t * a + u]); } v.sort((p, q) => p - q); L.bentuk.latar = v.length ? v[v.length >> 1] / (L.bentuk.terang + 1) : 1; }
    const q = W / a, T = L.poseTampil(); return { P: { tx: (T.tx + .5) * q, ty: (T.ty + .5) * q, s: T.s * q, R: T.R, k: 1 }, bentuk: L.bentuk, rahang: L.rahang, sah: !L.hilang };
  }
  function proses(t) {
    const Q = S.sumber; if (!Q || !R || !R.siap) return; const [w, h] = ukuranSumber(); if (!w || !h) return;
    const batas = Math.min(1, 720 / Math.min(w, h)) * S.skala; let W = Math.max(2, Math.round(w * batas / 2) * 2), H = Math.max(2, Math.round(h * batas / 2) * 2);
    if (tetap) { if (Math.abs(w / h / tetap.r - 1) > .02 && rek) rek.stop(); W = tetap.W; H = tetap.H; }      // ukuran video tidak boleh berubah di tengah rekaman
    const dt = Math.min(.1, Math.max(.001, (t - tLalu) / 1000)); tLalu = t;
    const diam = Q.jenis === 'foto', ulang = diam && !akhir ? 6 : 1; let m = null; for (let i = 0; i < ulang && !m; i++) m = lacak(Q.el, w, h, W, H);
    if (m) { akhir = m; if (m.sah) tLihat = t; }
    const ada = akhir && (diam || t - tLihat < 380); alfa = diam ? (ada ? 1 : 0) : alfa + ((ada ? 1 : 0) - alfa) * (1 - Math.exp(-dt / (ada ? .055 : .10))); if (!ada && alfa < .01) akhir = null;
    // wajah asli tidak ditampilkan jelas sebelum filter terpasang; setelah lama tak ketemu, sebagian dibuka supaya pengguna bisa memosisikan diri
    const lama = t - Math.max(tBuka, tLihat), tujuan = S.asli || !S.buramkan || ada ? 0 : diam ? 0 : lama > 4500 ? .45 : 1; buram += (tujuan - buram) * (1 - Math.exp(-dt / (tujuan > buram ? .12 : .07))); if (buram < .02) buram = 0;
    if (S.sumber !== Q) return;
    R.gambar(Q.el, W, H, S.asli || !akhir ? null : Object.assign({ alfa }, akhir), { cermin: Q.cermin, buram, kuat: aturan(S.filter).kuat, waktu: t / 1000 });
    if (mintaFoto) { mintaFoto = false; layar.toBlob(b => { if (b) tampilkanHasil(b, 'image'); else pesan('Foto gagal dibuat. Coba lagi.'); }, 'image/jpeg', .93); }
    petunjuk(Q, ada, lama, diam); ukurLaju(t);
  }
  function petunjuk(Q, ada, lama, diam) {
    let a = '', b = ''; if (!ada && !S.asli && (diam ? iterasi > 24 : lama > 500)) { if (terang < 38) { a = 'Terlalu gelap'; b = 'Cari cahaya dari depan wajah.'; } else if (diam) { a = 'Wajah tidak ditemukan'; b = 'Pakai foto yang wajahnya menghadap depan.'; } else { a = 'Hadapkan wajah ke kamera'; if (lama > 4500) b = 'Lepas masker, dekatkan wajah, dan pastikan cahayanya cukup.'; } } else if (Q.jenis === 'contoh') b = 'Model contoh, bukan kamera';
    const k = a + '|' + b; if (petunjuk.k === k) return; petunjuk.k = k; const e = $('petunjuk'); e.textContent = a; if (b) { const s = document.createElement('small'); s.textContent = b; e.append(s); } e.style.top = a ? '' : 'calc(66px + env(safe-area-inset-top))';
  }
  // turunkan resolusi bertahap bila perangkat tidak sanggup mengejar kamera
  function ukurLaju(t) { const B = bukti; if (S.sumber.jenis === 'foto' || rek) { B.n = 0; return; } if (B.n++ === 0) { B.t = t; return; } if (B.n > 8 && R.lamaGPU > 110 && (t - B.t) / (B.n - 1) > 150 && S.skala > .5) { S.skala = .5; B.n = 0; return; } if (B.n > 45) { const r = (t - B.t) / (B.n - 1); B.n = 0; if (r > 46 && S.skala > .5) { if (++B.lambat >= 2) { S.skala = S.skala > .8 ? .8 : S.skala > .64 ? .64 : .5; B.lambat = 0; } } else B.lambat = 0; } }

  let baru = true, minta = 0, tVid = -1;
  function denyut(t) {
    jam = requestAnimationFrame(denyut); if (S.jeda || !S.sumber || R && R.sibuk()) return; const Q = S.sumber;
    if (Q.jenis === 'foto') { if (perluGambar || !akhir && iterasi < 40) { perluGambar = false; proses(t); } return; }
    if (video.readyState < 2) return;
    if (video.requestVideoFrameCallback) { if (!minta) minta = video.requestVideoFrameCallback(() => { baru = true; minta = 0; }); if (baru || t - tLalu > 220) { baru = false; proses(t); } } else if (video.currentTime !== tVid || t - tLalu > 220) { tVid = video.currentTime; proses(t); }
  }
  const jalan = () => { if (jam === null) jam = requestAnimationFrame(denyut); }, henti = () => { if (jam !== null) cancelAnimationFrame(jam); jam = null; };

  /* ---------- sumber gambar ---------- */
  let aliran = null, urlVideo = null, urutan = 0;
  function lepasSumber() { urutan++; if (aliran) { aliran.getTracks().forEach(t => { t.onended = null; t.stop(); }); aliran = null; } video.pause(); video.srcObject = null; video.removeAttribute('src'); video.load(); if (urlVideo) { URL.revokeObjectURL(urlVideo); urlVideo = null; } S.sumber = null; minta = 0; baru = true; }
  const siapPutar = () => new Promise((r, j) => { if (video.readyState >= 2 && video.videoWidth) return r(); const ok = () => { if (video.videoWidth) { bersih(); r(); } }, no = () => { bersih(); j(new Error('media')); }, w = setTimeout(no, 12000); function bersih() { clearTimeout(w); video.removeEventListener('loadeddata', ok); video.removeEventListener('playing', ok); video.removeEventListener('error', no); } video.addEventListener('loadeddata', ok); video.addEventListener('playing', ok); video.addEventListener('error', no); });
  async function nyalakanKamera() {
    lepasSumber(); const u = urutan; tutup('gagal'); $('petunjuk').textContent = 'Menyalakan kamera…'; petunjuk.k = null; $('bawah').hidden = false; $('balik').hidden = false;
    let s; try {
      const md = navigator.mediaDevices; if (!md || !md.getUserMedia) throw Object.assign(new Error('tanpa mediaDevices'), { name: 'TanpaAkses' });
      const v = { facingMode: { ideal: S.hadap }, width: { ideal: 1280 }, height: { ideal: 720 }, frameRate: { ideal: 30, max: 30 } };
      try { s = await md.getUserMedia({ audio: false, video: v }); } catch (e) { if (e.name === 'OverconstrainedError' || e.name === 'TypeError') s = await md.getUserMedia({ audio: false, video: true }); else throw e; }
    } catch (e) { if (u === urutan && S.buka) gagalKamera(e); return; }
    if (u !== urutan || !S.buka) { s.getTracks().forEach(t => t.stop()); return; }
    aliran = s; const jalur = s.getVideoTracks()[0]; jalur.onended = () => { if (aliran === s) gagalKamera({ name: 'Terputus' }); };
    try { video.srcObject = s; await video.play().catch(() => {}); await siapPutar(); } catch { if (u === urutan) gagalKamera({ name: 'NotReadableError' }); return; }
    if (u !== urutan) return;
    const hadap = (jalur.getSettings && jalur.getSettings().facingMode) || S.hadap; S.sumber = { jenis: 'kamera', el: video, cermin: hadap !== 'environment' }; mulaiUlangLacak(); $('petunjuk').textContent = ''; petunjuk.k = null; jalan();
  }
  let contohUrl = null;
  async function nyalakanContoh() {
    lepasSumber(); const u = urutan; $('balik').hidden = true;
    try { if (!contohUrl) contohUrl = URL.createObjectURL(await (await fetch('contoh.mp4')).blob()); if (u !== urutan || !S.buka) return; video.loop = true; video.src = contohUrl; await video.play().catch(() => {}); await siapPutar(); } catch { return; } if (u !== urutan || !S.buka) return;
    S.sumber = { jenis: 'contoh', el: video, cermin: false }; mulaiUlangLacak(); petunjuk.k = null; jalan();
  }
  async function pakaiBerkas(f) {
    if (!f) return; tutup('gagal'); tutup('setelan'); buka('foto berkas'); lepasSumber(); const u = urutan; $('balik').hidden = true; $('petunjuk').textContent = 'Membuka…'; petunjuk.k = null;
    try {
      await siapkanMesin(); const vid = /^video\//.test(f.type) || !f.type && /\.(mp4|mov|webm|mkv|3gp)$/i.test(f.name);
      if (vid) { urlVideo = URL.createObjectURL(f); video.loop = true; video.src = urlVideo; await video.play().catch(() => {}); await siapPutar(); if (u !== urutan) return; S.sumber = { jenis: 'video', el: video, cermin: false }; }
      else {
        const url = URL.createObjectURL(f), im = new Image(); try { im.src = url; await im.decode(); } finally { URL.revokeObjectURL(url); } const k = Math.min(1, 1600 / Math.max(im.naturalWidth, im.naturalHeight)), c = document.createElement('canvas'); c.width = Math.max(2, Math.round(im.naturalWidth * k)); c.height = Math.max(2, Math.round(im.naturalHeight * k)); const x = c.getContext('2d'); x.imageSmoothingQuality = 'high'; x.drawImage(im, 0, 0, c.width, c.height); if (u !== urutan) return; S.sumber = { jenis: 'foto', el: c, cermin: false };
      }
      $('kamera').classList.add('utuh'); $('petunjuk').textContent = ''; mulaiUlangLacak(); if (S.sumber.jenis === 'foto') { gantiMode('foto'); buram = 0; } jalan();
    } catch (e) { if (u !== urutan) return; $('petunjuk').textContent = ''; tampilGagal('Berkas itu tidak bisa dibuka', 'Pakai foto JPG, PNG, atau WebP, atau video MP4 atau WebM.', [['Pilih berkas lain', pilihBerkas], ['Kembali ke menu', keMenu]]); }
  }
  const pilihBerkas = () => { const b = $('berkas'); b.value = ''; b.click(); };

  /* ---------- kegagalan kamera ---------- */
  function gagalKamera(e) {
    lepasSumber(); $('petunjuk').textContent = ''; const ke = e && e.name; if (!S.buka) return;
    const contoh = ['Lihat di model contoh', () => { tutup('gagal'); $('bawah').hidden = false; }], galeri = ['Pakai foto atau video', pilihBerkas], lagi = ['Coba lagi', nyalakanKamera], setelan = ['Buka pengaturan HP', () => A.bukaSetelan()], batal = ['Batal', keMenu], lain = S.pilih ? [batal] : [galeri, contoh];
    if (ke === 'NotAllowedError') tampilGagal('Kamera belum diizinkan', A ? 'Izinkan Salin Rupa memakai kamera. Kalau pertanyaan izinnya tidak muncul, nyalakan lewat pengaturan HP: Izin, lalu Kamera.' : 'Ketuk ikon di sebelah alamat situs, izinkan Kamera, lalu coba lagi.', A ? [lagi, setelan, ...lain] : [lagi, ...lain]);
    else if (ke === 'NotFoundError') tampilGagal('Kamera tidak ditemukan', 'Perangkat ini tidak punya kamera yang bisa dipakai.', lain);
    else if (ke === 'TanpaAkses') tampilGagal('Kamera tidak tersedia di sini', A ? 'Perbarui Android System WebView lewat Play Store, lalu buka lagi Salin Rupa.' : 'Peramban hanya membuka kamera di alamat https atau localhost.', lain);
    else tampilGagal(ke === 'Terputus' ? 'Kamera terputus' : 'Kamera sedang dipakai aplikasi lain', 'Tutup aplikasi lain yang memakai kamera, lalu coba lagi.', [lagi, ...lain]);
    nyalakanContoh();
  }
  function tampilGagal(judul, isi, tombol) { $('gJudul').textContent = judul; const g = $('gIsi'); g.textContent = ''; if (typeof isi === 'string') { const p = document.createElement('p'); p.textContent = isi; g.append(p); } else g.append(isi); const t = $('gTombol'); t.textContent = ''; tombol.forEach(([n, f], i) => { const b = document.createElement('button'); b.className = 'tbl ' + (i ? 'tepi' : 'isi'); b.textContent = n; b.onclick = f; t.append(b); }); $('gagal').hidden = false; $('bawah').hidden = true; }
  const tutup = id => { $(id).hidden = true; };
  let tPesan = 0; function pesan(t) { const e = $('petunjuk'); e.textContent = t; e.style.top = ''; petunjuk.k = 'pesan'; clearTimeout(tPesan); tPesan = setTimeout(() => { petunjuk.k = null; e.textContent = ''; }, 2600); }

  /* ---------- layar ---------- */
  let didorong = false;
  function buka() { S.buka = true; $('menu').inert = true; $('kamera').hidden = false; $('kamera').classList.remove('utuh'); $('bawah').hidden = false; tandai(); if (!didorong) { try { history.pushState({ kamera: 1 }, ''); didorong = true; } catch { /* riwayat boleh tidak ada */ } }  if (A) A.kameraNyala(true); else try { if (navigator.wakeLock) navigator.wakeLock.request('screen').catch(() => {}); } catch { /* layar boleh meredup */ } }
  async function bukaKamera(f) {
    if (f) gantiFilter(f); buka(); $('petunjuk').textContent = 'Menyiapkan…'; petunjuk.k = null; if (!S.pilih) $('kembali').focus({ preventScroll: true });
    try { const k = nyalakanKamera(); await siapkanMesin(); await k; } catch (e) { lepasSumber(); tampilGagal('Filter tidak bisa dijalankan', A ? 'Perbarui Android System WebView lewat Play Store, lalu coba lagi.' : 'Peramban ini tidak mendukung WebGL. Perbarui Chrome atau coba di HP lain.', [['Kembali ke menu', keMenu]]); }
  }
  function tutupKamera() { if (!S.buka) return; if (rek) batalRekam(); S.buka = false; lepasSumber(); henti(); if (A) A.kameraNyala(false); if (S.pilih) { S.pilih = null; $('kamera').classList.remove('memilih'); if (A) A.batalPilih(); } tutup('gagal'); tutup('setelan'); buangHasil(); $('kamera').hidden = true; $('menu').inert = false; const b = document.querySelector(`.pas[data-f=${S.filter}]`); b && b.focus({ preventScroll: true }); }
  function keMenu() { if (didorong) { didorong = false; try { history.back(); } catch { /* abaikan */ } } tutupKamera(); }
  addEventListener('popstate', () => { didorong = false; if (S.buka) tutupKamera(); });
  function gantiFilter(f) { if (!MUKA[f]) return; if (S.filter !== f) simpanan.tulis('muka', f); S.filter = f; pasangFilter(); tandai(); if (!$('setelan').hidden) isiSetelan(); }
  function tandai() { $('nama').textContent = MUKA[S.filter].nama; for (const b of $('strip').children) { const y = b.dataset.f === S.filter; b.setAttribute('aria-checked', y); b.tabIndex = y ? 0 : -1; if (y && b.offsetParent) { const s = $('strip'); s.scrollTo({ left: b.offsetLeft - s.clientWidth / 2 + b.offsetWidth / 2, behavior: 'smooth' }); } } }
  function gantiMode(m) { if (rek) return; if (m === 'video' && (!window.MediaRecorder || !layar.captureStream)) { pesan('Peramban ini tidak bisa merekam video.'); return; } S.mode = m; $('kamera').classList.toggle('video', m === 'video'); for (const b of $('mode').children) b.setAttribute('aria-pressed', b.dataset.m === m); $('jepret').setAttribute('aria-label', m === 'video' ? 'Mulai merekam' : 'Ambil foto'); }

  /* ---------- foto & rekaman ---------- */
  let potongan = [], mik = null, tRek = 0, hitung = 0;
  function jepret() { if (!S.sumber || !$('hasil').hidden) return; if (S.mode === 'video') return rek ? rek.stop() : mulaiRekam(); mintaFoto = true; perluGambar = true; const k = $('kilat'); k.classList.remove('nyala'); void k.offsetWidth; k.classList.add('nyala'); }
  async function mulaiRekam() {
    if (rek === 0) return; rek = 0; { const [w, h] = ukuranSumber(); tetap = { W: layar.width, H: layar.height, r: w / h }; } const st = layar.captureStream(30);
    if (S.suara && navigator.mediaDevices) { try { mik = await navigator.mediaDevices.getUserMedia({ audio: true }); mik.getAudioTracks().forEach(t => st.addTrack(t)); } catch { mik = null; } }
    if (!S.buka || !S.sumber) { lepasMik(); rek = tetap = null; return; }
    const ad = !!mik, jenis = (ad ? ['video/mp4;codecs=avc1.42E01F,mp4a.40.2', 'video/mp4;codecs=avc1.42E01F,opus', 'video/webm;codecs=vp9,opus', 'video/webm;codecs=vp8,opus', 'video/webm', 'video/mp4'] : ['video/mp4;codecs=avc1.42E01F', 'video/webm;codecs=vp9', 'video/webm;codecs=vp8', 'video/webm', 'video/mp4']).find(j => MediaRecorder.isTypeSupported(j));
    try { rek = new MediaRecorder(st, Object.assign({ videoBitsPerSecond: 6e6 }, jenis ? { mimeType: jenis } : {})); } catch { rek = tetap = null; lepasMik(); pesan('Peramban ini tidak bisa merekam video.'); return; }
    const r = rek; potongan = []; r.batal = false; r.ondataavailable = e => { if (e.data && e.data.size) potongan.push(e.data); };
    r.onstop = () => { clearInterval(hitung); lepasMik(); $('kamera').classList.remove('merekam'); $('rekam').hidden = true; $('jepret').setAttribute('aria-label', 'Mulai merekam'); if (rek === r) rek = tetap = null; const p = potongan; potongan = []; if (r.batal) return; if (!p.length) return pesan('Rekaman kosong. Coba lagi.'); tampilkanHasil(new Blob(p, { type: (r.mimeType || 'video/webm').split(';')[0] }), 'video'); };
    r.onerror = () => { try { r.stop(); } catch { /* sudah berhenti */ } }; r.start(1000); tRek = performance.now(); $('kamera').classList.add('merekam'); $('rekam').textContent = '0:00'; $('rekam').hidden = false; $('jepret').setAttribute('aria-label', 'Berhenti merekam');
    hitung = setInterval(() => { const d = (performance.now() - tRek) / 1000 | 0; $('rekam').textContent = `${d / 60 | 0}:${String(d % 60).padStart(2, '0')}`; if (d >= 180 && rek === r) r.stop(); }, 250); if (S.suara && !ad) pesan('Mikrofon tidak bisa dipakai, video direkam tanpa suara.');
  }
  function lepasMik() { if (mik) { mik.getTracks().forEach(t => t.stop()); mik = null; } }
  function batalRekam() { if (rek) { rek.batal = true; try { rek.stop(); } catch { /* sudah berhenti */ } } rek = tetap = null; lepasMik(); clearInterval(hitung); $('kamera').classList.remove('merekam'); $('rekam').hidden = true; }
  let hasil = null;
  function tampilkanHasil(blob, jenis) {
    buangHasil(); if (!S.buka) return; const url = URL.createObjectURL(blob), e = document.createElement(jenis === 'video' ? 'video' : 'img'); if (jenis === 'video') { e.controls = true; e.loop = true; e.playsInline = true; e.autoplay = true; } else e.alt = 'Hasil foto dengan muka ' + MUKA[S.filter].nama; e.src = url;
    const d = new Date(), z = n => String(n).padStart(2, '0'), ek = jenis === 'video' ? (/mp4/.test(blob.type) ? 'mp4' : 'webm') : 'jpg'; hasil = { blob, url, e, nama: `salin-rupa-${S.filter}-${d.getFullYear()}${z(d.getMonth() + 1)}${z(d.getDate())}-${z(d.getHours())}${z(d.getMinutes())}${z(d.getSeconds())}.${ek}` };
    $('hasil').prepend(e); tutup('hPesan'); $('simpan').disabled = false; $('simpan').textContent = S.pilih ? 'Pakai' : 'Simpan'; $('buang').textContent = S.pilih ? 'Ulangi' : 'Buang'; $('hasil').hidden = false; S.jeda = true; $('simpan').focus({ preventScroll: true });
  }
  function buangHasil() { if (hasil) { hasil.e.remove(); URL.revokeObjectURL(hasil.url); hasil = null; } $('hasil').hidden = true; S.jeda = false; }
  // berkas dikirim ke aplikasi sepotong-sepotong supaya video panjang tidak memenuhi memori
  const keB64 = b => new Promise((r, j) => { const f = new FileReader(); f.onload = () => r(String(f.result).split(',')[1] || ''); f.onerror = () => j(new Error('baca')); f.readAsDataURL(b); });
  async function kirimBerkas(h, ke) {
    const id = A.simpanMulai(h.nama, h.blob.type, ke); if (!id) throw new Error('mulai');
    try { for (let p = 0; p < h.blob.size; p += 786432) if (!A.simpanIsi(id, await keB64(h.blob.slice(p, p + 786432)))) throw new Error('isi'); } catch (e) { A.simpanBatal(id); throw e; }
    const uri = A.simpanSelesai(id); if (!uri) throw new Error('selesai'); return uri;
  }
  let izinSimpan = null;
  async function simpan() {
    if (!hasil) return; const h = hasil, t = x => { $('hPesan').textContent = x; $('hPesan').hidden = false; }; if (h.uri) { A.bagikan(h.uri, h.blob.type); return; } $('simpan').disabled = true; tutup('hPesan');
    try {
      if (!A) { const a = document.createElement('a'); a.href = h.url; a.download = h.nama; document.body.append(a); a.click(); a.remove(); $('simpan').textContent = 'Tersimpan'; return; }
      if (S.pilih) { await kirimBerkas(h, 'situs'); S.pilih = null; $('kamera').classList.remove('memilih'); keMenu(); return; }
      if (A.perluIzinSimpan() && !await new Promise(r => { izinSimpan = r; A.mintaIzinSimpan(); })) { $('simpan').disabled = false; t('Izinkan akses penyimpanan supaya bisa disimpan ke galeri.'); return; }
      h.uri = await kirimBerkas(h, 'galeri'); if (hasil !== h) return; $('simpan').textContent = 'Bagikan'; $('simpan').disabled = false; $('buang').textContent = 'Selesai'; t('Tersimpan di Galeri, album Salin Rupa.');
    } catch { if (hasil === h) { $('simpan').disabled = false; t('Gagal menyimpan. Periksa sisa penyimpanan HP, lalu coba lagi.'); } }
  }

  /* ---------- pengaturan ---------- */
  function isiSetelan() {
    const g = $('sIsi'), a = aturan(S.filter); g.textContent = '';
    const gs = document.createElement('label'); gs.className = 'geser'; gs.innerHTML = '<span><b>Kekuatan filter</b><output></output></span><input type="range" id="kuat" min="20" max="100" step="5">'; const r = gs.querySelector('input'), o = gs.querySelector('output'), tulis = () => { o.textContent = r.value + '%'; }; r.value = Math.round(a.kuat * 100); tulis(); r.oninput = () => { a.kuat = r.value / 100; tulis(); perluGambar = true; simpanan.tulis('atur', S.atur); }; g.append(gs);
    const saklar = (n, v, f) => { const l = document.createElement('label'), c = document.createElement('input'), t = document.createElement('span'); t.textContent = n; c.type = 'checkbox'; c.checked = v; c.onchange = () => f(c.checked, c); l.append(t, c); g.append(l); return l; };
    for (const [k, n] of MUKA[S.filter].bagian) saklar(n, a[k] !== 0, v => { a[k] = v ? 1 : 0; simpanan.tulis('atur', S.atur); pasangFilter(); if (k === 'rambut') isiSetelan(); });
    if (MUKA[S.filter].warna && a.rambut !== 0) { const w = document.createElement('div'); w.id = 'warna'; w.setAttribute('role', 'radiogroup'); w.setAttribute('aria-label', 'Warna rambut'); for (const k in WARNA) { const b = document.createElement('button'), i = document.createElement('i'); i.style.setProperty('--c', WARNA[k][2]); b.append(i, WARNA[k][0]); b.setAttribute('role', 'radio'); b.setAttribute('aria-checked', k === S.warna); b.onclick = () => { S.warna = k; simpanan.tulis('warna', k); pasangFilter(); isiSetelan(); }; w.append(b); } g.append(w); }
    saklar('Buramkan gambar saat filter lepas', S.buramkan, v => { S.buramkan = v; simpanan.tulis('buramkan', v); perluGambar = true; });
    saklar('Rekam suara di video', S.suara, async (v, c) => { S.suara = v; simpanan.tulis('suara', v); if (!v) return; try { const s = await navigator.mediaDevices.getUserMedia({ audio: true }); s.getTracks().forEach(t => t.stop()); } catch { await new Promise(r => setTimeout(r, 900)); S.suara = false; simpanan.tulis('suara', false); c.checked = false; pesan('Mikrofon tidak bisa dipakai di sini.'); } });
  }

  /* ---------- pasang kejadian ---------- */
  for (const f in MUKA) { const b = document.createElement('button'), i = document.createElement('img'); b.dataset.f = f; b.setAttribute('role', 'radio'); b.setAttribute('aria-label', MUKA[f].nama); i.src = `menu/${f}.webp`; i.alt = ''; b.append(i); b.onclick = () => gantiFilter(f); $('strip').append(b); }
  $('strip').onkeydown = e => { const d = { ArrowRight: 1, ArrowLeft: -1 }[e.key]; if (!d) return; e.preventDefault(); const n = Object.keys(MUKA), f = n[(n.indexOf(S.filter) + d + n.length) % n.length]; gantiFilter(f); $('strip').querySelector(`[data-f=${f}]`).focus(); };
  $('lembar').onclick = e => { const b = e.target.closest('.pas'); if (!b) return; if (S.tujuan === 'browser' && A) { gantiFilter(b.dataset.f); A.browser(b.dataset.f); } else bukaKamera(b.dataset.f); };
  const gantiTujuan = t => { S.tujuan = t; document.body.dataset.tujuan = t; for (const b of $('tujuan').children) b.setAttribute('aria-checked', b.dataset.t === t); $('ajakan').textContent = t === 'browser' ? 'Pilih muka yang dilihat situs di kameramu.' : 'Pilih muka, kamera langsung menyala.'; $('jaminan').textContent = t === 'browser' ? 'Wajah diganti di HP ini juga. Situs yang kamu izinkan hanya menerima gambar yang sudah difilter.' : 'Semua diproses di HP ini. Gambar dari kamera tidak dikirim ke mana pun.'; $('galeri1').hidden = t === 'browser'; };
  if (A) { $('tujuan').hidden = $('keBrowser').hidden = false; $('tujuan').onclick = e => { const b = e.target.closest('button'); if (b) { gantiTujuan(b.dataset.t); simpanan.tulis('tujuan', b.dataset.t); } }; $('keBrowser').onclick = () => { const f = S.filter; keMenu(); A.browser(f); }; } gantiTujuan(A ? S.tujuan : 'kamera');
  $('galeri1').onclick = pilihBerkas; $('berkas').onchange = e => pakaiBerkas(e.target.files[0]);
  $('kembali').onclick = keMenu; $('balik').onclick = () => { if (rek) return; S.hadap = S.hadap === 'user' ? 'environment' : 'user'; nyalakanKamera(); };
  $('mode').onclick = e => { const b = e.target.closest('button'); if (b) gantiMode(b.dataset.m); }; $('jepret').onclick = jepret;
  $('atur').onclick = () => { isiSetelan(); $('setelan').hidden = false; $('bawah').hidden = true; $('kuat').focus({ preventScroll: true }); }; $('sTutup').onclick = () => { tutup('setelan'); $('bawah').hidden = false; $('atur').focus({ preventScroll: true }); };
  $('buang').onclick = buangHasil; $('simpan').onclick = simpan;
  { const a = $('asli'), on = e => { e.preventDefault(); S.asli = true; perluGambar = true; }, off = () => { if (S.asli) { S.asli = false; perluGambar = true; } }; a.addEventListener('pointerdown', on); for (const n of ['pointerup', 'pointercancel', 'pointerleave', 'blur']) a.addEventListener(n, off); a.addEventListener('keydown', e => { if (e.key === ' ' || e.key === 'Enter') on(e); }); a.addEventListener('keyup', off); a.addEventListener('contextmenu', e => e.preventDefault()); }
  { let x0 = null, y0 = 0; layar.addEventListener('pointerdown', e => { x0 = e.clientX; y0 = e.clientY; if (!$('setelan').hidden) $('sTutup').click(); }); layar.addEventListener('pointerup', e => { if (x0 === null) return; const d = e.clientX - x0, v = Math.abs(e.clientY - y0); x0 = null; if (Math.abs(d) < 60 || v > Math.abs(d) * .7 || rek) return; const n = Object.keys(MUKA); gantiFilter(n[(n.indexOf(S.filter) + (d < 0 ? 1 : -1) + n.length) % n.length]); }); layar.addEventListener('pointercancel', () => { x0 = null; }); }
  addEventListener('keydown', e => { if (e.key !== 'Escape' || !S.buka) return; if (!$('hasil').hidden) buangHasil(); else if (!$('setelan').hidden) $('sTutup').click(); else keMenu(); });
  // aplikasi ditinggal: kamera dilepas supaya bisa dipakai aplikasi lain, lalu dinyalakan lagi saat kembali
  let nyalaLagi = false, jamLepas = 0;
  const lepasSementara = () => { clearTimeout(jamLepas); if (S.buka && S.sumber && S.sumber.jenis === 'kamera' && aliran) { nyalaLagi = true; if (rek) rek.stop(); lepasSumber(); } };
  const lanjutkan = () => { clearTimeout(jamLepas); if (document.hidden || !nyalaLagi) return; nyalaLagi = false; if (S.buka && !S.sumber) nyalakanKamera(); };
  document.addEventListener('visibilitychange', () => { if (document.hidden) jamLepas = setTimeout(() => { if (document.hidden) lepasSementara(); }, 1200); else lanjutkan(); });
  document.addEventListener('visibilitychange', () => { if (document.hidden) { if (rek) rek.stop(); } else if (S.buka && S.sumber && S.sumber.jenis !== 'foto') { video.play().catch(() => {}); tLihat = Math.max(tLihat, performance.now() - 200); } });

  // siapkan mesin saat senggang supaya kamera cepat terbuka
  const nanti = window.requestIdleCallback ? f => requestIdleCallback(f, { timeout: 2500 }) : f => setTimeout(f, 700); nanti(() => { siapkanMesin().catch(() => {}); });
  // dipanggil aplikasi: pengaturan diubah dari browser, izin simpan dijawab, atau situs meminta foto lewat kolom unggah
  function segarkan() { simpanan.muat(); S.atur = simpanan.baca('atur', {}) || {}; S.warna = WARNA[simpanan.baca('warna', '')] ? simpanan.baca('warna', '') : 'cokelat'; const f = simpanan.baca('muka', ''); if (MUKA[f]) S.filter = f; pasangFilter(); tandai(); }
  function ambilUntukSitus(p) { if (S.buka) keMenu(); S.pilih = p; $('kamera').classList.add('memilih'); $('kamera').classList.toggle('duaMode', p.jenis === 'keduanya'); gantiMode(p.jenis === 'video' ? 'video' : 'foto'); bukaKamera(S.filter); }
  // tombol kembali HP: tutup yang paling atas dulu; false berarti sudah di menu
  function kembali() { if (!S.buka) return false; if (!$('hasil').hidden) buangHasil(); else if (!$('setelan').hidden) $('sTutup').click(); else keMenu(); return true; }
  window.SalinRupa = { S, L, segarkan, ambilUntukSitus, kembali, tinggal: lepasSementara, lanjut: lanjutkan, tutup: () => { if (S.buka) keMenu(); }, hasilIzin(ya) { if (izinSimpan) { izinSimpan(ya); izinSimpan = null; } }, get mesin() { return R; }, get keadaan() { return { alfa, buram, terang, iterasi, akhir }; } };
})();
