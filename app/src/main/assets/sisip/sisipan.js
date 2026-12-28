/* Salin Rupa: kamera untuk situs web.
   Aplikasi memasang berkas ini di awal setiap halaman yang dibuka di browser Salin Rupa. Saat situs meminta kamera,
   yang diserahkan adalah gambar yang sudah difilter. Gambar kamera asli hanya diserahkan bila aplikasi menjawab "asli",
   dan aplikasi selalu memberi tahu pengguna lebih dulu.
   Penanda MESIN di bawah diganti aplikasi dengan isi data-pelacak.js, pelacak.js, dan filter.js. */
(() => {
  'use strict';
  const J = window.SalinRupaJembatan, MD = window.MediaDevices && MediaDevices.prototype, JLR = window.MediaStreamTrack && MediaStreamTrack.prototype;
  if (!J || !window.isSecureContext || !MD || !MD.getUserMedia || !JLR || !HTMLCanvasElement.prototype.captureStream) return;

  /* ---------- hubungan dengan aplikasi ---------- */
  const kirim = p => { try { J.postMessage(JSON.stringify(p)); } catch { /* halaman sedang ditutup */ } };
  const tunggu = new Map(), dasar = Math.random().toString(36).slice(2, 9); let nomor = 0, terimaBiner = null;
  const tanya = (p, ms) => new Promise((ya, tidak) => { const id = dasar + '-' + ++nomor, jam = setTimeout(() => { tunggu.delete(id); tidak(new Error('aplikasi tidak menjawab')); }, ms); tunggu.set(id, d => { clearTimeout(jam); ya(d); }); kirim(Object.assign({ id }, p)); });
  J.addEventListener('message', e => {
    if (typeof e.data !== 'string') { if (terimaBiner) terimaBiner(e.data); return; }
    let p; try { p = JSON.parse(e.data); } catch { return; }
    if (p.t === 'atur') for (const s of hidup) s.pakaiAtur(p.atur);
    else if (p.t === 'henti') for (const s of [...hidup]) s.putus();
    else if (p.t === 'tinggal') { diam = true; for (const s of hidup) s.rehatkan(); }       // aplikasi ditinggal: kamera HP dilepas saat itu juga
    else if (p.t === 'lanjut') bangun();
    else { const f = tunggu.get(p.id); if (f) { tunggu.delete(p.id); f(p); } }
  });

  let diam = false; const penunggu = new Set();
  const bangun = () => { diam = false; for (const f of [...penunggu]) f(); };
  const tungguTampil = () => new Promise(r => { const f = () => { clearTimeout(j); penunggu.delete(f); r(); }, j = setTimeout(f, 3000); penunggu.add(f); });

  /* ---------- mesin filter, dimuat saat kamera pertama kali diminta ---------- */
  const Mesin = () => {
    const window = {};
/*MESIN*/
    return window;
  };
  const bongkar = b => { const h = new DataView(b), o = {}; let p = 12; ['keriput', 'jenggot', 'rambut'].forEach((n, i) => { const k = h.getUint32(i * 4, true); o[n] = new Blob([new Uint8Array(b, p, k)], { type: 'image/webp' }); p += k; }); return o; };
  const ambilTekstur = () => new Promise((ya, tidak) => {
    terimaBiner = b => { terimaBiner = null; ya(b); };
    tanya({ t: 'tekstur' }, 20000).then(p => { if (p.b64) { const s = atob(p.b64), u = new Uint8Array(s.length); for (let i = 0; i < u.length; i++) u[i] = s.charCodeAt(i); ya(u.buffer); } else if (!p.biner) tidak(new Error('tekstur tidak ada')); }, tidak);
  });
  let mesinJanji = null;
  const siapkanMesin = () => mesinJanji || (mesinJanji = (async () => { const G = Mesin(); G.gambar = await G.Penyaring.urai(bongkar(await ambilTekstur())); return G; })().catch(e => { mesinJanji = null; throw e; }));

  /* ---------- satu sesi kamera ---------- */
  const jalurKita = new WeakMap(), hidup = new Set(), kolam = [];
  const asli = { stop: JLR.stop, clone: JLR.clone, getSettings: JLR.getSettings, applyConstraints: JLR.applyConstraints, gum: MD.getUserMedia };
  const genap = v => Math.max(2, Math.round(v / 2) * 2);

  class Sesi {
    constructor(G, asal, perangkat, syarat) {
      this.M = G.Muka; this.asal = asal; this.perangkat = perangkat;
      { const { facingMode: _f, ...x } = syarat && typeof syarat === 'object' ? syarat : {}, id = asli.getSettings.call(asal).deviceId; this.syarat = id ? Object.assign(x, { deviceId: { exact: id } }) : syarat; } this.id = dasar + '.' + ++nomor; this.keluaran = []; this.usai = false;
      const p = kolam.pop(); if (p && !p.R.mati && !p.R.gl.isContextLost()) { this.kanvas = p.kanvas; this.R = p.R; } else { this.kanvas = document.createElement('canvas'); this.kanvas.width = 640; this.kanvas.height = 480; this.R = new G.Penyaring(this.kanvas); this.R.pakaiGambar(G.gambar); }
      this.L = new G.Muka.Pelacak();
      const k = () => { const c = document.createElement('canvas'); return [c, c.getContext('2d', { willReadFrequently: true })]; };
      [this.kecil, this.kc] = k(); const [kal, kx] = k(); kal.width = this.M.KW; kal.height = this.M.KH; this.kx = kx;
      this.jepret = []; this.akhir = null; this.tLihat = -1e9; this.alfa = 0; this.buram = 1; this.tLalu = 0; this.iterasi = 0; this.baru = true; this.minta = false; this.tVid = -1; this.skala = 1; this.beban = 0; this.nBeban = 0; this.tMulai = 0;
    }
    pakaiAtur(a) { if (!a || !a.muka || a.muka === 'asli') { this.tanpa = !!a; return; } this.tanpa = false; this.kuat = a.kuat; if (a.muka !== this.R.nama || JSON.stringify(a) !== this.kunci) { this.kunci = JSON.stringify(a); this.R.pilih(a.muka, a); } }
    async mulai(a) {
      this.pakaiAtur(a);
      const el = this.el = document.createElement('video'); el.muted = true; el.playsInline = true; el.autoplay = true; el.disablePictureInPicture = true; el.srcObject = new MediaStream([this.asal]);
      await Promise.race([new Promise(r => { const c = () => { if (el.videoWidth && el.readyState >= 2) r(); }; for (const n of ['loadeddata', 'playing', 'resize', 'canplay']) el.addEventListener(n, c); el.play().then(c, c); c(); }), new Promise((_, j) => setTimeout(() => j(new Error('gambar kamera tidak datang')), 12000))]);
      if (this.asal.readyState === 'ended') throw new Error('kamera terputus');
      this.tMulai = performance.now(); this.langkah(this.tMulai);
      const fps = asli.getSettings.call(this.asal).frameRate || 30, keluar = this.kanvas.captureStream(Math.min(60, Math.max(15, Math.round(fps)))).getVideoTracks()[0];
      hidup.add(this); this.daftar(keluar); this.asal.addEventListener('ended', () => this.sambungLagi());
      this.tDenyut = performance.now(); this.jam = requestAnimationFrame(this.denyut); this.penjaga = setInterval(() => { const t = performance.now(); if (t - this.tDenyut > 130) { cancelAnimationFrame(this.jam); this.denyut(t); } }, 66);
      kirim({ t: 'nyala', id: this.id }); this.kabar = setInterval(() => kirim({ t: 'nyala', id: this.id }), 5000);
      if (diam) this.rehatkan(); else this.tersembunyi();       // aplikasi sempat ditinggal selagi kamera dibuka
      return keluar;
    }
    daftar(j) { jalurKita.set(j, this); this.keluaran.push(j); }
    // putaran utama; penjaga mengambil alih saat halaman tersembunyi
    denyut = t => {
      if (this.usai) return; this.tDenyut = performance.now(); this.jam = requestAnimationFrame(this.denyut);
      if (this.periksa()) return; if (this.asal.readyState === 'ended') { this.sambungLagi(); return; } if (this.menyambung || this.R.sibuk()) return;
      const el = this.el; if (el.paused) el.play().catch(() => {}); if (el.readyState < 2) return;
      if (el.requestVideoFrameCallback && !this.minta) { this.minta = true; el.requestVideoFrameCallback(() => { this.baru = true; this.minta = false; }); }
      const c = el.currentTime; if (!this.baru && (el.requestVideoFrameCallback && !document.hidden || c === this.tVid) && t - this.tLalu < 220) return;
      this.baru = false; this.tVid = c; this.langkah(t);
    };
    lacak(el, w, h, W) {
      const { M, L, kecil, kc, kx } = this, f = Math.sqrt(43200 / (w * h)), a = Math.max(48, Math.round(w * f)), b = Math.max(48, Math.round(h * f)); if (kecil.width !== a || kecil.height !== b) { kecil.width = a; kecil.height = b; kc.imageSmoothingQuality = 'medium'; }
      kc.drawImage(el, 0, 0, a, b); const d = kc.getImageData(0, 0, a, b).data, fx = a / w, fy = b / h;
      const P = L.langkah(d, a, b, T => { kx.setTransform(T.a * fx, T.b * fx, T.c * fy, T.d * fy, T.e + .5 - .5 * (T.a + T.c), T.f + .5 - .5 * (T.b + T.d)); kx.imageSmoothingQuality = 'medium'; kx.drawImage(el, 0, 0); kx.setTransform(1, 0, 0, 1, 0, 0); return kx.getImageData(0, 0, M.KW, M.KH).data; }); this.iterasi++;
      if (!P || !(L.koreksi.pasti || L.koreksi.lumayan) || !L.bentuk) return null;
      if ((this.iterasi & 15) === 1) { const o = [], v = []; for (const [x, y] of [[-2.1, -1], [2.1, -1], [-1.5, -2.5], [1.5, -2.5], [0, -2.9]]) { M.proyeksi(P, x, y, -1, o); const u = Math.round(o[0]), t = Math.round(o[1]); if (u >= 0 && t >= 0 && u < a && t < b) v.push(L.abu[t * a + u]); } v.sort((p, q) => p - q); L.bentuk.latar = v.length ? v[v.length >> 1] / (L.bentuk.terang + 1) : 1; }
      const q = W / a, T = L.poseTampil(); return { P: { tx: (T.tx + .5) * q, ty: (T.ty + .5) * q, s: T.s * q, R: T.R, k: 1 }, bentuk: L.bentuk, rahang: L.rahang, sah: !L.hilang };
    }
    langkah(t) {
      const el = this.el, w = el.videoWidth, h = el.videoHeight; if (!w || !h) return; const t0 = performance.now();
      const batas = Math.min(1, 1080 / Math.min(w, h)) * this.skala, W = genap(w * batas), H = genap(h * batas);
      if (this.W !== W || this.H !== H) { this.W = W; this.H = H; this.akhir = null; this.tLihat = -1e9; this.alfa = 0; this.buram = 1; this.tMulai = t; }    // ukuran atau arah layar berubah: buram lagi sampai wajah ketemu
      const dt = Math.min(.1, Math.max(.001, (t - this.tLalu) / 1000)); this.tLalu = t;
      if (this.tanpa) { this.akhir = null; this.alfa = 0; this.buram = 0; this.R.gambar(el, W, H, null, { cermin: false, buram: 0, waktu: t / 1000 }); }        // pengguna memilih "Muka asli" di tengah jalan
      else {
        const m = this.lacak(el, w, h, W); if (m) { this.akhir = m; if (m.sah) this.tLihat = t; }
        const ada = this.akhir && t - this.tLihat < 380; this.alfa += ((ada ? 1 : 0) - this.alfa) * (1 - Math.exp(-dt / (ada ? .055 : .10))); if (!ada && this.alfa < .01) this.akhir = null;
        // selama filter belum terpasang, yang dikirim selalu gambar buram, seberapa lama pun
        const tujuan = ada ? 0 : 1; this.buram += (tujuan - this.buram) * (1 - Math.exp(-dt / (tujuan > this.buram ? .05 : .07))); if (this.buram < .02) this.buram = 0;
        this.R.gambar(el, W, H, this.akhir ? Object.assign({ alfa: this.alfa }, this.akhir) : null, { cermin: false, buram: this.buram, kuat: this.kuat, waktu: t / 1000 });
      }
      if (this.buram < .5) this.tJelas = t; const lama = t - (this.tJelas || this.tMulai) > 4000; if (lama !== !!this.lamaBuram) { this.lamaBuram = lama; kirim({ t: 'buram', id: this.id, ya: lama }); }    // aplikasi menjelaskan sebabnya ke pengguna
      for (const j of this.jepret.splice(0)) this.kanvas.toBlob(b => b ? j.ya(b) : j.tidak(new DOMException('Foto gagal dibuat', 'UnknownError')), 'image/jpeg', .93);
      // perangkat lambat: turunkan ukuran sekali saja di awal supaya ukuran video tidak berubah-ubah di tengah panggilan
      if (this.nBeban >= 0) { this.beban += performance.now() - t0 + this.R.lamaGPU; const n = ++this.nBeban, r = this.beban / n, k = Math.min(W, H); if (n >= 8 && r > 160 && k > 400) { this.skala = Math.max(.4, 360 / k); this.nBeban = -1; } else if (n >= 40) { if (r > 55 && k > 400) this.skala = .7; this.nBeban = -1; } }
    }
    // Aplikasi ditinggal ke layar lain: kamera HP dilepas. Jalur yang dipegang situs dibiarkan hidup supaya panggilan tidak putus
    rehatkan() { clearTimeout(this.rehat); if (this.usai || this.menyambung) return; asli.stop.call(this.asal); this.sambungLagi(); }
    tersembunyi() { clearTimeout(this.rehat); if (document.hidden) this.rehat = setTimeout(() => { if (document.hidden) this.rehatkan(); }, 1200); }
    async sambungLagi() {
      if (this.usai || this.menyambung) return; this.menyambung = true; const tunda = ms => new Promise(r => setTimeout(r, ms));
      for (let i = 0; i < 4 && !this.usai; i++) {
        while ((document.hidden || diam) && !this.usai) await tungguTampil();
        await tunda(i ? 900 : 200); if (this.usai) break; if (document.hidden || diam) { i--; continue; }
        try {
          const j = await tanya({ t: 'buka' }, 20000); if (j.cara !== 'saring') break; this.pakaiAtur(j.atur);
          const s = await asli.gum.call(this.perangkat, { video: this.syarat }), v = s.getVideoTracks()[0]; if (this.usai) { asli.stop.call(v); return; } if (document.hidden || diam) { asli.stop.call(v); i--; continue; }
          this.asal = v; v.addEventListener('ended', () => { if (this.asal === v) this.sambungLagi(); }); this.akhir = null; this.tLihat = -1e9; this.alfa = 0; this.buram = this.tanpa ? 0 : 1; this.tMulai = this.tJelas = performance.now(); this.minta = false; this.baru = true;
          this.el.srcObject = new MediaStream([v]); await this.el.play().catch(() => {}); this.menyambung = false; kirim({ t: 'nyala', id: this.id }); if (diam) this.rehatkan(); return;
        } catch (e) { if (e && e.name === 'NotAllowedError') break; }
      }
      this.menyambung = false; this.putus();
    }
    periksa() { if (this.keluaran.every(j => j.readyState === 'ended')) { this.tutup(); return true; } return false; }
    // kamera hilang atau dimatikan dari aplikasi: situs diberi tahu lewat kejadian "ended"
    putus() { if (this.usai) return; const k = this.keluaran.filter(j => j.readyState !== 'ended'); this.tutup(); for (const j of k) { asli.stop.call(j); j.dispatchEvent(new Event('ended')); } }
    tutup() {
      if (this.usai) return; this.usai = true; cancelAnimationFrame(this.jam); clearTimeout(this.rehat); clearInterval(this.penjaga); clearInterval(this.kabar); hidup.delete(this); asli.stop.call(this.asal); if (this.el) { this.el.pause(); this.el.srcObject = null; }
      for (const j of this.jepret.splice(0)) j.tidak(new DOMException('Kamera sudah dimatikan', 'InvalidStateError'));
      if (kolam.length) this.R.lepas(); else kolam.push({ kanvas: this.kanvas, R: this.R }); kirim({ t: 'mati', id: this.id });
    }
    pengaturan() { const { width: _w, height: _h, ...s } = asli.getSettings.call(this.asal); return Object.assign(s, { width: this.kanvas.width, height: this.kanvas.height, aspectRatio: this.kanvas.width / this.kanvas.height }); }
  }

  // kamera asli di situs pemeriksa identitas: gambarnya tidak disentuh, hanya dipantau supaya tanda dan tombol mati di aplikasi tetap bekerja
  class Pantauan {
    constructor(j) { this.j = j; this.id = dasar + '.' + ++nomor; this.kabar = setInterval(() => this.cek(), 1000); this.n = 0; hidup.add(this); this.cek(); }
    cek() { if (this.j.readyState === 'ended') { clearInterval(this.kabar); hidup.delete(this); kirim({ t: 'mati', id: this.id }); } else if (this.n++ % 5 === 0) kirim({ t: 'nyala', id: this.id, asli: true }); }
    pakaiAtur() {}
    tersembunyi() {}
    rehatkan() {}
    putus() { asli.stop.call(this.j); this.j.dispatchEvent(new Event('ended')); this.cek(); }
  }
  async function ambil(perangkat, c) {
    let j; try { j = await tanya({ t: 'buka' }, 20000); } catch { throw new DOMException('Permission denied', 'NotAllowedError'); }
    if (j.cara === 'asli') { const s = await asli.gum.call(perangkat, c); s.getVideoTracks().forEach(j => new Pantauan(j)); return s; }
    if (j.cara !== 'saring') throw new DOMException('Permission denied', 'NotAllowedError');
    const mesin = siapkanMesin(); mesin.catch(() => {});
    const s = await asli.gum.call(perangkat, c), v = s.getVideoTracks()[0]; if (!v) return s; let S = null;
    try { S = new Sesi(await mesin, v, perangkat, c.video); const k = await S.mulai(j.atur); return new MediaStream([...s.getAudioTracks(), k]); }
    catch (e) { if (S) S.tutup(); for (const t of s.getTracks()) asli.stop.call(t); kirim({ t: 'gagal', sebab: String(e && e.message || e).slice(0, 200) }); throw new DOMException('Could not start video source', 'NotReadableError'); }
  }

  /* ---------- pasang di halaman ---------- */
  document.addEventListener('visibilitychange', () => { if (!document.hidden) bangun(); for (const s of hidup) s.tersembunyi(); });
  const tambal = (P, n, buat) => { const d = P && Object.getOwnPropertyDescriptor(P, n); if (!d) return; if (typeof d.value === 'function') Object.defineProperty(P, n, Object.assign({}, d, { value: buat(d.value) })); else if (d.get) Object.defineProperty(P, n, Object.assign({}, d, { get: buat(d.get) })); };
  tambal(MD, 'getUserMedia', a => function getUserMedia(c) { return c && c.video ? ambil(this, c) : a.apply(this, arguments); });
  for (const n of ['getUserMedia', 'webkitGetUserMedia']) tambal(window.Navigator && Navigator.prototype, n, a => function (c, ya, tidak) { if (!c || !c.video) return a.apply(this, arguments); this.mediaDevices.getUserMedia(c).then(ya, tidak); });
  tambal(JLR, 'stop', a => function stop() { a.call(this); const S = jalurKita.get(this); if (S && !S.usai) S.periksa(); });
  tambal(JLR, 'clone', a => function clone() { const k = a.call(this), S = jalurKita.get(this); if (S) S.usai ? jalurKita.set(k, S) : S.daftar(k); return k; });
  tambal(JLR, 'getSettings', a => function getSettings() { const S = jalurKita.get(this); return S ? S.pengaturan() : a.call(this); });
  for (const n of ['getCapabilities', 'getConstraints']) tambal(JLR, n, a => function () { const S = jalurKita.get(this); return a.call(S ? S.asal : this); });
  tambal(JLR, 'applyConstraints', a => function applyConstraints(c) { const S = jalurKita.get(this); return S ? a.call(S.asal, c) : a.apply(this, arguments); });
  tambal(JLR, 'label', a => function () { const S = jalurKita.get(this); return S ? a.call(S.asal) + ' (Salin Rupa)' : a.call(this); });
  tambal(MediaStream.prototype, 'clone', a => function clone() { const k = a.call(this), x = this.getVideoTracks(), y = k.getVideoTracks(); x.forEach((j, i) => { const S = jalurKita.get(j); if (S && y[i]) S.usai ? jalurKita.set(y[i], S) : S.daftar(y[i]); }); return k; });
  // nama berkas untuk unduhan blob: dan data:, yang tidak ikut terkirim ke aplikasi saat diunduh
  const catatNama = a => { if (a && a.download && /^(blob|data):/.test(a.href)) kirim({ t: 'nama', u: a.href.slice(0, 3900), n: a.download.slice(0, 200) }); };
  document.addEventListener('click', e => { const a = e.target && e.target.closest && e.target.closest('a[download]'); if (a) catatNama(a); }, true);
  tambal(HTMLElement.prototype, 'click', a => function click() { if (this instanceof HTMLAnchorElement && !this.isConnected) catatNama(this); return a.apply(this, arguments); });
  if (window.ImageCapture) {
    const I = ImageCapture.prototype;
    tambal(I, 'takePhoto', a => function takePhoto() { const S = jalurKita.get(this.track); if (!S) return a.apply(this, arguments); return new Promise((ya, tidak) => { if (S.usai) return tidak(new DOMException('Kamera sudah dimatikan', 'InvalidStateError')); S.jepret.push({ ya, tidak }); S.baru = true; }); });
    for (const n of ['getPhotoCapabilities', 'getPhotoSettings']) tambal(I, n, a => function () { const S = jalurKita.get(this.track); return a.call(S ? new ImageCapture(S.asal) : this); });
  }
})();
