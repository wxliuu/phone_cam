package dev.mirror.usbcam;

import static org.junit.Assert.*;
import android.app.AlertDialog;
import android.hardware.usb.UsbDevice;
import android.os.Looper;
import android.widget.Spinner;
import com.serenegiant.usb.Size;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "zh-rCN-w360dp-h800dp")
public class SettingsTest {
    private ActivityController<MainActivity> page;
    private MainActivity app;
    private Size chosen;
    private AlertDialog dialog;

    @Before public void open() {
        page = Robolectric.buildActivity(MainActivity.class).setup();
        app = page.get();
    }

    @After public void close() {
        if (dialog != null) dialog.dismiss();
        page.close();
    }

    private void show(List<Size> modes) {
        ModePicker picker = new ModePicker(app, modes, PreviewModes.automatic(modes), true, size -> chosen = size);
        dialog = picker.dialog;
        dialog.show();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }

    private void select(Spinner spinner, String value) {
        for (int i = 0; i < spinner.getCount(); i++) {
            if (spinner.getItemAtPosition(i).equals(value)) {
                spinner.setSelection(i);
                Shadows.shadowOf(Looper.getMainLooper()).idle();
                assertEquals(value, spinner.getSelectedItem());
                return;
            }
        }
        fail("Missing option " + value);
    }

    // 本地测试没有 USB 硬件，用 API 35 的设备字段模拟两台相机同时接入。
    private static UsbDevice device(String name, int vendor, int product) {
        UsbDevice device = ReflectionHelpers.callConstructor(UsbDevice.class);
        ReflectionHelpers.setField(device, "mName", name);
        ReflectionHelpers.setField(device, "mVendorId", vendor);
        ReflectionHelpers.setField(device, "mProductId", product);
        return device;
    }

    @Test public void requestedDeviceWinsAndDetachedDeviceIsIgnored() {
        UsbDevice hd = device("/dev/bus/usb/001/002", 0x1e45, 0x8022);
        UsbDevice sc = device("/dev/bus/usb/001/003", 0x1d6b, 0x0104);
        assertSame(hd, CameraSession.chooseDevice(Arrays.asList(sc, hd), null));
        assertSame(sc, CameraSession.chooseDevice(Arrays.asList(hd, sc), sc));
        assertSame(hd, CameraSession.chooseDevice(Collections.singletonList(hd), sc));
        assertNull(CameraSession.chooseDevice(Collections.emptyList(), sc));
    }

    @Test public void apply1080p60() {
        show(CameraFixtures.sc532());
        select(dialog.findViewById(R.id.pick_fps), "60 fps");
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertEquals("7/1920/1080/60", PreviewModes.key(chosen));
    }

    @Test public void cameraSettingsSurviveReopenAndKeepSerialNumbersSeparate() {
        CameraProfile profile = new CameraProfile(app, 0x1d6b, 0x0104, "A");
        profile.saveMode(PreviewModes.find(CameraFixtures.sc532(), "7/1920/1080/60"));
        profile.setOrientation(90, true);
        CameraProfile reopened = new CameraProfile(app, 0x1d6b, 0x0104, "A");
        assertEquals("7/1920/1080/60", reopened.preferredKey());
        assertEquals(90, reopened.rotation());
        assertTrue(reopened.mirror());
        assertNull(new CameraProfile(app, 0x1d6b, 0x0104, "B").preferredKey());
        assertNull(new CameraProfile(app, 0x1e45, 0x8022, "A").preferredKey());
        reopened.saveMode(null);
        assertNull(profile.preferredKey());
    }

    @Test public void upgradedProfileUsesNegotiationAndPreservesManual4kLock() {
        CameraProfile old = new CameraProfile(app, 0x1d6b, 0x0104, "video");
        old.saveMode(PreviewModes.find(CameraFixtures.sc532(), "7/3840/2160/30"));
        old.setOrientation(270, true);
        CameraProfile upgraded = new CameraProfile(app, 0x1d6b, 0x0104, "video");
        assertTrue(upgraded.useNegotiatedBulk());
        upgraded.setNegotiatedBulk(false);
        CameraProfile reopened = new CameraProfile(app, 0x1d6b, 0x0104, "video");
        assertFalse(reopened.useNegotiatedBulk());
        assertEquals(270, reopened.rotation());
        assertTrue(reopened.mirror());
        assertTrue(new CameraProfile(app, 0x1d6b, 0x0104, "other").useNegotiatedBulk());
        assertTrue(new CameraProfile(app, 0x1e45, 0x8022, "video").useNegotiatedBulk());
        PreviewModes.Attempts attempts = new PreviewModes.Attempts(CameraFixtures.sc532(), reopened.preferredKey());
        assertEquals("7/3840/2160/30", PreviewModes.key(attempts.current()));
        attempts.advance(false);
        assertNull(attempts.current());
        reopened.saveMode(null);
        assertFalse(reopened.useNegotiatedBulk());
    }

    @Test public void unavailableSerialFallsBackToVidPidOnly() {
        CameraProfile camera = new CameraProfile(app, 0x1d6b, 0x0104, null);
        assertTrue(camera.useNegotiatedBulk());
        camera.setNegotiatedBulk(false);
        assertFalse(new CameraProfile(app, 0x1d6b, 0x0104, "  ").useNegotiatedBulk());
        assertTrue(new CameraProfile(app, 0x1d6b, 0x0105, null).useNegotiatedBulk());
        assertTrue(new CameraProfile(app, 0x1d6b, 0x0104, "known").useNegotiatedBulk());
    }

    @Test public void displayDoesNotOverwriteAnExplicitLock() {
        CameraProfile profile = new CameraProfile(app, 0x1d6b, 0x0104, null);
        List<Size> modes = CameraFixtures.sc532();
        profile.saveMode(PreviewModes.find(modes, "7/3840/2160/30"));
        app.bindProfile(profile);
        app.available(modes, false);
        app.receiving(PreviewModes.find(modes, "7/3840/2160/30"), 1, false);
        app.onSurfaceTextureUpdated(null);
        assertEquals("7/3840/2160/30", profile.preferredKey());
        app.receiving(PreviewModes.find(modes, "7/1920/1080/30"), 2, true);
        for (int i = 0; i < 3; i++) app.onSurfaceTextureUpdated(null);
        assertEquals("7/3840/2160/30", new CameraProfile(app, 0x1d6b, 0x0104, "").preferredKey());
        app.findViewById(R.id.rotate).performClick();
        app.findViewById(R.id.mirror).performClick();
        assertEquals(90, profile.rotation());
        assertTrue(profile.mirror());
        app.waiting();
        assertFalse(app.findViewById(R.id.mode).isEnabled());
    }

    @Test public void sc532HasOnlyMjpegAndSixtyOnlyAt1080p() {
        show(CameraFixtures.sc532());
        Spinner format = dialog.findViewById(R.id.pick_format);
        Spinner resolution = dialog.findViewById(R.id.pick_resolution);
        Spinner fps = dialog.findViewById(R.id.pick_fps);
        assertEquals(1, format.getCount());
        assertEquals(6, resolution.getCount());
        assertEquals("1920 × 1080", resolution.getSelectedItem());
        assertEquals(2, fps.getCount());
        assertEquals("30 fps", fps.getSelectedItem());
        select(fps, "60 fps");
        select(resolution, "3840 × 2160");
        assertEquals(1, fps.getCount());
        assertEquals("30 fps", fps.getSelectedItem());
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertEquals("7/3840/2160/30", PreviewModes.key(chosen));
    }

    @Test public void rawSelectionRebuildsRatesOnTheOldCamera() {
        show(CameraFixtures.usbHd());
        Spinner format = dialog.findViewById(R.id.pick_format);
        Spinner fps = dialog.findViewById(R.id.pick_fps);
        assertEquals(2, format.getCount());
        select(format, "YUY2");
        assertEquals(2, fps.getCount());
        select(fps, "5 fps");
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertEquals("5/1280/720/5", PreviewModes.key(chosen));
    }

    @Test public void restoreAutoDoesNotPinASpecificMode() {
        show(CameraFixtures.sc532());
        chosen = CameraFixtures.sc532().get(0);
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).performClick();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertNull(chosen);
    }
}
