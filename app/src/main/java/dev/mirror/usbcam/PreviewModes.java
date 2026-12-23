package dev.mirror.usbcam;

import static com.serenegiant.usb.UVCCamera.UVC_VS_FRAME_MJPEG;
import static com.serenegiant.usb.UVCCamera.UVC_VS_FRAME_UNCOMPRESSED;

import com.serenegiant.usb.Size;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

final class PreviewModes {
    enum Preference { AUTO, COMPATIBLE, RAW }

    // 只从设备上报的组合中选择，限制重试次数，避免无画面时无限重连。
    static List<Size> candidates(List<Size> sizes, Preference preference) {
        List<Size> result = new ArrayList<>();
        if (preference == Preference.AUTO) {
            addNearest(result, sizes, UVC_VS_FRAME_MJPEG, 1280, 720);
        }
        if (preference != Preference.RAW) {
            addNearest(result, sizes, UVC_VS_FRAME_MJPEG, 640, 480);
        }
        addNearest(result, sizes, UVC_VS_FRAME_UNCOMPRESSED, 640, 480);
        if (preference == Preference.RAW) {
            addNearest(result, sizes, UVC_VS_FRAME_MJPEG, 640, 480);
        }
        addNearest(result, sizes, UVC_VS_FRAME_MJPEG, 320, 240);
        addNearest(result, sizes, UVC_VS_FRAME_UNCOMPRESSED, 320, 240);
        return result;
    }

    private static void addNearest(List<Size> result, List<Size> sizes, int type, int w, int h) {
        Size best = null;
        long bestScore = Long.MAX_VALUE;
        for (Size size : sizes) {
            if (size.type != type || size.width <= 0 || size.height <= 0) continue;
            int fps = chooseFps(size.fps, 0);
            if (size.fpsList != null) {
                for (int f : size.fpsList) fps = chooseFps(f, fps);
            }
            if (fps == 0) continue;
            long score = Math.abs(size.width - w) + (long) Math.abs(size.height - h)
                    + 4L * Math.abs(30 - fps);
            if (score < bestScore) {
                bestScore = score;
                best = new Size(type, size.width, size.height, fps, size.fpsList);
            }
        }
        if (best == null) return;
        for (Size existing : result) {
            if (existing.type == best.type && existing.width == best.width
                    && existing.height == best.height && existing.fps == best.fps) return;
        }
        result.add(best);
    }

    private static int chooseFps(int candidate, int selected) {
        if (candidate <= 0) return selected;
        if (selected == 0) return candidate;
        if (candidate <= 30) return selected > 30 ? candidate : Math.max(candidate, selected);
        return Math.min(candidate, selected);
    }

    static String describe(Size size) {
        return String.format(Locale.US, "%s  %d × %d",
                size.type == UVC_VS_FRAME_MJPEG ? "MJPEG" : "YUY2", size.width, size.height);
    }
}
