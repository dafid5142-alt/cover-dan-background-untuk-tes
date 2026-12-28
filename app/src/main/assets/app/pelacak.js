/* Pelacak wajah realtime tanpa server dan tanpa unduhan model.
   1. Deteksi    : kaskade LBP (OpenCV) mencari kotak wajah.
   2. Pelurusan  : wajah rata-rata dicocokkan pada kepala 3D -> posisi, ukuran, putaran.
   3. Pelacakan  : tekstur wajah pengguna sendiri dicocokkan tiap frame (Gauss-Newton, 6 derajat bebas).
   4. Kalibrasi  : letak mata, bibir, alis, dagu, dan warna kulit diukur dari wajah yang sudah diluruskan.
   Satuan muka   : jarak antar pusat mata = 1; x ke kanan, y ke bawah, z ke arah kamera; titik (0,0) di antara mata. */
'use strict';
(function (G) {
  const D = G.DATA_PELACAK;
  const jepit = (v, a, b) => v < a ? a : v > b ? b : v;
  const halus = (a, b, x) => { const t = jepit((x - a) / (b - a), 0, 1); return t * t * (3 - 2 * t); };
  const dariB64 = s => { const b = atob(s), o = new Float32Array(b.length); for (let i = 0; i < b.length; i++) o[i] = (b.charCodeAt(i) << 24 >> 24) / 60; return o; };

  /* ---------- kepala 3D generik ---------- */
  const Zg = D.z, Zd = Float32Array.from(Zg.d, v => v / 1000);
  function zMuka(x, y) {
    const u = jepit((x - Zg.x0) / Zg.h, 0, Zg.nx - 1.001), v = jepit((y - Zg.y0) / Zg.h, 0, Zg.ny - 1.001), i = u | 0, j = v | 0, a = u - i, b = v - j, k = j * Zg.nx + i;
    return (Zd[k] * (1 - a) + Zd[k + 1] * a) * (1 - b) + (Zd[k + Zg.nx] * (1 - a) + Zd[k + Zg.nx + 1] * a) * b;
  }
  const PUSAT = [0, .35, -.7], JARAK = 7.4;      // pusat putaran kepala dan jarak kamera nominal

  /* ---------- aljabar kecil ---------- */
  const kali = (A, B) => [
    A[0] * B[0] + A[1] * B[3] + A[2] * B[6], A[0] * B[1] + A[1] * B[4] + A[2] * B[7], A[0] * B[2] + A[1] * B[5] + A[2] * B[8],
    A[3] * B[0] + A[4] * B[3] + A[5] * B[6], A[3] * B[1] + A[4] * B[4] + A[5] * B[7], A[3] * B[2] + A[4] * B[5] + A[5] * B[8],
    A[6] * B[0] + A[7] * B[3] + A[8] * B[6], A[6] * B[1] + A[7] * B[4] + A[8] * B[7], A[6] * B[2] + A[7] * B[5] + A[8] * B[8]];
  function putar(x, y, z) {                       // vektor putaran -> matriks
    const t = Math.hypot(x, y, z); if (t < 1e-9) return [1, 0, 0, 0, 1, 0, 0, 0, 1];
    x /= t; y /= t; z /= t; const c = Math.cos(t), s = Math.sin(t), q = 1 - c;
    return [c + x * x * q, x * y * q - z * s, x * z * q + y * s, y * x * q + z * s, c + y * y * q, y * z * q - x * s, z * x * q - y * s, z * y * q + x * s, c + z * z * q];
  }
  function rapikan(R) {                           // ortonormalkan
    let [a, b, c, d, e, f] = R, n = Math.hypot(a, b, c); a /= n; b /= n; c /= n; const t = a * d + b * e + c * f; d -= t * a; e -= t * b; f -= t * c; n = Math.hypot(d, e, f); d /= n; e /= n; f /= n;
    return [a, b, c, d, e, f, b * f - c * e, c * d - a * f, a * e - b * d];
  }
  const sudut = R => ({ toleh: Math.atan2(R[2], R[8]), angguk: Math.asin(jepit(-R[5], -1, 1)), miring: Math.atan2(R[3], R[4]) });
  const dariSudut = (toleh, angguk, miring) => { // R = Rtoleh... disusun supaya sudut() adalah kebalikannya
    const cy = Math.cos(toleh), sy = Math.sin(toleh), cx = Math.cos(angguk), sx = Math.sin(angguk), cz = Math.cos(miring), sz = Math.sin(miring);
    // Ry * Rx * Rz
    return kali(kali([cy, 0, sy, 0, 1, 0, -sy, 0, cy], [1, 0, 0, 0, cx, -sx, 0, sx, cx]), [cz, -sz, 0, sz, cz, 0, 0, 0, 1]);
  };
  function pecahkan(H, g, n) {                    // sistem simetris n x n (Cholesky)
    const L = pecahkan.L || (pecahkan.L = new Float64Array(64)), y = new Float64Array(n);
    for (let i = 0; i < n; i++) for (let j = 0; j <= i; j++) {
      let s = H[i * n + j]; for (let k = 0; k < j; k++) s -= L[i * n + k] * L[j * n + k];
      if (i === j) { if (s <= 1e-12) return null; L[i * n + i] = Math.sqrt(s); } else L[i * n + j] = s / L[j * n + j];
    }
    for (let i = 0; i < n; i++) { let s = g[i]; for (let k = 0; k < i; k++) s -= L[i * n + k] * y[k]; y[i] = s / L[i * n + i]; }
    for (let i = n - 1; i >= 0; i--) { let s = y[i]; for (let k = i + 1; k < n; k++) s -= L[k * n + i] * y[k]; y[i] = s / L[i * n + i]; }
    return y;
  }

  /* ---------- pose: titik muka -> piksel ---------- */
  // P = {tx,ty,s,R,k}; k = panjang relatif wajah bagian bawah
  function proyeksi(P, x, y, z, o) {
    const X = x - PUSAT[0], Y = (y > 0 ? y * P.k : y) - PUSAT[1], Z = z - PUSAT[2], R = P.R;
    const a = R[0] * X + R[1] * Y + R[2] * Z, b = R[3] * X + R[4] * Y + R[5] * Z, c = R[6] * X + R[7] * Y + R[8] * Z, f = P.s * JARAK / (JARAK - c);
    o = o || []; o[0] = P.tx + a * f; o[1] = P.ty + b * f; o[2] = c; return o;
  }
  function poseDariMata(mx, my, jarak, miring, toleh, k) {
    const P = { tx: 0, ty: 0, s: jarak, R: dariSudut(toleh || 0, 0, miring || 0), k: k || 1 }, z = zMuka(.5, 0);
    const a = proyeksi(P, -.5, 0, z), b = proyeksi(P, .5, 0, z); P.s *= jarak / Math.hypot(b[0] - a[0], b[1] - a[1]);
    const c = proyeksi(P, -.5, 0, z), d = proyeksi(P, .5, 0, z); P.tx = mx - (c[0] + d[0]) / 2; P.ty = my - (c[1] + d[1]) / 2; return P;
  }
  const salin = P => ({ tx: P.tx, ty: P.ty, s: P.s, R: P.R.slice(), k: P.k });

  /* ---------- 1. deteksi LBP ---------- */
  const K = D.lbp, jF = K.r.length / 4, SUB = Int32Array.from(K.s), DAUN = Float32Array.from(K.l), IDX = Uint8Array.from(K.f), AMB = Float32Array.from(K.t), CAH = Uint8Array.from(K.n);
  function deteksi(abu, w, h, min, maks, faktor) {
    const hasil = []; faktor = faktor || 1.12;
    for (let uk = min; uk <= maks; uk *= faktor) {
      const sk = uk / 24, W = Math.floor(w / sk), H = Math.floor(h / sk); if (W < 25 || H < 25) break;
      // perkecil + citra integral sekaligus
      const I = new Int32Array((W + 1) * (H + 1)), S = W + 1;
      for (let y = 0; y < H; y++) {
        let baris = 0; const v = Math.min(h - 1.001, (y + .5) * sk - .5), j = v < 0 ? 0 : v | 0, b = v < 0 ? 0 : v - j;
        for (let x = 0; x < W; x++) {
          const u = Math.min(w - 1.001, (x + .5) * sk - .5), i = u < 0 ? 0 : u | 0, a = u < 0 ? 0 : u - i, q = j * w + i;
          baris += ((abu[q] * (1 - a) + abu[q + 1] * a) * (1 - b) + (abu[q + w] * (1 - a) + abu[q + w + 1] * a) * b) | 0; I[(y + 1) * S + x + 1] = I[y * S + x + 1] + baris;
        }
      }
      // geseran sudut tiap fitur untuk lebar ini
      const o = new Int32Array(jF * 16);
      for (let f = 0; f < jF; f++) { const x = K.r[f * 4], y = K.r[f * 4 + 1], a = K.r[f * 4 + 2], b = K.r[f * 4 + 3]; for (let r = 0; r < 4; r++) for (let c = 0; c < 4; c++) o[f * 16 + r * 4 + c] = (y + r * b) * S + x + c * a; }
      const langkah = sk > 2 ? 1 : 2;
      for (let y = 0; y + 24 <= H; y += langkah) for (let x = 0; x + 24 <= W; x += langkah) {
        const p0 = y * S + x; let t = 0, lolos = true;
        for (let s = 0; s < AMB.length; s++) {
          let jml = 0;
          for (let n = 0; n < CAH[s]; n++, t++) {
            const f = IDX[t] * 16, a = p0;
            const p = I[a + o[f]], q = I[a + o[f + 1]], r = I[a + o[f + 2]], u = I[a + o[f + 3]], p1 = I[a + o[f + 4]], q1 = I[a + o[f + 5]], r1 = I[a + o[f + 6]], u1 = I[a + o[f + 7]],
              p2 = I[a + o[f + 8]], q2 = I[a + o[f + 9]], r2 = I[a + o[f + 10]], u2 = I[a + o[f + 11]], p3 = I[a + o[f + 12]], q3 = I[a + o[f + 13]], r3 = I[a + o[f + 14]], u3 = I[a + o[f + 15]];
            const c = r2 - q2 - r1 + q1;
            const kode = (q1 - p1 - q + p >= c ? 128 : 0) | (r1 - q1 - r + q >= c ? 64 : 0) | (u1 - r1 - u + r >= c ? 32 : 0) | (u2 - r2 - u1 + r1 >= c ? 16 : 0) |
              (u3 - r3 - u2 + r2 >= c ? 8 : 0) | (r3 - q3 - r2 + q2 >= c ? 4 : 0) | (q3 - p3 - q2 + p2 >= c ? 2 : 0) | (q2 - p2 - q1 + p1 >= c ? 1 : 0);
            jml += DAUN[t * 2 + ((SUB[t * 8 + (kode >> 5)] >> (kode & 31)) & 1 ? 0 : 1)];
          }
          if (jml < AMB[s]) { lolos = false; break; }
        }
        if (lolos) hasil.push([x * sk, y * sk, uk]);
      }
    }
    // gabungkan kotak yang bertumpuk
    const grup = [];
    for (const r of hasil) {
      let g = grup.find(g => Math.abs(g.x / g.n - r[0]) < .25 * r[2] && Math.abs(g.y / g.n - r[1]) < .25 * r[2] && g.u / g.n / r[2] < 1.4 && r[2] / (g.u / g.n) < 1.4);
      if (!g) grup.push(g = { x: 0, y: 0, u: 0, n: 0 }); g.x += r[0]; g.y += r[1]; g.u += r[2]; g.n++;
    }
    return grup.map(g => ({ x: g.x / g.n, y: g.y / g.n, u: g.u / g.n, n: g.n })).sort((a, b) => b.n * b.u - a.n * a.u);
  }

  /* ---------- 2/3. pencocokan pada kepala 3D ---------- */
  const SKALA = 24, PW = 92, PH = 108, PX = 46, PY = 43;   // potongan kerja: 24 piksel per jarak mata, titik (0,.45) kira-kira di tengah
  const KISI = D.kisi.map((g, l) => {
    const n = g.nx * g.ny, x = new Float32Array(n), y = new Float32Array(n), z = new Float32Array(n), nn = new Float32Array(n * 3), w = new Float32Array(n), wg = new Float32Array(n);
    for (let j = 0, i = 0; j < g.ny; j++) for (let c = 0; c < g.nx; c++, i++) {
      x[i] = g.x0 + c * g.h; y[i] = g.y0 + j * g.h; z[i] = zMuka(x[i], y[i]);
      const e = .08, a = (zMuka(x[i] + e, y[i]) - zMuka(x[i] - e, y[i])) / (2 * e), b = (zMuka(x[i], y[i] + e) - zMuka(x[i], y[i] - e)) / (2 * e), q = 1 / Math.hypot(a, b, 1); nn[i * 3] = -a * q; nn[i * 3 + 1] = -b * q; nn[i * 3 + 2] = q;
      const ax = Math.abs(x[i]), rr = Math.hypot(x[i] / .98, (y[i] - .43) / 1.22), tepi = 1 - halus(.86, 1.06, rr);
      // bagian yang bergerak sendiri (kelopak, mulut, dagu) dibuat kurang berpengaruh
      const mata = Math.exp(-.5 * (((ax - .5) / .16) ** 2 + (y[i] / .09) ** 2)), mulut = Math.exp(-.5 * ((x[i] / .36) ** 2 + ((y[i] - 1.2) / .2) ** 2));
      w[i] = tepi * (1 - .55 * mata) * (1 - .7 * mulut) * (1 - .45 * halus(1.25, 1.6, y[i])); wg[i] = Math.exp(-.5 * (((x[i] / .72) ** 2 + ((y[i] - .48) / .8) ** 2) ** 2));
    }
    return { n, x, y, z, nn, w, wg, rata: dariB64(D.rata[l]), nx: g.nx, ny: g.ny, h: g.h };
  });

  class Tingkat {
    constructor(w, h, r) { this.w = w; this.h = h; this.r = r; const n = w * h; this.I = new Float32Array(n); this.N = new Float32Array(n); this.X = new Float32Array(n); this.Y = new Float32Array(n); this.a = new Float64Array((w + 1) * (h + 1)); this.b = new Float64Array((w + 1) * (h + 1)); }
    siapkan() {                                    // normalisasi lokal lalu gradien: kebal terhadap terang/gelap
      const { w, h, r, I, N, X, Y, a, b } = this, S = w + 1;
      for (let y = 0; y < h; y++) { let p = 0, q = 0; for (let x = 0; x < w; x++) { const v = I[y * w + x]; p += v; q += v * v; a[(y + 1) * S + x + 1] = a[y * S + x + 1] + p; b[(y + 1) * S + x + 1] = b[y * S + x + 1] + q; } }
      for (let y = 0; y < h; y++) {
        const y0 = Math.max(0, y - r) * S, y1 = Math.min(h, y + r + 1) * S, hh = (y1 - y0) / S;
        for (let x = 0; x < w; x++) { const x0 = Math.max(0, x - r), x1 = Math.min(w, x + r + 1), n = hh * (x1 - x0), m = (a[y1 + x1] - a[y0 + x1] - a[y1 + x0] + a[y0 + x0]) / n, v = (b[y1 + x1] - b[y0 + x1] - b[y1 + x0] + b[y0 + x0]) / n - m * m; N[y * w + x] = jepit((I[y * w + x] - m) / (Math.sqrt(v > 0 ? v : 0) + 4), -3, 3); }
      }
      for (let y = 0; y < h; y++) for (let x = 0; x < w; x++) { const i = y * w + x; X[i] = (N[x < w - 1 ? i + 1 : i] - N[x ? i - 1 : i]) * .5; Y[i] = (N[y < h - 1 ? i + w : i] - N[y ? i - w : i]) * .5; }
    }
  }
  const TK = [new Tingkat(PW, PH, 10), new Tingkat(PW / 2, PH / 2, 5), new Tingkat(PW / 4, PH / 4, 3)];

  // ambil potongan wajah (tegak, ukuran tetap) dari citra abu menurut perkiraan pose
  let POT = null;                                  // {q,c,s,ox,oy}: piksel citra -> piksel potongan
  function potong(abu, w, h, P) {
    const o = proyeksi(P, 0, 0, zMuka(.5, 0)), m = Math.atan2(P.R[3], P.R[0]), q = SKALA / P.s, c = Math.cos(m), s = Math.sin(m), T = TK[0], ic = c / q, is = s / q, blur = 1 / q > 1.6;
    POT = { q, c, s, ox: o[0], oy: o[1], m };
    for (let y = 0, i = 0; y < PH; y++) for (let x = 0; x < PW; x++, i++) {
      const dx = x - PX, dy = y - PY; let u = o[0] + ic * dx - is * dy, v = o[1] + is * dx + ic * dy;
      const ambil = (u, v) => { u = jepit(u, 0, w - 1.001); v = jepit(v, 0, h - 1.001); const i = u | 0, j = v | 0, a = u - i, b = v - j, k = j * w + i; return (abu[k] * (1 - a) + abu[k + 1] * a) * (1 - b) + (abu[k + w] * (1 - a) + abu[k + w + 1] * a) * b; };
      T.I[i] = blur ? .25 * (ambil(u - .3 / q, v - .3 / q) + ambil(u + .3 / q, v - .3 / q) + ambil(u - .3 / q, v + .3 / q) + ambil(u + .3 / q, v + .3 / q)) : ambil(u, v);
    }
    for (let l = 1; l < 3; l++) { const A = TK[l - 1], B = TK[l]; for (let y = 0; y < B.h; y++) for (let x = 0; x < B.w; x++) { const k = 2 * y * A.w + 2 * x; B.I[y * B.w + x] = .25 * (A.I[k] + A.I[k + 1] + A.I[k + A.w] + A.I[k + A.w + 1]); } }
    for (const t of TK) t.siapkan();
  }
  const kePot = P => { const { q, c, s, ox, oy, m } = POT, dx = P.tx - ox, dy = P.ty - oy; return { tx: PX + q * (c * dx + s * dy), ty: PY + q * (-s * dx + c * dy), s: P.s * q, R: kali([c, s, 0, -s, c, 0, 0, 0, 1], P.R), k: P.k }; };
  const dariPot = P => { const { q, c, s, ox, oy } = POT, dx = (P.tx - PX) / q, dy = (P.ty - PY) / q; return { tx: ox + c * dx - s * dy, ty: oy + s * dx + c * dy, s: P.s / q, R: rapikan(kali([c, -s, 0, s, c, 0, 0, 0, 1], P.R)), k: P.k }; };

  // Gauss-Newton. bebas: indeks parameter [tx,ty,skala,angguk,toleh,miring,k]. redam: hukuman per parameter terhadap langkah.
  const _H = new Float64Array(49), _g = new Float64Array(7), _j = new Float64Array(7);
  function cocokkan(l, T, W, P, iter, bebas, redam, jaga) {
    const t = TK[l], g = KISI[l], sk = 1 / (1 << l), n = bebas.length, awal = salin(P); let gain = 1, ncc = 0, luas = 0; const lebar = t.w - 1.001, tinggi = t.h - 1.001, total = [0, 0, 0, 0, 0, 0, 0];
    for (let it = 0; it <= iter; it++) {
      _H.fill(0); _g.fill(0); let sTT = 1e-6, sTN = 0, sNN = 1e-6, sw = 1e-6, swt = 1e-6; const R = P.R;
      for (let i = 0; i < g.n; i++) {
        const w0 = W[i]; if (w0 < .02) continue; swt += w0;
        const vis = R[6] * g.nn[i * 3] + R[7] * g.nn[i * 3 + 1] + R[8] * g.nn[i * 3 + 2]; if (vis < .2) continue;
        const X = g.x[i] - PUSAT[0], y0 = g.y[i], Y = (y0 > 0 ? y0 * P.k : y0) - PUSAT[1], Z = g.z[i] - PUSAT[2];
        const a = R[0] * X + R[1] * Y + R[2] * Z, b = R[3] * X + R[4] * Y + R[5] * Z, c = R[6] * X + R[7] * Y + R[8] * Z, f = JARAK / (JARAK - c), sf = P.s * f, u = P.tx + a * sf, v = P.ty + b * sf;
        const ul = (u + .5) * sk - .5, vl = (v + .5) * sk - .5; if (ul < 0 || vl < 0 || ul > lebar || vl > tinggi) continue;
        const ix = ul | 0, iy = vl | 0, p = ul - ix, q = vl - iy, k = iy * t.w + ix, w00 = (1 - p) * (1 - q), w10 = p * (1 - q), w01 = (1 - p) * q, w11 = p * q, N = t.N, k2 = k + t.w;
        const I = N[k] * w00 + N[k + 1] * w10 + N[k2] * w01 + N[k2 + 1] * w11, r = gain * T[i] - I, wv = w0 * halus(.2, .55, vis), w = wv / (1 + r * r * 1.6);
        sTT += wv * T[i] * T[i]; sTN += wv * T[i] * I; sNN += wv * I * I; sw += wv;
        if (it === iter) continue;
        const gx = (t.X[k] * w00 + t.X[k + 1] * w10 + t.X[k2] * w01 + t.X[k2 + 1] * w11) * sk, gy = (t.Y[k] * w00 + t.Y[k + 1] * w10 + t.Y[k2] * w01 + t.Y[k2 + 1] * w11) * sk;
        const ff = sf * f / JARAK, J = (dx, dy, dz) => gx * (sf * dx + a * ff * dz) + gy * (sf * dy + b * ff * dz);
        for (let m = 0; m < n; m++) {
          switch (bebas[m]) {
            case 0: _j[m] = gx; break; case 1: _j[m] = gy; break; case 2: _j[m] = gx * (u - P.tx) + gy * (v - P.ty); break;
            case 3: _j[m] = J(0, -c, b); break; case 4: _j[m] = J(c, 0, -a); break; case 5: _j[m] = J(-b, a, 0); break;
            case 6: _j[m] = y0 > 0 ? J(R[1] * y0, R[4] * y0, R[7] * y0) : 0;
          }
        }
        for (let m = 0; m < n; m++) { const jm = _j[m] * w; _g[m] += jm * r; for (let q2 = 0; q2 <= m; q2++) _H[m * n + q2] += jm * _j[q2]; }
      }
      ncc = sTN / Math.sqrt(sTT * sNN); luas = sw / swt; gain = jepit(sTN / sTT, .35, 1.6); if (it === iter) break;
      for (let m = 0; m < n; m++) { const d = redam[bebas[m]] * sw; _H[m * n + m] += d + 1e-9 * sw; if (jaga) { _H[m * n + m] += jaga[bebas[m]] * sw; _g[m] -= jaga[bebas[m]] * sw * total[bebas[m]]; } }
      const d = pecahkan(_H, _g, n); if (!d) break; let gerak = 0; const e = [0, 0, 0, 0, 0, 0, 0]; for (let m = 0; m < n; m++) e[bebas[m]] = d[m];
      const batas = 5 << l; e[0] = jepit(e[0], -batas, batas); e[1] = jepit(e[1], -batas, batas); e[2] = jepit(e[2], -.15, .15); for (let m = 3; m < 6; m++) e[m] = jepit(e[m], -.2, .2); e[6] = jepit(e[6], -.1, .1);
      for (let m = 0; m < 7; m++) total[m] += e[m];
      P.tx += e[0]; P.ty += e[1]; P.s *= Math.exp(e[2]); P.R = rapikan(kali(putar(e[3], e[4], e[5]), P.R)); P.k = jepit(P.k + e[6], .78, 1.28);
      gerak = Math.abs(e[0]) + Math.abs(e[1]) + SKALA * (Math.abs(e[2]) + Math.abs(e[3]) + Math.abs(e[4]) + Math.abs(e[5]) + Math.abs(e[6])); if (gerak < .02 << l && it < iter - 1) it = iter - 1;
    }
    P.ncc = ncc; P.luas = luas; P.beda = total; return P;
  }
  function ambilPola(l, P, T, a) {                 // simpan/perbarui tekstur pribadi pada pose P (koordinat potongan)
    const t = TK[l], g = KISI[l], sk = 1 / (1 << l), o = []; const R = P.R;
    for (let i = 0; i < g.n; i++) {
      const vis = R[6] * g.nn[i * 3] + R[7] * g.nn[i * 3 + 1] + R[8] * g.nn[i * 3 + 2]; if (a < 1 && vis < .5) continue;
      proyeksi(P, g.x[i], g.y[i], g.z[i], o); const u = jepit((o[0] + .5) * sk - .5, 0, t.w - 1.001), v = jepit((o[1] + .5) * sk - .5, 0, t.h - 1.001), ix = u | 0, iy = v | 0, p = u - ix, q = v - iy, k = iy * t.w + ix, N = t.N;
      const I = (N[k] * (1 - p) + N[k + 1] * p) * (1 - q) + (N[k + t.w] * (1 - p) + N[k + t.w + 1] * p) * q; T[i] += a * (I - T[i]);
    }
  }

  /* ---------- pelurusan awal dari kotak deteksi ---------- */
  const REDAM0 = [.0004, .0004, .02, .02, .03, .02, .03], JAGA0 = [0, 0, .02, .05, .10, .02, .25];
  function luruskanAwal(abu, w, h, kotak) {
    const u = kotak.u, mx = kotak.x + .5 * u, my = kotak.y + .37 * u; let baik = null;
    for (const m of [0, -.24, .24]) for (const s of [1, .86, 1.16]) {
      const P0 = poseDariMata(mx, my, .4 * u * s, m, 0, 1); potong(abu, w, h, P0);
      let P = kePot(P0); cocokkan(2, KISI[2].rata, KISI[2].wg, P, 10, [0, 1, 2, 5], REDAM0, JAGA0); cocokkan(1, KISI[1].rata, KISI[1].wg, P, 8, [0, 1, 2, 5, 6], REDAM0, JAGA0);
      if (!baik || P.ncc > baik.ncc) { baik = dariPot(P); baik.ncc = P.ncc; }
    }
    potong(abu, w, h, baik); const P = kePot(baik);
    cocokkan(1, KISI[1].rata, KISI[1].wg, P, 10, [0, 1, 2, 4, 5, 6], REDAM0, JAGA0); cocokkan(0, KISI[0].rata, KISI[0].wg, P, 6, [0, 1, 2, 4, 5, 6], REDAM0, JAGA0);
    const Q = dariPot(P); Q.ncc = P.ncc; Q.luas = P.luas; return Q;
  }

  /* ---------- 4. kalibrasi: potongan tajam 48 piksel per jarak mata ---------- */
  const KS = 48, KW = 128, KH = 144, KX = 64, KY = 46;
  // matriks potongan kalibrasi -> citra: [a,b,c,d,e,f] seperti setTransform (piksel potongan = M * piksel citra)
  function matriksKal(P) {
    const o = proyeksi(P, 0, 0, zMuka(.5, 0)), z = zMuka(.5, 0), a = proyeksi(P, -.5, 0, z), b = proyeksi(P, .5, 0, z), q = KS / P.s, m = Math.atan2(b[1] - a[1], b[0] - a[0]), c = Math.cos(m) * q, s = Math.sin(m) * q;
    return { a: c, b: -s, c: s, d: c, e: KX - c * o[0] - s * o[1], f: KY + s * o[0] - c * o[1] };
  }
  const kal = { A: new Float32Array(KW * KH), B: new Float32Array(KW * KH), C: new Float32Array(KW * KH), V: new Float32Array(KW * KH), M: new Float32Array(KW * KH), t: new Float32Array(KW * KH) };
  function kabur(a, w, h, n, t) { for (let k = 0; k < n; k++) { for (let y = 0; y < h; y++) for (let x = 0; x < w; x++) { const i = y * w + x; t[i] = (a[x ? i - 1 : i] + 2 * a[i] + a[x < w - 1 ? i + 1 : i]) * .25; } for (let y = 0; y < h; y++) for (let x = 0; x < w; x++) { const i = y * w + x; a[i] = (t[y ? i - w : i] + 2 * t[i] + t[y < h - 1 ? i + w : i]) * .25; } } }
  function siapKal(rgba) {                         // terang, kemerahan, rata-rata lokal
    const { A, B, C, M, t } = kal; for (let i = 0; i < KW * KH; i++) { const r = rgba[i * 4], g = rgba[i * 4 + 1], b = rgba[i * 4 + 2]; A[i] = .299 * r + .587 * g + .114 * b; C[i] = 255 * (r - g) / (r + g + b + 30); }
    kabur(A, KW, KH, 1, t); kabur(C, KW, KH, 2, t); M.set(A);
    for (let k = 0; k < 2; k++) { const r = 14, S = KW + 1, I = new Float64Array(S * (KH + 1)); for (let y = 0; y < KH; y++) { let p = 0; for (let x = 0; x < KW; x++) { p += M[y * KW + x]; I[(y + 1) * S + x + 1] = I[y * S + x + 1] + p; } } for (let y = 0; y < KH; y++) for (let x = 0; x < KW; x++) { const y0 = Math.max(0, y - r), y1 = Math.min(KH, y + r + 1), x0 = Math.max(0, x - r), x1 = Math.min(KW, x + r + 1); M[y * KW + x] = (I[y1 * S + x1] - I[y0 * S + x1] - I[y1 * S + x0] + I[y0 * S + x0]) / ((y1 - y0) * (x1 - x0)); } }
    B.set(A); kabur(B, KW, KH, 2, t);
  }
  function petaIris() {                            // suara simetri melingkar pada jari-jari iris
    const { A, B, V, M, t } = kal; V.fill(0);
    for (let y = 2; y < KH * .72; y++) for (let x = 2; x < KW - 2; x++) {
      const i = y * KW + x, gx = (A[i + 1] - A[i - 1]) * .5, gy = (A[i + KW] - A[i - KW]) * .5, m = Math.hypot(gx, gy), rel = m / (M[i] + 12); if (rel < .035) continue;
      const w = Math.min(rel, .22) * (Math.abs(gx) / m * .75 + .25);  // sisi kiri-kanan iris lebih dipercaya daripada garis mendatar
      for (const r of [3.4, 4.3, 5.2]) { const u = x - gx / m * r, v = y - gy / m * r, a = u | 0, b = v | 0, p = u - a, q = v - b; if (a < 0 || b < 0 || a >= KW - 1 || b >= KH - 1) continue; const k = b * KW + a; V[k] += w * (1 - p) * (1 - q); V[k + 1] += w * p * (1 - q); V[k + KW] += w * (1 - p) * q; V[k + KW + 1] += w * p * q; }
    }
    kabur(V, KW, KH, 2, t); for (let i = 0; i < KW * KH; i++) V[i] *= jepit((M[i] - B[i]) / (M[i] + 12) * 2.6 + .12, 0, 1);
  }
  function puncak(cx, cy, rx, ry, n) {
    const { V } = kal, o = []; for (let y = Math.max(1, cy - ry | 0); y <= Math.min(KH - 2, cy + ry); y++) for (let x = Math.max(1, cx - rx | 0); x <= Math.min(KW - 2, cx + rx); x++) {
      const i = y * KW + x, v = V[i]; if (v <= 0 || v < V[i - 1] || v < V[i + 1] || v < V[i - KW] || v < V[i + KW] || v < V[i - KW - 1] || v < V[i + KW + 1] || v < V[i - KW + 1] || v < V[i + KW - 1]) continue;
      const dx = V[i - 1] - 2 * v + V[i + 1], dy = V[i - KW] - 2 * v + V[i + KW]; o.push({ x: x + (dx ? jepit((V[i - 1] - V[i + 1]) / (2 * dx), -.5, .5) : 0), y: y + (dy ? jepit((V[i - KW] - V[i + KW]) / (2 * dy), -.5, .5) : 0), v });
    } return o.sort((a, b) => b.v - a.v).slice(0, n);
  }

  // bobot khusus bagian bawah wajah untuk menentukan arah toleh dan panjang wajah saat mata sudah pasti
  const WB = KISI[1].y.map((y, i) => { const x = KISI[1].x[i]; return KISI[1].wg[i] * (.35 + .65 * halus(.1, .5, y)); });
  const bil = (I, x, y) => { x = jepit(x, 0, KW - 1.001); y = jepit(y, 0, KH - 1.001); const i = x | 0, j = y | 0, a = x - i, b = y - j, k = j * KW + i; return (I[k] * (1 - a) + I[k + 1] * a) * (1 - b) + (I[k + KW] * (1 - a) + I[k + KW + 1] * a) * b; };
  // cari garis bibir: baris yang gelap di sisi kiri-kanan (.18-.33) dan lebih merah daripada pipi. Potongan harus sudah diluruskan ke mata.
  function cariBibir(toleh) {
    const { A, C } = kal, ct = Math.cos(toleh), cx = KX + KS * Math.sin(toleh) * .30; let pr = 0, pt = 0, n = 0;
    for (const x of [-.66, -.56, -.46, .46, .56, .66]) for (const y of [.42, .55, .68]) { pr += bil(C, KX + x * KS * ct, KY + y * KS); pt += bil(A, KX + x * KS * ct, KY + y * KS); n++; } pr /= n; pt /= n; let baik = null;
    for (let y = .82; y <= 1.5; y += .02) {
      let te = 0, mt = 0, mc = 0; for (let x = .18; x <= .331; x += .03) for (const s of [-1, 1]) { te += bil(A, cx + s * x * KS * ct, KY + y * KS); mt += bil(C, cx + s * x * KS * ct, KY + y * KS); } for (let x = -.12; x <= .121; x += .04) mc += bil(C, cx + x * KS * ct, KY + y * KS);
      const gelap = jepit(1 - te / 12 / (pt + 1), 0, .6), merah = jepit(((mt / 12 + mc / 7) / 2 - pr) / 12, -.25, 1.6), s = gelap * (.5 + merah) - .04 * ((y - 1.12) / .16) ** 2; if (!baik || s > baik.s) baik = { y, s, gelap, merah };
    }
    return baik;
  }
  // kesimetrian kiri-kanan wajah pada pose P (potongan aktif): tertinggi saat arah toleh benar
  const _s = new Float32Array(KISI[0].n);
  function simetri(l, P) {
    const g = KISI[l]; ambilPola(l, P, _s, 1); let a = 1e-6, b = 0; const R = P.R;
    for (let j = 0; j < g.ny; j++) for (let c = 0; c < g.nx >> 1; c++) { const i = j * g.nx + c, k = j * g.nx + g.nx - 1 - c, w = g.w[i]; if (w < .05) continue; const v1 = R[6] * g.nn[i * 3] + R[7] * g.nn[i * 3 + 1] + R[8] * g.nn[i * 3 + 2], v2 = R[6] * g.nn[k * 3] + R[7] * g.nn[k * 3 + 1] + R[8] * g.nn[k * 3 + 2], q = w * halus(.1, .5, Math.min(v1, v2)); b += q * _s[i] * _s[k]; a += q * .5 * (_s[i] * _s[i] + _s[k] * _s[k]); }
    return b / a;
  }
  // pilih pasangan mata terbaik, letak bibir, lalu toleh yang paling cocok dengan wajah generik.
  // P: perkiraan pose; dugaan jarak mata, letak, dan miring berasal dari kotak deteksi (lebih stabil daripada pencocokan generik)
  const BOBOT = { suara: 1, sim: 6, umum: 5, bibir: 2.2, jarak: .13, miring: .2, x: .17, y: .19, alis: 1.6 };
  function mantapkan(abu, w, h, P, ambil, catat) {
    const T = matriksKal(P); siapKal(ambil(T)); petaIris();
    const kiri = puncak(KX - KS / 2, KY, 22, 25, 8), kanan = puncak(KX + KS / 2, KY, 22, 25, 8), D2 = T.a * T.d - T.b * T.c, balik = (x, y) => [(T.d * (x - T.e) - T.c * (y - T.f)) / D2, (-T.b * (x - T.e) + T.a * (y - T.f)) / D2]; const calon = [];
    for (const a of kiri) for (const b of kanan) {
      const dx = b.x - a.x, dy = b.y - a.y, d = Math.hypot(dx, dy); if (dx < 24) continue; const cx = (a.x + b.x) / 2, cy = (a.y + b.y) / 2;
      const v = Math.log(Math.min(a.v, 1.5) * Math.min(b.v, 1.5) + 1e-3), pr = -.5 * ((Math.log(d / KS) / BOBOT.jarak) ** 2 + (Math.atan2(dy, dx) / BOBOT.miring) ** 2 + ((cx - KX) / KS / BOBOT.x) ** 2 + ((cy - KY) / KS / BOBOT.y) ** 2); calon.push({ a, b, d, cx, cy, v, pr });
    }
    // alis di atas mata: pasangan yang punya pasangan gelap lain tepat di bawahnya kemungkinan besar alis
    for (const c of calon) { c.alis = 0; for (const e of calon) { const t = (e.cy - c.cy) / KS; if (t > .2 && t < .55 && Math.abs(e.cx - c.cx) < .2 * KS) c.alis = Math.max(c.alis, Math.min(1, Math.exp((e.v - c.v) / 2)) * Math.exp(.5 * Math.min(0, e.pr))); } c.s = BOBOT.suara * c.v + c.pr - BOBOT.alis * c.alis; }
    { const a = { x: KX - KS / 2, y: KY, v: .06 }, b = { x: KX + KS / 2, y: KY, v: .06 }; calon.push({ a, b, v: Math.log(.06 * .06 + 1e-3), pr: 0, alis: 0, s: Math.log(.06 * .06 + 1e-3) }); }   // cadangan saat mata terpejam
    calon.sort((a, b) => b.s - a.s); let baik = null;
    for (const c of calon.slice(0, 7)) {
      const p = balik(c.a.x, c.a.y), q = balik(c.b.x, c.b.y), mx = (p[0] + q[0]) / 2, my = (p[1] + q[1]) / 2, d = Math.hypot(q[0] - p[0], q[1] - p[1]), m = Math.atan2(q[1] - p[1], q[0] - p[0]);
      const P0 = poseDariMata(mx, my, d, m, 0, 1); potong(abu, w, h, P0); let b2 = null;
      const coba = (l, t) => { const n = simetri(l, kePot(poseDariMata(mx, my, d, m, t, 1.05))) - .06 * (t / .35) ** 2; if (!b2 || n > b2.n) b2 = { n, t }; };
      for (let t = -.56; t <= .5601; t += .08) coba(1, t); const t0 = b2.t; b2 = null; for (let t = t0 - .06; t <= t0 + .0601; t += .03) coba(0, t);
      let um = -1; for (const k of [.9, 1, 1.1, 1.2]) { const Z = kePot(poseDariMata(mx, my, d, m, b2.t, k)); cocokkan(1, KISI[1].rata, KISI[1].wg, Z, 0, [0], REDAM0); um = Math.max(um, Z.ncc); }
      siapKal(ambil(matriksKal(P0))); const bb = cariBibir(b2.t); if (!bb) continue;
      const s = c.s + BOBOT.sim * b2.n + BOBOT.umum * um + BOBOT.bibir * bb.s, r = { s, mx, my, d, m, t: b2.t, k: kDariBibir(bb.y, m, d, b2.t), ncc: b2.n, umum: um, v: Math.min(c.a.v, c.b.v), a: c.a, b: c.b, bb, c }; if (catat) catat.push(r); if (!baik || s > baik.s) baik = r;
    }
    if (!baik) return null; const Q = poseDariMata(baik.mx, baik.my, baik.d, baik.m, baik.t, baik.k); Q.ncc = baik.ncc; Q.umum = baik.umum; Q.v = baik.v; Q.s2 = baik.s; Q.bibir = baik.bb; return Q;
  }
  function kDariBibir(y, m, d, t) {               // y: jarak mata->bibir pada potongan (satuan jarak mata)
    const u = k => { const P = poseDariMata(0, 0, 1, 0, t, k), o = proyeksi(P, 0, 1.11, zMuka(0, 1.11)); return o[1]; }, a = u(1), b = u(1.1); return jepit(1 + .1 * (y - a) / (b - a), .8, 1.26);
  }
  const poseKotak = r => poseDariMata(r.x + .5 * r.u, r.y + .37 * r.u, .40 * r.u, 0, 0, 1);
  // ukur ulang letak mata di sekitar pose P (pada potongan tajam) dan arah toleh lewat kesimetrian
  function periksaMata(abu, w, h, P, ambil, jangkau) {
    const T = matriksKal(P), z = zMuka(.5, 0), D2 = T.a * T.d - T.b * T.c, a = proyeksi(P, -.5, 0, z), b = proyeksi(P, .5, 0, z), ke = p => [T.a * p[0] + T.c * p[1] + T.e, T.b * p[0] + T.d * p[1] + T.f], A = ke(a), B = ke(b); siapKal(ambil(T)); petaIris();
    let baik = null; for (const p of puncak(A[0], A[1], jangkau, jangkau, 4)) for (const q of puncak(B[0], B[1], jangkau, jangkau, 4)) { const e = ((p.x - A[0]) - (q.x - B[0])) ** 2 + ((p.y - A[1]) - (q.y - B[1])) ** 2, s = Math.log(p.v * q.v + 1e-4) - e / 18; if (!baik || s > baik.s) baik = { s, p, q }; }
    if (!baik || Math.min(baik.p.v, baik.q.v) < .35) return null;
    const bk = (x, y) => [(T.d * (x - T.e) - T.c * (y - T.f)) / D2, (-T.b * (x - T.e) + T.a * (y - T.f)) / D2], p = bk(baik.p.x, baik.p.y), q = bk(baik.q.x, baik.q.y);
    const mx = (p[0] + q[0]) / 2, my = (p[1] + q[1]) / 2, d = Math.hypot(q[0] - p[0], q[1] - p[1]), m = Math.atan2(q[1] - p[1], q[0] - p[0]), t0 = sudut(P.R).toleh; potong(abu, w, h, poseDariMata(mx, my, d, m, t0, 1)); let n = null; const S = [];
    for (let i = -4; i <= 4; i++) { const t = t0 + i * .05, v = simetri(0, kePot(poseDariMata(mx, my, d, m, t, 1.05))) - .06 * (t / .35) ** 2; S.push(v); if (!n || v > n.v) n = { v, i }; }
    let di = n.i; const j = n.i + 4; if (j > 0 && j < 8) { const c = S[j - 1] - 2 * S[j] + S[j + 1]; if (c < -1e-6) di += jepit((S[j - 1] - S[j + 1]) / (2 * c), -.5, .5); }
    return { mx, my, d, m, v: Math.min(baik.p.v, baik.q.v), sim: n.v, toleh: t0 + di * .05, dx: ((p[0] - a[0]) + (q[0] - b[0])) / 2 / P.s, dy: ((p[1] - a[1]) + (q[1] - b[1])) / 2 / P.s, dm: m - Math.atan2(b[1] - a[1], b[0] - a[0]), ds: Math.log(d / Math.hypot(b[0] - a[0], b[1] - a[1])), dt: di * .05 };
  }

  /* ---------- potret lurus: rata-rata warna wajah pada kisi muka (tampak depan) ---------- */
  const RS = 40, RW = 104, RH = 132, RX = 52, RY = 48;  // 40 titik per jarak mata; mencakup x +-1.3, y -1.2 .. 2.1
  const RZ = new Float32Array(RW * RH), RN = new Float32Array(RW * RH * 3);
  for (let y = 0, i = 0; y < RH; y++) for (let x = 0; x < RW; x++, i++) { const X = (x + .5 - RX) / RS, Y = (y + .5 - RY) / RS, e = .08; RZ[i] = zMuka(X, Y); const a = (zMuka(X + e, Y) - zMuka(X - e, Y)) / (2 * e), b = (zMuka(X, Y + e) - zMuka(X, Y - e)) / (2 * e), q = 1 / Math.hypot(a, b, 1); RN[i * 3] = -a * q; RN[i * 3 + 1] = -b * q; RN[i * 3 + 2] = q; }
  class Potret {
    constructor() { this.c = new Float32Array(RW * RH * 3); this.b = new Float32Array(RW * RH); this.n = 0; }
    kosong() { this.c.fill(0); this.b.fill(0); this.n = 0; }
    tambah(rgba, w, h, P, mulai, lewat) {          // isi sebagian baris saja tiap frame supaya ringan
      const R = P.R, c = this.c, bb = this.b; const Pn = { tx: P.tx, ty: P.ty, s: P.s, R, k: 1 }, o = [];
      for (let y = mulai; y < RH; y += lewat) for (let x = 0; x < RW; x++) {
        const i = y * RW + x, vis = R[6] * RN[i * 3] + R[7] * RN[i * 3 + 1] + R[8] * RN[i * 3 + 2]; if (vis < .35) continue;
        proyeksi(Pn, (x + .5 - RX) / RS, (y + .5 - RY) / RS, RZ[i], o); const u = o[0], v = o[1]; if (u < 0 || v < 0 || u >= w - 1 || v >= h - 1) continue;
        const a = u | 0, d = v | 0, p = u - a, q = v - d, k = (d * w + a) * 4, k2 = k + w * 4, w0 = (1 - p) * (1 - q), w1 = p * (1 - q), w2 = (1 - p) * q, w3 = p * q, g = halus(.35, .8, vis), B = Math.min(20, bb[i] + g); bb[i] = B; const f = g / B;
        for (let m = 0; m < 3; m++) { const I = rgba[k + m] * w0 + rgba[k + 4 + m] * w1 + rgba[k2 + m] * w2 + rgba[k2 + 4 + m] * w3; c[i * 3 + m] += f * (I - c[i * 3 + m]); }
      }
      this.n++;
    }
  }

  // lebar baku garis wajah tampak depan pada tinggi y (satuan jarak mata, bibir di 1.1 dan dagu di 1.86)
  const LBR = [[-.2, 1.13], [.1, 1.13], [.4, 1.10], [.7, 1.05], [.9, .995], [1.1, .91], [1.3, .81], [1.5, .665], [1.65, .52], [1.78, .36], [1.88, .10]];
  const lebarBaku = y => { if (y <= LBR[0][0]) return LBR[0][1]; for (let i = 1; i < LBR.length; i++) if (y < LBR[i][0]) { const t = (y - LBR[i - 1][0]) / (LBR[i][0] - LBR[i - 1][0]); return LBR[i - 1][1] + t * (LBR[i][1] - LBR[i - 1][1]); } return .08; };
  function ukurLebar(P, kulit, bibir, dagu) {
    const c = P.c, B = [.15, .3, .45, .6, .75, .9, 1.05, 1.2, 1.35, 1.5], R = [], K = kulit[0] + kulit[1] + kulit[2] + 30, kn = kulit.map(v => v / K), ck = (x, y) => { const i = jepit(Math.round(y * RS + RY - .5), 0, RH - 1) * RW + jepit(Math.round(x * RS + RX - .5), 0, RW - 1); if (P.b[i] < .3) return null; const s = c[i * 3] + c[i * 3 + 1] + c[i * 3 + 2] + 30, t = s / K; return [c[i * 3] / s - kn[0], c[i * 3 + 1] / s - kn[1], c[i * 3 + 2] / s - kn[2], t]; };
    // beda warna antara sisi dalam dan luar calon garis
    const nilai = []; for (const y of B) { const Y = y < 1.1 ? y * bibir / 1.1 : bibir + (y - 1.1) * (dagu - bibir) / .76, w = lebarBaku(y), S = []; for (let j = 0; j <= 14; j++) { const f = .78 + j * .03; let s = 0, n = 0; for (const sg of [-1, 1]) { const a = ck(sg * w * f - sg * .06, Y), a2 = ck(sg * w * f - sg * .12, Y), b = ck(sg * w * f + sg * .05, Y), b2 = ck(sg * w * f + sg * .10, Y); if (!a || !b || !a2 || !b2) continue; const d = (p, q) => Math.hypot((p[0] - q[0]) * 9, (p[1] - q[1]) * 9, (p[2] - q[2]) * 9, (p[3] - q[3]) * 1.1); s += jepit(Math.min(d(a, b), d(a2, b2)) - .8 * d(a, a2), 0, .6); n++; } S.push((n ? s / n : 0) - .10 * ((f - 1) / .12) ** 2); } nilai.push(S); }
    // jalur terbaik antar baris (pemrograman dinamis)
    const D = [nilai[0].slice()], J = []; for (let i = 1; i < B.length; i++) { const v = [], q = []; for (let j = 0; j <= 14; j++) { let m = -9, k = 0; for (let l = Math.max(0, j - 3); l <= Math.min(14, j + 3); l++) { const t = D[i - 1][l] - .03 * (j - l) ** 2; if (t > m) { m = t; k = l; } } v.push(m + nilai[i][j]); q.push(k); } D.push(v); J.push(q); }
    let j = D[B.length - 1].indexOf(Math.max(...D[B.length - 1])); for (let i = B.length - 1; i >= 0; i--) { R[i] = .78 + j * .03; if (i) j = J[i - 1][j]; } return R;
  }
  // ukur bentuk dan warna wajah dari potret lurus
  function ukurWajah(P) {
    const c = P.c, L = (x, y) => { const i = jepit(Math.round(y * RS + RY - .5), 0, RH - 1) * RW + jepit(Math.round(x * RS + RX - .5), 0, RW - 1); return i; }, te = i => .299 * c[i * 3] + .587 * c[i * 3 + 1] + .114 * c[i * 3 + 2], me = i => 255 * (c[i * 3] - c[i * 3 + 1]) / (c[i * 3] + c[i * 3 + 1] + c[i * 3 + 2] + 30);
    const med = v => { v.sort((a, b) => a - b); return v[v.length >> 1]; }, rata = (f, x0, x1, y, dua) => { let s = 0, n = 0; for (let x = x0; x <= x1 + 1e-6; x += .025) { s += f(L(x, y)); n++; if (dua) { s += f(L(-x, y)); n++; } } return s / n; };
    const pipi = [], kiri = [], kanan = [], w = [[], [], []]; for (let y = .35; y <= .72; y += .05) for (let x = .45; x <= .72; x += .05) for (const s of [-1, 1]) { const i = L(s * x, y); pipi.push(me(i)); (s < 0 ? kiri : kanan).push(te(i)); }
    for (let y = .35; y <= .72; y += .05) for (let x = -.72; x <= .721; x += .08) { const i = L(x, y); for (let m = 0; m < 3; m++) w[m].push(c[i * 3 + m]); } for (let x = -.4; x <= .41; x += .1) for (const y of [-.62, -.55]) { const i = L(x, y); if (te(i) > 40) for (let m = 0; m < 3; m++) w[m].push(c[i * 3 + m]); }
    const rb = [[], [], []]; for (let x = -.5; x <= .51; x += .1) for (const y of [-1.17, -1.1, -1.03]) { const i = L(x, y); if (P.b[i] > .5 && te(i) > 1) for (let m = 0; m < 3; m++) rb[m].push(c[i * 3 + m]); }
    const pr = med(pipi), tk = med(kiri), tn = med(kanan), pt = (tk + tn) / 2, kulit = w.map(med); let bb = null;
    for (let y = .84; y <= 1.42; y += .02) { const g = jepit(1 - rata(te, .18, .33, y, 1) / (pt + 1), 0, .6), m = jepit(((rata(me, .18, .33, y, 1) + rata(me, 0, .12, y, 1)) / 2 - pr) / 12, -.25, 1.6), s = g * (.5 + m) - .04 * ((y - 1.09) / .16) ** 2; if (!bb || s > bb.s) bb = { y, s, g, m }; }
    const merah = y => rata(me, 0, .16, y, 1) - pr, pk = Math.max(6, merah(bb.y), merah(bb.y + .06), merah(bb.y - .04)); let at = bb.y, bw = bb.y; while (at > bb.y - .2 && merah(at - .02) > .33 * pk) at -= .02; while (bw < bb.y + .32 && merah(bw + .02) > .33 * pk) bw += .02;
    let dagu = null; for (let y = 1.5; y <= 2.04; y += .02) { const d = (rata(te, 0, .22, y - .06, 1) - rata(te, 0, .22, y + .06, 1)) / (pt + 1), s = jepit(d, 0, .4) - .5 * ((y - bb.y - .75) / .10) ** 2 * .16; if (!dagu || s > dagu.s) dagu = { y, s }; }
    let alis = null; const ba = y => rata(te, .3, .68, y, 1); for (let y = -.54; y <= -.18; y += .02) { const v = ba(y), g = 1 - v / (pt + 1), lembah = (Math.min(ba(y - .13), ba(y + .11)) - v) / (pt + 1), s = jepit(lembah, -.1, .35) + .15 * g - .05 * ((y + .33) / .09) ** 2; if (!alis || s > alis.s) alis = { y, s, g }; }
    const lebar = ukurLebar(P, kulit, bb.y, dagu.y);
    return { lebar, bibir: bb.y, bibirAtas: jepit(at, bb.y - .2, bb.y - .05), bibirBawah: jepit(bw, bb.y + .06, bb.y + .32), bibirMerah: pk, dagu: dagu.y, alis: alis.y, alisGelap: alis.g, kulit, terang: pt, sisi: (tn - tk) / (pt + 1), rambut: rb[0].length > 8 && med(rb[1].slice()) < .62 * pt ? rb.map(med) : [kulit[0] * .24, kulit[1] * .22, kulit[2] * .22] };
  }

  /* ---------- pelacak lengkap ---------- */
// layak: letak mata & kemiripan dengan wajah umum cukup kuat untuk dianggap wajah sungguhan
  const layak = Q => Q.s2 >= 5 && Q.umum >= .28 || Q.s2 >= 4 && Q.umum >= .45;
  const SEMUA = [0, 1, 2, 3, 4, 5], MIRIP = [0, 1, 2, 5];
  const REDAM = [.0002, .0002, .015, .03, .02, .015, .05], JAGA = [0, 0, .004, .02, .006, .002, 0];
  const logPutar = R => { const c = jepit((R[0] + R[4] + R[8] - 1) / 2, -1, 1), t = Math.acos(c), k = t < 1e-6 ? .5 : t / (2 * Math.sin(t)); return [(R[7] - R[5]) * k, (R[2] - R[6]) * k, (R[3] - R[1]) * k]; };
  const balikR = R => [R[0], R[3], R[6], R[1], R[4], R[7], R[2], R[5], R[8]];

  class Pelacak {
    constructor() { this.abu = null; this.potret = new Potret(); this.bentuk = null; this.ulang(); }
    ulang() {
      this.P = null; this.v = null; this.pola = KISI.map(g => new Float32Array(g.n)); this.polaAwal = null; this.umur = 0; this.hilang = 0; this.nccR = .8; this.skor = 0; this.putaranDet = 0;
      this.koreksi = { n: 0, pasti: false, coba: 0 }; this.rahang = 0; this.k = 1; this.mulaiYakin = 0; this.kunci = 0;
    }
    // rgba: citra kerja w x h; ambil(M): potongan 128x144 dari sumber tajam menurut matriks M (piksel kerja -> piksel potongan)
    langkah(rgba, w, h, ambil) {
      const n = w * h; if (!this.abu || this.abu.length !== n) { this.abu = new Uint8Array(n); if (this.w) this.P = null; } this.w = w; this.h = h; const A = this.abu;
      for (let i = 0, k = 0; i < n; i++, k += 4) A[i] = (rgba[k] * 77 + rgba[k + 1] * 150 + rgba[k + 2] * 29) >> 8;
      if (!this.P) { this.sisa = null; this.lamaCari = (this.lamaCari | 0) + 1; if (this.lamaCari < 40 || this.lamaCari & 1) this.cari(ambil); if (!this.P) { this.skor = 0; return null; } this.lamaCari = 0; }
      else { if (this.sisa) { this.sisa.a *= .84; if (this.sisa.a < .02) this.sisa = null; } this.ikuti(ambil); if (this.P && !this.hilang) this.kalibrasi(ambil); }
      if (this.P && !this.hilang && this.koreksi.pasti | this.koreksi.lumayan) this.amati(rgba);
      return this.P;
    }
    // kumpulkan potret lurus lalu ukur bentuk wajah (bibir, dagu, alis, warna kulit) secara berkala
    amati(rgba) {
      const { w, h, potret: T } = this, a = sudut(this.P.R); if (this.kunciPotret !== this.kunci) { this.kunciPotret = this.kunci; if (!this.polaKembali) T.kosong(); this.polaKembali = false; }
      const awal = T.n < 3; if (!awal && (this.gerak > .1 || Math.abs(a.toleh) > .6)) return; T.tambah(rgba, w, h, this.P, awal ? 0 : T.n % 4, awal ? 1 : 4);
      if (T.n < 9 || T.n % 12 === 0) { const U = ukurWajah(T); if (!this.bentuk || awal) this.bentuk = U; else { const f = T.n < 40 ? .35 : .15, B = this.bentuk; for (const k in U) if (Array.isArray(U[k])) for (let m = 0; m < U[k].length; m++) B[k][m] += f * (U[k][m] - B[k][m]); else B[k] += f * (U[k] - B[k]); } }
    }
    cari(ambil) {
      const { abu, w, h } = this, m = [0, .42, 0, -.42][this.putaranDet++ & 3], kecil = Math.min(w, h), cx = w / 2, cy = h / 2, c = Math.cos(m), s = Math.sin(m); let A = abu;
      if (m) { A = this.miringBuf && this.miringBuf.length === abu.length ? this.miringBuf : (this.miringBuf = new Uint8Array(abu.length)); for (let y = 0, i = 0; y < h; y++) for (let x = 0; x < w; x++, i++) { const u = cx + c * (x - cx) - s * (y - cy) | 0, v = cy + s * (x - cx) + c * (y - cy) | 0; A[i] = u >= 0 && v >= 0 && u < w && v < h ? abu[v * w + u] : 90; } }
      const D = deteksi(A, w, h, Math.max(26, kecil * .17), kecil * .98, 1.14).filter(r => r.n >= 3).slice(0, 2); let baik = null;
      for (const d of D) {
        const K = poseKotak(d); if (m) { const x = K.tx - cx, y = K.ty - cy; K.tx = cx + c * x - s * y; K.ty = cy + s * x + c * y; K.R = kali([c, -s, 0, s, c, 0, 0, 0, 1], K.R); }
        const Q = mantapkan(abu, w, h, K, ambil); if (!Q || Q.umum < .22 && Q.s2 < 2) continue; const nilai = Q.s2 + 2 * Math.log(d.u / kecil * 2); if (!baik || nilai > baik.nilai) baik = { nilai, Q, K };
      }
      if (!baik) return; const { Q, K } = baik; if (layak(Q)) { this.mulai(Q, Q.s2 >= 7); this.koreksi.lolos = 1; } else { K.umum = Q.umum; K.s2 = Q.s2; this.mulai(K, false); }
    }
    // selisih pose lama -> baru disimpan lalu diluruhkan, supaya filter tidak melompat saat patokan diperbaiki
    catatSisa(A, B) { if (!A) { this.sisa = null; return; } const S = this.sisa ? this.sisa.a : 0; this.sisa = { x: (A.tx - B.tx) / B.s, y: (A.ty - B.ty) / B.s, s: Math.log(A.s / B.s), r: logPutar(kali(A.R, balikR(B.R))), a: 1 }; if (Math.hypot(this.sisa.x, this.sisa.y) > .5) this.sisa = null; void S; }
    poseTampil() { const P = this.P, S = this.sisa; if (!P || !S) return P; const a = S.a; return { tx: P.tx + S.x * a * P.s, ty: P.ty + S.y * a * P.s, s: P.s * Math.exp(S.s * a), R: rapikan(kali(putar(S.r[0] * a, S.r[1] * a, S.r[2] * a), P.R)), k: 1 }; }
    mulai(Q, pasti) {
      const { abu, w, h } = this; const lama = this.koreksi.pasti || this.koreksi.lumayan ? this.P && this.poseTampil() : null; this.catatSisa(lama, Q); this.P = { tx: Q.tx, ty: Q.ty, s: Q.s, R: Q.R, k: 1 }; this.v = [0, 0, 0, 0, 0, 0]; potong(abu, w, h, this.P); const p = kePot(this.P);
      if (this.polaLama) {                         // orang yang sama muncul lagi? pakai kalibrasi lama
        const q = salin(p); cocokkan(2, this.polaLama.pola[2], KISI[2].w, q, 5, MIRIP, REDAM); cocokkan(1, this.polaLama.pola[1], KISI[1].w, q, 5, SEMUA, REDAM, JAGA); cocokkan(0, this.polaLama.pola[0], KISI[0].w, q, 3, SEMUA, REDAM, JAGA);
        if (q.ncc > .62) { const L = this.polaLama; this.pola = L.pola; this.polaAwal = L.polaAwal; this.umur = L.umur; this.koreksi = L.koreksi; this.nccR = L.nccR; this.P = dariPot(q); this.hilang = 0; this.skor = q.ncc; this.kunci++; this.polaKembali = true; return; }
        this.polaLama = null;
      }
      for (let l = 0; l < 3; l++) ambilPola(l, p, this.pola[l], 1);
      this.polaAwal = null; this.umur = 1; this.hilang = 0; this.nccR = .8; this.skor = 1; this.rahang = 0; this.kunci++;
      this.koreksi = { n: 0, pasti, s2: Q.s2, umum: Q.umum, coba: 0, kosong: 0 };
    }
    kalibrasi(ambil) {
      const { abu, w, h, koreksi: K } = this, a = sudut(this.P.R); this.giliran = (this.giliran | 0) + 1; if (this.gerak > .12) return;
      if (!K.pasti) {                              // mata belum pasti (terpejam/buram/berkacamata): ulangi sampai yakin
        if (K.coba > 40 ? this.giliran % 12 : this.giliran % 2) return; K.coba++;
        const Q = mantapkan(abu, w, h, this.P, ambil); if (!Q) return;
        if (layak(Q)) { const n = (K.lolos || 0) + 1; if (Q.s2 >= 7 || n >= 2) this.mulai(Q, true); else K.lolos = n; }   // nilai sedang harus terbukti dua kali
        else { K.lolos = 0; if (K.coba >= 8 && !K.lumayan) { if (Q.umum < .34 || Q.s2 < .5) { this.P = null; return; } const coba = K.coba; if (Q.s2 > 2.5 && Q.umum > .40) { this.mulai(Q, false); this.koreksi.coba = coba; this.koreksi.lumayan = true; } } }
        return;
      }
      if (this.umur < 6 || Math.abs(a.toleh) > .30 || Math.abs(a.miring) > .5 || this.giliran % (this.umur < 60 ? 5 : 14)) return;
      const r = periksaMata(abu, w, h, this.P, ambil, 11); if (!r) { if (++K.kosong > 12) { K.pasti = false; K.lumayan = true; K.coba = K.kosong = 0; } return; } K.kosong = 0; if (r.sim < .45) return; const L = K.catat || (K.catat = []); L.push(r); if (L.length > 7) L.shift(); if (L.length < 5) return;
      const tengah = k => { const v = L.map(e => e[k]).sort((a, b) => a - b); return v[v.length >> 1]; }, sebar = k => { const m = tengah(k), v = L.map(e => Math.abs(e[k] - m)).sort((a, b) => a - b); return v[v.length >> 1]; };
      const dx = tengah('dx'), dy = tengah('dy'), dt = tengah('dt'), ds = tengah('ds'), dm = tengah('dm');
      if ((Math.hypot(dx, dy) > .035 || Math.abs(dt) > .07 || Math.abs(ds) > .05 || Math.abs(dm) > .04) && sebar('dx') < .03 && sebar('dy') < .03 && sebar('dt') < .06) {   // geser patokan sekali, lalu bekukan ulang tekstur
        const P = this.P, z = zMuka(.5, 0), p = proyeksi(P, -.5, 0, z), q = proyeksi(P, .5, 0, z), mx = (p[0] + q[0]) / 2 + dx * P.s, my = (p[1] + q[1]) / 2 + dy * P.s; const R = kali(putar(0, 0, dm), kali(P.R, putar(0, dt, 0)));
        const N = { tx: P.tx, ty: P.ty, s: P.s * Math.exp(ds), R: rapikan(R), k: P.k }, c = proyeksi(N, -.5, 0, z), d = proyeksi(N, .5, 0, z); N.tx += mx - (c[0] + d[0]) / 2; N.ty += my - (c[1] + d[1]) / 2;
        this.catatSisa(this.poseTampil(), N); this.P = N; potong(abu, w, h, N); const pp = kePot(N); for (let l = 0; l < 3; l++) ambilPola(l, pp, this.pola[l], 1); this.polaAwal = null; this.umur = 6; K.catat = []; K.n++; this.kunci++;
      } else if (L.length >= 7) K.catat = L.slice(3);
    }
    cocok(P0, penuh) {
      const { abu, w, h } = this; potong(abu, w, h, P0); let p = kePot(P0);
      cocokkan(2, this.pola[2], KISI[2].w, p, 5, MIRIP, REDAM);
      if (penuh || p.ncc < .5 * this.nccR) {       // gerak cepat: coba beberapa titik mulai
        let baik = p; for (const [dx, dy, dm, ds] of [[-9, 0, 0, 0], [9, 0, 0, 0], [0, -9, 0, 0], [0, 9, 0, 0], [0, 0, .3, 0], [0, 0, -.3, 0], [0, 0, 0, .16], [0, 0, 0, -.16], [-15, 0, 0, 0], [15, 0, 0, 0]]) { const q = kePot(P0); q.tx += dx; q.ty += dy; q.s *= Math.exp(ds); if (dm) q.R = kali(putar(0, 0, dm), q.R); cocokkan(2, this.pola[2], KISI[2].w, q, 5, MIRIP, REDAM); if (q.ncc * q.luas > baik.ncc * baik.luas) baik = q; } p = baik;
      }
      cocokkan(1, this.pola[1], KISI[1].w, p, 5, SEMUA, REDAM, JAGA); cocokkan(0, this.pola[0], KISI[0].w, p, 3, SEMUA, REDAM, JAGA); return p;
    }
    ikuti(ambil) {
      const { w, h } = this, L = this.P, v = this.v, P0 = salin(L);
      P0.tx += v[0]; P0.ty += v[1]; P0.s *= Math.exp(v[2]); P0.R = rapikan(kali(putar(v[3], v[4], v[5]), P0.R));
      let p = this.cocok(P0, false); const batas = Math.max(.42, .62 * this.nccR);
      if (p.ncc < batas) { const N = potonganSalin(), q = this.cocok(L, true); if (q.ncc > p.ncc) p = q; else potonganPulih(N); }
      const Q = dariPot(p); this.skor = p.ncc; const a = sudut(Q.R), o = proyeksi(Q, 0, .5, zMuka(0, .5));
      const luar = o[0] < -.05 * w || o[1] < -.05 * h || o[0] > 1.05 * w || o[1] > 1.1 * h || Q.s < 9 || Q.s > w * .75;
      if (p.ncc < batas || p.luas < .4 || luar || Math.abs(a.toleh) > 1.15 || Math.abs(a.angguk) > .95) {
        this.hilang++; for (let i = 0; i < 6; i++) v[i] *= .5;
        if (this.hilang > 5 || luar) { if (this.koreksi.pasti && this.umur > 20) this.polaLama = { pola: this.pola, polaAwal: this.polaAwal, umur: this.umur, koreksi: this.koreksi, nccR: this.nccR }; this.P = null; this.pola = KISI.map(g => new Float32Array(g.n)); this.hilang = 0; }
        return;
      }
      this.hilang = 0; this.nccR += .04 * (p.ncc - this.nccR); this.umur++;
      const dR = logPutar(kali(Q.R, balikR(L.R))), g = [Q.tx - L.tx, Q.ty - L.ty, Math.log(Q.s / L.s), dR[0], dR[1], dR[2]]; for (let i = 0; i < 6; i++) v[i] = .75 * g[i] + .1 * v[i]; for (let i = 3; i < 6; i++) v[i] = jepit(v[i], -.12, .12);
      this.P = { tx: Q.tx, ty: Q.ty, s: Q.s, R: Q.R, k: 1 }; this.gerak = Math.hypot(g[0], g[1]) / Q.s + Math.abs(dR[0]) + Math.abs(dR[1]) + Math.abs(dR[2]);
      const rg = ukurRahang(this.pola[1], p); if (rg !== null) this.rahang += .55 * (rg - this.rahang); else this.rahang *= .9;
      // perbarui tekstur pribadi pelan-pelan; tekstur awal menjadi jangkar supaya tidak bergeser
      if (this.gerak < .25) { const lambat = this.umur < 14 ? 1 / (1 + this.umur) : .02 * halus(.55, .8, p.ncc); if (lambat > .001) for (let l = 0; l < 3; l++) ambilPola(l, p, this.pola[l], Math.min(.5, lambat)); }
      if (this.umur === 14) this.polaAwal = this.pola.map(t => t.slice()); else if (this.polaAwal) for (let l = 0; l < 3; l++) { const T = this.pola[l], T0 = this.polaAwal[l]; for (let i = 0; i < T.length; i++) T[i] += .01 * (T0[i] - T[i]); }
    }
  }
  // bukaan mulut: seberapa jauh dagu & bibir bawah turun dibanding tekstur pribadi saat mulut tertutup
  const RG = []; { const g = KISI[1]; for (let i = 0; i < g.n; i++) if (g.y[i] > 1.24 && g.y[i] < 1.72 && Math.abs(g.x[i]) < .46) RG.push(i); }
  function ukurRahang(T, P) {
    const t = TK[1], g = KISI[1], o = [], S = []; let b = null;
    for (let j = 0; j <= 10; j++) {
      const d = j * .05; let st = 0, sn = 0, tt = 1e-6, nn = 1e-6, tn = 0, n = 0;
      for (const i of RG) { proyeksi(P, g.x[i], g.y[i] + d, g.z[i] - d * .2, o); const u = (o[0] + .5) * .5 - .5, v = (o[1] + .5) * .5 - .5; if (u < 0 || v < 0 || u > t.w - 1.001 || v > t.h - 1.001) continue; const ix = u | 0, iy = v | 0, p = u - ix, q = v - iy, k = iy * t.w + ix, N = t.N, I = (N[k] * (1 - p) + N[k + 1] * p) * (1 - q) + (N[k + t.w] * (1 - p) + N[k + t.w + 1] * p) * q; st += T[i]; sn += I; tt += T[i] * T[i]; nn += I * I; tn += T[i] * I; n++; }
      if (n < RG.length * .6) { S.push(-1); continue; } const c = (tn - st * sn / n) / Math.sqrt((tt - st * st / n + .01 * n) * (nn - sn * sn / n + .01 * n)) - .10 * d; S.push(c); if (!b || c > b.c) b = { c, j };
    }
    if (!b || b.c < .3) return null; let e = b.j; if (e > 0 && e < 10 && S[e - 1] > -1 && S[e + 1] > -1) { const c = S[e - 1] - 2 * S[e] + S[e + 1]; if (c < -1e-6) e += jepit((S[e - 1] - S[e + 1]) / (2 * c), -.5, .5); } return Math.max(0, e * .05);
  }
  function potonganSalin() { return { POT, I: TK.map(t => [t.I.slice(), t.N.slice(), t.X.slice(), t.Y.slice()]) }; }
  function potonganPulih(o) { POT = o.POT; TK.forEach((t, i) => { t.I.set(o.I[i][0]); t.N.set(o.I[i][1]); t.X.set(o.I[i][2]); t.Y.set(o.I[i][3]); }); }

  G.Muka = { ukurLebar, lebarBaku, ukurWajah, Potret, RW, RH, RX, RY, RS, poseKotak, BOBOT, periksaMata, Pelacak, logPutar, balikR, simetri, WB, REDAM0, cariBibir, mantapkan, matriksKal, siapKal, petaIris, puncak, kal, KS, KW, KH, KX, KY, luruskanAwal, zMuka, proyeksi, poseDariMata, salin, sudut, dariSudut, putar, kali, rapikan, deteksi, potong, kePot, dariPot, cocokkan, ambilPola, KISI, TK, SKALA, PUSAT, JARAK, jepit, halus, get POT() { return POT; } };
})(typeof window !== 'undefined' ? window : globalThis);
