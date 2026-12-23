package dev.mirror.usbcam;

import com.serenegiant.usb.Size;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

// 两台实物在 Windows USB 描述符中声明的全部离散帧率。
final class CameraFixtures {
    static List<Size> sc532() {
        return PreviewModes.enumerate(Arrays.asList(
                mode(7, 3840, 2160, 30), mode(7, 2560, 1440, 30),
                mode(7, 1920, 1080, 60, 30), mode(7, 1280, 720, 30),
                mode(7, 640, 480, 30), mode(7, 3264, 2448, 30)));
    }

    static List<Size> usbHd() {
        List<Size> all = new ArrayList<>();
        for (int[] wh : new int[][]{{1280,720}, {848,480}, {800,600}, {160,120},
                {352,288}, {320,240}, {640,360}, {640,480}}) {
            int w = wh[0], h = wh[1];
            all.add(mode(7, w, h, 30));
            if (w == 1280) all.add(mode(5, w, h, 10, 5));
            else if (w > 640) all.add(mode(5, w, h, 15, 10, 5));
            else all.add(mode(5, w, h, 30));
        }
        return PreviewModes.enumerate(all);
    }

    static Size mode(int type, int w, int h, Integer... fps) {
        return new Size(type, w, h, fps[0], Arrays.asList(fps));
    }
}
