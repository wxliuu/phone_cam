package dev.mirror.usbcam;

import android.app.AlertDialog;
import android.content.Intent;
import android.view.View;
import android.net.Uri;
import java.io.ByteArrayOutputStream;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import android.os.Looper;
import android.widget.TextView;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlertDialog;
import static dev.mirror.usbcam.NativeStats.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "zh-rCN-w360dp-h800dp")
public class DiagnosticTest {
    @Test public void highSpeedLinkIsReportedEvenForAUsb3DescriptorAndNoVideo() {
        StreamLog log = new StreamLog();
        log.connect(0x1d6b, 0x104, true);
        log.start("1080p", 0);
        long[] data = new long[COUNT];
        data[USB_SPEED] = 3;
        data[BCD_USB] = 0x0300;
        log.setUsbLink(data);
        assertTrue(log.current().contains("USB 2.0 · 480 Mb/s"));
        assertFalse(log.current().contains("USB 3.0"));
        log.sample(data, 1000, false);
        assertTrue(log.export().contains("libusb_speed=3 bcdUSB=0x0300"));
        assertTrue(log.export().contains("USB_SPEED=3 BCD_USB=768"));
    }

    @Test public void linkSpeedSurvivesSamplingAndRefreshesOnReconnect() {
        StreamLog log = new StreamLog();
        log.connect(1, 2, true);
        log.start("4K", 0);
        long[] data = new long[COUNT];
        data[USB_SPEED] = 4;
        data[BYTES] = 4910000;
        log.setUsbLink(data);
        log.sample(data, 1000, false);
        assertTrue(log.current().contains("USB 3.0 · 5 Gb/s"));
        assertTrue(log.current().contains("4.910 MB/s"));
        log.disconnect();
        assertTrue(log.current().startsWith("上次连接"));
        log.connect(1, 2, true);
        log.start("4K", 2000);
        assertFalse(log.current().contains("5 Gb/s"));
        data[USB_SPEED] = 3;
        log.setUsbLink(data);
        assertTrue(log.current().contains("480 Mb/s"));
        assertFalse(log.current().contains("上次连接"));
    }

    @Test public void noGuessFromVersionOrThroughputIfSpeedIsUnavailable() {
        StreamLog log = new StreamLog();
        log.connect(1, 2, true);
        log.start("4K", 0);
        long[] data = new long[COUNT];
        data[BCD_USB] = 0x0320;
        data[BYTES] = 84000000;
        for (int speed : new int[]{0, -1, 99}) {
            data[USB_SPEED] = speed;
            log.setUsbLink(data);
            log.sample(data, 1000, false);
            assertTrue(log.current().contains("未知"));
            assertFalse(log.current().contains("Gb/s"));
        }
    }

    @Test public void lowFullAndSuperPlusHaveDistinctLabels() {
        StreamLog log = new StreamLog();
        log.connect(1, 2, true);
        log.start("USB", 0);
        long[] data = new long[COUNT];
        data[USB_SPEED] = 1;
        log.setUsbLink(data);
        assertTrue(log.current().contains("1.5 Mb/s"));
        data[USB_SPEED] = 2;
        log.setUsbLink(data);
        assertTrue(log.current().contains("12 Mb/s"));
        data[USB_SPEED] = 5;
        log.setUsbLink(data);
        assertTrue(log.current().contains("USB 3.x · SuperSpeedPlus"));
        assertFalse(log.current().contains("10 Gb/s"));
    }

    @Test public void separateRatesAndResetPerAttempt() {
        StreamLog log = new StreamLog();
        log.connect(0x1d6b, 0x104, false);
        log.start("1080p", 500);
        long[] values = new long[COUNT];
        values[BYTES] = 5_000_000;
        values[FRAMES] = 60;
        values[DECODED] = 2;
        values[FAILED] = 58;
        values[HEADER_FAIL] = 57;
        values[PROBE_BYTES] = 65536;
        values[EFFECTIVE_BYTES] = 16384;
        log.display(1600);
        log.sample(values, 2500, false);
        assertTrue(log.export().contains("MBps=2.5000 assembled_fps=30.00 decoded_fps=1.00 display_fps=0.50"));
        assertTrue(log.export().contains("HEADER_FAIL=57"));
        assertTrue(log.current().contains("65536 / 16384"));
        log.sample(values, 3500, false);
        assertTrue(log.export().contains("MBps=0.0000 assembled_fps=0.00"));
        log.start("720p", 4000);
        log.sample(new long[COUNT], 5000, false);
        assertTrue(log.export().contains("#2 SAMPLE dt_ms=1000 MBps=0.0000"));
        assertFalse(log.export().contains("NaN"));
    }

    @Test public void boundedHistoryKeepsMostRecentEvents() {
        StreamLog log = new StreamLog();
        for (int i=0; i<400; ++i) log.event("event-" + i);
        assertFalse(log.export().contains("event-39\n"));
        assertTrue(log.export().contains("event-40\n"));
        assertTrue(log.export().contains("event-399\n"));
    }

    @Test public void exportIsAvailableWithoutLiveFrames() throws Exception {
        try (ActivityController<MainActivity> page = Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity app=page.get();
            app.failed(R.string.no_frames);
            app.findViewById(R.id.diagnostics).performClick();
            AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
            assertTrue(dialog.isShowing());
            TextView stats=dialog.findViewById(R.id.diag_stats);
            assertFalse(stats.getText().toString().isEmpty());
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            var launched = Shadows.shadowOf(app).getNextStartedActivityForResult();
            Intent picker = launched.intent;
            assertEquals(Intent.ACTION_CREATE_DOCUMENT, picker.getAction());
            assertEquals("text/plain", picker.getType());
            assertTrue(picker.getStringExtra(Intent.EXTRA_TITLE).startsWith("PhoneCam-" + BuildConfig.VERSION_NAME + "-"));
            CountDownLatch finished = new CountDownLatch(1);
            ByteArrayOutputStream file = new ByteArrayOutputStream() {
                @Override public void close() { finished.countDown(); }
            };
            Uri destination = Uri.parse("content://test/phonecam-log.txt");
            Shadows.shadowOf(app.getContentResolver()).registerOutputStream(destination, file);
            app.onActivityResult(launched.requestCode, MainActivity.RESULT_OK, new Intent().setData(destination));
            assertTrue(finished.await(3, TimeUnit.SECONDS));
            assertTrue(file.toString("UTF-8").contains("PhoneCam v" + BuildConfig.VERSION_NAME));
        }
    }

    @Test public void bulkChoiceIsBoundToTheConnectedCameraEvenBeforeTheFirstFrame() {
        try (ActivityController<MainActivity> page = Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity app = page.get();
            app.findViewById(R.id.diagnostics).performClick();
            AlertDialog first = ShadowAlertDialog.getLatestAlertDialog();
            assertEquals(View.GONE, first.getButton(AlertDialog.BUTTON_NEUTRAL).getVisibility());
            CameraProfile sc = new CameraProfile(app, 0x1d6b, 0x0104, "SC");
            app.bindProfile(sc);
            assertEquals(View.VISIBLE, first.getButton(AlertDialog.BUTTON_NEUTRAL).getVisibility());
            assertEquals(app.getString(R.string.bulk_compat), first.getButton(AlertDialog.BUTTON_NEUTRAL).getText());
            first.getButton(AlertDialog.BUTTON_NEUTRAL).performClick();
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertFalse(sc.useNegotiatedBulk());
            app.bindProfile(new CameraProfile(app, 0x1d6b, 0x0104, "SC"));
            app.findViewById(R.id.diagnostics).performClick();
            AlertDialog second = ShadowAlertDialog.getLatestAlertDialog();
            assertEquals(app.getString(R.string.bulk_standard), second.getButton(AlertDialog.BUTTON_NEUTRAL).getText());
            app.waiting();
            assertEquals(View.GONE, second.getButton(AlertDialog.BUTTON_NEUTRAL).getVisibility());
            app.bindProfile(new CameraProfile(app, 0x1e45, 0x8022, null));
            assertEquals(app.getString(R.string.bulk_compat), second.getButton(AlertDialog.BUTTON_NEUTRAL).getText());
            assertFalse(sc.useNegotiatedBulk());
            app.bindProfile(sc);
            second.getButton(AlertDialog.BUTTON_NEUTRAL).performClick();
            assertTrue(new CameraProfile(app, 0x1d6b, 0x0104, "SC").useNegotiatedBulk());
            second.dismiss();
        }
    }

    @Test public void negotiatedSnapshotIncludesActualCapAndResetsBetweenCameras() {
        StreamLog log = new StreamLog();
        log.connect(0x1d6b, 0x0104, true);
        log.start("4K", 0);
        long[] sample = new long[COUNT];
        sample[TRANSPORT] = 1;
        sample[NEGOTIATED] = 1;
        sample[PROBE_BYTES] = 4194304;
        sample[EFFECTIVE_BYTES] = 1048576;
        sample[SAFETY_CAP] = 1;
        log.sample(sample, 1000, false);
        assertTrue(log.current().contains("Bulk 协商值"));
        assertTrue(log.current().contains("4194304 / 1048576 B (安全上限)"));
        assertTrue(log.export().contains("NEGOTIATED=1"));
        log.connect(0x1e45, 0x8022, false);
        log.start("HD", 1100);
        sample = new long[COUNT];
        sample[TRANSPORT] = 2;
        log.sample(sample, 2100, false);
        assertTrue(log.isIsochronous());
        assertFalse(log.current().contains("Bulk 16 KiB"));
        log.connect(0x1d6b, 0x0104, false);
        assertFalse(log.isIsochronous());
        assertTrue(log.current().contains("Bulk 16 KiB"));
    }
}
