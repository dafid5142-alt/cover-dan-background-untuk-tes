// situs biasa yang tidak tahu apa-apa tentang Salin Rupa
const v=document.getElementById('v');
// ketajaman sebuah gambar: rata-rata |Laplace| pada 160 piksel lebar
const kv=document.createElement('canvas'),kx=kv.getContext('2d',{willReadFrequently:true});
window.tajam=e=>{const w=160,h=Math.round(160*(e.videoHeight||e.height)/(e.videoWidth||e.width));kv.width=w;kv.height=h;kx.drawImage(e,0,0,w,h);const d=kx.getImageData(0,0,w,h).data,g=new Float32Array(w*h);for(let i=0;i<g.length;i++)g[i]=d[i*4]*.3+d[i*4+1]*.59+d[i*4+2]*.11;let s=0,n=0;for(let y=Math.round(h*.25);y<h*.75;y++)for(let x=Math.round(w*.25);x<w*.75;x++){const k=y*w+x;s+=Math.abs(4*g[k]-g[k-1]-g[k+1]-g[k-w]-g[k+w]);n++;}return +(s/n).toFixed(2);};
// bagian gambar yang hijau; dipakai uji kebocoran dengan rambut palsu hijau
window.hijau=e=>{const w=80,h=Math.round(80*(e.videoHeight||e.height)/(e.videoWidth||e.width));kv.width=w;kv.height=h;kx.drawImage(e,0,0,w,h);const d=kx.getImageData(0,0,w,h).data;let n=0;for(let i=0;i<d.length;i+=4)if(d[i+1]>d[i]*1.35&&d[i+1]>d[i+2]*1.35&&d[i+1]>30)n++;return +(400*n/d.length).toFixed(3);};
window.potret=(e,l=360)=>{const c=document.createElement('canvas');c.width=l;c.height=Math.round(l*(e.videoHeight||e.height)/(e.videoWidth||e.width));c.getContext('2d').drawImage(e,0,0,c.width,c.height);return c.toDataURL('image/png').split(',')[1];};
window.buka=async(c={video:true})=>{window.deret=[];const t0=performance.now(),s=await navigator.mediaDevices.getUserMedia(c);window.aliran=s;v.srcObject=s;v.play().catch(()=>{});if(s.getVideoTracks()[0]){const f=()=>{window.deret.push([Math.round(performance.now()-t0),tajam(v),hijau(v)]);if(window.deret.length<400)v.requestVideoFrameCallback(f);};v.requestVideoFrameCallback(f);}return Math.round(performance.now()-t0);};
// dipakai uji iframe: buka kamera sendiri lalu lapor ke halaman induk
if(location.search==='?lapor')buka().then(()=>parent.postMessage({l:aliran.getVideoTracks()[0].label},'*'),e=>parent.postMessage({l:'galat '+e.name},'*'));
