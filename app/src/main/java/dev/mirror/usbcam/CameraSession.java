package dev.mirror.usbcam;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.hardware.usb.UsbConstants;
import android.hardware.usb.UsbDevice;
import android.os.Handler;
import android.util.Log;
import android.view.Surface;

import com.serenegiant.usb.DeviceFilter;
import com.serenegiant.usb.Size;
import com.serenegiant.usb.USBMonitor;
import com.serenegiant.usb.UVCCamera;
import com.serenegiant.usb.UVCParam;

import java.util.Collections;
import java.util.List;

/** 每次预览使用一个会话。USB 回调、相机操作和释放均在同一个带 Looper 的线程中串行执行。 */
final class CameraSession implements USBMonitor.OnDeviceConnectListener {
    private static final String TAG = "UsbViewer";
    private final MainActivity owner;
    private final Context context;
    private final Handler io;
    private final Surface surface;
    private final PreviewModes.Preference preference;
    private USBMonitor monitor;
    private UsbDevice selected;
    private USBMonitor.UsbControlBlock connection;
    private UVCCamera camera;
    private List<Size> modes = Collections.emptyList();
    private int nextIndex;
    private int attempt;
    private volatile boolean stopped;

    CameraSession(MainActivity owner, Handler io, Surface surface, PreviewModes.Preference preference) {
        this.owner = owner;
        this.context = owner.getApplicationContext();
        this.io = io;
        this.surface = surface;
        this.preference = preference;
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
        for (UsbDevice device : monitor.getDeviceList()) {
            if (selected == null) selected = device;
            if (device.getVendorId() == 0x1e45 && device.getProductId() == 0x8022) {
                selected = device;
                break;
            }
        }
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
        nextIndex = 0;
        modes = Collections.emptyList();
        tryNextMode();
    }

    private void tryNextMode() {
        while (!stopped) {
            releaseCamera();
            if (!modes.isEmpty() && nextIndex >= modes.size()) {
                fail(R.string.no_frames);
                return;
            }
            try {
                Size target = modes.isEmpty() ? null : modes.get(nextIndex);
                camera = new UVCCamera(new UVCParam(target, UVCCamera.getRecommendedPlatformQuirks()));
                int result = camera.open(connection);
                if (result != 0) {
                    Log.w(TAG, "UVC open: " + result);
                    fail(result == UVCCamera.UVC_ERROR_BUSY ? R.string.busy : R.string.open_failed);
                    return;
                }
                if (modes.isEmpty()) {
                    modes = PreviewModes.candidates(camera.getSupportedSizeList(), preference);
                    if (modes.isEmpty()) {
                        fail(R.string.unsupported);
                        return;
                    }
                }
                Size mode = modes.get(nextIndex++);
                try {
                    camera.setPreviewSize(mode);
                } catch (IllegalArgumentException e) {
                    Log.w(TAG, "Mode rejected: " + mode, e);
                    continue;
                }
                if (stopped || !surface.isValid()) return;
                camera.setPreviewDisplay(surface);
                camera.startPreview();
                int token = ++attempt;
                boolean fallback = nextIndex > 1;
                ui(() -> owner.receiving(mode, token, fallback));
                return;
            } catch (RuntimeException | LinkageError e) {
                Log.e(TAG, "Starting preview", e);
                fail(R.string.open_failed);
                return;
            }
        }
    }

    void timedOut(int token) {
        io.post(() -> {
            if (!stopped && camera != null && token == attempt) tryNextMode();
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
        selected = null;
        ui(owner::waiting);
        releaseConnection();
        findCamera();
    }

    private void fail(int message) {
        ui(() -> owner.failed(message));
        releaseConnection();
    }

    private void releaseCamera() {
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
            if (monitor != null) monitor.destroy();
            surface.release();
        });
    }
}
