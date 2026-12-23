package dev.mirror.usbcam;

import static dev.mirror.usbcam.PreviewModes.Preference.*;
import static org.junit.Assert.*;
import com.serenegiant.usb.Size;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.Test;

public class PreviewTest {
    // USB HD Camera 1E45:8022 在 Windows 主机报告的模式子集。7、5 是 UVC 帧描述符类型。
    private final List<Size> offered = Arrays.asList(
            new Size(5, 1280, 720, 10, Arrays.asList(10, 5)),
            new Size(5, 640, 480, 30, Collections.singletonList(30)),
            new Size(7, 1280, 720, 30, Collections.singletonList(30)),
            new Size(7, 640, 480, 30, Collections.singletonList(30)),
            new Size(7, 320, 240, 30, Collections.singletonList(30)));

    @Test public void prefers720pThenSmallerMjpegThenRaw() {
        List<Size> modes = PreviewModes.candidates(offered, AUTO);
        assertEquals(4, modes.size());
        assertEquals("MJPEG  1280 × 720", PreviewModes.describe(modes.get(0)));
        assertEquals(30, modes.get(0).fps);
        assertEquals("MJPEG  640 × 480", PreviewModes.describe(modes.get(1)));
        assertEquals("YUY2  640 × 480", PreviewModes.describe(modes.get(2)));
    }

    @Test public void compatibilityAndRawOverridePriority() {
        assertEquals(640, PreviewModes.candidates(offered, COMPATIBLE).get(0).width);
        assertEquals(5, PreviewModes.candidates(offered, RAW).get(0).type);
    }

    @Test public void respectsNonstandardModesWithoutDuplicateRetries() {
        Size only = new Size(5, 848, 480, 15, Arrays.asList(15, 10, 5));
        List<Size> modes = PreviewModes.candidates(Collections.singletonList(only), AUTO);
        assertEquals(1, modes.size());
        assertEquals(15, modes.get(0).fps);
        assertEquals(848, modes.get(0).width);
    }

    @Test public void prefersThirtyEvenIfCameraAdvertisesSixty() {
        Size only = new Size(7, 1280, 720, 60, Arrays.asList(60, 30, 15));
        assertEquals(30, PreviewModes.candidates(Collections.singletonList(only), AUTO).get(0).fps);
        assertEquals(60, only.fps);
    }

    @Test public void invalidOrUnsupportedDescriptorsAreSkipped() {
        List<Size> modes = PreviewModes.candidates(Arrays.asList(
                new Size(7, 0, 480, 30, null), new Size(7, 640, 480, 0, null),
                new Size(9, 1280, 720, 30, null)), AUTO);
        assertTrue(modes.isEmpty());
    }

    @Test public void isolatedBufferDoesNotCountAsLive() {
        FrameWatch watch = new FrameWatch(500);
        watch.frame(1000);
        assertFalse(watch.isLive());
        assertTrue(watch.expired(5000));
    }

    @Test public void reportsScreenUpdatesAndDetectsStalls() {
        FrameWatch watch = new FrameWatch(0);
        for (int i = 0; i < 25; i++) watch.frame(i * 40L);
        assertTrue(watch.isLive());
        assertEquals(25.0, watch.frame(1000), 0.01);
        assertFalse(watch.expired(4499));
        assertTrue(watch.expired(4500));
    }
}
