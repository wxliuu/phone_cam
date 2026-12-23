#include "pc_stats.h"
#include <jni.h>

// 应用同一时间只允许一路预览。USB 和解码线程只计数，Java 每秒采样一次。
int64_t pc_values[PC_COUNT] __attribute__((aligned(8)));
static int64_t start_us;
static int negotiated;

JNIEXPORT void JNICALL Java_dev_mirror_usbcam_NativeStats_begin(JNIEnv *env, jclass cls, jboolean standard) {
    for (int i = 0; i < PC_COUNT; ++i) pc_set(i, 0);
    __atomic_store_n(&start_us, pc_now_us(), __ATOMIC_RELAXED);
    __atomic_store_n(&negotiated, standard, __ATOMIC_RELAXED);
    pc_set(PC_NEGOTIATED, standard);
}

JNIEXPORT void JNICALL Java_dev_mirror_usbcam_NativeStats_read(JNIEnv *env, jclass cls, jlongArray out) {
    if (!out || (*env)->GetArrayLength(env, out) != PC_COUNT) {
        (*env)->ThrowNew(env, (*env)->FindClass(env, "java/lang/IllegalArgumentException"), "stats schema mismatch");
        return;
    }
    jlong snapshot[PC_COUNT];
    for (int i = 0; i < PC_COUNT; ++i) snapshot[i] = pc_get(i);
    (*env)->SetLongArrayRegion(env, out, 0, PC_COUNT, snapshot);
}

void pc_first(int index) {
    if (!pc_get(index)) {
        int64_t us = pc_now_us() - __atomic_load_n(&start_us, __ATOMIC_RELAXED);
        pc_set(index, us > 0 ? us : 1);
    }
}

uint32_t pc_bulk_limit(uint32_t reported) {
    // 16 个并发缓冲区，每个最多 1 MiB，避免异常固件返回值导致内存耗尽。
    uint32_t limit = __atomic_load_n(&negotiated, __ATOMIC_RELAXED) ? 1048576u : 16384u;
    if (reported > 1048576u && limit == 1048576u) pc_set(PC_SAFETY_CAP, 1);
    return reported > limit ? limit : reported;
}

void pc_frame(const uint8_t *data, size_t size, int is_mjpeg) {
    pc_first(PC_FIRST_FRAME);
    pc_inc(PC_FRAMES);
    pc_set(PC_LAST_SIZE, size);
    if ((int64_t)size > pc_get(PC_MAX_SIZE)) pc_set(PC_MAX_SIZE, size);
    if (!is_mjpeg) return;
    pc_inc(PC_MJPEG);
    // 仅检查边界标记，不复制或存储图像。允许 EOI 后少量填充。
    int soi = size >= 2 && data[0] == 0xff && data[1] == 0xd8;
    int eoi = 0;
    for (size_t end = size; end >= 4 && size - end <= 64; --end) {
        if (data[end - 2] == 0xff && data[end - 1] == 0xd9) { eoi = 1; break; }
    }
    if (!soi) pc_inc(PC_BAD_SOI);
    if (!eoi) pc_inc(PC_BAD_EOI);
    if (soi && eoi) pc_inc(PC_COMPLETE);
}
