// SPDX-License-Identifier: GPL-3.0-or-later
#include <stdint.h>
static uint64_t lab_count;
static inline void lab_tick(void) {
    __atomic_fetch_add(&lab_count, 1, __ATOMIC_RELAXED);
}
static inline uint64_t lab_read(void) {
    return __atomic_load_n(&lab_count, __ATOMIC_RELAXED);
}
#ifdef __ANDROID__
#include <jni.h>
JNIEXPORT jlong JNICALL Java_com_seedlessds_app_emu_LabMeter_frames(JNIEnv *env, jobject owner) {
    (void)env;
    (void)owner;
    return (jlong)lab_read();
}
#endif
