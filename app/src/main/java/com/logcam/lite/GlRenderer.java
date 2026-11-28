package com.logcam.lite;

import android.graphics.SurfaceTexture;
import android.opengl.EGL14;
import android.opengl.EGLConfig;
import android.opengl.EGLContext;
import android.opengl.EGLDisplay;
import android.opengl.EGLExt;
import android.opengl.EGLSurface;
import android.opengl.GLES11Ext;
import android.opengl.GLES20;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemClock;
import android.view.Surface;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Renderer GPU untuk filter LUT real-time (hanya aktif saat filter dipilih).
 *
 *   kamera -> SurfaceTexture -> 1 shader (LUT 3D + vignette) -> preview (SurfaceView)
 *                                                            -> encoder video (saat merekam)
 *
 * OpenGL ES 2.0 saja supaya jalan di hampir semua HP. LUT 33^3 disimpan sebagai tekstur 2D
 * (6x6 petak) lalu diinterpolasi trilinear di shader. Semua kerja GL di thread "LogCamGL".
 */
final class GlRenderer {

    private static final int EGL_RECORDABLE_ANDROID = 0x3142;
    private static final int N = Looks.N;
    private static final int TILES = 6;
    private static final int ATLAS = N * TILES;

    private static final String VS =
            "attribute vec4 aPosition;\n"
                    + "attribute vec4 aTexCoord;\n"
                    + "uniform mat4 uTexMatrix;\n"
                    + "varying vec2 vTex;\n"
                    + "varying vec2 vPos;\n"
                    + "void main() {\n"
                    + "  gl_Position = aPosition;\n"
                    + "  vTex = (uTexMatrix * aTexCoord).xy;\n"
                    + "  vPos = aPosition.xy;\n"
                    + "}\n";

    private static final String FS =
            "#extension GL_OES_EGL_image_external : require\n"
                    + "#ifdef GL_FRAGMENT_PRECISION_HIGH\n"
                    + "precision highp float;\n"
                    + "#else\n"
                    + "precision mediump float;\n"
                    + "#endif\n"
                    + "varying vec2 vTex;\n"
                    + "varying vec2 vPos;\n"
                    + "uniform samplerExternalOES uTex;\n"
                    + "uniform sampler2D uLut;\n"
                    + "uniform float uVig;\n"
                    + "uniform vec2 uVigScale;\n"
                    + "const float N = " + N + ".0;\n"
                    + "const float T = " + TILES + ".0;\n"
                    + "const float A = " + ATLAS + ".0;\n"
                    + "vec3 lut(vec3 c) {\n"
                    + "  c = clamp(c, 0.0, 1.0);\n"
                    + "  float b = c.b * (N - 1.0);\n"
                    + "  float b0 = floor(b);\n"
                    + "  float b1 = min(b0 + 1.0, N - 1.0);\n"
                    + "  float f = b - b0;\n"
                    + "  vec2 rg = c.rg * (N - 1.0) + 0.5;\n"
                    + "  float r0 = floor((b0 + 0.5) / T);\n"
                    + "  float r1 = floor((b1 + 0.5) / T);\n"
                    + "  vec2 o0 = vec2(b0 - r0 * T, r0) * N;\n"
                    + "  vec2 o1 = vec2(b1 - r1 * T, r1) * N;\n"
                    + "  vec3 c0 = texture2D(uLut, (o0 + rg) / A).rgb;\n"
                    + "  vec3 c1 = texture2D(uLut, (o1 + rg) / A).rgb;\n"
                    + "  return mix(c0, c1, f);\n"
                    + "}\n"
                    + "void main() {\n"
                    + "  vec3 c = lut(texture2D(uTex, vTex).rgb);\n"
                    + "  if (uVig > 0.0) {\n"
                    + "    vec2 p = vPos * uVigScale;\n"
                    + "    c *= 1.0 - uVig * smoothstep(0.35, 1.25, dot(p, p));\n"
                    + "  }\n"
                    + "  gl_FragColor = vec4(c, 1.0);\n"
                    + "}\n";

    private final HandlerThread thread;
    private final Handler h;

    // --- hanya disentuh di thread GL ---
    private EGLDisplay dpy = EGL14.EGL_NO_DISPLAY;
    private EGLContext ctx = EGL14.EGL_NO_CONTEXT;
    private EGLConfig config;
    private EGLSurface pbuf = EGL14.EGL_NO_SURFACE;
    private EGLSurface prevSurf = EGL14.EGL_NO_SURFACE;
    private EGLSurface encSurf = EGL14.EGL_NO_SURFACE;
    private Surface prevTarget;
    private boolean ready;
    private int program;
    private int aPos;
    private int aTex;
    private int uTexMtx;
    private int uTex;
    private int uLut;
    private int uVig;
    private int uVigScale;
    private int oesTex;
    private int lutTex;
    private SurfaceTexture st;
    private Surface stSurface;
    private final float[] stMtx = new float[16];
    /** Orientasi mentah buffer sensor (dipakai encoder; rotasi lewat orientation hint). */
    private final float[] rawMtx = {1, 0, 0, 0, 0, -1, 0, 0, 0, 0, 1, 0, 0, 1, 0, 1};
    private final FloatBuffer quadTex = floats(0, 0, 1, 0, 0, 1, 1, 1);
    private final FloatBuffer quadPos = floats(-1, -1, 1, -1, -1, 1, 1, 1);
    private FloatBuffer quadPosPreview = quadPos;
    private int encW;
    private int encH;
    private long lastEncTs;
    private float vignette;

    GlRenderer() {
        thread = new HandlerThread("LogCamGL");
        thread.start();
        h = new Handler(thread.getLooper());
    }

    // ===================================================================================== API (thread lain)

    /** Siapkan EGL + shader + SurfaceTexture. false = GPU tidak mendukung -> filter dimatikan. */
    boolean start() {
        Boolean ok = sync(this::initGl, Boolean.FALSE);
        return ok != null && ok;
    }

    /** Surface input untuk kamera, dengan ukuran buffer stream kamera. */
    Surface inputSurface(final int w, final int hgt) {
        return sync(() -> {
            if (!ready) return null;
            st.setDefaultBufferSize(w, hgt);
            return stSurface;
        }, null);
    }

    void setLut(final int[] lut, final float vig) {
        h.post(() -> uploadLut(lut, vig));
    }

    /** Sambungkan EGL ke surface preview. Dicoba beberapa kali (surface baru dilepas kamera). */
    boolean attachPreview(final Surface s, final int displayDeg) {
        for (int i = 0; i < 5; i++) {
            Boolean ok = sync(() -> attachPreviewGl(s, displayDeg), Boolean.FALSE);
            if (ok != null && ok) return true;
            SystemClock.sleep(40);
        }
        return false;
    }

    void detachPreview() {
        sync(() -> {
            destroyPreview();
            return Boolean.TRUE;
        }, Boolean.FALSE);
    }

    boolean attachEncoder(final Surface s, final int w, final int hgt) {
        Boolean ok = sync(() -> {
            if (!ready) return Boolean.FALSE;
            destroyEncoder();
            EGLSurface es = EGL14.eglCreateWindowSurface(dpy, config, s, new int[]{EGL14.EGL_NONE}, 0);
            if (es == null || es == EGL14.EGL_NO_SURFACE) return Boolean.FALSE;
            encSurf = es;
            encW = w;
            encH = hgt;
            lastEncTs = 0;
            return Boolean.TRUE;
        }, Boolean.FALSE);
        return ok != null && ok;
    }

    void detachEncoder() {
        sync(() -> {
            destroyEncoder();
            return Boolean.TRUE;
        }, Boolean.FALSE);
    }

    void release() {
        sync(() -> {
            releaseGl();
            return Boolean.TRUE;
        }, Boolean.FALSE);
    }

    void quit() {
        h.post(() -> {
            releaseGl();
            thread.quitSafely();
        });
    }

    private <T> T sync(final Callable<T> task, T fallback) {
        final Object[] box = new Object[]{fallback};
        final CountDownLatch latch = new CountDownLatch(1);
        boolean posted = h.post(() -> {
            try {
                box[0] = task.call();
            } catch (Exception | Error e) {
                // biarkan fallback
            } finally {
                latch.countDown();
            }
        });
        if (!posted) return fallback;
        try {
            if (!latch.await(2000, TimeUnit.MILLISECONDS)) return fallback;
        } catch (InterruptedException e) {
            return fallback;
        }
        @SuppressWarnings("unchecked")
        T result = (T) box[0];
        return result;
    }

    // ===================================================================================== GL thread

    private boolean initGl() {
        if (ready) return true;
        dpy = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY);
        if (dpy == null || dpy == EGL14.EGL_NO_DISPLAY) return fail();
        int[] ver = new int[2];
        if (!EGL14.eglInitialize(dpy, ver, 0, ver, 1)) return fail();
        config = chooseConfig(true);
        boolean pbufOk = config != null;
        if (config == null) config = chooseConfig(false);
        if (config == null) return fail();
        ctx = EGL14.eglCreateContext(dpy, config, EGL14.EGL_NO_CONTEXT,
                new int[]{EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE}, 0);
        if (ctx == null || ctx == EGL14.EGL_NO_CONTEXT) return fail();
        if (pbufOk) {
            pbuf = EGL14.eglCreatePbufferSurface(dpy, config,
                    new int[]{EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE}, 0);
            if (pbuf == null) pbuf = EGL14.EGL_NO_SURFACE;
        }
        if (!EGL14.eglMakeCurrent(dpy, pbuf, pbuf, ctx)) return fail();

        program = buildProgram();
        if (program == 0) return fail();
        aPos = GLES20.glGetAttribLocation(program, "aPosition");
        aTex = GLES20.glGetAttribLocation(program, "aTexCoord");
        uTexMtx = GLES20.glGetUniformLocation(program, "uTexMatrix");
        uTex = GLES20.glGetUniformLocation(program, "uTex");
        uLut = GLES20.glGetUniformLocation(program, "uLut");
        uVig = GLES20.glGetUniformLocation(program, "uVig");
        uVigScale = GLES20.glGetUniformLocation(program, "uVigScale");

        int[] t = new int[2];
        GLES20.glGenTextures(2, t, 0);
        oesTex = t[0];
        lutTex = t[1];
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTex);
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, lutTex);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
        uploadLut(identityLut(), 0f); // LUT netral sampai LUT asli datang

        st = new SurfaceTexture(oesTex);
        st.setOnFrameAvailableListener(tex -> drawFrame(), h);
        stSurface = new Surface(st);
        if (GLES20.glGetError() != GLES20.GL_NO_ERROR) return fail();
        ready = true;
        return true;
    }

    private boolean fail() {
        releaseGl();
        return false;
    }

    private EGLConfig chooseConfig(boolean withPbuffer) {
        int surfaceType = withPbuffer ? (EGL14.EGL_WINDOW_BIT | EGL14.EGL_PBUFFER_BIT) : EGL14.EGL_WINDOW_BIT;
        int[] attr = {
                EGL14.EGL_RED_SIZE, 8,
                EGL14.EGL_GREEN_SIZE, 8,
                EGL14.EGL_BLUE_SIZE, 8,
                EGL14.EGL_ALPHA_SIZE, 8,
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                EGL14.EGL_SURFACE_TYPE, surfaceType,
                EGL_RECORDABLE_ANDROID, 1,
                EGL14.EGL_NONE
        };
        EGLConfig[] cfgs = new EGLConfig[1];
        int[] num = new int[1];
        if (!EGL14.eglChooseConfig(dpy, attr, 0, cfgs, 0, 1, num, 0) || num[0] <= 0) return null;
        return cfgs[0];
    }

    private int buildProgram() {
        int vs = compile(GLES20.GL_VERTEX_SHADER, VS);
        int fs = compile(GLES20.GL_FRAGMENT_SHADER, FS);
        if (vs == 0 || fs == 0) return 0;
        int p = GLES20.glCreateProgram();
        GLES20.glAttachShader(p, vs);
        GLES20.glAttachShader(p, fs);
        GLES20.glLinkProgram(p);
        int[] ok = new int[1];
        GLES20.glGetProgramiv(p, GLES20.GL_LINK_STATUS, ok, 0);
        GLES20.glDeleteShader(vs);
        GLES20.glDeleteShader(fs);
        if (ok[0] == 0) {
            GLES20.glDeleteProgram(p);
            return 0;
        }
        return p;
    }

    private static int compile(int type, String src) {
        int s = GLES20.glCreateShader(type);
        if (s == 0) return 0;
        GLES20.glShaderSource(s, src);
        GLES20.glCompileShader(s);
        int[] ok = new int[1];
        GLES20.glGetShaderiv(s, GLES20.GL_COMPILE_STATUS, ok, 0);
        if (ok[0] == 0) {
            GLES20.glDeleteShader(s);
            return 0;
        }
        return s;
    }

    private boolean attachPreviewGl(Surface s, int displayDeg) {
        if (!ready || s == null || !s.isValid()) return false;
        quadPosPreview = rotated(displayDeg);
        if (prevSurf != EGL14.EGL_NO_SURFACE && prevTarget == s) return true;
        destroyPreview();
        EGLSurface es = EGL14.eglCreateWindowSurface(dpy, config, s, new int[]{EGL14.EGL_NONE}, 0);
        if (es == null || es == EGL14.EGL_NO_SURFACE) return false;
        prevSurf = es;
        prevTarget = s;
        return true;
    }

    private void destroyPreview() {
        if (prevSurf == EGL14.EGL_NO_SURFACE) return;
        unbindWindow();
        EGL14.eglDestroySurface(dpy, prevSurf);
        prevSurf = EGL14.EGL_NO_SURFACE;
        prevTarget = null;
    }

    private void destroyEncoder() {
        if (encSurf == EGL14.EGL_NO_SURFACE) return;
        unbindWindow();
        EGL14.eglDestroySurface(dpy, encSurf);
        encSurf = EGL14.EGL_NO_SURFACE;
    }

    /** Lepas window surface dari context supaya benar-benar terputus saat dihancurkan. */
    private void unbindWindow() {
        if (!makeCurrent(pbuf)) {
            EGL14.eglMakeCurrent(dpy, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT);
        }
    }

    private boolean makeCurrent(EGLSurface s) {
        if (dpy == EGL14.EGL_NO_DISPLAY || ctx == EGL14.EGL_NO_CONTEXT) return false;
        return EGL14.eglMakeCurrent(dpy, s, s, ctx);
    }

    private void drawFrame() {
        if (!ready || st == null) return;
        EGLSurface any = prevSurf != EGL14.EGL_NO_SURFACE ? prevSurf
                : (encSurf != EGL14.EGL_NO_SURFACE ? encSurf : pbuf);
        if (!makeCurrent(any)) return;
        try {
            st.updateTexImage(); // selalu ambil frame supaya kamera tidak tertahan
        } catch (RuntimeException e) {
            return;
        }
        st.getTransformMatrix(stMtx);
        long ts = st.getTimestamp();

        if (prevSurf != EGL14.EGL_NO_SURFACE) {
            makeCurrent(prevSurf);
            int w = query(prevSurf, EGL14.EGL_WIDTH);
            int hh = query(prevSurf, EGL14.EGL_HEIGHT);
            if (w > 0 && hh > 0) {
                draw(w, hh, stMtx, quadPosPreview);
                if (!EGL14.eglSwapBuffers(dpy, prevSurf)) {
                    int err = EGL14.eglGetError();
                    if (err == EGL14.EGL_BAD_SURFACE || err == EGL14.EGL_BAD_NATIVE_WINDOW) destroyPreview();
                }
            }
        }
        if (encSurf != EGL14.EGL_NO_SURFACE) {
            long now = System.nanoTime();
            // Pakai timestamp sensor kalau satu basis waktu dengan audio; kalau tidak, pakai jam sekarang.
            long pts = (ts > 0 && Math.abs(now - ts) < 300_000_000L) ? ts : now;
            if (pts > lastEncTs) {
                makeCurrent(encSurf);
                draw(encW, encH, rawMtx, quadPos);
                EGLExt.eglPresentationTimeANDROID(dpy, encSurf, pts);
                EGL14.eglSwapBuffers(dpy, encSurf);
                lastEncTs = pts;
            }
        }
    }

    private int query(EGLSurface s, int what) {
        int[] v = new int[1];
        EGL14.eglQuerySurface(dpy, s, what, v, 0);
        return v[0];
    }

    private void draw(int w, int hh, float[] texMtx, FloatBuffer pos) {
        GLES20.glViewport(0, 0, w, hh);
        GLES20.glUseProgram(program);
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTex);
        GLES20.glUniform1i(uTex, 0);
        GLES20.glActiveTexture(GLES20.GL_TEXTURE1);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, lutTex);
        GLES20.glUniform1i(uLut, 1);
        GLES20.glUniformMatrix4fv(uTexMtx, 1, false, texMtx, 0);
        float m = Math.max(w, hh);
        GLES20.glUniform2f(uVigScale, w / m, hh / m);
        GLES20.glUniform1f(uVig, vignette);
        pos.position(0);
        quadTex.position(0);
        GLES20.glEnableVertexAttribArray(aPos);
        GLES20.glVertexAttribPointer(aPos, 2, GLES20.GL_FLOAT, false, 8, pos);
        GLES20.glEnableVertexAttribArray(aTex);
        GLES20.glVertexAttribPointer(aTex, 2, GLES20.GL_FLOAT, false, 8, quadTex);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
        GLES20.glDisableVertexAttribArray(aPos);
        GLES20.glDisableVertexAttribArray(aTex);
    }

    private void uploadLut(int[] lut, float vig) {
        if (lut == null || lut.length != N * N * N || dpy == EGL14.EGL_NO_DISPLAY) return;
        byte[] buf = new byte[ATLAS * ATLAS * 3];
        for (int b = 0; b < N; b++) {
            int col = b % TILES;
            int row = b / TILES;
            for (int g = 0; g < N; g++) {
                int y = row * N + g;
                for (int r = 0; r < N; r++) {
                    int v = lut[(b * N + g) * N + r];
                    int o = (y * ATLAS + col * N + r) * 3;
                    buf[o] = (byte) (v >> 16);
                    buf[o + 1] = (byte) (v >> 8);
                    buf[o + 2] = (byte) v;
                }
            }
        }
        ByteBuffer bb = ByteBuffer.allocateDirect(buf.length).order(ByteOrder.nativeOrder());
        bb.put(buf);
        bb.position(0);
        EGLSurface any = prevSurf != EGL14.EGL_NO_SURFACE ? prevSurf
                : (encSurf != EGL14.EGL_NO_SURFACE ? encSurf : pbuf);
        if (!makeCurrent(any)) return;
        GLES20.glActiveTexture(GLES20.GL_TEXTURE1);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, lutTex);
        GLES20.glPixelStorei(GLES20.GL_UNPACK_ALIGNMENT, 1);
        GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGB, ATLAS, ATLAS, 0,
                GLES20.GL_RGB, GLES20.GL_UNSIGNED_BYTE, bb);
        vignette = vig;
    }

    private void releaseGl() {
        ready = false;
        if (st != null) st.setOnFrameAvailableListener(null);
        if (dpy != EGL14.EGL_NO_DISPLAY) {
            destroyPreview();
            destroyEncoder();
            if (ctx != EGL14.EGL_NO_CONTEXT && makeCurrent(pbuf)) {
                if (program != 0) GLES20.glDeleteProgram(program);
                if (oesTex != 0 || lutTex != 0) GLES20.glDeleteTextures(2, new int[]{oesTex, lutTex}, 0);
            }
            EGL14.eglMakeCurrent(dpy, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT);
            if (pbuf != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(dpy, pbuf);
            if (ctx != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(dpy, ctx);
            EGL14.eglReleaseThread();
        }
        if (stSurface != null) stSurface.release();
        if (st != null) st.release();
        stSurface = null;
        st = null;
        program = 0;
        oesTex = 0;
        lutTex = 0;
        pbuf = EGL14.EGL_NO_SURFACE;
        ctx = EGL14.EGL_NO_CONTEXT;
        dpy = EGL14.EGL_NO_DISPLAY;
        prevSurf = EGL14.EGL_NO_SURFACE;
        encSurf = EGL14.EGL_NO_SURFACE;
        prevTarget = null;
    }

    // ===================================================================================== util

    private static int[] identityLut() {
        int[] out = new int[N * N * N];
        int i = 0;
        for (int b = 0; b < N; b++) {
            for (int g = 0; g < N; g++) {
                for (int r = 0; r < N; r++) {
                    out[i++] = (q(r) << 16) | (q(g) << 8) | q(b);
                }
            }
        }
        return out;
    }

    private static int q(int i) {
        return Math.round(i * 255f / (N - 1));
    }

    /** Quad layar penuh diputar sesuai rotasi layar (0 untuk HP potret biasa). */
    private FloatBuffer rotated(int displayDeg) {
        int d = ((displayDeg % 360) + 360) % 360;
        if (d == 0) return quadPos;
        double a = Math.toRadians(d);
        float cos = (float) Math.round(Math.cos(a));
        float sin = (float) Math.round(Math.sin(a));
        float[] src = {-1, -1, 1, -1, -1, 1, 1, 1};
        float[] dst = new float[8];
        for (int i = 0; i < 4; i++) {
            float x = src[2 * i];
            float y = src[2 * i + 1];
            dst[2 * i] = x * cos - y * sin;
            dst[2 * i + 1] = x * sin + y * cos;
        }
        return floats(dst);
    }

    private static FloatBuffer floats(float... v) {
        FloatBuffer fb = ByteBuffer.allocateDirect(v.length * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
        fb.put(v);
        fb.position(0);
        return fb;
    }
}
