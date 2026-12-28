// ikon aplikasi: pas foto setengah merah setengah biru, separuh berambut pendek separuh berambut panjang
const fs=require('fs'),{chromium}=require('playwright'),R='app/src/main/res';
const T='#FF141A26',P='#FFFFFFFF';
const badan='M27,108V92C27,82 36,77.500 47,75.500V64H61V75.500C72,77.500 81,82 81,92V108z';
const wajah='M40.500,44C40.500,58 46,68.500 54,68.500S67.500,58 67.500,44C67.500,34 62,29.500 54,29.500S40.500,34 40.500,44z';
const lapis=[
 ['M54,24.500C67,24.500 73.500,33 74.500,46C75.200,56 75.800,65 78,73.500L54,73.500z',T],
 [badan,P],
 ['M66.500,44C68.300,58 67.600,70 71.200,80.200C71.900,82.300 73.600,82.700 75.400,82.200C77.300,81.700 79,80.600 80.300,79.300C77.200,69 75.200,57 74.500,46z',T],
 [wajah,P],
 ['M54,24.500C43,24.500 36.800,31.500 36.800,41V48.500C36.800,50.200 38.600,51.300 40.800,51.700C40.700,46 41.800,42.500 44,39.500C48,39.800 51.500,38.800 54,37z',T],
 ['M54,24.500V37C57,42 62,45.500 68,46.500L74.500,46.200C73.500,33 66,24.500 54,24.500z',T],
];
const v=(isi)=>`<vector xmlns:android="http://schemas.android.com/apk/res/android" android:width="108dp" android:height="108dp" android:viewportWidth="108" android:viewportHeight="108">\n${isi}</vector>\n`,jalur=(d,w)=>`    <path android:pathData="${d}" android:fillColor="${w}"/>\n`;
fs.mkdirSync(R+'/drawable',{recursive:true});
fs.writeFileSync(R+'/drawable/ikon_latar.xml',v(jalur('M0,0h54v108h-54z','#FFC4181E')+jalur('M54,0h54v108h-54z','#FF1264B0')));
fs.writeFileSync(R+'/drawable/ikon_depan.xml',v(lapis.map(([d,w])=>jalur(d,w)).join('')));
// satu warna (Android 13+): rambut dan badan dengan wajah dilubangi
const polos=['M69.300,44C69.300,57 65.500,65.500 62.800,69V73.500H78C75.800,65 75.200,56 74.500,46z','M27,108V92C27,82 36,77.500 47,75.500C49,79 59,79 61,75.500C72,77.500 81,82 81,92V108z',lapis[4][0],lapis[5][0]];
fs.writeFileSync(R+'/drawable/ikon_polos.xml',v(polos.map(d=>jalur(d,'#FFFFFFFF')).join('')));
fs.mkdirSync(R+'/mipmap-anydpi-v26',{recursive:true});
fs.writeFileSync(R+'/mipmap-anydpi-v26/ic_launcher.xml',`<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">\n    <background android:drawable="@drawable/ikon_latar"/>\n    <foreground android:drawable="@drawable/ikon_depan"/>\n    <monochrome android:drawable="@drawable/ikon_polos"/>\n</adaptive-icon>\n`);
const isi=`<rect width="54" height="108" fill="#C4181E"/><rect x="54" width="54" height="108" fill="#1264B0"/>`+lapis.map(([d,w])=>`<path d="${d}" fill="#${w.slice(3)}"/>`).join('');
(async()=>{const b=await chromium.launch({executablePath:process.env.CHROME_PATH});for(const [n,s] of [['mdpi',48],['hdpi',72],['xhdpi',96],['xxhdpi',144],['xxxhdpi',192]]){const p=await b.newPage({viewport:{width:s,height:s}});await p.setContent(`<body style="margin:0;background:transparent"><div style="width:${s}px;height:${s}px;padding:${s*.02}px;box-sizing:border-box"><svg viewBox="18 18 72 72" style="display:block;border-radius:22%" width="100%" height="100%">${isi}</svg></div>`);fs.mkdirSync(`${R}/mipmap-${n}`,{recursive:true});await p.screenshot({path:`${R}/mipmap-${n}/ic_launcher.png`,omitBackground:true});await p.close();}
 const p=await b.newPage({viewport:{width:900,height:300}});await p.setContent(`<body style="margin:0;background:#e8e8e8;display:flex;gap:24px;align-items:center;padding:20px">${[[240,'50%'],[192,'26%'],[96,'26%'],[48,'50%']].map(([s,r])=>`<svg viewBox="18 18 72 72" style="border-radius:${r}" width="${s}" height="${s}">${isi}</svg>`).join('')}<svg viewBox="18 18 72 72" style="border-radius:50%;background:#cfe0f5" width="120" height="120">${polos.map(d=>`<path d="${d}" fill="#1b4a7a"/>`).join('')}</svg>`);await p.screenshot({path:'/tmp/ikonapl.png'});await b.close();})();
