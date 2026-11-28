package com.logcam.lite;

import android.graphics.ImageFormat;
import android.graphics.Rect;
import android.graphics.SurfaceTexture;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraMetadata;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.media.CamcorderProfile;
import android.media.MediaRecorder;
import android.os.Build;
import android.util.Range;
import android.util.Rational;
import android.util.Size;
import android.view.SurfaceHolder;

import java.util.ArrayList;
import java.util.List;

/** Kemampuan satu kamera (dibaca sekali dari CameraCharacteristics). */
final class CamInfo {

    final String id;
    final boolean front;
    final int sensorOrientation;
    final int hwLevel;
    final boolean legacy;

    final boolean logSupported;
    final int curvePoints;

    final boolean flash;
    final int evMin;
    final int evMax;
    final float evStep;

    final boolean afContPicture;
    final boolean afContVideo;
    final boolean afAuto;
    final int maxAfRegions;
    final int maxAeRegions;

    final Rect activeArray;
    final boolean useZoomRatio;
    final float zoomMin;
    final float zoomMax;

    final boolean ois;
    final boolean eis;
    final boolean edgeOff;

    final Size jpegSize;
    final Size safeJpegSize;
    final Size filterJpegSize;
    final Size[] previewChoices;
    final Size[] textureSizes;
    final List<Size> videoSizes;
    final Range<Integer>[] fpsRanges;
    final StreamConfigurationMap map;

    CamInfo(String id, CameraCharacteristics c) {
        this.id = id;

        Integer facing = c.get(CameraCharacteristics.LENS_FACING);
        front = facing != null && facing == CameraCharacteristics.LENS_FACING_FRONT;

        Integer so = c.get(CameraCharacteristics.SENSOR_ORIENTATION);
        sensorOrientation = so == null ? 90 : so;

        Integer lvl = c.get(CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL);
        hwLevel = lvl == null ? CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_LEGACY : lvl;
        legacy = hwLevel == CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_LEGACY;

        // LOG butuh kurva tonemap manual dari ISP (CONTRAST_CURVE).
        int[] tm = c.get(CameraCharacteristics.TONEMAP_AVAILABLE_TONE_MAP_MODES);
        logSupported = !legacy && contains(tm, CameraMetadata.TONEMAP_MODE_CONTRAST_CURVE);
        Integer mp = c.get(CameraCharacteristics.TONEMAP_MAX_CURVE_POINTS);
        curvePoints = (mp == null || mp < 2) ? 32 : mp;

        Boolean fl = c.get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
        flash = fl != null && fl;

        Range<Integer> evr = c.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_RANGE);
        Rational step = c.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_STEP);
        if (evr != null && step != null && step.floatValue() > 0f
                && (evr.getLower() != 0 || evr.getUpper() != 0)) {
            evMin = evr.getLower();
            evMax = evr.getUpper();
            evStep = step.floatValue();
        } else {
            evMin = 0;
            evMax = 0;
            evStep = 0f;
        }

        int[] af = c.get(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES);
        Float minFocus = c.get(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE);
        boolean fixedFocus = minFocus != null && minFocus == 0f;
        afContPicture = !fixedFocus && contains(af, CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_PICTURE);
        afContVideo = !fixedFocus && contains(af, CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_VIDEO);
        afAuto = !fixedFocus && contains(af, CameraMetadata.CONTROL_AF_MODE_AUTO);
        Integer mAf = c.get(CameraCharacteristics.CONTROL_MAX_REGIONS_AF);
        Integer mAe = c.get(CameraCharacteristics.CONTROL_MAX_REGIONS_AE);
        maxAfRegions = mAf == null ? 0 : mAf;
        maxAeRegions = mAe == null ? 0 : mAe;

        Rect aa = c.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE);
        activeArray = aa != null ? aa : new Rect(0, 0, 4000, 3000);

        boolean ratio = false;
        float zMin = 1f;
        float zMax = 1f;
        if (Build.VERSION.SDK_INT >= 30) {
            Range<Float> zr = c.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE);
            if (zr != null && (zr.getUpper() > 1.01f || zr.getLower() < 0.99f)) {
                ratio = true;
                zMin = Math.max(0.5f, zr.getLower());
                zMax = zr.getUpper();
            }
        }
        if (!ratio) {
            Float md = c.get(CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM);
            zMax = md == null ? 1f : Math.max(1f, md);
        }
        useZoomRatio = ratio;
        zoomMin = zMin;
        zoomMax = Math.min(zMax, 10f);

        ois = contains(c.get(CameraCharacteristics.LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION),
                CameraMetadata.LENS_OPTICAL_STABILIZATION_MODE_ON);
        eis = contains(c.get(CameraCharacteristics.CONTROL_AVAILABLE_VIDEO_STABILIZATION_MODES),
                CameraMetadata.CONTROL_VIDEO_STABILIZATION_MODE_ON);
        edgeOff = contains(c.get(CameraCharacteristics.EDGE_AVAILABLE_EDGE_MODES), CameraMetadata.EDGE_MODE_OFF);

        map = c.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
        if (map == null) throw new IllegalStateException("no stream map");

        Size[] jpeg = map.getOutputSizes(ImageFormat.JPEG);
        Size j = largest(jpeg, 4f / 3f, Integer.MAX_VALUE);
        if (j == null) throw new IllegalStateException("no jpeg size");
        jpegSize = j;
        Size safe = largest(jpeg, 4f / 3f, 3264);
        safeJpegSize = safe != null ? safe : jpegSize;
        // Foto berfilter diproses CPU -> batasi ~16 MP supaya hemat memori dan cepat.
        Size flt = largest(jpeg, 4f / 3f, 4640);
        filterJpegSize = flt != null ? flt : safeJpegSize;

        Size[] prev = map.getOutputSizes(SurfaceHolder.class);
        previewChoices = (prev != null && prev.length > 0) ? prev
                : new Size[]{new Size(1280, 720), new Size(640, 480)};
        Size[] tex = map.getOutputSizes(SurfaceTexture.class);
        textureSizes = (tex != null && tex.length > 0) ? tex : previewChoices;

        fpsRanges = c.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES);
        videoSizes = findVideoSizes();
    }

    // ---------------------------------------------------------------------------------------

    private List<Size> findVideoSizes() {
        List<Size> out = new ArrayList<>();
        Size[] rec = map.getOutputSizes(MediaRecorder.class);
        int[][] cands = {{3840, 2160}, {1920, 1080}, {1280, 720}};
        for (int[] cs : cands) {
            Size s = new Size(cs[0], cs[1]);
            if (!has(rec, s)) continue;
            if (!Encoders.sizeSupported(cs[0], cs[1])) continue;
            if (cs[0] > 1920) {
                if (legacy) continue;
                boolean full = hwLevel == CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_FULL || hwLevel == 3;
                if (!full && !camcorderHas(CamcorderProfile.QUALITY_2160P)) continue;
            }
            out.add(s);
        }
        if (out.isEmpty() && rec != null) {
            // Cadangan: ukuran 16:9 terbesar <= 1080p, kalau tidak ada ambil yang terbesar <= 1080p.
            Size best = largest(rec, 16f / 9f, 1920);
            if (best == null || best.getHeight() > 1080) best = largest(rec, 0f, 1920);
            if (best != null) out.add(best);
        }
        if (out.isEmpty()) out.add(new Size(1280, 720));
        return out;
    }

    private boolean camcorderHas(int quality) {
        try {
            return CamcorderProfile.hasProfile(Integer.parseInt(id), quality);
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** Ukuran video lebih kecil berikutnya (untuk cadangan kalau sesi gagal). */
    Size smallerVideo(Size cur) {
        boolean seen = false;
        for (Size s : videoSizes) {
            if (seen) return s;
            if (s.equals(cur)) seen = true;
        }
        return null;
    }

    Size defaultVideo() {
        for (Size s : videoSizes) {
            if (s.getWidth() == 1920) return s;
        }
        for (Size s : videoSizes) {
            if (s.getWidth() <= 1920) return s;
        }
        return videoSizes.get(0);
    }

    /** Pilihan FPS yang benar-benar didukung untuk ukuran video ini. */
    List<Integer> fpsOptions(Size video, Size preview) {
        List<Integer> out = new ArrayList<>();
        int[] cands = {24, 25, 30, 60};
        for (int f : cands) {
            if (rangeFor(f) == null) continue;
            if (!streamCanDo(MediaRecorder.class, video, f)) continue;
            if (preview != null && !streamCanDo(SurfaceHolder.class, preview, f)) continue;
            if (f > 30 && (legacy || !Encoders.rateSupported(video.getWidth(), video.getHeight(), f))) continue;
            out.add(f);
        }
        if (out.isEmpty()) out.add(30);
        return out;
    }

    /** Rentang FPS AE: utamakan tetap [f,f]; untuk 30 boleh [x,30]. */
    Range<Integer> rangeFor(int f) {
        if (fpsRanges == null) return null;
        Range<Integer> best = null;
        for (Range<Integer> r : fpsRanges) {
            int lo = norm(r.getLower());
            int hi = norm(r.getUpper());
            if (lo == f && hi == f) return r;
            if (f == 30 && hi == 30 && (best == null || lo > norm(best.getLower()))) best = r;
        }
        return best;
    }

    private static int norm(int v) {
        return v >= 1000 ? v / 1000 : v;
    }

    private boolean streamCanDo(Class<?> klass, Size s, int fps) {
        try {
            long d = map.getOutputMinFrameDuration(klass, s);
            return d <= 0 || d <= (long) (1e9 / fps) + 1_000_000L;
        } catch (RuntimeException e) {
            return fps <= 30;
        }
    }

    /** Ukuran preview: rasio sama dengan hasil, sebesar mungkin tapi tidak melebihi layar/1080p. */
    Size choosePreview(float aspect, int maxW, int maxH) {
        Size best = null;
        long bestArea = -1;
        for (Size s : previewChoices) {
            if (s.getWidth() > maxW || s.getHeight() > maxH) continue;
            if (Math.abs((float) s.getWidth() / s.getHeight() - aspect) > 0.02f) continue;
            long a = (long) s.getWidth() * s.getHeight();
            if (a > bestArea) {
                bestArea = a;
                best = s;
            }
        }
        if (best != null) return best;
        float bestDiff = Float.MAX_VALUE;
        for (Size s : previewChoices) {
            if (s.getWidth() > maxW || s.getHeight() > maxH) continue;
            float diff = Math.abs((float) s.getWidth() / s.getHeight() - aspect);
            long a = (long) s.getWidth() * s.getHeight();
            if (diff < bestDiff - 0.001f || (Math.abs(diff - bestDiff) <= 0.001f && a > bestArea)) {
                bestDiff = diff;
                bestArea = a;
                best = s;
            }
        }
        if (best != null) return best;
        Size smallest = previewChoices[0];
        for (Size s : previewChoices) {
            if ((long) s.getWidth() * s.getHeight() < (long) smallest.getWidth() * smallest.getHeight()) smallest = s;
        }
        return smallest;
    }

    // ---------------------------------------------------------------------------------------

    /** Ukuran terbesar dengan rasio tertentu (aspect 0 = rasio bebas) dan lebar <= maxW. */
    private static Size largest(Size[] sizes, float aspect, int maxW) {
        if (sizes == null || sizes.length == 0) return null;
        Size best = null;
        long bestArea = -1;
        for (Size s : sizes) {
            if (s.getWidth() > maxW) continue;
            if (aspect > 0f && Math.abs((float) s.getWidth() / s.getHeight() - aspect) > 0.02f) continue;
            long a = (long) s.getWidth() * s.getHeight();
            if (a > bestArea) {
                bestArea = a;
                best = s;
            }
        }
        if (best == null && aspect > 0f) return largest(sizes, 0f, maxW);
        if (best == null) best = sizes[0];
        return best;
    }

    static boolean has(Size[] arr, Size s) {
        if (arr == null) return false;
        for (Size a : arr) {
            if (a.equals(s)) return true;
        }
        return false;
    }

    static boolean contains(int[] arr, int v) {
        if (arr == null) return false;
        for (int a : arr) {
            if (a == v) return true;
        }
        return false;
    }
}
