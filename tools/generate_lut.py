#!/usr/bin/env python3
"""
Generator LUT LogCam: LOG -> Rec.709/sRGB.
Kurva LOG LogCam:  out = A*log2(x + B) + C   (x = cahaya linear 0..1, keluaran 0..1)
Mode LOG di aplikasi juga memberi bias eksposur -1 EV, jadi LUT ini menaikkan lagi +1 EV.
Jalankan:  python3 generate_lut.py   (butuh Python 3 saja, tanpa library tambahan)
"""
import math

A = 0.171091418
B = 0.030356359
C = 0.942618536
EV_BIAS = -1.0
SIZE = 33

def log_decode(v):
    return max(0.0, 2.0 ** ((v - C) / A) - B)

def shoulder(x, k):
    # identitas sampai k, lalu roll-off halus menuju 1.0 (turunan kontinu di k)
    if x <= k:
        return x
    return k + (1.0 - k) * (1.0 - math.exp(-(x - k) / (1.0 - k)))

def srgb_oetf(x):
    x = min(max(x, 0.0), 1.0)
    return 12.92 * x if x <= 0.0031308 else 1.055 * x ** (1 / 2.4) - 0.055

def natural(r, g, b):
    gain = 2.0 ** (-EV_BIAS)
    out = []
    for v in (r, g, b):
        x = log_decode(v) * gain
        out.append(srgb_oetf(shoulder(x, 0.60)))
    return out

def vivid(r, g, b):
    gain = 2.0 ** (-EV_BIAS)
    lin = [log_decode(v) * gain for v in (r, g, b)]
    # kontras di domain log sekitar abu-abu 18%
    lin = [0.18 * (x / 0.18) ** 1.12 if x > 0 else 0.0 for x in lin]
    # saturasi (jaga luminans, BT.709)
    L = 0.2126 * lin[0] + 0.7152 * lin[1] + 0.0722 * lin[2]
    sat = 1.15
    lin = [max(0.0, L + sat * (x - L)) for x in lin]
    return [srgb_oetf(shoulder(x, 0.55)) for x in lin]

def write_cube(path, title, fn):
    with open(path, "w", newline="\n") as f:
        f.write('TITLE "%s"\n' % title)
        f.write("LUT_3D_SIZE %d\n" % SIZE)
        f.write("DOMAIN_MIN 0.0 0.0 0.0\n")
        f.write("DOMAIN_MAX 1.0 1.0 1.0\n")
        n = SIZE - 1
        for bi in range(SIZE):          # biru paling lambat
            for gi in range(SIZE):
                for ri in range(SIZE):  # merah paling cepat (standar .cube)
                    o = fn(ri / n, gi / n, bi / n)
                    f.write("%.6f %.6f %.6f\n" % tuple(min(max(c, 0.0), 1.0) for c in o))

if __name__ == "__main__":
    write_cube("LogCam_LOG_to_Rec709_Natural.cube", "LogCam LOG to Rec709 Natural", natural)
    write_cube("LogCam_LOG_to_Rec709_Vivid.cube", "LogCam LOG to Rec709 Vivid", vivid)
    print("OK: 2 file .cube dibuat")
