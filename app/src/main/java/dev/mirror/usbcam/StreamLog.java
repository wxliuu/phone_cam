package dev.mirror.usbcam;

import static dev.mirror.usbcam.NativeStats.*;
import android.os.Build;
import android.os.SystemClock;
import java.util.ArrayDeque;
import java.util.Locale;

/** 单路预览的内存日志。USB 线程负责采样，主线程只更新屏显计数并读取快照。 */
final class StreamLog {
    private static final int MAX_LINES = 360;
    private static final String[] NAMES = ("BYTES TRANSFERS ERRORS TIMEOUTS SHORT_READ BAD_HEADER ERR_BIT FID_FLIP EOF_FLAG TRUNCATED FRAMES MJPEG COMPLETE BAD_SOI BAD_EOI DECODED FAILED "
            + "HEADER_FAIL SIZE_FAIL BODY_FAIL QUEUE_DROP POSTED POST_FAIL TRANSPORT PROBE_BYTES EFFECTIVE_BYTES FRAME_MAX INTERVAL W H FORMAT START_RC PROBE_RC "
            + "LAST_USB SUBMIT_ERRORS FIRST_USB FIRST_FRAME FIRST_DECODE DECODE_US LAST_DECODE SELECT_RC IN_BYTES LAST_SIZE MAX_SIZE SAFETY_CAP NEGOTIATED BAD_CONTROL LAST_CONTROL USB_EMPTY").split(" ");
    private final ArrayDeque<String> records = new ArrayDeque<>();
    private final long[] previous = new long[COUNT];
    private String deviceId = "", bulkPolicy = "", selection = "", lastEvent = "", summary = "";
    private long started, lastSample, displayed, lastDisplayed, firstDisplayMs;
    private int generation;

    synchronized void event(String text) {
        lastEvent = text;
        record(SystemClock.uptimeMillis(), text);
    }

    synchronized void connect(int vid, int pid, boolean negotiated) {
        selection = summary = "";
        previous[TRANSPORT] = 0;
        deviceId = String.format(Locale.US, "%04X:%04X", vid, pid);
        bulkPolicy = negotiated ? "Bulk 协商值" : "Bulk 16 KiB";
        event("连接 " + deviceId + " · " + bulkPolicy);
    }

    synchronized boolean isIsochronous() { return previous[TRANSPORT] == 2; }

    synchronized void start(String hint, long now) {
        generation++;
        lastSample = started = now;
        displayed = lastDisplayed = firstDisplayMs = 0;
        java.util.Arrays.fill(previous, 0);
        selection = hint;
        summary = "";
        event("打开相机，初始请求 " + hint);
    }

    synchronized void request(String mode) {
        selection = mode;
        event("请求 " + mode);
    }

    synchronized void display(long now) {
        if (displayed++ == 0) firstDisplayMs = now - started;
    }

    private void record(long now, String line) {
        if (records.size() == MAX_LINES) records.removeFirst();
        records.addLast(now + " #" + generation + " " + line);
    }

    private static String ms(long us) {
        return us == 0 ? "—" : String.format(Locale.US, "%.1f", us / 1000.0);
    }

    private static String link(long type) {
        return type == 1 ? "Bulk" : type == 2 ? "ISO" : "待协商";
    }

    synchronized void sample(long[] data, long now, boolean end) {
        long dt = Math.max(1, now - lastSample);
        double hz = 1000.0 / dt;
        double megabytes = (data[BYTES] - previous[BYTES]) * hz / 1_000_000.0;
        double frames = (data[FRAMES] - previous[FRAMES]) * hz;
        double decoded = (data[DECODED] - previous[DECODED]) * hz;
        double screen = (displayed - lastDisplayed) * hz;
        long tries = data[DECODED] + data[FAILED];
        String actual = data[INTERVAL] == 0 ? "—" : String.format(Locale.US, "%d × %d @ %.2f",
                data[W], data[H], 10000000.0 / data[INTERVAL]);
        String jpeg = data[FORMAT] == 5 ? "YUY2 · 无 JPEG 解码" : String.format(Locale.US,
                "JPEG 首尾齐全  %d / %d\n解码  %.1f fps · 成功 %d / 失败 %d\n头部 / 尺寸 / 数据错误  %d / %d / %d",
                data[COMPLETE], data[MJPEG], decoded, data[DECODED], data[FAILED],
                data[HEADER_FAIL], data[SIZE_FAIL], data[BODY_FAIL]);
        if (tries > 0) jpeg += String.format(Locale.US, "\n成功率 %.1f%% · 平均 %.2f ms",
                100.0 * data[DECODED] / tries, data[DECODE_US] / (tries * 1000.0));
        // 最后的短采样仍写入文件，界面保留上一完整周期，避免误读瞬时速率。
        if (!end || dt >= 500 || summary.isEmpty()) {
            summary = String.format(Locale.US,
                    "%s · 协商 %s\n载荷上报 / 生效  %d / %d B%s\n"
                    + "USB  %.3f MB/s · 错误 %d · 超时 %d\n组帧  %.1f fps · 头异常 %d · ERR %d\n"
                    + "FID 换帧 / 截断  %d / %d\n%s\n送显 / 失败  %d / %d · 队列丢帧 %d\n"
                    + "屏幕更新  %.1f fps\n首次收包 / 组帧 / 解码 (ms)\n%s / %s / %s",
                    link(data[TRANSPORT]), actual, data[PROBE_BYTES], data[EFFECTIVE_BYTES],
                    data[SAFETY_CAP] == 0 ? "" : " (安全上限)", megabytes,
                    data[ERRORS] + data[SUBMIT_ERRORS], data[TIMEOUTS], frames, data[BAD_HEADER],
                    data[ERR_BIT], data[FID_FLIP], data[TRUNCATED], jpeg, data[POSTED], data[POST_FAIL],
                    data[QUEUE_DROP], screen, ms(data[FIRST_USB]), ms(data[FIRST_FRAME]), ms(data[FIRST_DECODE]));
        }
        StringBuilder line = new StringBuilder(String.format(Locale.US,
                "%s dt_ms=%d MBps=%.4f assembled_fps=%.2f decoded_fps=%.2f display_fps=%.2f display=%d first_display_ms=%d",
                end ? "END" : "SAMPLE", dt, megabytes, frames, decoded, screen, displayed, firstDisplayMs));
        for (int i = 0; i < COUNT; i++) line.append(' ').append(NAMES[i]).append('=').append(data[i]);
        record(now, line.toString());
        System.arraycopy(data, 0, previous, 0, COUNT);
        lastDisplayed = displayed;
        lastSample = now;
    }

    synchronized String current() {
        if (generation == 0) return lastEvent;
        String device = deviceId + "  ·  " + (isIsochronous() ? "ISO" : bulkPolicy);
        return device + "\n" + selection + "\n" + lastEvent + "\n\n" + summary;
    }

    synchronized String export() {
        StringBuilder report = new StringBuilder("PhoneCam v").append(BuildConfig.VERSION_NAME)
                .append(" | Android API ").append(Build.VERSION.SDK_INT)
                .append(" | ").append(Build.MANUFACTURER).append(' ').append(Build.MODEL)
                .append(" | ").append(Build.HARDWARE).append('\n')
                .append("uptime_ms #attempt | counters are cumulative per attempt, rates per dt_ms\n")
                .append("FIRST_USB, FIRST_FRAME, FIRST_DECODE, DECODE_US in us. INTERVAL in 100 ns. 0 time = unavailable.\n")
                .append("TRANSPORT 1=Bulk 2=ISO, NEGOTIATED 0=16KiB 1=device, FORMAT 7=MJPEG 5=YUY2.\n")
                .append("FRAMES=assembled, COMPLETE=SOI+EOI present, DECODED=JPEG success. SHORT_READ can be normal.\n")
                .append("LAST_USB: 1=error 2=timeout 4=stall 5=removed 6=overflow, negative=submit rc.\n")
                .append(current()).append("\n\n");
        for (String line : records) report.append(line).append('\n');
        return report.toString();
    }
}
