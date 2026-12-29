// SPDX-License-Identifier: GPL-3.0-or-later
#include <stdint.h>
static unsigned lab_target=6;
static void lab_adjust(int fps){
    // Aim for about 42 rendered frames/s without reducing the stock cadence at low rates.
    unsigned target=fps<336?6u:fps>=630?14u:(unsigned)(fps/42-1);
    __atomic_store_n(&lab_target,target,__ATOMIC_RELAXED);
}
static unsigned lab_limit(unsigned step,int external,int wifi){
    return step==1 && !external && !wifi ? __atomic_load_n(&lab_target,__ATOMIC_RELAXED) : 6u;
}
static unsigned lab_next(unsigned current,unsigned limit){
    return current>=limit ? 0u : current+1u;
}
#ifdef __ANDROID__
#include <jni.h>
JNIEXPORT void JNICALL Java_com_seedlessds_app_emu_LabMeter_tune(JNIEnv *env,jobject obj,jint fps){
    (void)env;(void)obj;
    lab_adjust(fps);
}
#endif
