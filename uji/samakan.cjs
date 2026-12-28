// daftar muka dan warna ditulis dua kali (Java untuk browser, JavaScript untuk kamera); pastikan isinya sama
const fs=require('fs'),path=require('path'),A=path.join(__dirname,'../app/src/main');const js=fs.readFileSync(A+'/assets/app/aplikasi.js','utf8'),jv=fs.readFileSync(A+'/java/id/salinrupa/app/Pengaturan.java','utf8'),html=fs.readFileSync(A+'/assets/app/index.html','utf8');
const ambil=n=>{const i=js.indexOf(`const ${n} = {`),j=js.indexOf('};',i);return new Function('return '+js.slice(js.indexOf('{',i),j+1))();};
const M=ambil('MUKA'),W=ambil('WARNA');let salah=0;const cek=(n,a,b)=>{const s=JSON.stringify(a)===JSON.stringify(b);if(!s){salah++;console.log('BEDA',n,JSON.stringify(a),JSON.stringify(b));}};
const mj=[...jv.matchAll(/new Muka\("(\w+)", "([^"]+)", R\.color\.(\w+), (true|false)(.*?)\),?\n/g)].map(m=>({k:m[1],n:m[2],l:m[3],w:m[4]==='true',b:[...m[5].matchAll(/\{"(\w+)", "([^"]+)"\}/g)].map(x=>[x[1],x[2]])}));
cek('muka',mj.map(m=>[m.k,m.n,m.b,m.w]),Object.keys(M).map(k=>[k,M[k].nama,M[k].bagian,!!M[k].warna]));
const wj=[...jv.matchAll(/new Warna\("(\w+)", "([^"]+)", 0xFF(\w{6}), ([\d.]+), ([\d.]+), ([\d.]+)\)/g)].map(m=>[m[1],m[2],'#'+m[3].toLowerCase(),+m[4],+m[5],+m[6]]);
cek('warna',wj,Object.keys(W).map(k=>[k,W[k][0],W[k][2],...W[k][1]]));
// warna latar tiap muka di menu: 1 & 4 merah, 2 & 3 biru (berulang)
const urut=[...html.matchAll(/class="pas" data-f="(\w+)"/g)].map(m=>m[1]);cek('latar',mj.map(m=>[m.k,m.l]),urut.map((k,i)=>[k,[0,3].includes(i%4)?'merah':'biru']));
console.log(salah?salah+' perbedaan':'daftar muka dan warna sama: '+mj.length+' muka, '+wj.length+' warna');process.exit(salah?1:0);
