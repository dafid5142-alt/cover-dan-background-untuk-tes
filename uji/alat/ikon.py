# membuat ikon vektor Android (garis 1.9, ujung bulat) supaya seragam dengan ikon di menu muka; jalankan dari akar proyek
import os
D='app/src/main/res/drawable'
c=lambda x,y,r:f'M{x-r:g},{y}a{r},{r} 0 1,0 {2*r:g},0a{r},{r} 0 1,0 {-2*r:g},0'
bintang='M12,3.8l2.5,5.2 5.7,0.8 -4.1,4 1,5.7L12,16.8l-5.1,2.7 1,-5.7 -4.1,-4 5.7,-0.8z'
I={
 'cari':[c(10.8,10.8,6.3)+'M15.4,15.4L20.3,20.3'],
 'kunci':['M6.5,10.8h11a1,1 0 0,1 1,1v7a1,1 0 0,1 -1,1h-11a1,1 0 0,1 -1,-1v-7a1,1 0 0,1 1,-1zM8.5,10.8V8a3.5,3.5 0 0,1 7,0v2.8'],
 'awas':['M12,4.5L20.8,19.5H3.200zM12,10.300v4M12,16.900v0.010'],
 'silang':['M6.300,6.300L17.700,17.700M17.700,6.300L6.300,17.700'],
 'kamera':['M3,8.500A1.500,1.500 0 0,1 4.500,7H7.500L9,4.500h6L16.500,7h3A1.500,1.500 0 0,1 21,8.500v9A1.500,1.500 0 0,1 19.500,19h-15A1.500,1.500 0 0,1 3,17.500z'+c(12,13,3.6)],
 'bumi':[c(12,12,8.6)+'M3.400,12h17.200M12,3.400c2.500,2.500 3.700,5.400 3.700,8.600s-1.200,6.100 -3.700,8.600c-2.500,-2.500 -3.700,-5.400 -3.700,-8.600S9.500,5.900 12,3.400z'],
 'riwayat':[c(12,12,8.4)+'M12,7.300V12l3.200,2.100'],
 'maju':['M5,12h14M13,6l6,6 -6,6'],
 'kembali':['M19,12H5M11,6l-6,6 6,6'],
 'bintang':[bintang],
 'bintang_isi':[('isi',bintang)],
 'bagi':[c(17.6,5.8,2.3)+c(6.4,12,2.3)+c(17.6,18.2,2.3)+'M8.500,10.900L15.500,6.950M8.500,13.100L15.500,17.050'],
 'muat':['M19.300,12a7.300,7.300 0 1,1 -2.300,-5.300L19.300,8.900M19.300,4.200V8.900H14.600'],
 'tambah':['M12,5v14M5,12h14'],
 'unduh':['M12,4v11M7.200,10.400L12,15.200l4.800,-4.800M5,19.700h14'],
 'layar':['M4.200,5h15.600a1,1 0 0,1 1,1v9.500a1,1 0 0,1 -1,1h-15.600a1,1 0 0,1 -1,-1V6a1,1 0 0,1 1,-1zM8.700,20h6.600M12,16.500V20'],
 'luar':['M13.500,4.700h5.800v5.800M19.300,4.700L11.200,12.800M17.300,14.200v4.300a1,1 0 0,1 -1,1h-10.600a1,1 0 0,1 -1,-1v-10.600a1,1 0 0,1 1,-1h4.300'],
 'hapus':['M4.800,7h14.400M9.800,7V4.500h4.400V7M6.800,7l0.800,12.500h8.800L17.200,7M10.300,10.700v5.200M13.700,10.700v5.200'],
 'salin':['M9.300,8.300h9.200a1,1 0 0,1 1,1v9.200a1,1 0 0,1 -1,1h-9.200a1,1 0 0,1 -1,-1v-9.200a1,1 0 0,1 1,-1zM8.300,15.700h-2.800a1,1 0 0,1 -1,-1v-9.200a1,1 0 0,1 1,-1h9.200a1,1 0 0,1 1,1v2.800'],
 'orang':[c(12,8.2,3.7)+'M4.700,19.800c0.700,-3.900 3.600,-5.900 7.300,-5.900s6.600,2 7.300,5.900'],
 'gambar':['M4.500,4.700h15a1,1 0 0,1 1,1v12.600a1,1 0 0,1 -1,1h-15a1,1 0 0,1 -1,-1v-12.600a1,1 0 0,1 1,-1zM3.700,16.200l4.600,-4.600 3.900,3.900 2.700,-2.700 5.400,5.400'+c(15.4,8.9,1.4)],
 'atas':['M6,15l6,-6 6,6'],
 'bawah':['M6,9l6,6 6,-6'],
 'titik':[('isi',c(12,5.4,1.75)+c(12,12,1.75)+c(12,18.6,1.75))],
}
os.makedirs(D,exist_ok=True)
for n,ps in I.items():
    o='<vector xmlns:android="http://schemas.android.com/apk/res/android" android:width="24dp" android:height="24dp" android:viewportWidth="24" android:viewportHeight="24">\n'
    for p in ps:
        if isinstance(p,tuple): o+=f'    <path android:pathData="{p[1]}" android:fillColor="#FF000000"/>\n'
        else: o+=f'    <path android:pathData="{p}" android:strokeColor="#FF000000" android:strokeWidth="1.9" android:strokeLineCap="round" android:strokeLineJoin="round"/>\n'
    open(f'{D}/ic_{n}.xml','w').write(o+'</vector>\n')
print(len(I),'ikon')
# lembar contoh untuk dilihat mata
h='<body style="margin:0;background:#fff;font:13px sans-serif"><div style="display:grid;grid-template-columns:repeat(8,1fr);gap:10px;padding:14px">'
for n,ps in I.items():
    h+='<div style="text-align:center"><svg viewBox="0 0 24 24" width="56" height="56" fill="none" stroke="#141a26" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round">'+''.join(f'<path d="{p[1]}" fill="#141a26" stroke="none"/>' if isinstance(p,tuple) else f'<path d="{p}"/>' for p in ps)+f'</svg><br>{n}</div>'
open('/tmp/ikon.html','w').write(h+'</div>')
