package com.logcam.lite;

import android.annotation.SuppressLint;
import android.annotation.TargetApi;
import android.content.Context;
import android.graphics.ImageFormat;
import android.graphics.Rect;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CameraMetadata;
import android.hardware.camera2.CaptureFailure;
import android.hardware.camera2.CaptureRequest;
import android.hardware.camera2.CaptureResult;
import android.hardware.camera2.TotalCaptureResult;
import android.hardware.camera2.params.MeteringRectangle;
import android.hardware.camera2.params.TonemapCurve;
import android.media.CamcorderProfile;
import android.media.Image;
import android.media.ImageReader;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaRecorder;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Range;
import android.util.Size;
import android.view.Surface;

import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Mesin kamera berbasis Camera2, dibuat seringan mungkin:
 *  - tanpa LUT: preview langsung ke SurfaceView (komposisi hardware, tanpa salinan GPU),
 *  - dengan LUT: satu shader LUT ringan di GPU (GlRenderer) untuk preview + video,
 *  - LOG diproses ISP lewat TONEMAP_CURVE (tanpa shader),
 *  - video di-encode hardware lewat MediaRecorder,
 *  - tidak ada analisis frame, tidak ada buffer tambahan.
 * Semua operasi kamera berjalan di satu thread latar "LogCamCamera".
 */
final class CameraEngine {

    static final int MODE_PHOTO = 0;
    static final int MODE_VIDEO = 1;

    interface Listener {
        void onReady(CamInfo info);

        void onError(String reason);

        void onFocusDone(boolean ok);

        void onShutter();

        void onPhotoSaved(MediaSaver.Saved saved);

        void onPhotoFailed();

        void onRecordingStarted();

        /** saved == null berarti rekaman gagal. */
        void onRecordingStopped(MediaSaver.Saved saved);

        void onVideoSizeChanged(Size size);

        /** GPU tidak mendukung LUT real-time -> UI mematikan LUT. */
        void onLutUnavailable();
    }

    /** Snapshot pengaturan dari UI (jangan diubah setelah dikirim). */
    static final class Config {
        int mode = MODE_PHOTO;
        boolean log;
        boolean torch;
        boolean eis;
        boolean audio;
        int ev;
        float zoom = 1f;
        Size videoSize;
        int fps = 30;
        String lut;         // null = tanpa LUT (jalur hemat, tanpa GPU)
        int lutPct = 100;   // kekuatan LUT 0..100
        int displayDeg;

        Config copy() {
            Config c = new Config();
            c.mode = mode;
            c.log = log;
            c.torch = torch;
            c.eis = eis;
            c.audio = audio;
            c.ev = ev;
            c.zoom = zoom;
            c.videoSize = videoSize;
            c.fps = fps;
            c.lut = lut;
            c.lutPct = lutPct;
            c.displayDeg = displayDeg;
            return c;
        }
    }

    private static final class Shot {
        final int orientation;
        final String prefix;
        final int[] lut;
        final float vignette;

        Shot(int orientation, String prefix, int[] lut, float vignette) {
            this.orientation = orientation;
            this.prefix = prefix;
            this.lut = lut;
            this.vignette = vignette;
        }
    }

    private final Context app;
    private final Listener listener;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final HandlerThread thread;
    private final Handler handler;
    private final CameraManager manager;
    private final MediaSaver saver;
    private final LutStore luts;
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final AtomicReference<Config> pendingUpdate = new AtomicReference<>();

    // --- semua field di bawah hanya disentuh dari thread kamera ---
    private CamInfo info;
    private Config cfg = new Config();
    private Surface previewSurface;
    private Size previewSize;
    private TonemapCurve logCurve;
    private String logCurveFor;

    private CameraDevice device;
    private int openToken;
    private CameraCaptureSession session;
    private int sessionToken;
    private ImageReader jpegReader;
    private Surface persistentSurface;
    private Size persistentSize;
    private boolean disablePersistent;
    private boolean safeJpeg;
    private int failCount;

    private MediaRecorder recorder;
    private MediaSaver.VideoTarget videoTarget;
    private Surface recorderTarget;
    private boolean recording;
    private boolean legacyStartPending;
    private long recStartedAt;
    private boolean recorderUsedProfile;
    private boolean profileBroken;

    private MeteringRectangle focusRect;
    private boolean focusArmed;
    private long focusDeadline;
    private int lastAfState = -1;
    private final ArrayDeque<Shot> shots = new ArrayDeque<>();
    private Shot waitingShot;
    private long waitingShotDeadline;

    // --- LUT GPU ---
    private GlRenderer gl;
    private boolean glActive;
    private boolean glFailed;
    private String glLutKey;
    private Surface repeatTarget;

    CameraEngine(Context ctx, LutStore store, Listener l) {
        app = ctx.getApplicationContext();
        luts = store;
        listener = l;
        manager = (CameraManager) app.getSystemService(Context.CAMERA_SERVICE);
        saver = new MediaSaver(app);
        thread = new HandlerThread("LogCamCamera");
        thread.start();
        handler = new Handler(thread.getLooper());
    }

    // =========================================================================== API publik (thread UI)

    /** Buka kamera (kalau perlu) dan buat sesi dengan pengaturan ini. */
    void configure(final CamInfo inf, final Config c, final Surface surface, final Size pSize) {
        handler.post(() -> {
            boolean sameCam = device != null && info != null && info.id.equals(inf.id);
            if (info == null || !info.id.equals(inf.id)) {
                disablePersistent = false;
                safeJpeg = false;
            } else if (c.videoSize != null && !c.videoSize.equals(cfg.videoSize)) {
                disablePersistent = false;
            }
            info = inf;
            cfg = c;
            previewSurface = surface;
            previewSize = pSize;
            failCount = 0;
            focusRect = null;
            focusArmed = false;
            if (logCurve == null || !inf.id.equals(logCurveFor)) {
                logCurve = LogCurve.build(inf.curvePoints, inf.evStep);
                logCurveFor = inf.id;
            }
            if (sameCam) {
                createSession();
            } else {
                closeDeviceInternal();
                openDevice();
            }
        });
    }

    /** Ubah parameter ringan (LOG, lampu, EV, zoom, FPS) tanpa membuat ulang sesi. */
    void update(Config c) {
        if (pendingUpdate.getAndSet(c) == null) handler.post(applyPendingUpdate);
    }

    private final Runnable applyPendingUpdate = () -> {
        Config c = pendingUpdate.getAndSet(null);
        if (c == null) return;
        boolean zoomChanged = Math.abs(c.zoom - cfg.zoom) > 0.0001f;
        cfg = c;
        if (zoomChanged) {
            focusRect = null;
            focusArmed = false;
        }
        if (glActive) applyLut();
        startRepeating();
    };

    void takePhoto(final int deviceOrientation) {
        handler.post(() -> {
            if (session == null || jpegReader == null || info == null || cfg.mode != MODE_PHOTO) return;
            if (shots.size() >= 2 || waitingShot != null) return;
            final Shot sh = newShot(jpegOrientation(deviceOrientation));
            boolean continuous = info.afContPicture && focusRect == null;
            if (continuous && lastAfState == CaptureResult.CONTROL_AF_STATE_PASSIVE_SCAN) {
                // Tunggu sebentar fokus selesai supaya foto tidak blur.
                waitingShot = sh;
                waitingShotDeadline = SystemClock.uptimeMillis() + 500;
                handler.postDelayed(() -> {
                    if (waitingShot == sh) {
                        waitingShot = null;
                        captureStill(sh);
                    }
                }, 650);
            } else {
                captureStill(sh);
            }
        });
    }

    void startRecording(final int deviceOrientation) {
        handler.post(() -> startRecordingInternal(deviceOrientation));
    }

    void stopRecording() {
        handler.post(() -> {
            if (recorder == null || !recording || legacyStartPending) return;
            long el = SystemClock.elapsedRealtime() - recStartedAt;
            if (el < 1000) {
                // MediaRecorder butuh beberapa frame; rekaman super singkat ditunda sampai 1 detik.
                handler.postDelayed(() -> {
                    if (recording) stopRecordingInternal(false);
                }, 1000 - el);
                return;
            }
            stopRecordingInternal(false);
        });
    }

    /** Ketuk untuk fokus & ukur cahaya. vx, vy = posisi 0..1 di area preview. */
    void focusAt(final float vx, final float vy, final int displayDeg) {
        handler.post(() -> {
            if (session == null || info == null || device == null) return;
            boolean canAf = info.afAuto && info.maxAfRegions > 0;
            boolean canAe = info.maxAeRegions > 0;
            if (!canAf && !canAe) {
                main.post(() -> listener.onFocusDone(true));
                return;
            }
            focusRect = regionFor(vx, vy, displayDeg);
            focusArmed = false;
            if (!startRepeating()) return;
            if (!canAf) {
                main.post(() -> listener.onFocusDone(true));
                return;
            }
            try {
                CaptureRequest.Builder b = device.createCaptureRequest(templateForMode());
                b.addTarget(repeatTarget);
                if (recording && recorderTarget != null) b.addTarget(recorderTarget);
                applyCommon(b);
                b.set(CaptureRequest.CONTROL_AF_TRIGGER, CameraMetadata.CONTROL_AF_TRIGGER_START);
                session.capture(b.build(), new CameraCaptureSession.CaptureCallback() {
                    @Override
                    public void onCaptureCompleted(CameraCaptureSession s, CaptureRequest r, TotalCaptureResult res) {
                        focusArmed = true;
                        focusDeadline = SystemClock.uptimeMillis() + 3000;
                    }
                }, handler);
            } catch (CameraAccessException | IllegalStateException | IllegalArgumentException e) {
                main.post(() -> listener.onFocusDone(false));
            }
        });
    }

    /** Kembali ke fokus & eksposur otomatis penuh. */
    void resetFocus() {
        handler.post(() -> {
            if (focusRect == null) return;
            focusRect = null;
            focusArmed = false;
            startRepeating();
        });
    }

    /** Tutup sesi saja (kamera tetap terbuka) - dipakai sebelum ganti ukuran preview. */
    void stopPreview() {
        handler.post(this::closeSessionInternal);
    }

    void close() {
        handler.post(this::closeDeviceInternal);
    }

    /** Tutup kamera dan tunggu selesai (maks 2,5 detik). */
    void closeSync() {
        final CountDownLatch latch = new CountDownLatch(1);
        handler.post(() -> {
            closeDeviceInternal();
            latch.countDown();
        });
        try {
            latch.await(2500, TimeUnit.MILLISECONDS);
        } catch (InterruptedException ignored) {
        }
    }

    void release() {
        handler.post(() -> {
            closeDeviceInternal();
            if (gl != null) gl.quit();
            gl = null;
            io.shutdown();
            thread.quitSafely();
        });
    }

    // =========================================================================== buka / tutup

    @SuppressLint("MissingPermission")
    private void openDevice() {
        final int token = ++openToken;
        try {
            manager.openCamera(info.id, new CameraDevice.StateCallback() {
                @Override
                public void onOpened(CameraDevice d) {
                    if (token != openToken) {
                        d.close();
                        return;
                    }
                    device = d;
                    createSession();
                }

                @Override
                public void onDisconnected(CameraDevice d) {
                    d.close();
                    if (token != openToken) return;
                    abandonDevice();
                    postError("kamera diambil aplikasi lain");
                }

                @Override
                public void onError(CameraDevice d, int error) {
                    d.close();
                    if (token != openToken) return;
                    abandonDevice();
                    postError(errorText(error));
                }
            }, handler);
        } catch (CameraAccessException | SecurityException | IllegalArgumentException e) {
            postError(e.getClass().getSimpleName());
        }
    }

    private void closeDeviceInternal() {
        openToken++;
        if (recorder != null) stopRecordingInternal(true);
        closeSessionInternal();
        if (device != null) {
            try {
                device.close();
            } catch (RuntimeException ignored) {
            }
            device = null;
        }
        releasePersistent();
        releaseGl();
    }

    private void releaseGl() {
        if (gl != null) gl.release();
        glActive = false;
        glLutKey = null;
    }

    /** Dipanggil kalau kamera terputus/error: lepaskan semua referensi. */
    private void abandonDevice() {
        if (recorder != null) stopRecordingInternal(true);
        sessionToken++;
        session = null;
        device = null;
        if (jpegReader != null) {
            jpegReader.close();
            jpegReader = null;
        }
        shots.clear();
        waitingShot = null;
        releasePersistent();
    }

    private void closeSessionInternal() {
        sessionToken++;
        waitingShot = null;
        focusArmed = false;
        if (session != null) {
            try {
                session.close();
            } catch (RuntimeException ignored) {
            }
            session = null;
        }
        if (jpegReader != null) {
            jpegReader.close();
            jpegReader = null;
        }
        shots.clear();
    }

    private void releasePersistent() {
        if (persistentSurface != null) {
            persistentSurface.release();
            persistentSurface = null;
            persistentSize = null;
        }
    }

    // =========================================================================== sesi

    private void createSession() {
        if (device == null || previewSurface == null || !previewSurface.isValid() || info == null) return;
        closeSessionInternal();
        final int token = sessionToken;
        final boolean useGl = cfg.lut != null && !glFailed;
        if (useGl && !ensureGl()) {
            glFailed = true;
            main.post(listener::onLutUnavailable); // UI mematikan LUT lalu memulai ulang kamera
            return;
        }
        final boolean dropGl = !useGl && gl != null;
        if (dropGl) gl.detachPreview(); // SurfaceView harus bebas dari EGL sebelum dipakai kamera langsung
        glActive = useGl;
        List<Surface> outs = new ArrayList<>();
        try {
            if (useGl) {
                Size ss = glStreamSize();
                Surface in = gl.inputSurface(ss.getWidth(), ss.getHeight());
                if (in == null) {
                    glFailed = true;
                    glActive = false;
                    main.post(listener::onLutUnavailable);
                    return;
                }
                repeatTarget = in;
                glLutKey = null;
                applyLut();
            } else {
                repeatTarget = previewSurface;
            }
            outs.add(repeatTarget);
            if (cfg.mode == MODE_PHOTO) {
                releasePersistent();
                Size j = useGl ? info.lutJpegSize : (safeJpeg ? info.safeJpegSize : info.jpegSize);
                jpegReader = ImageReader.newInstance(j.getWidth(), j.getHeight(), ImageFormat.JPEG, 2);
                jpegReader.setOnImageAvailableListener(jpegListener, handler);
                outs.add(jpegReader.getSurface());
            } else if (useGl) {
                releasePersistent(); // encoder diisi oleh GPU, bukan langsung oleh kamera
            } else {
                if (Build.VERSION.SDK_INT >= 23 && !disablePersistent) ensurePersistentSurface();
                if (persistentSurface != null) {
                    outs.add(persistentSurface);
                } else if (recording && recorderTarget != null) {
                    outs.add(recorderTarget); // jalur Android 5/6 (tanpa persistent surface)
                }
            }
            device.createCaptureSession(outs, new CameraCaptureSession.StateCallback() {
                @Override
                public void onConfigured(CameraCaptureSession s) {
                    if (token != sessionToken || device == null) {
                        try {
                            s.close();
                        } catch (RuntimeException ignored) {
                        }
                        return;
                    }
                    session = s;
                    failCount = 0;
                    if (useGl && !gl.attachPreview(previewSurface, cfg.displayDeg)) {
                        glFailed = true;
                        glActive = false;
                        closeSessionInternal();
                        main.post(listener::onLutUnavailable);
                        return;
                    }
                    if (dropGl) releaseGl(); // LUT dimatikan: bebaskan memori GPU
                    if (!startRepeating()) return;
                    if (legacyStartPending) startLegacyRecorder();
                    final CamInfo ci = info;
                    main.post(() -> listener.onReady(ci));
                }

                @Override
                public void onConfigureFailed(CameraCaptureSession s) {
                    if (token != sessionToken) return;
                    onSessionFailed("konfigurasi gagal");
                }
            }, handler);
        } catch (CameraAccessException | IllegalArgumentException | IllegalStateException e) {
            onSessionFailed(e.getClass().getSimpleName());
        }
    }

    private boolean ensureGl() {
        if (gl == null) gl = new GlRenderer();
        return gl.start();
    }

    /** Ukuran stream kamera ke GPU: ukuran video saat mode video, ukuran preview saat mode foto. */
    private Size glStreamSize() {
        if (cfg.mode == MODE_VIDEO && cfg.videoSize != null && CamInfo.has(info.textureSizes, cfg.videoSize)) {
            return cfg.videoSize;
        }
        return previewSize;
    }

    /** Kirim LUT yang cocok (varian input LOG / normal) ke GPU kalau berubah. */
    private void applyLut() {
        if (gl == null || cfg.lut == null || info == null) return;
        boolean logIn = cfg.log && info.logSupported;
        String key = cfg.lut + "|" + logIn + "|" + cfg.lutPct;
        if (key.equals(glLutKey)) return;
        int[] lut = luts.get(cfg.lut, logIn, cfg.lutPct);
        if (lut == null) return;
        gl.setLut(lut, lutVignette());
        glLutKey = key;
    }

    /** Vignette ikut kekuatan LUT. */
    private float lutVignette() {
        return luts.vignette(cfg.lut) * Math.max(0, Math.min(100, cfg.lutPct)) / 100f;
    }

    private String filePrefix(boolean video) {
        if (glActive && cfg.lut != null) {
            String n = luts.nameOf(cfg.lut);
            StringBuilder sb = new StringBuilder();
            if (n != null) {
                for (int i = 0; i < n.length() && sb.length() < 10; i++) {
                    char ch = n.charAt(i);
                    if ((ch >= 'A' && ch <= 'Z') || (ch >= '0' && ch <= '9')) sb.append(ch);
                }
            }
            return sb.length() > 0 ? sb.toString() : "FLT";
        }
        if (cfg.log && info.logSupported) return "LOG";
        return video ? "VID" : "IMG";
    }

    private Shot newShot(int orientation) {
        if (glActive && cfg.lut != null) {
            int[] lut = luts.get(cfg.lut, cfg.log && info.logSupported, cfg.lutPct);
            return new Shot(orientation, filePrefix(false), lut, lutVignette());
        }
        return new Shot(orientation, filePrefix(false), null, 0f);
    }

    /** Kalau kombinasi ukuran ditolak HP, coba ukuran yang lebih aman sebelum menyerah. */
    private void onSessionFailed(String why) {
        if (legacyStartPending) {
            failRecording();
            return;
        }
        if (failCount++ < 3 && info != null) {
            if (cfg.mode == MODE_VIDEO) {
                Size smaller = info.smallerVideo(cfg.videoSize);
                if (smaller != null) {
                    Config c = cfg.copy();
                    c.videoSize = smaller;
                    cfg = c;
                    releasePersistent();
                    final Size s = smaller;
                    main.post(() -> listener.onVideoSizeChanged(s));
                    createSession();
                    return;
                }
                if (!disablePersistent && persistentSurface != null) {
                    releasePersistent();
                    disablePersistent = true;
                    createSession();
                    return;
                }
            } else if (!safeJpeg) {
                safeJpeg = true;
                createSession();
                return;
            }
        }
        postError(why);
    }

    @TargetApi(23)
    private void ensurePersistentSurface() {
        Size vs = cfg.videoSize;
        if (vs == null) return;
        if (persistentSurface != null && vs.equals(persistentSize)) return;
        releasePersistent();
        Surface s = MediaCodec.createPersistentInputSurface();
        MediaRecorder dummy = new MediaRecorder();
        File tmp = new File(app.getCacheDir(), "logcam_probe.mp4");
        try {
            // Recorder "pancingan" supaya surface punya ukuran buffer yang benar sebelum dipakai kamera.
            dummy.setVideoSource(MediaRecorder.VideoSource.SURFACE);
            dummy.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
            dummy.setOutputFile(tmp.getAbsolutePath());
            dummy.setVideoEncoder(MediaRecorder.VideoEncoder.H264);
            dummy.setVideoSize(vs.getWidth(), vs.getHeight());
            dummy.setVideoFrameRate(cfg.fps);
            dummy.setVideoEncodingBitRate(bitrate(vs, cfg.fps));
            dummy.setInputSurface(s);
            dummy.prepare();
            persistentSurface = s;
            persistentSize = vs;
        } catch (IOException | RuntimeException e) {
            // Tidak didukung di HP ini -> pakai jalur lama (sesi dibuat ulang saat mulai rekam).
            s.release();
            persistentSurface = null;
            persistentSize = null;
            disablePersistent = true;
        } finally {
            dummy.release();
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
        }
    }

    private int templateForMode() {
        return cfg.mode == MODE_VIDEO ? CameraDevice.TEMPLATE_RECORD : CameraDevice.TEMPLATE_PREVIEW;
    }

    private boolean startRepeating() {
        if (session == null || device == null || info == null) return false;
        try {
            CaptureRequest.Builder b = device.createCaptureRequest(templateForMode());
            b.addTarget(repeatTarget);
            if (recording && recorderTarget != null) b.addTarget(recorderTarget);
            applyCommon(b);
            session.setRepeatingRequest(b.build(), previewCallback, handler);
            return true;
        } catch (CameraAccessException | IllegalStateException | IllegalArgumentException e) {
            postError("preview " + e.getClass().getSimpleName());
            return false;
        }
    }

    /** Pengaturan yang sama untuk preview, rekaman, dan foto. */
    private void applyCommon(CaptureRequest.Builder b) {
        b.set(CaptureRequest.CONTROL_MODE, CameraMetadata.CONTROL_MODE_AUTO);

        // Fokus
        int af;
        if (focusRect != null && info.afAuto) {
            af = CameraMetadata.CONTROL_AF_MODE_AUTO;
        } else if (cfg.mode == MODE_VIDEO && info.afContVideo) {
            af = CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_VIDEO;
        } else if (info.afContPicture) {
            af = CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_PICTURE;
        } else if (info.afContVideo) {
            af = CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_VIDEO;
        } else if (info.afAuto) {
            af = CameraMetadata.CONTROL_AF_MODE_AUTO;
        } else {
            af = CameraMetadata.CONTROL_AF_MODE_OFF;
        }
        b.set(CaptureRequest.CONTROL_AF_MODE, af);
        if (focusRect != null) {
            MeteringRectangle[] reg = new MeteringRectangle[]{focusRect};
            if (info.maxAfRegions > 0 && info.afAuto) b.set(CaptureRequest.CONTROL_AF_REGIONS, reg);
            if (info.maxAeRegions > 0) b.set(CaptureRequest.CONTROL_AE_REGIONS, reg);
        }

        // Eksposur (+ bias LOG)
        b.set(CaptureRequest.CONTROL_AE_MODE, CameraMetadata.CONTROL_AE_MODE_ON);
        if (info.evStep > 0f) b.set(CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION, effectiveEv());

        // Lampu (torch, tanpa precapture -> cepat dan stabil di semua HP)
        if (info.flash) {
            b.set(CaptureRequest.FLASH_MODE, cfg.torch ? CameraMetadata.FLASH_MODE_TORCH : CameraMetadata.FLASH_MODE_OFF);
        }

        // LOG: kurva tonemap di ISP
        if (cfg.log && info.logSupported && logCurve != null) {
            b.set(CaptureRequest.TONEMAP_MODE, CameraMetadata.TONEMAP_MODE_CONTRAST_CURVE);
            b.set(CaptureRequest.TONEMAP_CURVE, logCurve);
        }

        // LOG & LUT: matikan penajaman digital supaya gambar lembut sinematik dan enak di-grade
        if ((cfg.log || cfg.lut != null) && info.edgeOff) {
            b.set(CaptureRequest.EDGE_MODE, CameraMetadata.EDGE_MODE_OFF);
        }

        // Zoom
        float z = Math.max(info.zoomMin, Math.min(info.zoomMax, cfg.zoom));
        if (info.useZoomRatio) {
            if (Build.VERSION.SDK_INT >= 30) b.set(CaptureRequest.CONTROL_ZOOM_RATIO, z);
        } else if (z > 1.001f) {
            b.set(CaptureRequest.SCALER_CROP_REGION, cropFor(z));
        }

        // Stabilisasi: OIS (hardware, gratis) atau EIS (opsional, hanya video)
        boolean useEis = cfg.mode == MODE_VIDEO && cfg.eis && info.eis;
        if (info.eis) {
            b.set(CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE, useEis
                    ? CameraMetadata.CONTROL_VIDEO_STABILIZATION_MODE_ON
                    : CameraMetadata.CONTROL_VIDEO_STABILIZATION_MODE_OFF);
        }
        if (info.ois) {
            b.set(CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE, useEis
                    ? CameraMetadata.LENS_OPTICAL_STABILIZATION_MODE_OFF
                    : CameraMetadata.LENS_OPTICAL_STABILIZATION_MODE_ON);
        }

        // FPS tetap untuk video
        if (cfg.mode == MODE_VIDEO) {
            Range<Integer> r = info.rangeFor(cfg.fps);
            if (r != null) b.set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, r);
        }
    }

    private int effectiveEv() {
        int ev = cfg.ev;
        if (cfg.log && info.logSupported) ev += LogCurve.biasSteps(info.evStep);
        return Math.max(info.evMin, Math.min(info.evMax, ev));
    }

    private Rect cropFor(float z) {
        int aw = info.activeArray.width();
        int ah = info.activeArray.height();
        int cw = Math.round(aw / z);
        int ch = Math.round(ah / z);
        int l = (aw - cw) / 2;
        int t = (ah - ch) / 2;
        return new Rect(l, t, l + cw, t + ch);
    }

    /** Ubah titik ketuk di layar menjadi area metering di koordinat sensor. */
    private MeteringRectangle regionFor(float vx, float vy, int displayDeg) {
        int aw = info.activeArray.width();
        int ah = info.activeArray.height();
        Rect base = (info.useZoomRatio || cfg.zoom <= 1.001f) ? new Rect(0, 0, aw, ah) : cropFor(cfg.zoom);
        // Stream preview adalah potongan tengah dari base dengan rasio preview.
        float streamAspect = (float) previewSize.getWidth() / previewSize.getHeight();
        Rect vis = new Rect(base);
        if ((float) base.width() / base.height() > streamAspect) {
            int w = Math.round(base.height() * streamAspect);
            vis.left = base.left + (base.width() - w) / 2;
            vis.right = vis.left + w;
        } else {
            int h = Math.round(base.width() / streamAspect);
            vis.top = base.top + (base.height() - h) / 2;
            vis.bottom = vis.top + h;
        }
        float x = Math.max(0f, Math.min(1f, vx));
        float y = Math.max(0f, Math.min(1f, vy));
        if (info.front) x = 1f - x; // preview kamera depan dicerminkan
        int rot = info.front ? (info.sensorOrientation + displayDeg) % 360
                : (info.sensorOrientation - displayDeg + 360) % 360;
        float sx;
        float sy;
        switch (rot) {
            case 90:
                sx = y;
                sy = 1f - x;
                break;
            case 180:
                sx = 1f - x;
                sy = 1f - y;
                break;
            case 270:
                sx = 1f - y;
                sy = x;
                break;
            default:
                sx = x;
                sy = y;
                break;
        }
        int cx = vis.left + Math.round(sx * vis.width());
        int cy = vis.top + Math.round(sy * vis.height());
        int half = Math.max(32, Math.min(vis.width(), vis.height()) / 10);
        int l = clamp(cx - half, 0, aw - 2);
        int t = clamp(cy - half, 0, ah - 2);
        int r = clamp(cx + half, l + 1, aw - 1);
        int btm = clamp(cy + half, t + 1, ah - 1);
        return new MeteringRectangle(l, t, r - l, btm - t, MeteringRectangle.METERING_WEIGHT_MAX);
    }

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    private final CameraCaptureSession.CaptureCallback previewCallback = new CameraCaptureSession.CaptureCallback() {
        @Override
        public void onCaptureCompleted(CameraCaptureSession s, CaptureRequest r, TotalCaptureResult result) {
            Integer af = result.get(CaptureResult.CONTROL_AF_STATE);
            lastAfState = af == null ? -1 : af;
            if (focusArmed) {
                if (af != null && (af == CaptureResult.CONTROL_AF_STATE_FOCUSED_LOCKED
                        || af == CaptureResult.CONTROL_AF_STATE_NOT_FOCUSED_LOCKED)) {
                    focusArmed = false;
                    final boolean ok = af == CaptureResult.CONTROL_AF_STATE_FOCUSED_LOCKED;
                    main.post(() -> listener.onFocusDone(ok));
                } else if (SystemClock.uptimeMillis() > focusDeadline) {
                    focusArmed = false;
                    main.post(() -> listener.onFocusDone(false));
                }
            }
            if (waitingShot != null) {
                boolean scanning = af != null && af == CaptureResult.CONTROL_AF_STATE_PASSIVE_SCAN;
                if (!scanning || SystemClock.uptimeMillis() > waitingShotDeadline) {
                    Shot sh = waitingShot;
                    waitingShot = null;
                    captureStill(sh);
                }
            }
        }
    };

    // =========================================================================== foto

    private int jpegOrientation(int dev) {
        if (dev < 0) dev = 0;
        dev = ((dev + 45) / 90 * 90) % 360;
        int so = info.sensorOrientation;
        return info.front ? (so - dev + 360) % 360 : (so + dev) % 360;
    }

    private void captureStill(Shot sh) {
        if (session == null || jpegReader == null || device == null) return;
        try {
            CaptureRequest.Builder b = device.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE);
            b.addTarget(jpegReader.getSurface());
            applyCommon(b);
            b.set(CaptureRequest.JPEG_ORIENTATION, sh.orientation);
            b.set(CaptureRequest.JPEG_QUALITY, (byte) 95);
            // Foto ber-LUT diproses ulang; thumbnail EXIF lama (tanpa LUT) tidak dipakai.
            if (sh.lut != null) b.set(CaptureRequest.JPEG_THUMBNAIL_SIZE, new Size(0, 0));
            b.setTag(sh);
            shots.add(sh);
            session.capture(b.build(), stillCallback, handler);
            main.post(listener::onShutter);
        } catch (CameraAccessException | IllegalStateException | IllegalArgumentException e) {
            shots.remove(sh);
            main.post(listener::onPhotoFailed);
        }
    }

    private final CameraCaptureSession.CaptureCallback stillCallback = new CameraCaptureSession.CaptureCallback() {
        @Override
        public void onCaptureFailed(CameraCaptureSession s, CaptureRequest r, CaptureFailure f) {
            Object tag = r.getTag();
            if (tag instanceof Shot && shots.remove(tag)) main.post(listener::onPhotoFailed);
        }
    };

    private final ImageReader.OnImageAvailableListener jpegListener = this::onJpegAvailable;

    private void onJpegAvailable(ImageReader reader) {
        Image img;
        try {
            img = reader.acquireNextImage();
        } catch (RuntimeException e) {
            return;
        }
        if (img == null) return;
        final byte[] data;
        try {
            ByteBuffer buf = img.getPlanes()[0].getBuffer();
            data = new byte[buf.remaining()];
            buf.get(data);
        } catch (RuntimeException e) {
            img.close();
            return;
        }
        img.close();
        final Shot sh = shots.poll();
        final String prefix = sh != null ? sh.prefix : "IMG";
        runIo(() -> {
            try {
                final MediaSaver.Saved saved = saver.savePhoto(data, prefix,
                        sh != null ? sh.lut : null, sh != null ? sh.vignette : 0f);
                main.post(() -> listener.onPhotoSaved(saved));
            } catch (IOException | RuntimeException e) {
                main.post(listener::onPhotoFailed);
            }
        });
    }

    // =========================================================================== video

    private void startRecordingInternal(int deviceOrientation) {
        if (recorder != null || recording || legacyStartPending) return;
        if (session == null || info == null || cfg.mode != MODE_VIDEO || cfg.videoSize == null) {
            main.post(() -> listener.onRecordingStopped(null));
            return;
        }
        int hint = jpegOrientation(deviceOrientation);
        if (glActive) {
            startGlRecording(hint);
            return;
        }
        boolean useProfile = !profileBroken;
        // Percobaan ke-2 tanpa profil H.264 High kalau encoder HP menolaknya saat start.
        for (int pass = 0; pass < 2; pass++) {
            if (!newVideoTarget()) break;
            MediaRecorder r = prepareRecorder(hint, useProfile);
            if (r == null) {
                discardTarget();
                break;
            }
            recorder = r;
            if (persistentSurface == null) {
                // Android 5 / HP tanpa persistent surface: sesi dibuat ulang bersama surface recorder.
                try {
                    recorderTarget = r.getSurface();
                } catch (RuntimeException e) {
                    abortAttempt();
                    break;
                }
                recording = true;
                legacyStartPending = true;
                createSession(); // dilanjutkan di startLegacyRecorder()
                return;
            }
            // Android 6+: sesi sudah berisi surface encoder -> mulai rekam instan tanpa jeda preview.
            recorderTarget = persistentSurface;
            recording = true;
            if (!startRepeating()) {
                abortAttempt();
                break;
            }
            try {
                r.start();
                onRecStartedInternal();
                return;
            } catch (RuntimeException e) {
                boolean usedProfile = recorderUsedProfile;
                abortAttempt();
                if (!usedProfile) break;
                profileBroken = true;
                useProfile = false;
            }
        }
        main.post(() -> listener.onRecordingStopped(null));
    }

    /** Rekam dengan LUT: GPU menggambar frame ber-LUT ke surface MediaRecorder. */
    private void startGlRecording(int hint) {
        Size vs = cfg.videoSize;
        boolean useProfile = !profileBroken;
        for (int pass = 0; pass < 2; pass++) {
            if (!newVideoTarget()) break;
            MediaRecorder r = prepareRecorder(hint, useProfile);
            if (r == null) {
                discardTarget();
                break;
            }
            recorder = r;
            Surface rs;
            try {
                rs = r.getSurface();
            } catch (RuntimeException e) {
                releaseAttempt();
                break;
            }
            if (gl == null || !gl.attachEncoder(rs, vs.getWidth(), vs.getHeight())) {
                releaseAttempt();
                break;
            }
            try {
                r.start();
                recording = true;
                onRecStartedInternal();
                return;
            } catch (RuntimeException e) {
                boolean usedProfile = recorderUsedProfile;
                gl.detachEncoder();
                releaseAttempt();
                if (!usedProfile) break;
                profileBroken = true;
                useProfile = false;
            }
        }
        main.post(() -> listener.onRecordingStopped(null));
    }

    private boolean newVideoTarget() {
        try {
            videoTarget = saver.createVideo(filePrefix(true));
            return true;
        } catch (IOException | RuntimeException e) {
            videoTarget = null;
            return false;
        }
    }

    private void startLegacyRecorder() {
        legacyStartPending = false;
        if (recorder == null) return;
        try {
            recorder.start();
        } catch (RuntimeException e) {
            if (recorderUsedProfile) profileBroken = true;
            failRecording();
            return;
        }
        onRecStartedInternal();
    }

    private void onRecStartedInternal() {
        recStartedAt = SystemClock.elapsedRealtime();
        main.post(listener::onRecordingStarted);
    }

    /** Coba beberapa konfigurasi: (profil High + audio) -> (audio) -> (tanpa audio). */
    private MediaRecorder prepareRecorder(int hint, boolean useProfile) {
        boolean canProfile = useProfile && Build.VERSION.SDK_INT >= 26 && Encoders.highProfileLevel() > 0;
        List<boolean[]> attempts = new ArrayList<>();
        if (canProfile) attempts.add(new boolean[]{true, cfg.audio});
        attempts.add(new boolean[]{false, cfg.audio});
        if (cfg.audio) attempts.add(new boolean[]{false, false});
        for (boolean[] at : attempts) {
            MediaRecorder r = new MediaRecorder();
            try {
                setupRecorder(r, at[1], at[0], hint);
                r.prepare();
                recorderUsedProfile = at[0];
                if (canProfile && !at[0]) profileBroken = true;
                return r;
            } catch (IOException | RuntimeException e) {
                try {
                    r.reset();
                } catch (RuntimeException ignored) {
                }
                r.release();
            }
        }
        return null;
    }

    private void setupRecorder(final MediaRecorder r, boolean audio, boolean profile, int hint) throws IOException {
        Size vs = cfg.videoSize;
        if (audio) r.setAudioSource(MediaRecorder.AudioSource.CAMCORDER);
        r.setVideoSource(MediaRecorder.VideoSource.SURFACE);
        r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
        if (videoTarget.pfd != null) {
            r.setOutputFile(videoTarget.pfd.getFileDescriptor());
        } else {
            r.setOutputFile(videoTarget.path);
        }
        r.setVideoEncoder(MediaRecorder.VideoEncoder.H264);
        r.setVideoSize(vs.getWidth(), vs.getHeight());
        r.setVideoFrameRate(cfg.fps);
        r.setVideoEncodingBitRate(bitrate(vs, cfg.fps));
        if (profile && Build.VERSION.SDK_INT >= 26) {
            int lvl = Encoders.highProfileLevel();
            if (lvl > 0) r.setVideoEncodingProfileLevel(MediaCodecInfo.CodecProfileLevel.AVCProfileHigh, lvl);
        }
        if (audio) {
            int[] ap = audioParams();
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
            r.setAudioSamplingRate(ap[0]);
            r.setAudioChannels(ap[1]);
            r.setAudioEncodingBitRate(ap[2]);
        }
        r.setOrientationHint(hint);
        if (!glActive && persistentSurface != null && Build.VERSION.SDK_INT >= 23) {
            r.setInputSurface(persistentSurface);
        }
        r.setOnErrorListener((mr, what, extra) -> handler.post(() -> {
            if (recorder == mr) stopRecordingInternal(false);
        }));
    }

    /** Parameter audio dari profil camcorder bawaan HP (sudah teruji pabrikan). */
    private int[] audioParams() {
        try {
            int id = Integer.parseInt(info.id);
            if (CamcorderProfile.hasProfile(id, CamcorderProfile.QUALITY_HIGH)) {
                CamcorderProfile p = CamcorderProfile.get(id, CamcorderProfile.QUALITY_HIGH);
                if (p != null && p.audioCodec == MediaRecorder.AudioEncoder.AAC
                        && p.audioSampleRate >= 16000 && p.audioChannels > 0 && p.audioBitRate > 0) {
                    return new int[]{p.audioSampleRate, p.audioChannels, p.audioBitRate};
                }
            }
        } catch (RuntimeException ignored) {
        }
        return new int[]{48000, 1, 96000};
    }

    /** Bitrate H.264 cukup tinggi untuk grading LOG, tapi tidak berlebihan. */
    private static int bitrate(Size s, int fps) {
        long b = (long) (s.getWidth() * (long) s.getHeight() * fps * 0.28);
        b = Math.max(4_000_000L, Math.min(b, 60_000_000L));
        return Encoders.clampBitrate((int) b);
    }

    private void stopRecordingInternal(boolean closing) {
        if (recorder == null) {
            recording = false;
            legacyStartPending = false;
            recorderTarget = null;
            return;
        }
        final boolean glRec = glActive;
        final boolean legacyPath = !glRec && persistentSurface == null;
        final MediaRecorder r = recorder;
        boolean started = recording && !legacyStartPending;
        recorder = null;
        recording = false;
        legacyStartPending = false;
        recorderTarget = null;
        if (glRec) {
            if (gl != null) gl.detachEncoder(); // GPU berhenti mengirim frame ke encoder
        } else if (!closing && session != null) {
            if (legacyPath) {
                try {
                    session.stopRepeating();
                } catch (CameraAccessException | IllegalStateException ignored) {
                }
            } else {
                startRepeating(); // preview saja, berhenti mengirim frame ke encoder
            }
        }
        boolean ok = false;
        if (started) {
            try {
                r.stop();
                ok = true;
            } catch (RuntimeException e) {
                ok = false;
            }
        }
        try {
            r.reset();
        } catch (RuntimeException ignored) {
        }
        r.release();

        final MediaSaver.VideoTarget t = videoTarget;
        videoTarget = null;
        final boolean fileOk = ok;
        if (t != null) {
            runIo(() -> {
                final MediaSaver.Saved saved = saver.finishVideo(t, fileOk);
                main.post(() -> listener.onRecordingStopped(saved));
            });
        } else {
            main.post(() -> listener.onRecordingStopped(null));
        }
        if (!closing && legacyPath && device != null) createSession();
    }

    /** Rekaman gagal setelah sesi disiapkan: bersihkan dan kabari UI. */
    private void failRecording() {
        boolean legacyPath = persistentSurface == null;
        releaseAttempt();
        if (legacyPath) {
            createSession();
        } else {
            startRepeating();
        }
        main.post(() -> listener.onRecordingStopped(null));
    }

    /** Batalkan percobaan rekam yang belum berjalan (tanpa mengabari UI). */
    private void abortAttempt() {
        releaseAttempt();
        startRepeating();
    }

    private void releaseAttempt() {
        recording = false;
        legacyStartPending = false;
        recorderTarget = null;
        if (recorder != null) {
            try {
                recorder.reset();
            } catch (RuntimeException ignored) {
            }
            recorder.release();
            recorder = null;
        }
        discardTarget();
    }

    private void discardTarget() {
        final MediaSaver.VideoTarget t = videoTarget;
        videoTarget = null;
        if (t != null) runIo(() -> saver.finishVideo(t, false));
    }

    // =========================================================================== util

    private void runIo(Runnable r) {
        try {
            io.execute(r);
        } catch (RejectedExecutionException ignored) {
        }
    }

    private void postError(final String why) {
        main.post(() -> listener.onError(why));
    }

    private static String errorText(int e) {
        switch (e) {
            case CameraDevice.StateCallback.ERROR_CAMERA_IN_USE:
                return "sedang dipakai aplikasi lain";
            case CameraDevice.StateCallback.ERROR_MAX_CAMERAS_IN_USE:
                return "terlalu banyak kamera aktif";
            case CameraDevice.StateCallback.ERROR_CAMERA_DISABLED:
                return "dinonaktifkan oleh perangkat";
            case CameraDevice.StateCallback.ERROR_CAMERA_DEVICE:
                return "kesalahan hardware kamera";
            case CameraDevice.StateCallback.ERROR_CAMERA_SERVICE:
                return "layanan kamera bermasalah";
            default:
                return "kode " + e;
        }
    }
}
