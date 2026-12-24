package dev.mirror.usbcam;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.hardware.usb.UsbConstants;
import android.hardware.usb.UsbDevice;
import android.os.Handler;
import android.os.SystemClock;
import android.util.Log;
import android.view.Surface;

import com.serenegiant.usb.DeviceFilter;
import com.serenegiant.usb.Size;
import com.serenegiant.usb.USBMonitor;
import com.serenegiant.usb.UVCCamera;
import com.serenegiant.usb.UVCParam;

import java.util.List;

/** 每次预览使用一个会话。USB 回调、相机操作和释放均在同一个带 Looper 的线程中串行执行。 */
final class CameraSession implements USBMonitor.OnDeviceConnectListener {
    private static final String TAG = "UsbViewer";
    private final MainActivity owner;
    private final Context context;
    private final Handler io;
    private final Surface surface;
    private final StreamLog log;
    private final long[] counters = new long[NativeStats.COUNT];
    private boolean collecting;
    private final Runnable sampler = new Runnable() {
        @Override public void run() {
            if (!collecting || stopped) return;
            snapshot(false);
            io.postDelayed(this, 1000);
        }
    };
    private final UsbDevice requestedDevice;
    private boolean overrideMode;
    private final Size requestedMode;
    private USBMonitor monitor;
    private UsbDevice selected;
    private USBMonitor.UsbControlBlock connection;
    private UVCCamera camera;
    private CameraProfile profile;
    private boolean negotiatedBulk;
    private String preferredKey;
    private Size initialHint;
    private PreviewModes.Attempts attempts;
    private int attempt;
    private volatile boolean stopped;

    CameraSession(MainActivity owner, Handler io, Surface surface, UsbDevice requestedDevice,
                  boolean overrideMode, Size requestedMode, StreamLog log) {
        this.owner = owner;
        this.context = owner.getApplicationContext();
        this.io = io;
        this.surface = surface;
        this.requestedDevice = requestedDevice;
        this.overrideMode = overrideMode;
        this.requestedMode = requestedMode;
        this.log = log;
    }

    private void snapshot(boolean end) {
        NativeStats.read(counters);
        log.sample(counters, SystemClock.uptimeMillis(), end);
    }

    private void ui(Runnable task) {
        owner.runOnUiThread(() -> {
            if (!stopped) task.run();
        });
    }

    void start() {
        io.post(() -> {
            if (stopped) return;
            try {
                monitor = new USBMonitor(context, this, io);
                monitor.setDeviceFilter(new DeviceFilter(-1, -1, UsbConstants.USB_CLASS_VIDEO,
                        -1, -1, null, null, null));
                monitor.register();
                findCamera();
            } catch (RuntimeException e) {
                Log.e(TAG, "USB monitor", e);
                fail(R.string.open_failed);
            }
        });
    }

    @Override public void onAttach(UsbDevice device) {
        if (!stopped && selected == null) findCamera();
    }

    private void findCamera() {
        selected = chooseDevice(monitor.getDeviceList(), requestedDevice);
        if (selected == null) {
            ui(owner::waiting);
            return;
        }
        UsbDevice device = selected;
        boolean askCamera = context.checkSelfPermission(Manifest.permission.CAMERA)
                != PackageManager.PERMISSION_GRANTED;
        boolean askUsb = !monitor.hasPermission(device);
        ui(() -> owner.connecting(device, askCamera, askUsb));
        if (!askCamera) requestUsb();
    }

    private static boolean matches(UsbDevice device, UsbDevice requested) {
        return requested != null && device.equals(requested) && device.getVendorId() == requested.getVendorId()
                && device.getProductId() == requested.getProductId();
    }

    static UsbDevice chooseDevice(List<UsbDevice> devices, UsbDevice requested) {
        UsbDevice first = null;
        for (UsbDevice device : devices) {
            if (matches(device, requested)) return device;
            if (first == null || (device.getVendorId() == 0x1e45 && device.getProductId() == 0x8022)) {
                first = device;
            }
        }
        return first;
    }

    void listCameras() {
        io.post(() -> {
            if (stopped || monitor == null) return;
            List<UsbDevice> devices = monitor.getDeviceList();
            ui(() -> owner.showCameras(devices));
        });
    }

    void cameraGranted() {
        io.post(() -> {
            if (!stopped && selected != null && connection == null) requestUsb();
        });
    }

    private void requestUsb() {
        try {
            monitor.requestPermission(selected);
        } catch (RuntimeException e) {
            Log.w(TAG, "USB permission", e);
            fail(R.string.usb_denied);
        }
    }

    @Override public void onDeviceOpen(UsbDevice device, USBMonitor.UsbControlBlock block, boolean fresh) {
        if (stopped || !device.equals(selected) || !monitor.hasPermission(device)) {
            block.close(true);
            return;
        }
        if (connection != null) return;
        // 控制块只弱引用 UsbDevice。保留回调中的同一实例，保证重新协商时仍然有效。
        selected = device;
        connection = block;
        attempts = null;
        profile = new CameraProfile(context, device.getVendorId(), device.getProductId(),
                block.getSerial());
        // 授权后才有稳定的相机标识。开流失败时仍允许切换这台相机的策略。
        CameraProfile current = profile;
        // 每次连接固定一份策略，确保重试时与日志中记录的策略一致。
        negotiatedBulk = current.useNegotiatedBulk();
        log.connect(device.getVendorId(), device.getProductId(), negotiatedBulk);
        ui(() -> owner.bindProfile(current));
        boolean changed = overrideMode && matches(device, requestedDevice);
        overrideMode = false;
        preferredKey = profile.preferredKey();
        if (changed) {
            preferredKey = requestedMode == null ? null : PreviewModes.key(requestedMode);
            // 手动档立即保存，便于在失败重连和切换 Bulk 策略时复用相同的请求。
            profile.saveMode(requestedMode);
        }
        initialHint = changed && requestedMode != null ? requestedMode
                : PreviewModes.initialHint(device.getVendorId(), device.getProductId());
        tryNextMode();
    }

    private void tryNextMode() {
        while (!stopped) {
            releaseCamera();
            if (attempts != null && attempts.current() == null) {
                fail(preferredKey == null ? R.string.no_frames : R.string.manual_rejected);
                return;
            }
            try {
                Size target = attempts == null ? initialHint : attempts.current();
                NativeStats.begin(negotiatedBulk);
                log.start(PreviewModes.describe(target), SystemClock.uptimeMillis());
                collecting = true;
                camera = new UVCCamera(new UVCParam(target, UVCCamera.getRecommendedPlatformQuirks()));
                int result = camera.open(connection);
                // 使用 libusb 打开当前相机时已查询的速率，无需再次打开设备或等待首帧。
                NativeStats.read(counters);
                log.setUsbLink(counters);
                if (result != 0) {
                    Log.w(TAG, "UVC open: " + result);
                    log.event("打开失败 rc=" + result);
                    fail(result == UVCCamera.UVC_ERROR_BUSY ? R.string.busy : R.string.open_failed);
                    return;
                }
                if (attempts == null) {
                    List<Size> available = PreviewModes.enumerate(camera.getSupportedSizeList());
                    attempts = new PreviewModes.Attempts(available, preferredKey);
                    if (attempts.current() == null) {
                        fail(R.string.unsupported);
                        return;
                    }
                    boolean automatic = PreviewModes.find(available, preferredKey) == null;
                    if (automatic && preferredKey != null) {
                        log.event("旧档位已不在设备能力列表，恢复自动 " + preferredKey);
                        profile.saveMode(null);
                        preferredKey = null;
                    }
                    StringBuilder list = new StringBuilder("能力 type/w/h/fps");
                    for (Size item : available) list.append(' ').append(PreviewModes.key(item));
                    log.event(list.toString());
                    ui(() -> owner.available(available, automatic));
                }
                Size mode = attempts.current();
                log.request((preferredKey == null ? "自动 " : "锁定 ") + PreviewModes.describe(mode));
                try {
                    camera.setPreviewSize(mode);
                    if (stopped || !surface.isValid()) return;
                    camera.setPreviewDisplay(surface);
                    camera.startPreview();
                } catch (RuntimeException e) {
                    Log.w(TAG, "Mode rejected: " + mode, e);
                    log.event("启动失败 " + e.getClass().getSimpleName());
                    attempts.advance(false);
                    continue;
                }
                int token = ++attempt;
                io.postDelayed(sampler, 1000);
                boolean fallback = attempts.isFallback();
                ui(() -> owner.receiving(mode, token, fallback));
                return;
            } catch (RuntimeException | LinkageError e) {
                Log.e(TAG, "Starting preview", e);
                log.event("打开异常 " + e.getClass().getSimpleName());
                fail(R.string.open_failed);
                return;
            }
        }
    }

    void timedOut(int token, boolean wasLive) {
        io.post(() -> {
            if (stopped || camera == null || token != attempt) return;
            attempts.advance(wasLive);
            tryNextMode();
        });
    }

    @Override public void onCancel(UsbDevice device) {
        if (!stopped && device != null && device.equals(selected)) fail(R.string.usb_denied);
    }

    @Override public void onError(UsbDevice device, USBMonitor.USBException e) {
        if (!stopped && device != null && device.equals(selected)) {
            Log.w(TAG, "USB device", e);
            fail(R.string.open_failed);
        }
    }

    @Override public void onDeviceClose(UsbDevice device, USBMonitor.UsbControlBlock block) {
        if (!stopped && connection == block) disconnected(device);
    }

    @Override public void onDetach(UsbDevice device) {
        if (!stopped) disconnected(device);
    }

    private void disconnected(UsbDevice device) {
        if (device == null || !device.equals(selected)) return;
        overrideMode = false;
        selected = null;
        log.disconnect();
        ui(owner::waiting);
        releaseConnection();
        findCamera();
    }

    private void fail(int message) {
        log.event(context.getString(message));
        ui(() -> owner.failed(message));
        releaseConnection();
    }

    private void releaseCamera() {
        io.removeCallbacks(sampler);
        if (collecting) {
            snapshot(true);
            collecting = false;
        }
        if (camera != null) {
            camera.destroy(true);
            camera = null;
        }
    }

    private void releaseConnection() {
        releaseCamera();
        if (connection != null) {
            connection.close(true);
            connection = null;
        }
    }

    void stop() {
        stopped = true;
        io.post(() -> {
            releaseConnection();
            if (selected != null) log.disconnect();
            if (monitor != null) monitor.destroy();
            surface.release();
        });
    }
}
