document.getElementById('b').onclick=()=>{window.__w=window.open('situs.html');};
document.getElementById('u').onclick=()=>{const a=document.createElement('a');a.href=URL.createObjectURL(new Blob(['isi blob uji '.repeat(60000)],{type:'text/plain'}));a.download='laporan uji.txt';a.click();};
setTimeout(()=>{window.__popup=window.open('situs.html?popup')?'terbuka':'diblokir';},300);
