package dev.mirror.usbcam;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Insets;
import android.graphics.Matrix;
import android.graphics.SurfaceTexture;
import android.hardware.usb.UsbDevice;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.Surface;
import android.view.TextureView;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.widget.TextView;

import com.serenegiant.usb.Size;
import java.util.Locale;

public final class MainActivity extends Activity implements TextureView.SurfaceTextureListener {
    private static final int CAMERA_REQUEST = 7;
    private final HandlerThread cameraThread = new HandlerThread("UvcPreview");
    private Handler io;
    private CameraSession session;
    private FrameWatch watch;
    private int attempt;
    private PreviewModes.Preference preference = PreviewModes.Preference.AUTO;
    private boolean active, asking, fullscreen, mirror;
    private int rotation;
    private int imageWidth, imageHeight;
    private TextureView video;
    private TextView title, status, heading, message, retry, format, rate;
    private View header, overlay, progress, illustration, controls, readout, rotate, reflect, expand;
    private final Runnable offerRetry = () -> {
        if (session != null && watch == null) {
            message.setText(R.string.check_usb);
            retry.setVisibility(View.VISIBLE);
        }
    };

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.viewer);
        cameraThread.start();
        io = new Handler(cameraThread.getLooper());
        header = findViewById(R.id.header);
        title = findViewById(R.id.title);
        status = findViewById(R.id.status);
        video = findViewById(R.id.video);
        overlay = findViewById(R.id.overlay);
        heading = findViewById(R.id.heading);
        message = findViewById(R.id.message);
        illustration = findViewById(R.id.illustration);
        progress = findViewById(R.id.progress);
        retry = findViewById(R.id.retry);
        readout = findViewById(R.id.readout);
        format = findViewById(R.id.format);
        rate = findViewById(R.id.rate);
        controls = findViewById(R.id.controls);
        rotate = findViewById(R.id.rotate);
        reflect = findViewById(R.id.mirror);
        expand = findViewById(R.id.fullscreen);
        if (Build.VERSION.SDK_INT >= 30) {
            getWindow().setDecorFitsSystemWindows(false);
            findViewById(R.id.root).setOnApplyWindowInsetsListener((view, insets) -> {
                Insets safe = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                view.setPadding(safe.left, safe.top, safe.right, safe.bottom);
                return insets;
            });
        }
        video.setOpaque(false);
        video.setSurfaceTextureListener(this);
        video.setOnClickListener(v -> setFullscreen(!fullscreen));
        expand.setOnClickListener(v -> setFullscreen(true));
        rotate.setOnClickListener(v -> {
            rotation = (rotation + 90) % 360;
            fitImage();
        });
        reflect.setOnClickListener(v -> {
            mirror = !mirror;
            reflect.setSelected(mirror);
            fitImage();
        });
        findViewById(R.id.help).setOnClickListener(v -> new AlertDialog.Builder(this)
                .setTitle(R.string.help).setMessage(R.string.help_body)
                .setNeutralButton(R.string.settings, (dialog, which) -> settings())
                .setPositiveButton(android.R.string.ok, null).show());
        findViewById(R.id.mode).setOnClickListener(v -> chooseMode());
        waiting();
    }

    private void chooseMode() {
        String[] choices = {getString(R.string.automatic), getString(R.string.compatible), getString(R.string.raw)};
        new AlertDialog.Builder(this).setTitle(R.string.mode)
                .setSingleChoiceItems(choices, preference.ordinal(), (dialog, which) -> {
                    dialog.dismiss();
                    preference = PreviewModes.Preference.values()[which];
                    restart();
                }).setNegativeButton(android.R.string.cancel, null).show();
    }

    private void settings() {
        startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())));
    }

    @Override protected void onStart() {
        super.onStart();
        active = true;
        restart();
    }

    @Override protected void onStop() {
        active = false;
        stopSession();
        waiting();
        super.onStop();
    }

    @Override protected void onDestroy() {
        cameraThread.quitSafely();
        super.onDestroy();
    }

    private void stopSession() {
        if (session != null) session.stop();
        session = null;
        resetWatch();
    }

    private void restart() {
        if (!active || !video.isAvailable()) return;
        stopSession();
        waiting();
        if (!getPackageManager().hasSystemFeature(PackageManager.FEATURE_USB_HOST)) {
            failed(R.string.no_host);
            return;
        }
        session = new CameraSession(this, io, new Surface(video.getSurfaceTexture()), preference);
        session.start();
    }

    void connecting(UsbDevice device, boolean askCamera, boolean askUsb) {
        String product = device.getProductName();
        title.setText(product != null && !product.isEmpty() ? product
                : String.format(Locale.US, "USB  %04X:%04X", device.getVendorId(), device.getProductId()));
        showPanel(R.string.working, R.string.opening, getString(askCamera ? R.string.permission_camera
                : askUsb ? R.string.permission_usb : R.string.start_frame));
        if (askCamera && !asking) {
            asking = true;
            requestPermissions(new String[]{Manifest.permission.CAMERA}, CAMERA_REQUEST);
        } else if (!askCamera) {
            video.postDelayed(offerRetry, 10000);
        }
    }

    @Override public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(code, permissions, results);
        if (code != CAMERA_REQUEST) return;
        asking = false;
        if (session == null) return;
        if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) {
            message.setText(R.string.permission_usb);
            video.postDelayed(offerRetry, 10000);
            session.cameraGranted();
        } else {
            failed(R.string.camera_denied);
        }
    }

    void waiting() {
        title.setText(R.string.app_name);
        showPanel(R.string.offline, R.string.waiting, getString(R.string.connect_hint));
    }

    void failed(int reason) {
        showPanel(R.string.failed, R.string.failed, getString(reason));
        if (reason == R.string.camera_denied) {
            retry.setText(R.string.settings);
            retry.setOnClickListener(v -> settings());
        }
    }

    private void showPanel(int state, int label, String detail) {
        resetWatch();
        setFullscreen(false);
        boolean loading = state == R.string.working;
        status.setText(state);
        status.setTextColor(state == R.string.failed ? 0xffffb487 : 0xffb2c1d1);
        overlay.setVisibility(View.VISIBLE);
        heading.setText(label);
        message.setText(detail);
        progress.setVisibility(loading ? View.VISIBLE : View.GONE);
        illustration.setVisibility(loading ? View.GONE : View.VISIBLE);
        retry.setVisibility(loading ? View.GONE : View.VISIBLE);
        retry.setText(state == R.string.offline ? R.string.scan : R.string.retry);
        retry.setOnClickListener(v -> restart());
    }

    void receiving(Size size, int token, boolean fallback) {
        String mode = PreviewModes.describe(size);
        showPanel(R.string.working, fallback ? R.string.fallback : R.string.start_frame, mode);
        format.setText(mode);
        rate.setText("");
        attempt = token;
        imageWidth = size.width;
        imageHeight = size.height;
        fitImage();
        watch = new FrameWatch(SystemClock.uptimeMillis());
        video.postDelayed(checkStream, 500);
    }

    private void resetWatch() {
        video.removeCallbacks(offerRetry);
        video.removeCallbacks(checkStream);
        watch = null;
        video.setKeepScreenOn(false);
        video.setEnabled(false);
        rotate.setEnabled(false);
        reflect.setEnabled(false);
        expand.setEnabled(false);
        readout.setVisibility(View.GONE);
    }

    private final Runnable checkStream = new Runnable() {
        @Override public void run() {
            if (session == null || watch == null) return;
            if (watch.expired(SystemClock.uptimeMillis())) {
                showPanel(R.string.working, R.string.fallback, getString(R.string.stalled));
                session.timedOut(attempt);
            } else video.postDelayed(this, 500);
        }
    };

    @Override public void onSurfaceTextureUpdated(SurfaceTexture texture) {
        if (watch == null) return;
        boolean live = watch.isLive();
        double fps = watch.frame(SystemClock.uptimeMillis());
        if (!live && watch.isLive()) {
            overlay.setVisibility(View.GONE);
            readout.setVisibility(View.VISIBLE);
            status.setText(R.string.live);
            status.setTextColor(0xff65efcc);
            video.setKeepScreenOn(true);
            video.setEnabled(true);
            rotate.setEnabled(true);
            reflect.setEnabled(true);
            expand.setEnabled(true);
        }
        if (fps > 0) rate.setText(getString(R.string.display_rate, fps));
    }

    // TextureView 默认拉伸至视图边界，先恢复像素宽高比，再绕视图中心旋转、水平镜像。
    private void fitImage() {
        int w = video.getWidth(), h = video.getHeight();
        if (w <= 0 || h <= 0 || imageWidth <= 0 || imageHeight <= 0) return;
        boolean swap = rotation % 180 != 0;
        float scale = Math.min((float) w / (swap ? imageHeight : imageWidth),
                (float) h / (swap ? imageWidth : imageHeight));
        Matrix matrix = new Matrix();
        matrix.setScale(scale * imageWidth / w, scale * imageHeight / h, w / 2f, h / 2f);
        matrix.postRotate(rotation, w / 2f, h / 2f);
        if (mirror) matrix.postScale(-1, 1, w / 2f, h / 2f);
        video.setTransform(matrix);
    }

    @SuppressWarnings("deprecation")
    private void setFullscreen(boolean hide) {
        if (fullscreen == hide) return;
        fullscreen = hide;
        header.setVisibility(hide ? View.GONE : View.VISIBLE);
        controls.setVisibility(hide ? View.GONE : View.VISIBLE);
        readout.setVisibility(!hide && watch != null && watch.isLive() ? View.VISIBLE : View.GONE);
        if (Build.VERSION.SDK_INT >= 30) {
            WindowInsetsController bars = getWindow().getInsetsController();
            if (bars == null) return;
            bars.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            if (hide) bars.hide(WindowInsets.Type.systemBars());
            else bars.show(WindowInsets.Type.systemBars());
        } else {
            getWindow().getDecorView().setSystemUiVisibility(hide ? View.SYSTEM_UI_FLAG_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY : 0);
        }
    }

    @Override public void onBackPressed() {
        if (fullscreen) setFullscreen(false);
        else super.onBackPressed();
    }

    @Override public void onSurfaceTextureAvailable(SurfaceTexture surface, int w, int h) {
        restart();
    }

    @Override public void onSurfaceTextureSizeChanged(SurfaceTexture surface, int w, int h) {
        fitImage();
    }

    @Override public boolean onSurfaceTextureDestroyed(SurfaceTexture surface) {
        stopSession();
        // 等相机线程完全停止写入后再释放纹理。
        return !io.post(surface::release);
    }
}
