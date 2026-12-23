package dev.mirror.usbcam;

import static org.junit.Assert.*;
import android.app.AlertDialog;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.View;
import java.io.File;
import java.io.FileOutputStream;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "zh-rCN-w360dp-h800dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class LayoutTest {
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
