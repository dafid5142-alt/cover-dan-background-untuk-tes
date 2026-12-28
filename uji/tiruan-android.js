// tiruan jembatan Android untuk menguji menu & kamera di Chrome
(()=>{let d=JSON.parse(sessionStorage.getItem('__d')||'{}');const J=window.__J={panggil:[],berkas:{},n:0,izin:true};
 const catat=(n,...a)=>J.panggil.push([n,...a]);
 window.Android={baca:()=>JSON.stringify(d),tulis:s=>{d=JSON.parse(s);sessionStorage.setItem('__d',s);},browser:m=>catat('browser',m),kameraNyala:y=>catat('kameraNyala',y),bukaSetelan:()=>catat('bukaSetelan'),
  simpanMulai:(nama,mime,ke)=>{const id='b'+(++J.n);J.berkas[id]={nama,mime,ke,isi:[],k:0};return id;},simpanIsi:(id,b)=>{const s=atob(b);J.berkas[id].k+=s.length;J.berkas[id].isi.push(b);return true;},simpanSelesai:id=>{J.berkas[id].selesai=1;return 'content://uji/'+id;},simpanBatal:id=>{J.berkas[id].batal=1;},
  perluIzinSimpan:()=>!J.izin,mintaIzinSimpan:()=>{setTimeout(()=>SalinRupa.hasilIzin(false),50);},bagikan:(u,m)=>catat('bagikan',u,m),batalPilih:()=>catat('batalPilih')};})();
