#pragma once
#include <stdint.h>
#include <stddef.h>
#include <time.h>

#ifdef __cplusplus
extern "C" {
#endif
// 下标与 NativeStats.java 一致，所有计数器在一次打开前重置。
enum pc_index {
    PC_BYTES = 0,
    PC_TRANSFERS = 1,
    PC_ERRORS = 2,
    PC_TIMEOUTS = 3,
    PC_SHORT_READ = 4,
    PC_BAD_HEADER = 5,
    PC_ERR_BIT = 6,
    PC_FID_FLIP = 7,
    PC_EOF_FLAG = 8,
    PC_TRUNCATED = 9,
    PC_FRAMES = 10,
    PC_MJPEG = 11,
    PC_COMPLETE = 12,
    PC_BAD_SOI = 13,
    PC_BAD_EOI = 14,
    PC_DECODED = 15,
    PC_FAILED = 16,
    PC_HEADER_FAIL = 17,
    PC_SIZE_FAIL = 18,
    PC_BODY_FAIL = 19,
    PC_QUEUE_DROP = 20,
    PC_POSTED = 21,
    PC_POST_FAIL = 22,
    PC_TRANSPORT = 23,
    PC_PROBE_BYTES = 24,
    PC_EFFECTIVE_BYTES = 25,
    PC_FRAME_MAX = 26,
    PC_INTERVAL = 27,
    PC_W = 28,
    PC_H = 29,
    PC_FORMAT = 30,
    PC_START_RC = 31,
    PC_PROBE_RC = 32,
    PC_LAST_USB = 33,
    PC_SUBMIT_ERRORS = 34,
    PC_FIRST_USB = 35,
    PC_FIRST_FRAME = 36,
    PC_FIRST_DECODE = 37,
    PC_DECODE_US = 38,
    PC_LAST_DECODE = 39,
    PC_SELECT_RC = 40,
    PC_IN_BYTES = 41,
    PC_LAST_SIZE = 42,
    PC_MAX_SIZE = 43,
    PC_SAFETY_CAP = 44,
    PC_NEGOTIATED = 45,
    PC_BAD_CONTROL = 46,
    PC_LAST_CONTROL = 47,
    PC_USB_EMPTY = 48,
    PC_USB_SPEED = 49,
    PC_BCD_USB = 50,
    PC_COUNT
};
extern int64_t pc_values[PC_COUNT];
static inline void pc_set(int i, int64_t value) {
    __atomic_store_n(&pc_values[i], value, __ATOMIC_RELAXED);
}
static inline int64_t pc_get(int i) {
    return __atomic_load_n(&pc_values[i], __ATOMIC_RELAXED);
}
static inline void pc_add(int i, int64_t n) {
    __atomic_fetch_add(&pc_values[i], n, __ATOMIC_RELAXED);
}
static inline void pc_inc(int i) { pc_add(i, 1); }
static inline int64_t pc_now_us(void) {
    struct timespec ts;
    clock_gettime(CLOCK_MONOTONIC, &ts);
    return (int64_t)ts.tv_sec * 1000000 + ts.tv_nsec / 1000;
}
void pc_first(int index);
void pc_frame(const uint8_t *data, size_t size, int is_mjpeg);
uint32_t pc_bulk_limit(uint32_t reported);
#ifdef __cplusplus
}
#endif
