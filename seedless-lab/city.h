// SPDX-License-Identifier: GPL-3.0-or-later
#include <stdint.h>
static unsigned lab_target=6;
static void lab_adjust(int fps){
    // Aim for about 50 rendered frames/s without reducing the stock cadence at low rates.
    unsigned target=fps<400?6u:fps>=550?10u:(unsigned)(fps/50-1);
    __atomic_store_n(&lab_target,target,__ATOMIC_RELAXED);
}
static unsigned lab_pair_limit=6;
static void lab_set_pair(int limit){
    __atomic_store_n(&lab_pair_limit,limit>=3 && limit<=11 ? (unsigned)limit : 6u,__ATOMIC_RELAXED);
}
static unsigned lab_limit(unsigned step,int external,int wifi){
    if(step==25000u && !external && !wifi) return __atomic_load_n(&lab_pair_limit,__ATOMIC_RELAXED);
    return step==1 && !external && !wifi ? __atomic_load_n(&lab_target,__ATOMIC_RELAXED) : 6u;
}
static unsigned lab_next(unsigned current,unsigned limit){
    return current>=limit ? 0u : current+1u;
}
#ifdef __ANDROID__
#include <jni.h>
JNIEXPORT void JNICALL Java_com_seedlessds_app_emu_LabMeter_pairLimit(JNIEnv *env,jobject obj,jint limit){
    (void)env;(void)obj;
    lab_set_pair(limit);
}
JNIEXPORT void JNICALL Java_com_seedlessds_app_emu_LabMeter_tune(JNIEnv *env,jobject obj,jint fps){
    (void)env;(void)obj;
    lab_adjust(fps);
}
#endif
