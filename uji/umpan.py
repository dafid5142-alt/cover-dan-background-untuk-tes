# mengirim video wajah buatan ke kamera virtual (v4l2loopback) tanpa putus; arah gambar dibaca dari /tmp/putar (0..3 kali 90 derajat)
import os, subprocess, sys, time
vid, dev = sys.argv[1:3]
W, H = map(int, os.environ.get('UKURAN', '640x480').split('x'))
F = 10
# emulator memotong 9/16 bagian kiri menjadi gambar tegak, jadi wajah ditaruh di tengah bagian itu
X = {0: f'({W * 9 // 16}-iw)/2', 2: f'({W * 9 // 16}-iw)/2'}
N = W * H * 2
T = {0: 'null', 1: 'transpose=1', 2: 'hflip,vflip', 3: 'transpose=2'}
K = {}
for k, t in T.items():
    f = f'/tmp/umpan{k}.yuv'
    subprocess.run(['ffmpeg', '-y', '-loglevel', 'error', '-i', vid, '-vf', f'fps={F},{t},scale={W}:{H}:force_original_aspect_ratio=decrease,pad={W}:{H}:{X.get(k, "(ow-iw)/2")}:(oh-ih)/2:color=0x1264b0', '-pix_fmt', 'yuyv422', '-f', 'rawvideo', f], check=True)
    K[k] = open(f, 'rb').read()
p = subprocess.Popen(['ffmpeg', '-loglevel', 'error', '-f', 'rawvideo', '-pix_fmt', 'yuyv422', '-s', f'{W}x{H}', '-r', str(F), '-i', '-', '-f', 'v4l2', '-pix_fmt', 'yuyv422', dev], stdin=subprocess.PIPE)
print('umpan jalan', flush=True)
i, t0 = 0, time.time()
while True:
    try:
        k = int(open('/tmp/putar').read().strip() or 0)
    except (OSError, ValueError):
        k = 0
    b = K[k % 4]
    n = len(b) // N
    j = i % n
    p.stdin.write(b[j * N:(j + 1) * N])
    i += 1
    time.sleep(max(0, t0 + i / F - time.time()))
