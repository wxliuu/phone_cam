package dev.mirror.usbcam;

import static com.serenegiant.usb.UVCCamera.UVC_VS_FRAME_MJPEG;
import static com.serenegiant.usb.UVCCamera.UVC_VS_FRAME_UNCOMPRESSED;

import com.serenegiant.usb.Size;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

final class PreviewModes {
    // 一项只表示一个相机实际报告的组合。不要将不同分辨率的帧率取笛卡尔积。
    static List<Size> enumerate(List<Size> descriptors) {
        Map<String, Size> unique = new LinkedHashMap<>();
        for (Size size : descriptors) {
            if (size.width <= 0 || size.height <= 0 || (size.type != UVC_VS_FRAME_MJPEG
                    && size.type != UVC_VS_FRAME_UNCOMPRESSED)) continue;
            addRate(unique, size, size.fps);
            if (size.fpsList != null) {
                for (int fps : size.fpsList) addRate(unique, size, fps);
            }
        }
        List<Size> modes = new ArrayList<>(unique.values());
        Collections.sort(modes, (a, b) -> {
            if (a.type != b.type) return Integer.compare(b.type, a.type);
            if (area(a) != area(b)) return Long.compare(area(b), area(a));
            if (a.width != b.width) return Integer.compare(b.width, a.width);
            return Integer.compare(b.fps, a.fps);
        });
        return Collections.unmodifiableList(modes);
    }

    private static void addRate(Map<String, Size> unique, Size size, int fps) {
        if (fps <= 0) return;
        Size mode = new Size(size.type, size.width, size.height, fps, Collections.singletonList(fps));
        unique.put(key(mode), mode);
    }

    static String key(Size s) {
        return s.type + "/" + s.width + "/" + s.height + "/" + s.fps;
    }

    static Size find(List<Size> modes, String key) {
        for (Size mode : modes) if (key(mode).equals(key)) return mode;
        return null;
    }

    static boolean sameResolution(Size a, Size b) {
        return a.width == b.width && a.height == b.height;
    }

    static long area(Size s) { return (long) s.width * s.height; }

    static String format(Size size) { return size.type == UVC_VS_FRAME_MJPEG ? "MJPEG" : "YUY2"; }

    static String resolution(Size size) {
        return String.format(Locale.US, "%d × %d", size.width, size.height);
    }

    static String describe(Size size) {
        return format(size) + "  " + resolution(size) + " · " + size.fps + " fps";
    }

    // 初次打开时就给库传入目标，避免它默认先协商最大分辨率（例如 4K）。
    static Size initialHint(int vendor, int product) {
        boolean hd = vendor == 0x1d6b && product == 0x0104;
        return new Size(UVC_VS_FRAME_MJPEG, hd ? 1920 : 1280, hd ? 1080 : 720,
                30, Collections.singletonList(30));
    }

    private static Size nearest(List<Size> modes, int type, long maxArea, int w, int h) {
        Size best = null;
        long bestScore = Long.MAX_VALUE;
        for (Size mode : modes) {
            if (mode.type != type || area(mode) > maxArea) continue;
            long score = Math.abs(mode.width - w) + (long) Math.abs(mode.height - h)
                    + 4L * Math.abs(30 - mode.fps);
            if (score < bestScore) {
                bestScore = score;
                best = mode;
            }
        }
        return best;
    }

    static Size automatic(List<Size> modes) {
        // 优先 1080p 以内的 MJPEG。只有高分辨率可用时也必须保留可启动的选项。
        Size best = nearest(modes, UVC_VS_FRAME_MJPEG, 1920L * 1080, 1920, 1080);
        if (best == null) best = nearest(modes, UVC_VS_FRAME_UNCOMPRESSED, 1280L * 720, 640, 480);
        if (best == null) best = nearest(modes, UVC_VS_FRAME_MJPEG, Long.MAX_VALUE, 1920, 1080);
        if (best == null) best = nearest(modes, UVC_VS_FRAME_UNCOMPRESSED, Long.MAX_VALUE, 640, 480);
        return best;
    }

    private static void append(List<Size> result, Size mode) {
        // 每项均取自同一份已经去重的枚举结果。
        if (mode != null && !result.contains(mode)) result.add(mode);
    }

    static final class Attempts {
        private final List<Size> plan;
        private int index;
        private boolean retried;

        Attempts(List<Size> modes, String preferredKey) {
            Size locked = find(modes, preferredKey);
            plan = locked == null ? candidates(modes, null) : Collections.singletonList(locked);
        }

        Size current() { return index < plan.size() ? plan.get(index) : null; }
        boolean isFallback() { return index > 0; }

        void advance(boolean wasLive) {
            // 断流后只允许原档重试一次。未出图、协商失败或再次超时则直接降档。
            if (wasLive && !retried) retried = true;
            else index++;
        }
    }

    static List<Size> candidates(List<Size> modes, String preferredKey) {
        List<Size> result = new ArrayList<>();
        Size first = find(modes, preferredKey);
        if (first == null) first = automatic(modes);
        if (first == null) return result;
        append(result, first);

        // 先降低同档帧率。自动降级不提高像素数，候选去重且次数有限。
        Size slower = null;
        for (Size mode : modes) {
            if (mode.type != first.type || !sameResolution(mode, first) || mode.fps >= first.fps) continue;
            if (slower == null || Math.abs(mode.fps - 30) < Math.abs(slower.fps - 30)) slower = mode;
        }
        append(result, slower);
        long limit = area(first);
        if (limit > 1920L * 1080 || first.type != UVC_VS_FRAME_MJPEG) {
            append(result, nearest(modes, UVC_VS_FRAME_MJPEG, Math.min(limit, 1920L * 1080), 1920, 1080));
        }
        if (limit > 1280L * 720) {
            append(result, nearest(modes, UVC_VS_FRAME_MJPEG, 1280L * 720, 1280, 720));
        }
        for (int width : new int[]{640, 320}) {
            int height = width * 3 / 4;
            append(result, nearest(modes, UVC_VS_FRAME_MJPEG, limit, width, height));
            append(result, nearest(modes, UVC_VS_FRAME_UNCOMPRESSED, limit, width, height));
        }
        return result;
    }
}
