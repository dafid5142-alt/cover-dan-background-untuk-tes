package com.logcam.lite;

import android.media.MediaCodecInfo;
import android.media.MediaCodecList;
import android.media.MediaFormat;
import android.util.Range;

import java.util.Locale;

/** Info encoder video H.264 (AVC) perangkat, dipakai untuk memilih resolusi/FPS yang aman. */
final class Encoders {

    private static MediaCodecInfo.CodecCapabilities avcCaps;
    private static boolean loaded;

    private Encoders() {
    }

    static synchronized MediaCodecInfo.CodecCapabilities avc() {
        if (loaded) return avcCaps;
        loaded = true;
        try {
            MediaCodecInfo[] infos = new MediaCodecList(MediaCodecList.REGULAR_CODECS).getCodecInfos();
            MediaCodecInfo.CodecCapabilities software = null;
            for (MediaCodecInfo info : infos) {
                if (!info.isEncoder()) continue;
                boolean isAvc = false;
                for (String t : info.getSupportedTypes()) {
                    if (MediaFormat.MIMETYPE_VIDEO_AVC.equalsIgnoreCase(t)) {
                        isAvc = true;
                        break;
                    }
                }
                if (!isAvc) continue;
                MediaCodecInfo.CodecCapabilities caps = info.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_AVC);
                String name = info.getName().toLowerCase(Locale.US);
                boolean sw = name.startsWith("omx.google.") || name.startsWith("c2.android.")
                        || name.contains(".sw.");
                if (!sw) {
                    avcCaps = caps;
                    return avcCaps;
                }
                if (software == null) software = caps;
            }
            avcCaps = software;
        } catch (RuntimeException e) {
            avcCaps = null;
        }
        return avcCaps;
    }

    private static MediaCodecInfo.VideoCapabilities video() {
        MediaCodecInfo.CodecCapabilities c = avc();
        return c == null ? null : c.getVideoCapabilities();
    }

    static boolean sizeSupported(int w, int h) {
        MediaCodecInfo.VideoCapabilities v = video();
        if (v == null) return w <= 1920 && h <= 1080;
        try {
            return v.isSizeSupported(w, h);
        } catch (RuntimeException e) {
            return w <= 1920 && h <= 1080;
        }
    }

    static boolean rateSupported(int w, int h, double fps) {
        MediaCodecInfo.VideoCapabilities v = video();
        if (v == null) return fps <= 30;
        try {
            return v.areSizeAndRateSupported(w, h, fps);
        } catch (RuntimeException e) {
            return fps <= 30;
        }
    }

    static int clampBitrate(int bps) {
        MediaCodecInfo.VideoCapabilities v = video();
        if (v == null) return bps;
        try {
            Range<Integer> r = v.getBitrateRange();
            return r.clamp(bps);
        } catch (RuntimeException e) {
            return bps;
        }
    }

    /** Level tertinggi untuk profil H.264 High, atau -1 kalau tidak didukung. */
    static int highProfileLevel() {
        MediaCodecInfo.CodecCapabilities c = avc();
        if (c == null || c.profileLevels == null) return -1;
        int best = -1;
        for (MediaCodecInfo.CodecProfileLevel pl : c.profileLevels) {
            if (pl.profile == MediaCodecInfo.CodecProfileLevel.AVCProfileHigh && pl.level > best) {
                best = pl.level;
            }
        }
        return best;
    }
}
