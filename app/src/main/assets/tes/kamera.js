'use strict';
const $ = id => document.getElementById(id), v = $('v');
let aliran = null, hadap = 'user', n = 0, t0 = 0;
function kosong(s) { v.hidden = true; $('pesan').hidden = false; $('pesan').textContent = s; $('nyala').textContent = 'Nyalakan kamera'; $('ganti').disabled = $('foto').disabled = true; $('label').textContent = 'Belum menyala'; $('ukuran').textContent = $('laju').textContent = '–'; }
function henti() { if (aliran) aliran.getTracks().forEach(t => t.stop()); aliran = null; v.srcObject = null; }
async function nyalakan() {
  henti(); $('nyala').disabled = true; $('pesan').textContent = 'Menunggu izin kamera…'; $('pesan').hidden = false; v.hidden = true;
  try {
    if (!navigator.mediaDevices) throw { name: 'TanpaAkses' };
    aliran = await navigator.mediaDevices.getUserMedia({ audio: false, video: { facingMode: hadap, width: { ideal: 1280 }, height: { ideal: 720 } } });
  } catch (e) {
    kosong(e.name === 'NotAllowedError' ? 'Kamera tidak diizinkan untuk halaman ini.' : e.name === 'NotFoundError' ? 'HP ini tidak punya kamera itu.' : 'Kamera tidak bisa dibuka (' + e.name + ').'); $('nyala').disabled = false; return;
  }
  const j = aliran.getVideoTracks()[0], a = j.getSettings(); v.srcObject = aliran; v.play().catch(() => {}); v.classList.toggle('cermin', (a.facingMode || hadap) !== 'environment');
  v.hidden = false; $('pesan').hidden = true; $('nyala').disabled = $('ganti').disabled = $('foto').disabled = false; $('nyala').textContent = 'Matikan'; $('ganti').textContent = hadap === 'user' ? 'Kamera belakang' : 'Kamera depan'; $('label').textContent = j.label || 'Tanpa nama';
  j.addEventListener('ended', () => { if (aliran && aliran.getVideoTracks()[0] === j) { henti(); kosong('Kamera dimatikan dari aplikasi.'); } });
  n = 0; t0 = performance.now(); if (v.requestVideoFrameCallback) { const s = aliran, f = () => { n++; if (aliran === s) v.requestVideoFrameCallback(f); }; v.requestVideoFrameCallback(f); }
}
setInterval(() => { if (!aliran) return; const t = performance.now(); if (v.videoWidth) $('ukuran').textContent = v.videoWidth + ' × ' + v.videoHeight; if (v.requestVideoFrameCallback) $('laju').textContent = Math.round(n * 1000 / (t - t0)); n = 0; t0 = t; }, 1000);
$('nyala').onclick = () => { if (aliran) { henti(); kosong('Tekan Nyalakan kamera untuk melihat gambar yang diterima situs.'); } else nyalakan(); };
$('ganti').onclick = () => { hadap = hadap === 'user' ? 'environment' : 'user'; nyalakan(); };
$('foto').onclick = () => { const c = document.createElement('canvas'); c.width = v.videoWidth; c.height = v.videoHeight; c.getContext('2d').drawImage(v, 0, 0); c.toBlob(b => { const a = document.createElement('a'); a.href = URL.createObjectURL(b); a.download = 'tes-kamera.jpg'; a.click(); setTimeout(() => URL.revokeObjectURL(a.href), 60000); }, 'image/jpeg', .92); };
nyalakan();
