// GPL-3.0-or-later. Headless x86_64 fixture, no ROM or proprietary BIOS required.
#include <cerrno>
#include <cassert>
#include <chrono>
#include <cstdio>
#include <cstring>
#include <thread>
#include <unistd.h>
#include "NDS.h"
#include "net/LocalMP.h"

using namespace melonDS;
static LocalMP* linkMP;
static bool radio[2]{};
namespace melonDS::Platform {
#include "PlatformSync.inc"
struct Thread { std::thread worker; };
Thread* Thread_Create(std::function<void()> fn) { return new Thread{std::thread(fn)}; }
void Thread_Wait(Thread* t) { t->worker.join(); }
void Thread_Free(Thread* t) { delete t; }
void Sleep(u64 us) { usleep(us); }
u64 GetUSCount() { return std::chrono::duration_cast<std::chrono::microseconds>(std::chrono::steady_clock::now().time_since_epoch()).count(); }
u64 GetMSCount() { return GetUSCount()/1000; }
void SignalStop(StopReason,void*) { std::abort(); }
void Log(LogLevel,const char*,...) {}
void MP_Begin(void* u) { int i=*(int*)u; radio[i]=true; linkMP->Begin(i); }
void MP_End(void* u) { int i=*(int*)u; radio[i]=false; linkMP->End(i); }
int MP_SendPacket(u8* d,int n,u64 ts,void* u){return linkMP->SendPacket(*(int*)u,d,n,ts);}
int MP_RecvPacket(u8* d,u64* ts,void* u){return linkMP->RecvPacket(*(int*)u,d,ts);}
int MP_SendCmd(u8* d,int n,u64 ts,void* u){return linkMP->SendCmd(*(int*)u,d,n,ts);}
int MP_SendReply(u8* d,int n,u64 ts,u16 a,void* u){return linkMP->SendReply(*(int*)u,d,n,ts,a);}
int MP_SendAck(u8* d,int n,u64 ts,void* u){return linkMP->SendAck(*(int*)u,d,n,ts);}
int MP_RecvHostPacket(u8* d,u64* ts,void* u){return linkMP->RecvHostPacket(*(int*)u,d,ts);}
u16 MP_RecvReplies(u8* d,u64 ts,u16 mask,void* u){return linkMP->RecvReplies(*(int*)u,d,ts,mask);}
// The fixture has no filesystem, external network, camera or microphone.
std::string GetLocalFilePath(const std::string& filename) { return {}; }
FileHandle* OpenFile(const std::string& path, FileMode mode) { return {}; }
FileHandle* OpenLocalFile(const std::string& path, FileMode mode) { return {}; }
bool FileExists(const std::string& name) { return {}; }
bool LocalFileExists(const std::string& name) { return {}; }
bool CheckFileWritable(const std::string& filepath) { return {}; }
bool CheckLocalFileWritable(const std::string& filepath) { return {}; }
bool CloseFile(FileHandle* file) { return {}; }
bool IsEndOfFile(FileHandle* file) { return {}; }
bool FileReadLine(char* str, int count, FileHandle* file) { return {}; }
u64 FilePosition(FileHandle* file) { return {}; }
bool FileSeek(FileHandle* file, s64 offset, FileSeekOrigin origin) { return {}; }
void FileRewind(FileHandle* file) { }
u64 FileRead(void* data, u64 size, u64 count, FileHandle* file) { return {}; }
bool FileFlush(FileHandle* file) { return {}; }
u64 FileWrite(const void* data, u64 size, u64 count, FileHandle* file) { return {}; }
u64 FileWriteFormatted(FileHandle* file, const char* fmt, ...) { return {}; }
u64 FileLength(FileHandle* file) { return {}; }
void WriteNDSSave(const u8* savedata, u32 savelen, u32 writeoffset, u32 writelen, void* userdata) { }
void WriteGBASave(const u8* savedata, u32 savelen, u32 writeoffset, u32 writelen, void* userdata) { }
void WriteFirmware(const Firmware& firmware, u32 writeoffset, u32 writelen, void* userdata) { }
void WriteDateTime(int year, int month, int day, int hour, int minute, int second, void* userdata) { }
int Net_SendPacket(u8* data, int len, void* userdata) { return {}; }
int Net_RecvPacket(u8* data, void* userdata) { return {}; }
void Camera_Start(int num, void* userdata) { }
void Camera_Stop(int num, void* userdata) { }
void Camera_CaptureFrame(int num, u32* frame, int width, int height, bool yuv, void* userdata) { }
void Mic_Start(void* userdata) { }
void Mic_Stop(void* userdata) { }
int Mic_ReadInput(s16* data, int maxlength, void* userdata) { return {}; }
AACDecoder* AAC_Init() { return {}; }
void AAC_DeInit(AACDecoder* dec) { }
bool AAC_Configure(AACDecoder* dec, int frequency, int channels) { return {}; }
bool AAC_DecodeFrame(AACDecoder* dec, const void* input, int inputlen, void* output, int outputlen) { return {}; }
bool Addon_KeyDown(KeyType type, void* userdata) { return {}; }
void Addon_RumbleStart(u32 len, void* userdata) { }
void Addon_RumbleStop(void* userdata) { }
float Addon_MotionQuery(MotionQueryType type, void* userdata) { return {}; }
DynamicLibrary* DynamicLibrary_Load(const char* lib) { return {}; }
void DynamicLibrary_Unload(DynamicLibrary* lib) { }
void* DynamicLibrary_LoadFunction(DynamicLibrary* lib, const char* name) { return {}; }
}

// Original minimal homebrew. Both CPUs increment a register and branch back.
static std::unique_ptr<NDS> boot(int& id, bool jit) {
    NDSArgs args;
    if (!jit) args.JIT.reset();
    args.Firmware.GetHeader().MacAddr[5] = 0x30 + id;
    args.Firmware.UpdateChecksums();
    auto ds = std::make_unique<NDS>(std::move(args), &id);
    ds->Reset();
    std::vector<u8> rom(131072);
    NDSHeader header{};
    memcpy(header.GameCode,"####",4);
    header.ARM9ROMOffset=0x200;
    header.ARM7ROMOffset=0x400;
    header.ARM9RAMAddress=header.ARM9EntryAddress=0x02000000;
    header.ARM7RAMAddress=header.ARM7EntryAddress=0x03800000;
    header.ARM9Size=header.ARM7Size=8;
    memcpy(rom.data(),&header,sizeof(header));
    const u32 loop[]={0xe2800001,0xeafffffd};
    for (int off:{0x200,0x400}) memcpy(rom.data()+off,loop,sizeof(loop));
    auto cart=NDSCart::ParseROM(rom.data(),rom.size(),&id);
    assert(cart);
    ds->SetNDSCart(std::move(cart));
    ds->SetupDirectBoot("loop.nds");
    ds->Start();
    assert(ds->IsJITEnabled()==jit);
    return ds;
}

static void checkLink(Wifi& sender, Wifi& receiver, int token) {
    Wifi::TXSlot slot{};
    slot.Length=36;
    sender.RAM[8]=0x14;
    sender.RAM[10]=slot.Length;
    sender.RAM[12]=0x08;
    memset(sender.RAM+16,255,6);
    memcpy(sender.RAM+22,sender.GetMAC(),6);
    sender.RAM[36]=token;
    sender.TXSendFrame(&slot,0);
    assert(receiver.CheckRX(0));
    assert(receiver.RXBuffer[36]==token);
}

int main() {
    LocalMP mp;
    linkMP=&mp;
    int ids[]={0,1};
    for(bool jit: {false,true}) for(int count: {1,2}) {
        auto a=boot(ids[0],jit);
        auto b=count==2 ? boot(ids[1],jit) : nullptr;
        for (bool fast: {false,true}) {
            auto run=[&](NDS& ds) {
                auto start=std::chrono::steady_clock::now();
                for(int i=1;i<=60;i++){
                    assert(ds.RunFrame()>0);
                    if(!fast) std::this_thread::sleep_until(start+std::chrono::microseconds(i*1000000/60));
                }
            };
            auto start=Platform::GetUSCount();
            std::thread peer;
            if(b) peer=std::thread(run,std::ref(*b));
            run(*a);
            if(b) peer.join();
            printf("jit=%d cores=%d uncapped=%d frames/s per core=%.2f\n",jit,count,fast,60e6/(Platform::GetUSCount()-start));
            fflush(stdout);
        }
        if(b) {
            // White-box radio fixture. Only this test configures the channel and RX registers.
            for(auto ds:{a.get(),b.get()}) {
                auto& w=ds->Wifi;
                w.SetPowerCnt(2);
                w.Write(Wifi::W_PowerUS,0);
                w.CurChannel=6;
                w.IO[Wifi::W_PowerState/2]=0;
                w.IO[Wifi::W_RXCnt/2]=0x8000;
                w.IO[Wifi::W_RXBufBegin/2]=0x4800;
                w.IO[Wifi::W_RXBufEnd/2]=0x5800;
                w.IO[Wifi::W_MACAddr0/2]=0x1200+*(int*)ds->UserData*2;
            }
            assert(radio[0] && radio[1]);
            assert(memcmp(a->Wifi.GetMAC(), b->Wifi.GetMAC(),6)!=0);
            checkLink(a->Wifi,b->Wifi,42);
            checkLink(b->Wifi,a->Wifi,73);
            for(auto ds:{a.get(),b.get()}) ds->Wifi.SetPowerCnt(0);
            assert(!radio[0] && !radio[1]);
            puts("bidirectional Wifi::TXSendFrame -> LocalMP -> Wifi::CheckRX passed");
        }
    }
}
