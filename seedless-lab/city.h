// SPDX-License-Identifier: GPL-3.0-or-later
#include <stdint.h>
static unsigned lab_city;
static unsigned lab_limit(unsigned step,int external,int wifi){
    return step==1 && !external && !wifi && __atomic_load_n(&lab_city,__ATOMIC_RELAXED) ? 10u : 6u;
}
static unsigned lab_next(unsigned current,unsigned limit){
    return current>=limit ? 0u : current+1u;
}
#ifdef __ANDROID__
#include <jni.h>
JNIEXPORT void JNICALL Java_com_seedlessds_app_emu_LabMeter_city(JNIEnv *env,jobject obj,jboolean enabled){
    (void)env;(void)obj;
    __atomic_store_n(&lab_city,enabled!=0,__ATOMIC_RELAXED);
}
#endif
