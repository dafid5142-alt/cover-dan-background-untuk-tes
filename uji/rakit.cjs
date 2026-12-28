// merangkai skrip kamera persis seperti yang dilakukan aplikasi (SkripKamera.java), plus paket teksturnya
const fs=require('fs'),path=require('path'),A=path.join(__dirname,'../app/src/main/assets');
exports.skrip=()=>{const s=fs.readFileSync(A+'/sisip/sisipan.js','utf8'),i=s.indexOf('/*MESIN*/');if(i<0)throw new Error('penanda MESIN hilang');return s.slice(0,i)+['data-pelacak','pelacak','filter'].map(n=>fs.readFileSync(`${A}/app/${n}.js`,'utf8')).join('\n')+s.slice(i+9);};
exports.tekstur=()=>{const b=['keriput','jenggot','rambut'].map(n=>fs.readFileSync(`${A}/app/tekstur/${n}.webp`)),h=Buffer.alloc(12);b.forEach((x,i)=>h.writeUInt32LE(x.length,i*4));return Buffer.concat([h,...b]);};
