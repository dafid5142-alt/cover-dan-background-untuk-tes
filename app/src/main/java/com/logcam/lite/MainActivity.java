package com.logcam.lite;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Insets;
import android.graphics.Point;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.net.Uri;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.StatFs;
import android.os.SystemClock;
import android.provider.MediaStore;
import android.provider.Settings;
import android.util.Size;
import android.view.GestureDetector;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.OrientationEventListener;
import android.view.ScaleGestureDetector;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ImageView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class MainActivity extends Activity implements SurfaceHolder.Callback, CameraEngine.Listener {

    private static final int REQ_PERMS = 7;
    /** Kamera otomatis dijeda kalau tidak disentuh selama ini (hemat baterai & suhu). */
    private static final long IDLE_MS = 120_000L;
    private static final int COLOR_ACCENT = 0xFFFFB300;
    private static final int COLOR_DIM = 0xB3FFFFFF;

    // --- view ---
    private View root;
    private AspectFrame previewFrame;
    private SurfaceView preview;
    private OverlayView overlay;
    private View shutterFlash;
    private View topPanel;
    private View bottomPanel;
    private View evPanel;
    private View modeRow;
    private ImageButton btnTorch;
    private ImageButton btnGrid;
    private ImageButton btnSwitch;
    private ImageView btnGallery;
    private TextView chipRes;
    private TextView chipFps;
    private TextView chipStab;
    private TextView chipLog;
    private TextView chipLut;
    private View lutPanel;
    private LinearLayout lutList;
    private View lutStrengthRow;
    private SeekBar lutBar;
    private TextView lutPctText;
    private TextView chipZoom;
    private TextView chipEv;
    private TextView txtTemp;
    private TextView txtRec;
    private TextView modePhoto;
    private TextView modeVideo;
    private TextView txtMessage;
    private SeekBar evBar;
    private ShutterButton shutter;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private SharedPreferences sp;
    private CameraEngine engine;
    private CamInfo backCam;
    private CamInfo frontCam;
    private CamInfo cur;
    private boolean camsLoaded;

    // --- pengaturan (disimpan) ---
    private int mode = CameraEngine.MODE_PHOTO;
    private boolean useFront;
    private boolean log = true;
    private boolean grid;
    private boolean eis;
    private Size videoSize;
    private int fps = 30;

    // --- pengaturan sesaat ---
    private boolean torch;
    private int ev;
    private float zoom = 1f;

    // --- status ---
    private boolean resumed;
    private boolean surfaceOk;
    private int surfW;
    private int surfH;
    private Size fixedSize;
    private String startedKey;
    private boolean ready;
    private boolean recording;
    private boolean recPending;
    private int pendingPhotos;
    private boolean idlePaused;
    private boolean errorShown;
    private boolean lutDisabled;
    private String lutId;
    private LutStore lutStore;
    private final java.util.HashMap<String, Integer> lutPcts = new java.util.HashMap<>();
    private String lutName;
    private static final int REQ_IMPORT = 9;
    private boolean askedPerms;
    private boolean permDeniedForever;
    private boolean scaling;
    private boolean warnedHot;
    private boolean noAudioWarned;
    private int deviceOrientation;
    private long recStart;
    private int thermalStatus;
    private Object thermalListener;
    private Uri lastUri;
    private String lastMime;
    private Toast toast;
    private OrientationEventListener orientationListener;
    private ScaleGestureDetector scaleDetector;
    private GestureDetector gestureDetector;

    // =========================================================================== lifecycle

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        setContentView(R.layout.activity_main);
        bindViews();
        setupWindow();

        sp = getSharedPreferences("logcam", MODE_PRIVATE);
        loadPrefs();
        handleIntent(getIntent());

        lutStore = new LutStore(this);
        if (lutId != null && !lutStore.exists(lutId)) lutId = null;
        engine = new CameraEngine(this, lutStore, this);
        warmUpLut();
        preview.getHolder().addCallback(this);
        setupControls();
        setupGestures();

        orientationListener = new OrientationEventListener(this) {
            @Override
            public void onOrientationChanged(int o) {
                if (o == ORIENTATION_UNKNOWN) return;
                int rounded = ((o + 45) / 90 * 90) % 360;
                if (rounded == deviceOrientation) return;
                int diff = Math.abs(o - deviceOrientation);
                diff = Math.min(diff, 360 - diff);
                if (diff < 55) return; // histeresis supaya tidak bolak-balik
                deviceOrientation = rounded;
                rotateIcons();
            }
        };

        overlay.setGrid(grid);
        updateAllUi();
        loadLastThumb();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        int before = mode;
        handleIntent(intent);
        if (before != mode && !recording) {
            int target = mode;
            mode = before;
            setMode(target);
        }
    }

    private void handleIntent(Intent i) {
        if (i == null || i.getAction() == null) return;
        if (MediaStore.INTENT_ACTION_VIDEO_CAMERA.equals(i.getAction())) mode = CameraEngine.MODE_VIDEO;
        else if (MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA.equals(i.getAction())) mode = CameraEngine.MODE_PHOTO;
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        hideStatusBar();
        if (orientationListener.canDetectOrientation()) orientationListener.enable();
        registerThermal();
        ui.removeCallbacks(tempTick);
        ui.post(tempTick);

        if (!hasPerm(Manifest.permission.CAMERA)) {
            if (!askedPerms) {
                askedPerms = true;
                requestPerms();
            } else {
                showPermissionMessage();
            }
            return;
        }
        if (idlePaused) {
            idlePaused = false;
            hideMessage();
        }
        bumpIdle();
        tryStart();
    }

    @Override
    protected void onPause() {
        resumed = false;
        ui.removeCallbacks(idleTick);
        ui.removeCallbacks(tempTick);
        ui.removeCallbacks(forceStart);
        ui.removeCallbacks(autoFocusReset);
        ui.removeCallbacks(evHide);
        orientationListener.disable();
        unregisterThermal();
        ready = false;
        startedKey = null;
        engine.closeSync(); // kamera dilepas penuh saat aplikasi tidak terlihat -> tidak ada panas di latar
        if (recording || recPending) {
            recording = false;
            recPending = false;
            ui.removeCallbacks(recTick);
            applyRecordingUi();
        }
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        engine.release();
        super.onDestroy();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) hideStatusBar();
    }

    // =========================================================================== window & insets

    private void bindViews() {
        root = findViewById(R.id.root);
        previewFrame = (AspectFrame) findViewById(R.id.preview_frame);
        preview = (SurfaceView) findViewById(R.id.preview);
        overlay = (OverlayView) findViewById(R.id.overlay);
        shutterFlash = findViewById(R.id.shutter_flash);
        topPanel = findViewById(R.id.top_panel);
        bottomPanel = findViewById(R.id.bottom_panel);
        evPanel = findViewById(R.id.ev_panel);
        modeRow = findViewById(R.id.mode_row);
        btnTorch = (ImageButton) findViewById(R.id.btn_torch);
        btnGrid = (ImageButton) findViewById(R.id.btn_grid);
        btnSwitch = (ImageButton) findViewById(R.id.btn_switch);
        btnGallery = (ImageView) findViewById(R.id.btn_gallery);
        chipRes = (TextView) findViewById(R.id.chip_res);
        chipFps = (TextView) findViewById(R.id.chip_fps);
        chipStab = (TextView) findViewById(R.id.chip_stab);
        chipLut = (TextView) findViewById(R.id.chip_lut);
        lutPanel = findViewById(R.id.lut_panel);
        lutList = (LinearLayout) findViewById(R.id.lut_list);
        lutStrengthRow = findViewById(R.id.lut_strength_row);
        lutBar = (SeekBar) findViewById(R.id.lut_bar);
        lutPctText = (TextView) findViewById(R.id.lut_pct);
        chipLog = (TextView) findViewById(R.id.chip_log);
        chipZoom = (TextView) findViewById(R.id.chip_zoom);
        chipEv = (TextView) findViewById(R.id.chip_ev);
        txtTemp = (TextView) findViewById(R.id.txt_temp);
        txtRec = (TextView) findViewById(R.id.txt_rec);
        modePhoto = (TextView) findViewById(R.id.mode_photo);
        modeVideo = (TextView) findViewById(R.id.mode_video);
        txtMessage = (TextView) findViewById(R.id.txt_message);
        evBar = (SeekBar) findViewById(R.id.ev_bar);
        shutter = (ShutterButton) findViewById(R.id.shutter);
        btnGallery.setClipToOutline(true);
    }

    private void setupWindow() {
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            applyInsets(insets);
            return insets;
        });
    }

    private void applyInsets(WindowInsets in) {
        int top;
        int bottom;
        int left;
        int right;
        if (Build.VERSION.SDK_INT >= 30) {
            Insets i = in.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            top = i.top;
            bottom = i.bottom;
            left = i.left;
            right = i.right;
        } else {
            top = in.getSystemWindowInsetTop();
            bottom = in.getSystemWindowInsetBottom();
            left = in.getSystemWindowInsetLeft();
            right = in.getSystemWindowInsetRight();
            if (Build.VERSION.SDK_INT >= 28 && in.getDisplayCutout() != null) {
                top = Math.max(top, in.getDisplayCutout().getSafeInsetTop());
            }
        }
        topPanel.setPadding(left, top, right, 0);
        bottomPanel.setPadding(left, 0, right, bottom + dp(10));
    }

    private void hideStatusBar() {
        if (Build.VERSION.SDK_INT >= 30) {
            WindowInsetsController c = getWindow().getInsetsController();
            if (c != null) {
                c.hide(WindowInsets.Type.statusBars());
                c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            }
        }
    }

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private int displayDegrees() {
        return getWindowManager().getDefaultDisplay().getRotation() * 90;
    }

    // =========================================================================== kontrol

    private void setupControls() {
        shutter.setOnClickListener(v -> onShutterPressed());
        btnSwitch.setOnClickListener(v -> switchCamera());
        btnGallery.setOnClickListener(v -> openGallery());
        btnTorch.setOnClickListener(v -> {
            if (cur == null || !cur.flash) return;
            torch = !torch;
            updateTorchUi();
            pushUpdate();
        });
        btnGrid.setOnClickListener(v -> {
            grid = !grid;
            overlay.setGrid(grid);
            updateGridUi();
            savePrefs();
        });
        chipLog.setOnClickListener(v -> toggleLog());
        chipLut.setOnClickListener(v -> toggleLutPanel());
        chipZoom.setOnClickListener(v -> cycleZoom());
        chipEv.setOnClickListener(v -> toggleEvPanel());
        chipRes.setOnClickListener(v -> cycleResolution());
        chipFps.setOnClickListener(v -> cycleFps());
        chipStab.setOnClickListener(v -> toggleStab());
        modePhoto.setOnClickListener(v -> setMode(CameraEngine.MODE_PHOTO));
        modeVideo.setOnClickListener(v -> setMode(CameraEngine.MODE_VIDEO));
        txtMessage.setOnClickListener(v -> onMessageTap());
        chipEv.setOnLongClickListener(v -> {
            setEv(0);
            return true;
        });

        lutBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar s, int progress, boolean fromUser) {
                if (!fromUser || lutId == null) return;
                setLutPct(progress * 5, false);
            }

            @Override
            public void onStartTrackingTouch(SeekBar s) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar s) {
                if (lutId != null) setLutPct(s.getProgress() * 5, true);
            }
        });

        evBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar s, int progress, boolean fromUser) {
                if (!fromUser || cur == null) return;
                setEv(progress + cur.evMin);
            }

            @Override
            public void onStartTrackingTouch(SeekBar s) {
                ui.removeCallbacks(evHide);
            }

            @Override
            public void onStopTrackingTouch(SeekBar s) {
                ui.removeCallbacks(evHide);
                ui.postDelayed(evHide, 4000);
            }
        });
    }

    private void setupGestures() {
        scaleDetector = new ScaleGestureDetector(this, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override
            public boolean onScaleBegin(ScaleGestureDetector d) {
                scaling = true;
                return true;
            }

            @Override
            public boolean onScale(ScaleGestureDetector d) {
                if (cur == null || !ready) return true;
                float z = Math.max(cur.zoomMin, Math.min(cur.zoomMax, zoom * d.getScaleFactor()));
                if (Math.abs(z - zoom) > 0.004f) {
                    zoom = z;
                    updateZoomUi();
                    pushUpdate();
                }
                return true;
            }
        });
        gestureDetector = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onDown(MotionEvent e) {
                return true;
            }

            @Override
            public boolean onSingleTapUp(MotionEvent e) {
                if (idlePaused || errorShown) {
                    onMessageTap(); // ketuk di mana saja untuk lanjut / coba lagi
                } else if (!scaling) {
                    tapToFocus(e.getX(), e.getY());
                }
                return true;
            }

            @Override
            public void onLongPress(MotionEvent e) {
                if (scaling || !ready) return;
                overlay.hideFocus();
                engine.resetFocus();
                toast(R.string.t_focus_auto);
            }
        });
        previewFrame.setOnTouchListener((v, me) -> {
            if (me.getActionMasked() == MotionEvent.ACTION_DOWN) scaling = false;
            scaleDetector.onTouchEvent(me);
            gestureDetector.onTouchEvent(me);
            return true;
        });
    }

    private void tapToFocus(float x, float y) {
        if (!ready || cur == null) return;
        int w = previewFrame.getWidth();
        int h = previewFrame.getHeight();
        if (w <= 0 || h <= 0) return;
        overlay.showFocus(x, y);
        engine.focusAt(x / w, y / h, displayDegrees());
        ui.removeCallbacks(autoFocusReset);
        if (mode == CameraEngine.MODE_PHOTO) ui.postDelayed(autoFocusReset, 6000);
    }

    /** Pengaman: kalau hasil foto tidak pernah datang, jangan kunci UI selamanya. */
    private final Runnable photoTimeout = () -> pendingPhotos = 0;

    private final Runnable autoFocusReset = () -> {
        if (ready) engine.resetFocus();
    };

    private void onShutterPressed() {
        if (!ready || cur == null) return;
        if (mode == CameraEngine.MODE_PHOTO) {
            if (pendingPhotos >= 2) return;
            pendingPhotos++;
            ui.removeCallbacks(photoTimeout);
            ui.postDelayed(photoTimeout, 15000);
            engine.takePhoto(deviceOrientation);
            shutter.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
        } else if (recording) {
            engine.stopRecording();
            shutter.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
        } else if (!recPending) {
            if (lowStorage()) {
                toast(R.string.t_storage_low);
                return;
            }
            if (thermalStatus >= PowerManager.THERMAL_STATUS_CRITICAL) {
                toast(R.string.t_too_hot);
                return;
            }
            if (!hasPerm(Manifest.permission.RECORD_AUDIO) && !noAudioWarned) {
                noAudioWarned = true;
                toast(R.string.t_no_audio);
            }
            recPending = true;
            warnedHot = false;
            applyRecordingUi();
            engine.startRecording(deviceOrientation);
            shutter.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
        }
    }

    private void setMode(int m) {
        if (m == mode) return;
        if (recording || recPending) {
            toast(R.string.t_stop_first);
            return;
        }
        if (pendingPhotos > 0) return;
        mode = m;
        savePrefs();
        hideEvPanel();
        updateAllUi();
        restartCamera();
    }

    private void switchCamera() {
        if (recording || recPending || pendingPhotos > 0 || backCam == null || frontCam == null) return;
        useFront = !useFront;
        cur = useFront ? frontCam : backCam;
        zoom = 1f;
        ev = 0;
        torch = false;
        validateSettings();
        savePrefs();
        hideEvPanel();
        overlay.hideFocus();
        updateAllUi();
        restartCamera();
    }

    private void toggleLog() {
        if (cur == null) return;
        if (!cur.logSupported) {
            toast(R.string.t_log_unsupported);
            return;
        }
        if (recording || recPending) {
            toast(R.string.t_stop_first);
            return;
        }
        log = !log;
        savePrefs();
        updateLogUi();
        pushUpdate();
        toast(log ? R.string.t_log_on : R.string.t_log_off);
    }

    private void cycleZoom() {
        if (cur == null) return;
        List<Float> stops = new ArrayList<>();
        if (cur.zoomMin < 0.95f) stops.add(cur.zoomMin);
        stops.add(1f);
        if (cur.zoomMax >= 2f) stops.add(2f);
        else if (cur.zoomMax > 1.05f) stops.add(cur.zoomMax);
        int idx = -1;
        for (int i = 0; i < stops.size(); i++) {
            if (Math.abs(stops.get(i) - zoom) < 0.05f) idx = i;
        }
        // Zoom bebas (hasil cubit) -> kembali ke 1x dulu.
        float next = idx < 0 ? 1f : stops.get((idx + 1) % stops.size());
        zoom = next;
        updateZoomUi();
        pushUpdate();
    }

    private void toggleEvPanel() {
        if (cur == null || cur.evStep <= 0f) return;
        if (evPanel.getVisibility() == View.VISIBLE) {
            hideEvPanel();
            return;
        }
        lutPanel.setVisibility(View.GONE);
        evBar.setMax(cur.evMax - cur.evMin);
        evBar.setProgress(ev - cur.evMin);
        evPanel.setVisibility(View.VISIBLE);
        ui.removeCallbacks(evHide);
        ui.postDelayed(evHide, 4000);
    }

    private final Runnable evHide = this::hideEvPanel;

    private void hideEvPanel() {
        ui.removeCallbacks(evHide);
        evPanel.setVisibility(View.GONE);
    }

    private void setEv(int steps) {
        if (cur == null) return;
        int v = Math.max(cur.evMin, Math.min(cur.evMax, steps));
        if (v == ev) {
            updateEvUi();
            return;
        }
        ev = v;
        if (evPanel.getVisibility() == View.VISIBLE) evBar.setProgress(ev - cur.evMin);
        updateEvUi();
        pushUpdate();
    }

    private void cycleResolution() {
        if (cur == null || recording || recPending || cur.videoSizes.size() < 2) return;
        int i = cur.videoSizes.indexOf(videoSize);
        videoSize = cur.videoSizes.get((i + 1) % cur.videoSizes.size());
        validateFps();
        savePrefs();
        updateAllUi();
        restartCamera();
    }

    private void cycleFps() {
        if (cur == null || recording || recPending || videoSize == null) return;
        List<Integer> opts = fpsOptions();
        if (opts.size() < 2) {
            updateVideoChips();
            return;
        }
        int i = opts.indexOf(fps);
        fps = opts.get((i + 1) % opts.size());
        savePrefs();
        updateVideoChips();
        pushUpdate();
    }

    private void toggleStab() {
        if (cur == null || !cur.eis || recording || recPending) return;
        eis = !eis;
        savePrefs();
        updateVideoChips();
        toast(eis ? R.string.t_stab_on : R.string.t_stab_off);
        restartCamera(); // EIS butuh sesi baru supaya benar-benar diterapkan
    }

    // =========================================================================== start kamera

    private void restartCamera() {
        ready = false;
        startedKey = null;
        overlay.hideFocus();
        engine.stopPreview();
        tryStart();
    }

    private void tryStart() {
        if (!resumed || idlePaused || !hasPerm(Manifest.permission.CAMERA)) return;
        if (!camsLoaded) loadCameras();
        if (cur == null) {
            showMessage(getString(R.string.msg_no_camera));
            return;
        }
        if (errorShown) hideMessage();
        Size p = previewSizeFor(mode);
        boolean swap = ((cur.sensorOrientation + displayDegrees()) % 180) != 0;
        Size view = swap ? new Size(p.getHeight(), p.getWidth()) : p;
        previewFrame.setAspect(view.getWidth(), view.getHeight());
        // Tanpa LUT: kamera menulis langsung ke surface (diputar sistem) -> ukuran = stream kamera.
        // Dengan LUT: GPU menggambar gambar yang sudah tegak -> ukuran = orientasi layar.
        Size want = useGl() ? view : p;
        if (!want.equals(fixedSize)) {
            fixedSize = want;
            preview.getHolder().setFixedSize(want.getWidth(), want.getHeight());
        }
        if (!surfaceOk) return; // tunggu surfaceChanged
        if (surfW != want.getWidth() || surfH != want.getHeight()) {
            // Ukuran surface belum berubah; tunggu surfaceChanged (dengan batas waktu cadangan).
            ui.removeCallbacks(forceStart);
            ui.postDelayed(forceStart, 800);
            return;
        }
        startEngine(p);
    }

    private final Runnable forceStart = () -> {
        if (resumed && surfaceOk && !idlePaused && fixedSize != null && cur != null) startEngine(previewSizeFor(mode));
    };

    private boolean useGl() {
        return lutId != null && !lutDisabled;
    }

    private String engineKey(Size p) {
        return cur.id + "|" + mode + "|" + p + "|" + videoSize + "|" + eis + "|" + useGl();
    }

    private void startEngine(Size p) {
        ui.removeCallbacks(forceStart);
        String key = engineKey(p);
        if (key.equals(startedKey)) return;
        startedKey = key;
        ready = false;
        engine.configure(cur, buildConfig(), preview.getHolder().getSurface(), p);
    }

    private CameraEngine.Config buildConfig() {
        CameraEngine.Config c = new CameraEngine.Config();
        c.mode = mode;
        c.log = log && cur.logSupported;
        c.torch = torch && cur.flash;
        c.eis = eis && cur.eis && mode == CameraEngine.MODE_VIDEO;
        c.audio = hasPerm(Manifest.permission.RECORD_AUDIO);
        c.ev = ev;
        c.zoom = zoom;
        c.videoSize = videoSize;
        c.fps = fps;
        c.lut = useGl() ? lutId : null;
        c.lutPct = lutId != null ? lutPct(lutId) : 100;
        c.displayDeg = displayDegrees();
        return c;
    }

    private void pushUpdate() {
        if (cur != null && ready) engine.update(buildConfig());
    }

    private Size previewSizeFor(int forMode) {
        Point screen = new Point();
        getWindowManager().getDefaultDisplay().getRealSize(screen);
        int longSide = Math.max(screen.x, screen.y);
        int shortSide = Math.min(screen.x, screen.y);
        // Preview tidak perlu lebih besar dari layar / 1080p -> beban ISP & memori lebih kecil.
        int maxW = Math.min(1920, Math.max(640, longSide));
        int maxH = Math.min(1080, Math.max(480, shortSide));
        Size ref = forMode == CameraEngine.MODE_VIDEO && videoSize != null ? videoSize : cur.jpegSize;
        float aspect = (float) ref.getWidth() / ref.getHeight();
        return cur.choosePreview(aspect, maxW, maxH);
    }

    private void loadCameras() {
        camsLoaded = true;
        CameraManager cm = (CameraManager) getSystemService(CAMERA_SERVICE);
        try {
            for (String id : cm.getCameraIdList()) {
                try {
                    CameraCharacteristics c = cm.getCameraCharacteristics(id);
                    CamInfo ci = new CamInfo(id, c);
                    if (ci.front) {
                        if (frontCam == null) frontCam = ci;
                    } else if (backCam == null) {
                        backCam = ci;
                    }
                } catch (CameraAccessException | RuntimeException ignored) {
                }
            }
        } catch (CameraAccessException | RuntimeException ignored) {
        }
        if (backCam == null && frontCam == null) {
            cur = null;
            return;
        }
        if (useFront && frontCam != null) cur = frontCam;
        else cur = backCam != null ? backCam : frontCam;
        useFront = cur == frontCam;
        validateSettings();
        updateAllUi();
    }

    private void validateSettings() {
        if (cur == null) return;
        if (videoSize == null || !cur.videoSizes.contains(videoSize)) videoSize = cur.defaultVideo();
        validateFps();
        ev = Math.max(cur.evMin, Math.min(cur.evMax, ev));
        zoom = Math.max(cur.zoomMin, Math.min(cur.zoomMax, zoom));
        if (!cur.flash) torch = false;
    }

    private void validateFps() {
        List<Integer> opts = fpsOptions();
        if (!opts.contains(fps)) fps = opts.contains(30) ? 30 : opts.get(0);
    }

    /** Pilihan FPS; dengan LUT di atas 1080p dibatasi 30 fps supaya GPU tidak panas. */
    private List<Integer> fpsOptions() {
        List<Integer> opts = new ArrayList<>(cur.fpsOptions(videoSize, previewSizeFor(CameraEngine.MODE_VIDEO)));
        if (useGl() && videoSize != null && videoSize.getWidth() > 1920) {
            for (int i = opts.size() - 1; i >= 0; i--) {
                if (opts.get(i) > 30) opts.remove(i);
            }
            if (opts.isEmpty()) opts.add(30);
        }
        return opts;
    }

    // =========================================================================== callback engine

    @Override
    public void onReady(CamInfo info) {
        if (!resumed || info != cur) return;
        ready = true;
        errorShown = false;
        hideMessage();
        updateAllUi();
        engine.update(buildConfig()); // terapkan perubahan yang terjadi selama kamera disiapkan
        showFirstHints();
    }

    /** Penjelasan singkat sekali saja, supaya warna datar LOG tidak dikira error. */
    private void showFirstHints() {
        if (cur.logSupported) {
            if (log && !sp.getBoolean("hint_log", false)) {
                sp.edit().putBoolean("hint_log", true).apply();
                toast(R.string.t_log_on);
            }
        } else if (!sp.getBoolean("hint_nolog_" + cur.id, false)) {
            sp.edit().putBoolean("hint_nolog_" + cur.id, true).apply();
            toast(R.string.t_log_unsupported);
        }
    }

    @Override
    public void onError(String reason) {
        ready = false;
        startedKey = null;
        if (!resumed || idlePaused) return;
        errorShown = true;
        showMessage(getString(R.string.msg_camera_error, reason));
    }

    @Override
    public void onFocusDone(boolean ok) {
        overlay.focusResult(ok);
    }

    @Override
    public void onShutter() {
        shutterFlash.animate().cancel();
        shutterFlash.setAlpha(0.8f);
        shutterFlash.animate().alpha(0f).setDuration(160).start();
    }

    @Override
    public void onPhotoSaved(MediaSaver.Saved saved) {
        pendingPhotos = Math.max(0, pendingPhotos - 1);
        setLast(saved);
        if (saved.lutFailed) toast(R.string.t_lut_photo_failed);
    }

    @Override
    public void onPhotoFailed() {
        pendingPhotos = Math.max(0, pendingPhotos - 1);
        toast(R.string.t_photo_failed);
    }

    @Override
    public void onRecordingStarted() {
        recPending = false;
        recording = true;
        recStart = SystemClock.elapsedRealtime();
        applyRecordingUi();
        ui.removeCallbacks(recTick);
        ui.post(recTick);
        ui.removeCallbacks(idleTick);
    }

    @Override
    public void onRecordingStopped(MediaSaver.Saved saved) {
        boolean wasActive = recording || recPending;
        recording = false;
        recPending = false;
        ui.removeCallbacks(recTick);
        applyRecordingUi();
        if (saved != null) setLast(saved);
        else if (wasActive) toast(R.string.t_video_failed);
        bumpIdle();
    }

    @Override
    public void onVideoSizeChanged(Size size) {
        videoSize = size;
        validateFps();
        savePrefs();
        if (fixedSize != null && cur != null) {
            startedKey = engineKey(previewSizeFor(mode));
        }
        updateVideoChips();
    }

    // =========================================================================== UI

    private void updateAllUi() {
        boolean video = mode == CameraEngine.MODE_VIDEO;
        modePhoto.setTextColor(video ? COLOR_DIM : COLOR_ACCENT);
        modeVideo.setTextColor(video ? COLOR_ACCENT : COLOR_DIM);
        shutter.setState(video, recording);
        btnSwitch.setVisibility(backCam != null && frontCam != null ? View.VISIBLE : View.INVISIBLE);
        updateTorchUi();
        updateGridUi();
        updateLogUi();
        updateLutUi();
        updateZoomUi();
        updateEvUi();
        updateVideoChips();
        applyRecordingUi();
    }

    private void updateTorchUi() {
        boolean has = cur != null && cur.flash;
        btnTorch.setVisibility(has ? View.VISIBLE : View.GONE);
        btnTorch.setImageResource(torch && has ? R.drawable.ic_torch_on : R.drawable.ic_torch_off);
    }

    private void updateGridUi() {
        btnGrid.setAlpha(grid ? 1f : 0.45f);
    }

    private void updateLogUi() {
        boolean supported = cur != null && cur.logSupported;
        boolean on = supported && log;
        chipLog.setBackgroundResource(on ? R.drawable.bg_chip_on : R.drawable.bg_chip);
        chipLog.setTextColor(on ? 0xFF000000 : 0xFFFFFFFF);
        chipLog.setAlpha(supported ? 1f : 0.4f);
    }

    private void updateZoomUi() {
        boolean can = cur != null && cur.zoomMax > cur.zoomMin * 1.05f;
        chipZoom.setVisibility(can ? View.VISIBLE : View.GONE);
        chipZoom.setText(String.format(Locale.US, "%.1fx", zoom));
    }

    private void updateEvUi() {
        boolean can = cur != null && cur.evStep > 0f;
        chipEv.setVisibility(can ? View.VISIBLE : View.GONE);
        if (!can) return;
        float evValue = ev * cur.evStep;
        chipEv.setText(Math.abs(evValue) < 0.05f ? "EV ±0" : String.format(Locale.US, "EV %+.1f", evValue));
        chipEv.setBackgroundResource(Math.abs(evValue) < 0.05f ? R.drawable.bg_chip : R.drawable.bg_chip_on);
        chipEv.setTextColor(Math.abs(evValue) < 0.05f ? 0xFFFFFFFF : 0xFF000000);
    }

    private void updateVideoChips() {
        boolean video = mode == CameraEngine.MODE_VIDEO && cur != null;
        chipRes.setVisibility(video ? View.VISIBLE : View.GONE);
        chipFps.setVisibility(video ? View.VISIBLE : View.GONE);
        chipStab.setVisibility(video && cur.eis ? View.VISIBLE : View.GONE);
        if (!video) return;
        chipRes.setText(resLabel(videoSize));
        chipFps.setText(fps + "fps");
        boolean stabOn = eis && cur.eis;
        chipStab.setBackgroundResource(stabOn ? R.drawable.bg_chip_on : R.drawable.bg_chip);
        chipStab.setTextColor(stabOn ? 0xFF000000 : 0xFFFFFFFF);
    }

    private static String resLabel(Size s) {
        if (s == null) return "-";
        if (s.getWidth() >= 3840) return "4K";
        return s.getHeight() + "p";
    }

    private void applyRecordingUi() {
        boolean busy = recording || recPending;
        boolean video = mode == CameraEngine.MODE_VIDEO;
        shutter.setState(video, busy);
        modeRow.setVisibility(busy ? View.INVISIBLE : View.VISIBLE);
        float a = busy ? 0.35f : 1f;
        btnSwitch.setEnabled(!busy);
        btnSwitch.setAlpha(a);
        btnGallery.setEnabled(!busy);
        btnGallery.setAlpha(a);
        chipRes.setEnabled(!busy);
        chipRes.setAlpha(a);
        chipFps.setEnabled(!busy);
        chipFps.setAlpha(a);
        chipStab.setEnabled(!busy);
        chipStab.setAlpha(a);
        if (busy) {
            chipLog.setAlpha(0.6f);
            chipLut.setAlpha(0.6f);
            lutPanel.setVisibility(View.GONE);
        } else {
            updateLogUi();
            chipLut.setAlpha(lutDisabled ? 0.4f : 1f);
        }
        txtRec.setVisibility(recording ? View.VISIBLE : View.GONE);
    }

    private final Runnable recTick = new Runnable() {
        @Override
        public void run() {
            if (!recording) return;
            long s = (SystemClock.elapsedRealtime() - recStart) / 1000;
            String t = s >= 3600
                    ? String.format(Locale.US, "%d:%02d:%02d", s / 3600, (s / 60) % 60, s % 60)
                    : String.format(Locale.US, "%02d:%02d", s / 60, s % 60);
            txtRec.setText("● REC  " + t);
            ui.postDelayed(this, 500);
        }
    };

    private void rotateIcons() {
        float target = -deviceOrientation;
        View[] vs = {btnTorch, btnGrid, btnSwitch, btnGallery, chipZoom};
        for (View v : vs) {
            float current = v.getRotation();
            float t = target;
            while (t - current > 180f) t -= 360f;
            while (t - current < -180f) t += 360f;
            v.animate().rotation(t).setDuration(220).start();
        }
    }

    private void showMessage(String text) {
        txtMessage.setText(text);
        txtMessage.setVisibility(View.VISIBLE);
    }

    private void hideMessage() {
        txtMessage.setVisibility(View.GONE);
        errorShown = false;
    }

    private void showPermissionMessage() {
        showMessage(getString(permDeniedForever ? R.string.msg_open_settings : R.string.msg_need_permission));
    }

    private void onMessageTap() {
        if (!hasPerm(Manifest.permission.CAMERA)) {
            if (permDeniedForever) openAppSettings();
            else requestPerms();
            return;
        }
        if (idlePaused) {
            idlePaused = false;
            hideMessage();
            bumpIdle();
            tryStart();
            return;
        }
        if (errorShown) {
            hideMessage();
            ready = false;
            startedKey = null;
            engine.close();
            tryStart();
        }
    }

    private void toast(int res) {
        toastText(getString(res));
    }

    private void toastText(String text) {
        if (toast != null) toast.cancel();
        toast = Toast.makeText(this, text, Toast.LENGTH_SHORT);
        toast.show();
    }

    // =========================================================================== LUT grading

    private void updateLutUi() {
        boolean on = useGl();
        lutName = on ? lutStore.nameOf(lutId) : null;
        updateLutChipText();
        updateStrengthRow();
        chipLut.setBackgroundResource(on ? R.drawable.bg_chip_on : R.drawable.bg_chip);
        chipLut.setTextColor(on ? 0xFF000000 : 0xFFFFFFFF);
        chipLut.setAlpha(lutDisabled ? 0.4f : 1f);
        if (lutPanel.getVisibility() == View.VISIBLE) buildLutStrip();
    }

    /** Kekuatan LUT (0..100), disimpan per LUT. */
    private int lutPct(String id) {
        Integer v = lutPcts.get(id);
        if (v == null) {
            v = Math.max(0, Math.min(100, sp.getInt("lutpct:" + id, 100)));
            lutPcts.put(id, v);
        }
        return v;
    }

    private void setLutPct(int pct, boolean save) {
        if (lutId == null) return;
        pct = Math.max(0, Math.min(100, pct));
        boolean changed = pct != lutPct(lutId);
        lutPcts.put(lutId, pct);
        if (save) sp.edit().putInt("lutpct:" + lutId, pct).apply();
        lutPctText.setText(pct + "%");
        updateLutChipText();
        if (changed) pushUpdate();
    }

    private void updateLutChipText() {
        if (lutName == null) {
            chipLut.setText(getString(R.string.lut));
            return;
        }
        int pct = lutPct(lutId);
        chipLut.setText(pct < 100 ? lutName + " " + pct + "%" : lutName);
    }

    private void updateStrengthRow() {
        boolean show = lutId != null && !lutDisabled;
        lutStrengthRow.setVisibility(show ? View.VISIBLE : View.GONE);
        if (show) {
            int pct = lutPct(lutId);
            lutBar.setProgress(pct / 5);
            lutPctText.setText(pct + "%");
        }
    }

    private void toggleLutPanel() {
        if (lutDisabled) {
            toast(R.string.t_lut_unsupported);
            return;
        }
        if (lutPanel.getVisibility() == View.VISIBLE) {
            lutPanel.setVisibility(View.GONE);
            return;
        }
        hideEvPanel();
        buildLutStrip();
        updateStrengthRow();
        lutPanel.setVisibility(View.VISIBLE);
    }

    private void buildLutStrip() {
        lutList.removeAllViews();
        addLutChip(null, getString(R.string.lut_none), false);
        for (LutStore.Item it : lutStore.items()) addLutChip(it.id, it.name, it.imported);
        TextView add = makeChip(getString(R.string.lut_import), false);
        add.setOnClickListener(v -> pickCubeFile());
        lutList.addView(add);
    }

    private void addLutChip(final String id, final String name, boolean imported) {
        boolean selected = id == null ? lutId == null : id.equals(lutId);
        TextView chip = makeChip(name, selected);
        chip.setOnClickListener(v -> selectLut(id));
        if (imported) {
            chip.setOnLongClickListener(v -> {
                confirmDelete(id, name);
                return true;
            });
        }
        lutList.addView(chip);
    }

    private TextView makeChip(String text, boolean selected) {
        TextView t = new TextView(this, null, 0, R.style.Chip);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, dp(34));
        lp.rightMargin = dp(8);
        t.setLayoutParams(lp);
        t.setText(text);
        t.setBackgroundResource(selected ? R.drawable.bg_chip_on : R.drawable.bg_chip);
        t.setTextColor(selected ? 0xFF000000 : 0xFFFFFFFF);
        return t;
    }

    private void selectLut(String id) {
        if (recording || recPending) {
            toast(R.string.t_stop_first);
            return;
        }
        if (pendingPhotos > 0) return;
        boolean wasGl = useGl();
        lutId = id;
        savePrefs();
        validateFps();
        updateLutUi();
        updateVideoChips();
        if (wasGl != useGl()) {
            restartCamera(); // pindah jalur: langsung <-> GPU
        } else {
            pushUpdate();    // ganti LUT saja, instan
        }
        if (id != null) warmUpLut();
    }

    /** Hitung LUT di latar supaya saat dipakai tidak ada jeda. */
    private void warmUpLut() {
        final String id = lutId;
        if (id == null) return;
        new Thread(() -> {
            lutStore.get(id, true);
            lutStore.get(id, false);
        }, "LogCamLut").start();
    }

    private void pickCubeFile() {
        try {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("*/*");
            startActivityForResult(i, REQ_IMPORT);
        } catch (ActivityNotFoundException e) {
            toast(R.string.t_no_picker);
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQ_IMPORT || resultCode != RESULT_OK || data == null || data.getData() == null) return;
        final Uri uri = data.getData();
        new Thread(() -> {
            String err = null;
            LutStore.Item item = null;
            try {
                item = lutStore.importCube(MainActivity.this, uri);
            } catch (IOException | RuntimeException e) {
                err = e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
            }
            final LutStore.Item fi = item;
            final String fe = err;
            ui.post(() -> {
                if (fi == null) {
                    toastText(getString(R.string.t_import_failed, fe));
                    return;
                }
                toastText(getString(R.string.t_import_ok, fi.name));
                lutPanel.setVisibility(View.VISIBLE);
                selectLut(fi.id);
            });
        }, "LogCamImport").start();
    }

    private void confirmDelete(final String id, String name) {
        new AlertDialog.Builder(this)
                .setTitle(R.string.dlg_delete_title)
                .setMessage(getString(R.string.dlg_delete_msg, name))
                .setNegativeButton(R.string.dlg_cancel, null)
                .setPositiveButton(R.string.dlg_delete_yes, (d, w) -> {
                    if (id.equals(lutId)) selectLut(null);
                    lutStore.delete(id);
                    lutPcts.remove(id);
                    sp.edit().remove("lutpct:" + id).apply();
                    buildLutStrip();
                })
                .show();
    }

    @Override
    public void onLutUnavailable() {
        lutDisabled = true;
        lutId = null;
        savePrefs();
        lutPanel.setVisibility(View.GONE);
        updateLutUi();
        toast(R.string.t_lut_unsupported);
        restartCamera();
    }

    // =========================================================================== galeri

    private void setLast(MediaSaver.Saved s) {
        if (s.uri != null) {
            lastUri = s.uri;
            lastMime = s.mime;
            sp.edit().putString("last_uri", s.uri.toString()).putString("last_mime", s.mime).apply();
        }
        if (s.thumb != null) btnGallery.setImageBitmap(s.thumb);
    }

    private void loadLastThumb() {
        String u = sp.getString("last_uri", null);
        if (u == null) return;
        lastUri = Uri.parse(u);
        lastMime = sp.getString("last_mime", "image/jpeg");
        if (Build.VERSION.SDK_INT < 29) return;
        final Uri uri = lastUri;
        new Thread(() -> {
            Bitmap b = null;
            boolean gone = false;
            try {
                b = getContentResolver().loadThumbnail(uri, new Size(256, 256), null);
            } catch (FileNotFoundException e) {
                gone = true;
            } catch (IOException | RuntimeException ignored) {
            }
            final Bitmap fb = b;
            final boolean fg = gone;
            ui.post(() -> {
                if (!uri.equals(lastUri)) return;
                if (fg) lastUri = null;
                else if (fb != null) btnGallery.setImageBitmap(fb);
            });
        }, "LogCamThumb").start();
    }

    private void openGallery() {
        try {
            if (lastUri != null) {
                Intent i = new Intent(Intent.ACTION_VIEW);
                i.setDataAndType(lastUri, lastMime != null ? lastMime : "image/*");
                i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                startActivity(i);
                return;
            }
        } catch (ActivityNotFoundException | SecurityException e) {
            lastUri = null;
        }
        try {
            Intent g = Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_GALLERY);
            g.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(g);
        } catch (ActivityNotFoundException | SecurityException e) {
            toast(R.string.t_no_gallery);
        }
    }

    // =========================================================================== izin

    private boolean hasPerm(String p) {
        return Build.VERSION.SDK_INT < 23 || checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED;
    }

    private void requestPerms() {
        if (Build.VERSION.SDK_INT < 23) return;
        List<String> l = new ArrayList<>();
        if (!hasPerm(Manifest.permission.CAMERA)) l.add(Manifest.permission.CAMERA);
        if (!hasPerm(Manifest.permission.RECORD_AUDIO)) l.add(Manifest.permission.RECORD_AUDIO);
        if (Build.VERSION.SDK_INT <= 28 && !hasPerm(Manifest.permission.WRITE_EXTERNAL_STORAGE)) {
            l.add(Manifest.permission.WRITE_EXTERNAL_STORAGE);
        }
        if (!l.isEmpty()) requestPermissions(l.toArray(new String[0]), REQ_PERMS);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode != REQ_PERMS) return;
        if (hasPerm(Manifest.permission.CAMERA)) {
            hideMessage();
            bumpIdle();
            tryStart();
        } else {
            permDeniedForever = Build.VERSION.SDK_INT >= 23
                    && !shouldShowRequestPermissionRationale(Manifest.permission.CAMERA);
            showPermissionMessage();
        }
    }

    private void openAppSettings() {
        try {
            Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", getPackageName(), null));
            startActivity(i);
        } catch (ActivityNotFoundException e) {
            requestPerms();
        }
    }

    // =========================================================================== hemat panas & daya

    private final Runnable idleTick = () -> {
        if (!resumed || recording || recPending || idlePaused) return;
        idlePaused = true;
        ready = false;
        startedKey = null;
        overlay.hideFocus();
        engine.close();
        showMessage(getString(R.string.msg_idle));
    };

    private void bumpIdle() {
        ui.removeCallbacks(idleTick);
        if (resumed && !recording && !recPending) ui.postDelayed(idleTick, IDLE_MS);
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) bumpIdle();
        return super.dispatchTouchEvent(e);
    }

    private final Runnable tempTick = new Runnable() {
        @Override
        public void run() {
            updateTemperature();
            ui.postDelayed(this, 10_000);
        }
    };

    private void updateTemperature() {
        int tenths = Integer.MIN_VALUE;
        try {
            Intent bi = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if (bi != null) tenths = bi.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Integer.MIN_VALUE);
        } catch (RuntimeException ignored) {
        }
        if (tenths == Integer.MIN_VALUE || tenths < -400 || tenths > 1000) {
            txtTemp.setText("");
            return;
        }
        float c = tenths / 10f;
        txtTemp.setText(String.format(Locale.US, "%.0f°C", c));
        int color = 0xFFFFFFFF;
        if (c >= 41f || thermalStatus >= PowerManager.THERMAL_STATUS_MODERATE) color = COLOR_ACCENT;
        if (c >= 45f || thermalStatus >= PowerManager.THERMAL_STATUS_SEVERE) color = 0xFFFF5252;
        txtTemp.setTextColor(color);
    }

    private void registerThermal() {
        if (Build.VERSION.SDK_INT < 29 || thermalListener != null) return;
        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        if (pm == null) return;
        PowerManager.OnThermalStatusChangedListener l = this::onThermalStatus;
        try {
            pm.addThermalStatusListener(l);
            thermalListener = l;
            thermalStatus = pm.getCurrentThermalStatus();
        } catch (RuntimeException ignored) {
        }
    }

    private void unregisterThermal() {
        if (Build.VERSION.SDK_INT < 29 || thermalListener == null) return;
        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        try {
            if (pm != null) pm.removeThermalStatusListener((PowerManager.OnThermalStatusChangedListener) thermalListener);
        } catch (RuntimeException ignored) {
        }
        thermalListener = null;
    }

    private void onThermalStatus(int status) {
        thermalStatus = status;
        updateTemperature();
        if (!recording) return;
        if (status >= PowerManager.THERMAL_STATUS_CRITICAL) {
            engine.stopRecording(); // simpan file dengan aman sebelum HP memaksa kamera mati
            toast(R.string.t_too_hot);
        } else if (status >= PowerManager.THERMAL_STATUS_SEVERE && !warnedHot) {
            warnedHot = true;
            toast(R.string.t_hot);
        }
    }

    private boolean lowStorage() {
        try {
            File d = getExternalFilesDir(null);
            if (d == null) d = getFilesDir();
            StatFs st = new StatFs(d.getPath());
            return st.getAvailableBytes() < 300L * 1024 * 1024;
        } catch (RuntimeException e) {
            return false;
        }
    }

    // =========================================================================== tombol fisik

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (isShutterKey(keyCode)) {
            bumpIdle();
            if (event.getRepeatCount() == 0) {
                if (idlePaused) onMessageTap();
                else onShutterPressed();
            }
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        if (isShutterKey(keyCode)) return true;
        return super.onKeyUp(keyCode, event);
    }

    private static boolean isShutterKey(int k) {
        return k == KeyEvent.KEYCODE_VOLUME_UP || k == KeyEvent.KEYCODE_VOLUME_DOWN || k == KeyEvent.KEYCODE_CAMERA;
    }

    // =========================================================================== surface

    @Override
    public void surfaceCreated(SurfaceHolder holder) {
        surfaceOk = true;
    }

    @Override
    public void surfaceChanged(SurfaceHolder holder, int format, int width, int height) {
        surfaceOk = true;
        surfW = width;
        surfH = height;
        tryStart();
    }

    @Override
    public void surfaceDestroyed(SurfaceHolder holder) {
        surfaceOk = false;
        surfW = 0;
        surfH = 0;
        ready = false;
        startedKey = null;
        engine.closeSync(); // kamera harus berhenti memakai surface sebelum dihancurkan
    }

    // =========================================================================== preferensi

    private void loadPrefs() {
        mode = sp.getInt("mode", CameraEngine.MODE_PHOTO);
        useFront = sp.getBoolean("front", false);
        log = sp.getBoolean("log", true);
        grid = sp.getBoolean("grid", false);
        eis = sp.getBoolean("eis", false);
        fps = sp.getInt("fps", 30);
        lutId = sp.getString("filter", null);
        String vs = sp.getString("video_size", null);
        if (vs != null) {
            try {
                videoSize = Size.parseSize(vs);
            } catch (RuntimeException e) {
                videoSize = null;
            }
        }
    }

    private void savePrefs() {
        sp.edit()
                .putInt("mode", mode)
                .putBoolean("front", useFront)
                .putBoolean("log", log)
                .putBoolean("grid", grid)
                .putBoolean("eis", eis)
                .putInt("fps", fps)
                .putString("filter", lutId)
                .putString("video_size", videoSize != null ? videoSize.toString() : null)
                .apply();
    }
}
