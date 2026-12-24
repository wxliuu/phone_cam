package dev.mirror.usbcam;

import static org.junit.Assert.*;
import android.app.AlertDialog;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.View;
import android.widget.TextView;
import java.io.File;
import java.io.FileOutputStream;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowAlertDialog;
import org.robolectric.util.ReflectionHelpers;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "zh-rCN-w360dp-h800dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class LayoutTest {
    @Test public void rendersLinkSpeedInDiagnosticsBeforePreview() throws Exception {
        try (ActivityController<MainActivity> page = Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity app = page.get();
            StreamLog log = ReflectionHelpers.getField(app, "streamLog");
            // 使用模拟链路，不依赖本机 USB 硬件。
            log.connect(0x1d6b, 0x0104, true);
            log.start("MJPEG", 0);
            long[] values = new long[NativeStats.COUNT];
            values[NativeStats.USB_SPEED] = 3;
            values[NativeStats.BCD_USB] = 0x0210;
            log.setUsbLink(values);
            log.request("锁定 MJPEG 3840 × 2160 · 30 fps");
            log.event("正在等待画面");
            app.bindProfile(new CameraProfile(app, 0x1d6b, 0x0104, null));
            app.findViewById(R.id.diagnostics).performClick();
            AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
            TextView text = dialog.findViewById(R.id.diag_stats);
            assertTrue(text.getText().toString().contains("USB 2.0 · 480 Mb/s"));
            View panel = dialog.getWindow().getDecorView();
            panel.measure(View.MeasureSpec.makeMeasureSpec(680, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(1440, View.MeasureSpec.AT_MOST));
            panel.layout(0, 0, panel.getMeasuredWidth(), panel.getMeasuredHeight());
            Bitmap bitmap = Bitmap.createBitmap(panel.getWidth(), panel.getHeight(), Bitmap.Config.ARGB_8888);
            panel.draw(new Canvas(bitmap));
            File out = new File("build/reports/usb-link.png");
            out.getParentFile().mkdirs();
            try (FileOutputStream file = new FileOutputStream(out)) {
                assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, file));
            } finally {
                dialog.dismiss();
            }
        }
    }

    @Test public void rendersQualityPicker() throws Exception {
        try (ActivityController<MainActivity> page = Robolectric.buildActivity(MainActivity.class).setup()) {
            AlertDialog dialog = new ModePicker(page.get(), CameraFixtures.sc532(),
                    PreviewModes.automatic(CameraFixtures.sc532()), true, choice -> {}).dialog;
            dialog.show();
            View panel = dialog.getWindow().getDecorView();
            panel.measure(View.MeasureSpec.makeMeasureSpec(680, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(1440, View.MeasureSpec.AT_MOST));
            panel.layout(0, 0, panel.getMeasuredWidth(), panel.getMeasuredHeight());
            Bitmap bitmap = Bitmap.createBitmap(panel.getWidth(), panel.getHeight(), Bitmap.Config.ARGB_8888);
            panel.draw(new Canvas(bitmap));
            assertTrue(panel.findViewById(R.id.pick_fps).isShown());
            File out = new File("build/reports/quality.png");
            out.getParentFile().mkdirs();
            try (FileOutputStream file = new FileOutputStream(out)) {
                assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, file));
            } finally {
                dialog.dismiss();
            }
        }
    }

    @Test public void rendersWaitingScreen() throws Exception {
        try (ActivityController<MainActivity> page = Robolectric.buildActivity(MainActivity.class).setup()) {
            View root = page.get().findViewById(R.id.root);
            int width = 720, height = 1520;
            root.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
            root.layout(0, 0, width, height);
            Bitmap frame = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(frame);
            canvas.drawColor(0xff090e14);
            root.draw(canvas);
            View action = root.findViewById(R.id.retry);
            assertTrue(action.isShown());
            assertTrue(action.getWidth() > 0 && action.getHeight() >= 96);
            File out = new File("build/reports/waiting.png");
            out.getParentFile().mkdirs();
            try (FileOutputStream file = new FileOutputStream(out)) {
                assertTrue(frame.compress(Bitmap.CompressFormat.PNG, 100, file));
            }
        }
    }
}
