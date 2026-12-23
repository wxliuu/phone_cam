package dev.mirror.usbcam;

// 由主线程使用，时间均为 SystemClock.uptimeMillis()。用连续更新排除切换时的清屏帧。
final class FrameWatch {
    private final long startedMs;
    private long lastFrameMs;
    private int frames;
    private long sampleStartMs;
    private int sampleFrames;

    FrameWatch(long nowMs) {
        startedMs = lastFrameMs = sampleStartMs = nowMs;
    }

    boolean isLive() { return frames >= 3; }

    boolean expired(long nowMs) {
        return expired(nowMs, false);
    }

    boolean expired(long nowMs, boolean locked) {
        if (locked) return nowMs - (isLive() ? lastFrameMs : startedMs) >= 10000;
        return isLive() ? nowMs - lastFrameMs >= 3500 : nowMs - startedMs >= 4500;
    }

    double frame(long nowMs) {
        lastFrameMs = nowMs;
        frames++;
        if (frames == 1) sampleStartMs = nowMs;
        else sampleFrames++;
        long elapsedMs = nowMs - sampleStartMs;
        if (elapsedMs < 1000) return 0;
        double fps = sampleFrames * 1000.0 / elapsedMs;
        sampleStartMs = nowMs;
        sampleFrames = 0;
        return fps;
    }
}
