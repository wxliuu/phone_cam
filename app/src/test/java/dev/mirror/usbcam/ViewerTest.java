package dev.mirror.usbcam;

import static org.junit.Assert.*;

import android.view.View;
import android.widget.TextView;
import com.serenegiant.usb.Size;
import java.util.Collections;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "zh-rCN-w360dp-h800dp")
public class ViewerTest {
    @Test public void offlineAndPermissionDenied() {
        try (ActivityController<MainActivity> page = Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity app = page.get();
            assertEquals(app.getString(R.string.waiting), ((TextView) app.findViewById(R.id.heading)).getText());
            assertFalse(app.findViewById(R.id.fullscreen).isEnabled());
            app.failed(R.string.camera_denied);
            assertEquals(app.getString(R.string.settings), ((TextView) app.findViewById(R.id.retry)).getText());
            assertEquals(View.VISIBLE, app.findViewById(R.id.overlay).getVisibility());
        }
    }

    @Test public void liveOnlyAfterFramesAndReturnToWaiting() {
        try (ActivityController<MainActivity> page = Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity app = page.get();
            app.receiving(new Size(7, 1280, 720, 30, Collections.singletonList(30)), 1, false);
            app.onSurfaceTextureUpdated(null);
            assertEquals(View.VISIBLE, app.findViewById(R.id.overlay).getVisibility());
            app.onSurfaceTextureUpdated(null);
            app.onSurfaceTextureUpdated(null);
            assertEquals(View.GONE, app.findViewById(R.id.overlay).getVisibility());
            assertTrue(app.findViewById(R.id.video).getKeepScreenOn());
            app.findViewById(R.id.mirror).performClick();
            assertTrue(app.findViewById(R.id.mirror).isSelected());
            app.findViewById(R.id.fullscreen).performClick();
            assertEquals(View.GONE, app.findViewById(R.id.header).getVisibility());
            app.waiting();
            assertEquals(View.VISIBLE, app.findViewById(R.id.header).getVisibility());
            assertFalse(app.findViewById(R.id.video).getKeepScreenOn());
        }
    }
}
