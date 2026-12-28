"""Memastikan dua APK isinya sama persis selain tanda tangannya. Pakai: python3 banding.py hasil-bangun.apk rilis.apk"""
import sys
import zipfile


def isi(p):
    with zipfile.ZipFile(p) as z:
        if z.testzip():
            sys.exit(f'{p}: berkas rusak')
        return {i.filename: (i.CRC, i.file_size) for i in z.infolist() if not i.filename.startswith('META-INF/')}


a, b = isi(sys.argv[1]), isi(sys.argv[2])
beda = [n for n in sorted(set(a) | set(b)) if a.get(n) != b.get(n)]
if beda:
    sys.exit('isi berbeda: ' + ', '.join(beda[:20]))
print(f'{len(a)} berkas, isinya sama')
