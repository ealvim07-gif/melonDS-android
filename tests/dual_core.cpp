// GPL-3.0-or-later. Headless x86_64 fixture, no ROM or proprietary BIOS required.
#include <cerrno>
#include "LocalSession.h"
#include <cassert>
#include <chrono>
#include <cstdio>
#include <cstring>
#include <thread>
#include <unistd.h>
#include "NDS.h"
#include "GPU3D_Soft.h"
#include "GPU2D_Soft.h"
#include "ARM.h"
#include "net/LocalMP.h"

using namespace melonDS;
static LocalMP* linkMP;
static unsigned flashWrites=0;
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
void WriteGBASave(const u8* savedata, u32 savelen, u32 writeoffset, u32 writelen, void* userdata) {
    assert(savelen==131072 && writelen==1 && savedata[writeoffset]==0x73);
    ++flashWrites;
}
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
static std::unique_ptr<NDS> boot(int& id, bool jit, bool checksum = false) {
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
    // ARM: sum 128..1, store to PC+8+4, then loop without changing the result.
    const u32 sum[]={0xe3a00000,0xe3a01080,0xe0800001,0xe2511001,
                     0x1afffffc,0xe58f0004,0xeafffffe,0,0};
    header.ARM9Size=header.ARM7Size=checksum ? sizeof(sum) : 8;
    memcpy(rom.data(),&header,sizeof(header));
    const u32 loop[]={0xe2800001,0xeafffffd};
    for (int off:{0x200,0x400}) memcpy(rom.data()+off,checksum ? sum : loop,header.ARM9Size);
    auto cart=NDSCart::ParseROM(rom.data(),rom.size(),&id);
    assert(cart);
    ds->SetNDSCart(std::move(cart));
    ds->SetupDirectBoot("loop.nds");
    ds->Start();
    assert(ds->IsJITEnabled()==jit);
    return ds;
}

static void verifyExecution() {
    int ids[]={0,1};
    auto ref=boot(ids[0],false,true), compiled=boot(ids[1],true,true);
    for(int frame=0; frame<120; ++frame) {
        for(auto ds:{ref.get(),compiled.get()}) {
            assert(ds->RunFrame()==263);
            for(auto base:{ds->MainRAM,ds->ARM7WRAM}) {
                u32 value=0;
                memcpy(&value,base+32,sizeof(value));
                assert(value==8256);
            }
            assert(ds->ARM7.R[0]==8256 && ds->ARM9.R[0]==8256);
            assert(!ds->ARM7.R[1] && !ds->ARM9.R[1]);
        }
        // Sample the shared event clock. The two execution modes can end a
        // frame at different instruction boundaries. Bound observed drift for this ROM.
        const auto a=ref->SysTimestamp, b=compiled->SysTimestamp;
        assert((a>b ? a-b : b-a)<=18);
    }
    puts("ARM7/ARM9 interpreter and JIT checksum, RAM and bounded clock skew OK");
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

// Compare the same homebrew on two DS cores. Interpret every graphics mode,
// including LCDC capture, then compare both screens after restoring presentation.
static void verifyDisplay(bool threaded) {
    int ids[]={0,1};
    auto a=boot(ids[0],true), b=boot(ids[1],true);
    for(auto ds:{a.get(),b.get()}) {
        auto& gpu=ds->GPU;
        static_cast<SoftRenderer&>(gpu.GetRenderer3D()).SetThreaded(threaded,gpu);
        gpu.MapVRAM_AB(0,0x80);
        gpu.Palette[0]=0x1f;
        gpu.GPU2D_B.SetEnabled(true);
    }
    b->SPU.DiscardHostOutput=true;
    for(int i=0;i<96;++i) {
        const bool capture=i%9==0;
        const bool omit=i%3!=2;
        b->GPU.OmitDisplay=omit;
        NDS::FrameProbe probe{};
        b->Probe=&probe;
        for(auto ds:{a.get(),b.get()}) {
            auto& gpu=ds->GPU;
            for(auto unit:{&gpu.GPU2D_A,&gpu.GPU2D_B}) {
                unit->DispCnt=0x1ff00 | (i&7);
                unit->Win0Coords[0]=u8(i*73);
                unit->Win0Coords[1]=u8(i*39);
                unit->Win1Coords[0]=255;
                unit->Win1Coords[1]=i%2 ? 255 : 0;
                unit->BGRotB[0]=2; unit->BGRotD[1]=-3;
                unit->BGMosaicSize[1]=4;
                unit->OBJMosaicSize[1]=2;
            }
            if(capture) gpu.GPU2D_A.CaptureCnt=0x80300000;
            assert(ds->RunFrame()==263);
        }
        b->Probe=nullptr;
        assert(probe.arm9 && probe.arm7 && probe.lcd && probe.spu);
        assert(a->GetSysClockCycles(0)==b->GetSysClockCycles(0));
        assert(a->ARM9.R[0]==b->ARM9.R[0] && a->ARM7.R[0]==b->ARM7.R[0]);
        assert(!memcmp(a->GPU.VRAM_A,b->GPU.VRAM_A,sizeof(a->GPU.VRAM_A)));
        if(capture) assert(a->GPU.VRAM_A[0] || a->GPU.VRAM_A[1]);
        auto& x=a->GPU.GPU2D_A; auto& y=b->GPU.GPU2D_A;
        assert(!memcmp(x.BGXRefInternal,y.BGXRefInternal,sizeof(x.BGXRefInternal)));
        assert(!memcmp(x.BGYRefInternal,y.BGYRefInternal,sizeof(x.BGYRefInternal)));
        assert(x.BGMosaicY==y.BGMosaicY && x.Win0Active==y.Win0Active);
        for (int engine=0;engine<2;++engine) {
            auto& ref=engine ? a->GPU.GPU2D_B : a->GPU.GPU2D_A;
            auto& opt=engine ? b->GPU.GPU2D_B : b->GPU.GPU2D_A;
            assert(ref.Win0Active==opt.Win0Active && ref.Win1Active==opt.Win1Active);
            assert(ref.OBJMosaicY==opt.OBJMosaicY && ref.OBJMosaicYCount==opt.OBJMosaicYCount);
        }
        if(!omit) for(int screen=0;screen<2;++screen)
            assert(!memcmp(a->GPU.Framebuffer[a->GPU.FrontBuffer][screen].get(),
                           b->GPU.Framebuffer[b->GPU.FrontBuffer][screen].get(),256*192*4));
    }
    printf("capture, CPU counters, resume images and scanline state passed threaded=%d\n",threaded);
}

static void throughput(int count, bool omit, bool threaded) {
    int ids[]={0,1};
    auto a=boot(ids[0],true);
    auto b=count==2 ? boot(ids[1],true) : nullptr;
    double cpu[2]{};
    auto run=[&](NDS& ds, bool hidden) {
        auto threadTime=[] {
            timespec t{};
            clock_gettime(CLOCK_THREAD_CPUTIME_ID,&t);
            return t.tv_sec*1e3+t.tv_nsec/1e6;
        };
        auto first=threadTime();
        static_cast<SoftRenderer&>(ds.GPU.GetRenderer3D()).SetThreaded(threaded,ds.GPU);
        if (getenv("OBJ_BENCH")) {
            ds.GPU.GPU2D_B.SetEnabled(true);
            for (auto* unit:{&ds.GPU.GPU2D_A,&ds.GPU.GPU2D_B}) {
                unit->DispCnt=0x1f000;
                unit->Win0Coords[0]=180; unit->Win0Coords[1]=50;
            }
        }
        ds.SPU.DiscardHostOutput=hidden && omit;
        for(int i=0;i<360;i++) {
            ds.GPU.OmitDisplay=omit && (hidden || (count==1 && (i%3)!=2));
            assert(ds.RunFrame()==263);
        }
        cpu[hidden]=(threadTime()-first)/360;
    };
    auto start=Platform::GetUSCount();
    std::thread peer;
    if(b) peer=std::thread(run,std::ref(*b),true);
    run(*a,false);
    if(b) peer.join();
    printf("display cores=%d skip=%d threaded=%d fps=%.2f cpuMs=%.4f peerMs=%.4f\n",count,omit,threaded,360e6/(Platform::GetUSCount()-start),cpu[0],cpu[1]);
    fflush(stdout);
}

// Deterministic mixed priorities, affine, disabled and window sprites.
// Compare the ordered pixel data against the original four-pass renderer.
static void verifyObjects() {
    int id=0;
    auto ds=boot(id,true);
    auto& gpu=ds->GPU;
    auto& unit=gpu.GPU2D_A;
    auto& renderer=static_cast<GPU2D::SoftRenderer&>(gpu.GetRenderer2D());
    gpu.MapVRAM_AB(0,0x82);
    for (u32 i=0; i<0x10000; i+=4)
        gpu.WriteVRAM_AOBJ<u32>(i,0x12345678u+i*333u);
    auto* oam=reinterpret_cast<u16*>(gpu.OAM);
    unit.DispCnt=0x1f010;
    u32 hash=2166136261u;
    for (int pass=0;pass<4;++pass) {
        for(int i=0;i<128;++i) {
            oam[i*4]=(i*5)%127 | ((i%7==0 ? 2 : i%3==0 ? 1 : 0)<<8) | ((i%3)<<10);
            oam[i*4+1]=(i*3)%180 | (1<<14);
            oam[i*4+2]=(i*4) | (((i*7+pass)%4)<<10) | ((i%16)<<12);
            oam[i*4+3]=i%4==0 || i%4==3 ? 256 : 0;
        }
        for (int line=0;line<192;++line) {
            renderer.DrawSprites(line,&unit);
            for(auto pixel:renderer.OBJLine[0]) hash=(hash^pixel)*16777619u;
            for(auto mask:renderer.OBJWindow[0]) hash=(hash^mask)*16777619u;
            hash=(hash^renderer.NumSprites[0])*16777619u;
        }
    }
    printf("sprite hash=%08x\n",hash);
    assert(hash==0x81c0bd25u);
}

static void verifyGbaSlot() {
    int id = 0;
    auto ds = boot(id, true);
    std::vector<u8> rom(1 << 20), save(131072, 0xff);
    memcpy(rom.data()+0xac, "TEST", 4);
    save[42] = 0x37;
    for (bool withSave : {false,true}) {
        auto cart = GBACart::ParseROM(rom.data(), rom.size(), withSave ? save.data() : nullptr,
                                      withSave ? save.size() : 0, &id);
        assert(cart);
        ds->SetGBACart(std::move(cart));
        assert(ds->RunFrame() == 263);
        auto* gba = ds->GetGBACart();
        ds->ExMemCnt[0] &= ~0x80;
        assert(gba && ds->ARM9Read16(0x080000ac)==0x4554);
        ds->ExMemCnt[0] |= 0x80;
        assert(ds->ARM9Read16(0x080000ac)==0);
        assert(ds->ARM7Read16(0x080000ac)==0x4554);
        ds->ExMemCnt[0] &= ~0x80;
        assert(gba->GetSaveMemoryLength() == (withSave ? save.size() : 0));
        if (withSave) {
            assert(ds->ARM9Read8(0x0a000000+42) == 0x37);
            ds->ARM9Write8(0x0a000000+0x5555, 0xaa);
            ds->ARM9Write8(0x0a000000+0x2aaa, 0x55);
            ds->ARM9Write8(0x0a000000+0x5555, 0xa0);
            ds->ARM9Write8(0x0a000000+43, 0x73);
            assert(ds->ARM9Read8(0x0a000000+43) == 0x73 && save[43] == 0xff);
        }
        ds->SetGBACart(nullptr);
        assert(!ds->GetGBACart());
    }
    puts("Slot 2 ROM-only and isolated Flash 1M read/write passed");
}

int main() {
    LocalMP mp;
    linkMP=&mp;
    const bool stress = getenv("RC_RADIO_STRESS") != nullptr;
    verifyGbaSlot();
    assert(flashWrites == 1);
    verifyExecution();
    verifyObjects();
    for(bool threaded:{false,true}) {
        verifyDisplay(threaded);
        for(int count:{1,2}) for(bool skip:{false,true}) throughput(count,skip,threaded);
    }
    if (getenv("DISPLAY_ONLY")) return 0;
    int ids[]={0,1};
    for(bool jit: {false,true}) for(int count: {1,2}) {
        if (stress && (!jit || count!=2)) continue;
        auto a=boot(ids[0],jit);
        auto b=count==2 ? boot(ids[1],jit) : nullptr;
        for (int target: {60,120,180,240,480,960,0}) {
            if (stress && target!=0) continue;
            auto run=[&](NDS& ds) {
                auto start=std::chrono::steady_clock::now();
                for(int i=1;i<=60;i++){
                    assert(ds.RunFrame()>0);
                    if(target) std::this_thread::sleep_until(start+std::chrono::microseconds(i*1000000/target));
                }
            };
            auto start=Platform::GetUSCount();
            std::thread peer;
            if(b) peer=std::thread(run,std::ref(*b));
            run(*a);
            if(b) peer.join();
            double fps=60e6/(Platform::GetUSCount()-start);
            printf("jit=%d cores=%d target=%d frames/s per core=%.2f speed=%.3fx\n",jit,count,target,fps,fps/60.0);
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
            SessionMeter::pair(true);
            for(int factor:{1,2,8,16}) {
                if (stress && factor<8) continue;
                const int frames = stress ? 1800 : 90;
                LocalSession::fastForward = factor != 1;
                if (factor != 1) {
                    assert(LocalSession::setFactor(0,factor));
                    assert(LocalSession::setFactor(1,factor));
                }
                const int limit=60*factor;
                auto begin=Platform::GetUSCount();
                auto advance=[=](NDS& ds, int id) {
                    for (int i=0;i<frames;++i) {
                        if (!id) LocalSession::showSecond=(i/5)%2;
                        ds.GPU.OmitDisplay=(i/5)%2!=id;
                        ds.SPU.DiscardHostOutput=id==1;
                        auto cycles=ds.GetSysClockCycles(0);
                        assert(ds.RunFrame()==263);
                        SessionMeter::player[id].cycles+=ds.GetSysClockCycles(0)-cycles;
                        SessionMeter::pace(id);
                        assert(LocalSession::target(id)==limit);
                        const auto deadline=begin+(i+1)*1000000ULL/limit;
                        const auto now=Platform::GetUSCount();
                        if (deadline>now) std::this_thread::sleep_for(std::chrono::microseconds(deadline-now));
                    }
                };
                std::thread peer(advance,std::ref(*b),1);
                advance(*a,0);
                peer.join();
                assert(radio[0] && radio[1]);
                assert(a->GetSysClockCycles(0)==b->GetSysClockCycles(0));
                printf("radio paired jit=%d target=%d switches=%d fps=%.2f paceMs=%.2f/%.2f\n",jit,limit,
                    frames/5-1, frames*1e6/(Platform::GetUSCount()-begin),SessionMeter::player[0].pacing.exchange(0)/1e6,
                    SessionMeter::player[1].pacing.exchange(0)/1e6);
                checkLink(a->Wifi,b->Wifi,42+factor);
                checkLink(b->Wifi,a->Wifi,73+factor);
            }
            SessionMeter::pair(false);
            LocalSession::fastForward=false;
            for(auto ds:{a.get(),b.get()}) ds->Wifi.SetPowerCnt(0);
            assert(!radio[0] && !radio[1]);
            puts("bidirectional Wifi::TXSendFrame -> LocalMP -> Wifi::CheckRX passed");
        }
    }
}
