package dev.mirror.usbcam;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.ContentResolver;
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
import android.widget.Toast;

import com.serenegiant.usb.Size;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

public final class MainActivity extends Activity implements TextureView.SurfaceTextureListener {
    private static final int CAMERA_REQUEST = 7;
    private static final int EXPORT_REQUEST = 8;
    private final StreamLog streamLog = new StreamLog();
    private boolean timedOut;
    private String pendingReport;
    private AlertDialog diagnostics;
    private final HandlerThread cameraThread = new HandlerThread("UvcPreview");
    private Handler io;
    private CameraSession session;
    private FrameWatch watch;
    private int attempt;
    private UsbDevice currentDevice;
    private CameraProfile profile;
    private List<Size> available = Collections.emptyList();
    private Size currentMode;
    private boolean automatic, fallback;
    private AlertDialog chooser;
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
            rememberOrientation();
            fitImage();
        });
        reflect.setOnClickListener(v -> {
            mirror = !mirror;
            reflect.setSelected(mirror);
            rememberOrientation();
            fitImage();
        });
        findViewById(R.id.help).setOnClickListener(v -> new AlertDialog.Builder(this)
                .setTitle(R.string.help).setMessage(R.string.help_body)
                .setNeutralButton(R.string.settings, (dialog, which) -> settings())
                .setPositiveButton(android.R.string.ok, null).show());
        findViewById(R.id.devices).setOnClickListener(v -> {
            if (session != null) session.listCameras();
        });
        findViewById(R.id.mode).setOnClickListener(v -> chooseMode());
        findViewById(R.id.diagnostics).setOnClickListener(v -> showDiagnostics());
        waiting();
    }

    private void showDiagnostics() {
        View panel = getLayoutInflater().inflate(R.layout.diagnostics, null);
        TextView stats = panel.findViewById(R.id.diag_stats);
        diagnostics = new AlertDialog.Builder(this)
                .setTitle(getString(R.string.diag_title, BuildConfig.VERSION_NAME)).setView(panel)
                .setNeutralButton(R.string.bulk_compat, null)
                .setNegativeButton(R.string.diag_close, null)
                .setPositiveButton(R.string.diag_export, (d, which) -> exportLog()).create();
        Runnable refresh = new Runnable() {
            @Override public void run() {
                String text = streamLog.current();
                stats.setText(text.isEmpty() ? getString(R.string.diag_empty) : text);
                refreshBulkButton();
                stats.postDelayed(this, 1000);
            }
        };
        diagnostics.setOnDismissListener(d -> stats.removeCallbacks(refresh));
        diagnostics.show();
        diagnostics.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> {
            if (profile == null || streamLog.isIsochronous()) return;
            boolean negotiated = !profile.useNegotiatedBulk();
            profile.setNegotiatedBulk(negotiated);
            streamLog.event(negotiated ? "切换至 Bulk 协商值" : "切换至 Bulk 兼容 16 KiB");
            diagnostics.dismiss();
            restart();
        });
        refresh.run();
    }

    private void refreshBulkButton() {
        if (diagnostics == null || !diagnostics.isShowing()) return;
        TextView button = diagnostics.getButton(AlertDialog.BUTTON_NEUTRAL);
        boolean available = profile != null && !streamLog.isIsochronous();
        button.setVisibility(available ? View.VISIBLE : View.GONE);
        if (available) button.setText(profile.useNegotiatedBulk() ? R.string.bulk_compat : R.string.bulk_standard);
    }

    private void exportLog() {
        // 打开系统文件选择器会暂停预览，先冻结用户正在查看的诊断记录。
        pendingReport = streamLog.export();
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("text/plain").putExtra(Intent.EXTRA_TITLE,
                        "PhoneCam-" + BuildConfig.VERSION_NAME + "-" + System.currentTimeMillis() + ".txt");
        try {
            startActivityForResult(intent, EXPORT_REQUEST);
        } catch (ActivityNotFoundException e) {
            pendingReport = null;
            Toast.makeText(this, R.string.diag_failed, Toast.LENGTH_LONG).show();
        }
    }

    @Override protected void onActivityResult(int code, int result, Intent data) {
        super.onActivityResult(code, result, data);
        if (code != EXPORT_REQUEST) return;
        String report = pendingReport;
        pendingReport = null;
        if (result != RESULT_OK || data == null || data.getData() == null) return;
        if (report == null) {
            Toast.makeText(this, R.string.diag_failed, Toast.LENGTH_LONG).show();
            return;
        }
        Uri destination = data.getData();
        ContentResolver resolver = getContentResolver();
        new Thread(() -> {
            try (OutputStream file = resolver.openOutputStream(destination, "wt")) {
                if (file == null) throw new IOException("Missing output stream");
                file.write(report.getBytes(StandardCharsets.UTF_8));
            } catch (IOException | RuntimeException e) {
                runOnUiThread(() -> Toast.makeText(getApplicationContext(), R.string.diag_failed, Toast.LENGTH_LONG).show());
                return;
            }
            runOnUiThread(() -> Toast.makeText(getApplicationContext(), R.string.diag_done, Toast.LENGTH_SHORT).show());
        }, "ExportUvcLog").start();
    }

    private void rememberOrientation() {
        if (profile != null) profile.setOrientation(rotation, mirror);
    }

    private void closeChooser() {
        if (chooser != null) chooser.dismiss();
        chooser = null;
    }

    void showCameras(List<UsbDevice> devices) {
        closeChooser();
        if (devices.isEmpty()) {
            Toast.makeText(this, R.string.connect_hint, Toast.LENGTH_SHORT).show();
            return;
        }
        String[] labels = new String[devices.size()];
        for (int i = 0; i < labels.length; i++) {
            UsbDevice device = devices.get(i);
            String name = device.getProductName();
            labels[i] = getString(R.string.camera_name, name == null ? "UVC" : name,
                    device.getVendorId(), device.getProductId(), device.getDeviceId());
        }
        chooser = new AlertDialog.Builder(this).setTitle(R.string.switch_camera)
                .setSingleChoiceItems(labels, devices.indexOf(currentDevice), (dialog, which) -> {
                    dialog.dismiss();
                    currentDevice = devices.get(which);
                    restart();
                }).setNegativeButton(android.R.string.cancel, null).show();
    }

    void bindProfile(CameraProfile profile) {
        this.profile = profile;
        refreshBulkButton();
    }

    void available(List<Size> modes, boolean automatic) {
        if (profile == null) return;
        this.available = modes;
        this.automatic = automatic;
        rotation = profile.rotation();
        mirror = profile.mirror();
        reflect.setSelected(mirror);
        currentMode = automatic ? null : PreviewModes.find(modes, profile.preferredKey());
        if (currentMode == null) currentMode = PreviewModes.automatic(modes);
        findViewById(R.id.mode).setEnabled(currentMode != null);
    }

    private void chooseMode() {
        if (available.isEmpty() || currentMode == null) return;
        closeChooser();
        chooser = new ModePicker(this, available, currentMode, automatic,
                requested -> restart(true, requested)).dialog;
        chooser.show();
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
        if (diagnostics != null) diagnostics.dismiss();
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
        restart(false, null);
    }

    private void restart(boolean overrideMode, Size requested) {
        if (!active || !video.isAvailable()) return;
        stopSession();
        waiting();
        if (!getPackageManager().hasSystemFeature(PackageManager.FEATURE_USB_HOST)) {
            failed(R.string.no_host);
            return;
        }
        session = new CameraSession(this, io, new Surface(video.getSurfaceTexture()),
                currentDevice, overrideMode, requested, streamLog);
        session.start();
    }

    void connecting(UsbDevice device, boolean askCamera, boolean askUsb) {
        currentDevice = device;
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
        closeChooser();
        bindProfile(null);
        currentMode = null;
        available = Collections.emptyList();
        findViewById(R.id.mode).setEnabled(false);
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
        currentMode = size;
        this.fallback = fallback;
        String mode = PreviewModes.describe(size);
        showPanel(R.string.working, fallback ? R.string.fallback : R.string.start_frame, mode);
        format.setText(getString(automatic ? R.string.mode_readout : R.string.locked_readout,
                PreviewModes.format(size), PreviewModes.resolution(size), size.fps));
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
        timedOut = false;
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
            if (watch.expired(SystemClock.uptimeMillis(), !automatic)) {
                boolean wasLive = watch.isLive();
                streamLog.event(wasLive ? "画面中断" : "启动超时，屏显更新不足 3 次");
                if (!automatic) {
                    // 手动档保留采样和取流。来帧后可自行恢复，不切低分辨率。
                    timedOut = true;
                    setFullscreen(false);
                    video.setKeepScreenOn(false);
                    status.setText(R.string.failed);
                    readout.setVisibility(View.GONE);
                    overlay.setVisibility(View.VISIBLE);
                    heading.setText(R.string.manual_timeout);
                    message.setText(getString(R.string.manual_retry, PreviewModes.describe(currentMode)));
                    progress.setVisibility(View.GONE);
                    retry.setVisibility(View.VISIBLE);
                    retry.setText(R.string.retry);
                    return;
                }
                showPanel(R.string.working, R.string.fallback, getString(wasLive ? R.string.stalled : R.string.start_frame));
                session.timedOut(attempt, wasLive);
            } else video.postDelayed(this, 500);
        }
    };

    @Override public void onSurfaceTextureUpdated(SurfaceTexture texture) {
        if (watch == null) return;
        long now = SystemClock.uptimeMillis();
        streamLog.display(now);
        boolean live = watch.isLive();
        double fps = watch.frame(now);
        if ((!live || timedOut) && watch.isLive()) {
            if (timedOut) video.postDelayed(checkStream, 500);
            timedOut = false;
            streamLog.event("收到画面更新");
            if (fallback) Toast.makeText(this, getString(R.string.mode_fallback,
                    PreviewModes.describe(currentMode)), Toast.LENGTH_SHORT).show();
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
