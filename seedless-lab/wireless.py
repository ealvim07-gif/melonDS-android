# SPDX-License-Identifier: GPL-3.0-or-later
# Applied to the pinned Seedless and melonDS sources by prepare.py.
radio=Path("core/third_party/melonds_wifi")
for name in ("WifiAP.cpp","WifiAP.h"):
    shutil.copy(Path("../melon/src")/name,radio)
shutil.copy(here/"Reborn.h",radio)
ap=radio/"WifiAP.cpp"
edit(ap,'#include "NDS.h"','#include "Reborn.h"')
edit(ap,'const char* WifiAP::APName = "melonAP";','const char* WifiAP::APName = "Reborn";')
edit(ap,'    if (data[9] != APChannel)','    if (len < 36 || len > 1580 || data[9] != APChannel)')
edit(ap,'int lan_len = (len - 30 - 4) + 14;', 'if (len < 48) return 0;\n                int lan_len = len - 12 - 32 - 4 + 14;')
edit(ap,'Platform::Net_SendPacket(LANBuffer, lan_len, UserData);','static_cast<reborn::Link*>(UserData)->input(LANBuffer, lan_len);')
ap.write_text(ap.read_text().replace('Platform::Net_RecvPacket(LANBuffer, UserData)','static_cast<reborn::Link*>(UserData)->receive(LANBuffer)'))
edit(ap,'    SeqNo = 0x0120;', '    SeqNo = 0x0120;\n    static_cast<reborn::Link*>(UserData)->reset();')
edit(radio/"Wifi.h","    seedless_wifi_callbacks_t Host;","    seedless_wifi_callbacks_t Host;\n    class WifiAP* localAP = nullptr;")
wifi=radio/"Wifi.cpp"
edit(wifi,'#include "Platform.h"','#include "Platform.h"\n#include "WifiAP.h"\n#include "Reborn.h"\nnamespace { reborn::Link localLink; }')
edit(wifi,"void Wifi::Reset()\n{","void Wifi::Reset()\n{\n    if (!Host.send && !localAP) localAP = new WifiAP(this,&localLink);\n    if(localAP) localAP->Reset();")
edit(wifi,"Wifi::~Wifi()\n{","Wifi::~Wifi()\n{\n    if(localAP){delete localAP;localLink.reset();}")
edit(wifi,"    case 3:\n        Platform::MP_SendPacket(TXBuffer, 12+len, USTimestamp, &Host);","    case 3:\n        if(localAP && !IsMP) localAP->SendPacket(TXBuffer,12+len);\n        else Platform::MP_SendPacket(TXBuffer, 12+len, USTimestamp, &Host);")
edit(wifi,"            rxlen = Platform::MP_RecvPacket(RXBuffer, &timestamp, &Host);","            rxlen = localAP && !IsMP ? localAP->RecvPacket(RXBuffer) : Platform::MP_RecvPacket(RXBuffer, &timestamp, &Host);")
edit(wifi,"void Wifi::MSTimer()\n{","void Wifi::MSTimer()\n{\n    if(localAP && !IsMP) localAP->MSTimer();")
edit("core/src/wifi/CMakeLists.txt","add_library(seedless_wifi STATIC","add_library(seedless_wifi STATIC\n    "+str(radio.resolve()/"WifiAP.cpp"))
wc="core/src/wifi/wifi_core.c"
edit(wc,'static int active;', '''static int active;
static int lab_wfc;
#ifdef __ANDROID__
#include <jni.h>
JNIEXPORT void JNICALL Java_com_seedlessds_app_emu_LabMeter_setWfc(JNIEnv *env,jobject obj,jboolean on){
    (void)env; (void)obj;
    __atomic_store_n(&lab_wfc,on!=0,__ATOMIC_RELEASE);
}
#endif
static int lab_online(void){return __atomic_load_n(&lab_wfc,__ATOMIC_ACQUIRE);}''')
edit(wc,'if (!seedless_mp_enabled()) return;', 'if (!seedless_mp_enabled() && !lab_online()) return;')
edit(wc,'    seedless_mp_mac(firmware + 0x36);','    if (seedless_mp_enabled()) seedless_mp_mac(firmware + 0x36);')
edit(wc,'    if (!seedless_mp_enabled()) return 0;', '''    int mp = seedless_mp_enabled();
    if (!mp && !lab_online()) return 0;
    if (!mp) wifi_core_prepare_firmware(machine->bus.firmware_image);''')
edit(wc,'    seedless_mp_bind(&callbacks);','    if (mp) seedless_mp_bind(&callbacks);')
edit(wc,'    const seedless_wm_host host = {','    if(mp) {\n    const seedless_wm_host host = {')
edit(wc,'    seedless_mp_bind_wm(machine);','    seedless_mp_bind_wm(machine);\n    }')

edit(ap,"    data += 12;", "    static_cast<reborn::Link*>(UserData)->activity();\n    data += 12;")
edit(wifi,'namespace { reborn::Link localLink; }','''namespace { reborn::Link localLink; }
extern "C" int lab_radio_busy(void){return localLink.busy();}
''')
edit(wc,"static int lab_wfc;",'''static int lab_wfc;
extern int lab_radio_busy(void);
int lab_wfc_busy(void){
    return __atomic_load_n(&lab_wfc,__ATOMIC_ACQUIRE) && lab_radio_busy();
}
#ifdef __ANDROID__
#include <jni.h>
JNIEXPORT jboolean JNICALL Java_com_seedlessds_app_emu_LabMeter_networkBusy(JNIEnv* env,jobject obj){
    (void)env;(void)obj;
    return lab_wfc_busy() ? JNI_TRUE : JNI_FALSE;
}
#endif''')
