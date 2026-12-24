package dev.mirror.usbcam;

// 只在实际打开相机时加载，诊断页即使没有设备也能查看最近一次结果。
final class NativeStats {
    static final int BYTES = 0;
    static final int TRANSFERS = 1;
    static final int ERRORS = 2;
    static final int TIMEOUTS = 3;
    static final int SHORT_READ = 4;
    static final int BAD_HEADER = 5;
    static final int ERR_BIT = 6;
    static final int FID_FLIP = 7;
    static final int EOF_FLAG = 8;
    static final int TRUNCATED = 9;
    static final int FRAMES = 10;
    static final int MJPEG = 11;
    static final int COMPLETE = 12;
    static final int BAD_SOI = 13;
    static final int BAD_EOI = 14;
    static final int DECODED = 15;
    static final int FAILED = 16;
    static final int HEADER_FAIL = 17;
    static final int SIZE_FAIL = 18;
    static final int BODY_FAIL = 19;
    static final int QUEUE_DROP = 20;
    static final int POSTED = 21;
    static final int POST_FAIL = 22;
    static final int TRANSPORT = 23;
    static final int PROBE_BYTES = 24;
    static final int EFFECTIVE_BYTES = 25;
    static final int FRAME_MAX = 26;
    static final int INTERVAL = 27;
    static final int W = 28;
    static final int H = 29;
    static final int FORMAT = 30;
    static final int START_RC = 31;
    static final int PROBE_RC = 32;
    static final int LAST_USB = 33;
    static final int SUBMIT_ERRORS = 34;
    static final int FIRST_USB = 35;
    static final int FIRST_FRAME = 36;
    static final int FIRST_DECODE = 37;
    static final int DECODE_US = 38;
    static final int LAST_DECODE = 39;
    static final int SELECT_RC = 40;
    static final int IN_BYTES = 41;
    static final int LAST_SIZE = 42;
    static final int MAX_SIZE = 43;
    static final int SAFETY_CAP = 44;
    static final int NEGOTIATED = 45;
    static final int BAD_CONTROL = 46;
    static final int LAST_CONTROL = 47;
    static final int USB_EMPTY = 48;
    static final int USB_SPEED = 49;
    static final int BCD_USB = 50;
    static final int COUNT = 51;

    static {
        System.loadLibrary("jpeg-turbo212");
        System.loadLibrary("usb1.0");
        System.loadLibrary("uvc");
    }

    static native void begin(boolean negotiated);
    static native void read(long[] values);
}
