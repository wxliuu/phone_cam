package dev.mirror.usbcam;

import static dev.mirror.usbcam.CameraFixtures.*;
import static org.junit.Assert.*;
import com.serenegiant.usb.Size;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import org.junit.Test;

public class PreviewTest {
    private static List<String> keys(List<Size> modes) {
        List<String> keys = new ArrayList<>();
        for (Size s : modes) keys.add(PreviewModes.key(s));
        return keys;
    }

    @Test public void defaultsMatchBothCamerasAndInitialHints() {
        assertEquals(21, usbHd().size());
        assertEquals(7, sc532().size());
        assertEquals("7/1280/720/30", PreviewModes.key(PreviewModes.automatic(usbHd())));
        assertEquals("7/1920/1080/30", PreviewModes.key(PreviewModes.automatic(sc532())));
        assertEquals(1280, PreviewModes.initialHint(0x1e45, 0x8022).width);
        assertEquals(1920, PreviewModes.initialHint(0x1d6b, 0x0104).width);
        assertEquals(Arrays.asList("7/1280/720/30", "7/640/480/30", "5/640/480/30",
                "7/320/240/30", "5/320/240/30"), keys(PreviewModes.candidates(usbHd(), null)));
    }

    @Test public void enumeratesEachRateOnlyWhereOffered() {
        assertNotNull(PreviewModes.find(sc532(), "7/1920/1080/60"));
        assertNull(PreviewModes.find(sc532(), "7/3840/2160/60"));
        assertNull(PreviewModes.find(sc532(), "5/640/480/30"));
        assertNotNull(PreviewModes.find(usbHd(), "5/848/480/10"));
        assertNull(PreviewModes.find(usbHd(), "5/848/480/30"));
    }

    @Test public void prefersLowerFpsBeforeReducingResolution() {
        assertEquals(Arrays.asList("7/1920/1080/60", "7/1920/1080/30", "7/1280/720/30", "7/640/480/30"),
                keys(PreviewModes.candidates(sc532(), "7/1920/1080/60")));
        assertEquals(Arrays.asList("7/3840/2160/30", "7/1920/1080/30", "7/1280/720/30", "7/640/480/30"),
                keys(PreviewModes.candidates(sc532(), "7/3840/2160/30")));
    }

    @Test public void eachChoiceLeadsToBoundedSupportedRetries() {
        for (List<Size> modes : Arrays.asList(usbHd(), sc532())) {
            for (Size preferred : modes) {
                List<Size> plan = PreviewModes.candidates(modes, PreviewModes.key(preferred));
                assertSame(preferred, plan.get(0));
                assertEquals(plan.size(), new HashSet<>(keys(plan)).size());
                assertTrue(plan.size() <= 8);
                for (Size m : plan) {
                    assertTrue(modes.contains(m));
                    assertTrue(PreviewModes.area(m) <= PreviewModes.area(preferred));
                }
            }
        }
    }

    @Test public void staleProfileFallsBackToAuto() {
        assertEquals("7/1920/1080/30", PreviewModes.key(PreviewModes.candidates(sc532(), "5/848/480/15").get(0)));
        assertEquals("7/1280/720/30", PreviewModes.key(PreviewModes.candidates(usbHd(), "broken").get(0)));
    }

    @Test public void retriesLiveStreamOnceAndStopsAfterLastFallback() {
        PreviewModes.Attempts attempts = new PreviewModes.Attempts(sc532(), null);
        assertEquals(1920, attempts.current().width);
        attempts.advance(true);
        assertFalse(attempts.isFallback());
        assertEquals(1920, attempts.current().width);
        attempts.advance(true);
        assertTrue(attempts.isFallback());
        assertEquals(1280, attempts.current().width);
        attempts.advance(false);
        assertEquals(640, attempts.current().width);
        attempts.advance(false);
        assertNull(attempts.current());
    }

    @Test public void rejectedLockNeverFallsBackToLowerFrameRate() {
        PreviewModes.Attempts attempts = new PreviewModes.Attempts(sc532(), "7/1920/1080/60");
        assertEquals(60, attempts.current().fps);
        attempts.advance(false);
        assertNull(attempts.current());
    }

    @Test public void manualTimeoutDoesNotUseAutoThreshold() {
        FrameWatch watch = new FrameWatch(0);
        assertFalse(watch.expired(9999, true));
        assertTrue(watch.expired(10000, true));
        for (int i=0; i<3; i++) watch.frame(11000 + i * 100);
        assertFalse(watch.expired(15000, true));
        assertTrue(watch.expired(21200, true));
    }

    @Test public void respectsNonstandardModesAndSkipsDuplicates() {
        Size only = mode(5, 848, 480, 15, 10, 5);
        List<Size> modes = PreviewModes.enumerate(Arrays.asList(only, only));
        assertEquals(3, modes.size());
        assertEquals(15, PreviewModes.automatic(modes).fps);
        assertEquals(848, PreviewModes.automatic(modes).width);
        assertEquals(15, only.fps);
    }

    @Test public void invalidOrUnsupportedDescriptorsAreSkipped() {
        List<Size> modes = PreviewModes.enumerate(Arrays.asList(
                new Size(7, 0, 480, 30, null), new Size(7, 640, 480, 0, null),
                new Size(9, 1280, 720, 30, null)));
        assertTrue(modes.isEmpty());
        assertTrue(PreviewModes.candidates(modes, null).isEmpty());
        assertEquals(1, PreviewModes.enumerate(Collections.singletonList(new Size(7, 640, 480, 25, null))).size());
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
