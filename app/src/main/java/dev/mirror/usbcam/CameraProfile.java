package dev.mirror.usbcam;

import android.content.Context;
import android.content.SharedPreferences;
import com.serenegiant.usb.Size;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

/** 在 USB 授权后读取。无序列号时同款相机按 VID/PID 共用设置。 */
final class CameraProfile {
    private final SharedPreferences prefs;

    CameraProfile(Context context, int vendor, int product, String serial) {
        String id = vendor + "_" + product;
        if (serial != null && !serial.trim().isEmpty()) {
            id += "_" + UUID.nameUUIDFromBytes(serial.getBytes(StandardCharsets.UTF_8));
        }
        prefs = context.getSharedPreferences("uvc_" + id, Context.MODE_PRIVATE);
    }

    String preferredKey() { return prefs.getString("mode", null); }
    // v1.1.1 未持久化 Bulk 选项，升级与首次连接都从设备协商值开始。
    boolean useNegotiatedBulk() { return prefs.getBoolean("negotiated_bulk", true); }

    void setNegotiatedBulk(boolean enabled) {
        prefs.edit().putBoolean("negotiated_bulk", enabled).apply();
    }

    int rotation() { return prefs.getInt("rotation", 0); }
    boolean mirror() { return prefs.getBoolean("mirror", false); }

    void setOrientation(int rotation, boolean mirror) {
        prefs.edit().putInt("rotation", rotation).putBoolean("mirror", mirror).apply();
    }

    void saveMode(Size mode) {
        prefs.edit().putString("mode", mode == null ? null : PreviewModes.key(mode)).apply();
    }
}
