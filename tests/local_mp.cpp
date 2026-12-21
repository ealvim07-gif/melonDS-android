#include "WorkHistogram.h"
#include <cerrno>
#include "FrameUploadPolicy.h"
#include "LocalSession.h"
#include <cassert>
#include <chrono>
#include <cstdlib>
#include <pthread.h>
#include <thread>
#include "net/LocalMP.h"
namespace melonDS::Platform {
#include "PlatformSync.inc"
void Log(LogLevel, const char*, ...) {}
u64 GetMSCount() {
    return std::chrono::duration_cast<std::chrono::milliseconds>(
        std::chrono::steady_clock::now().time_since_epoch()).count();
}
}
using namespace melonDS;
using namespace std::chrono_literals;

static void checkTransitions() {
    SessionMeter::WorkHistogram h;
    assert(h.p95()==0);
    for(int i=0;i<19;i++) h.add(16000001);
    h.add(101000000);
    assert(h.p95()==17);
    h.add(150000000);
    assert(h.p95()==101);
    h.clear();
    h.add(1000000);
    assert(h.p95()==1);
    LocalSession::radio[0]=true; // Primary radio was active before P2 joined.
    std::atomic_bool done=false;
    std::thread frames([&] {
        while(!done) {
            std::shared_lock guard(LocalSession::gate);
            MPInterface::Get().Process();
        }
    });
    for(int i=0;i<500;i++){
        LocalSession::enable(true);
        assert(MPInterface::GetType()==MPInterface_Local);
        auto& mp=MPInterface::Get();
        mp.Begin(1);
        u8 data[8]{};
        u64 stamp;
        assert(mp.SendPacket(1,data,8,i)==8);
        assert(mp.RecvPacket(0,data,&stamp)==8 && stamp==i);
        mp.End(1);
        LocalSession::enable(false);
        assert(MPInterface::GetType()==MPInterface_Dummy);
    }
    done=true;
    frames.join();
}

int main() {
    checkTransitions();
    LocalSession::fastForward=true;
    for (int target : {120,180,240,-60}) {
        SessionMeter::requested=target;
        for (int i=0;i<200;i++) {
            int id=i%2;
            LocalSession::showSecond=id==1;
            assert(LocalSession::target(id)==target && LocalSession::target(1-id)==60);
            SessionMeter::pair(true);
            const int coordinated = target > 0 ? target : 120;
            assert(LocalSession::target(0)==coordinated && LocalSession::target(1)==coordinated);
            SessionMeter::pair(false);
        }
    }
    assert(!LocalSession::setFactor(2,2) && !LocalSession::setFactor(0,17));
    for (int first:{2,8,16}) for (int second:{2,8,16}) {
        assert(LocalSession::setFactor(0,first) && LocalSession::setFactor(1,second));
        for (int selected:{0,1}) {
            LocalSession::showSecond=selected;
            const int rate=(selected ? second : first)*60;
            assert(LocalSession::target(selected)==rate && LocalSession::target(1-selected)==60);
            SessionMeter::pair(true);
            assert(LocalSession::target(0)==rate && LocalSession::target(1)==rate);
            SessionMeter::checkHealth(0);
            for (int i=0;i<3;++i) {
                ++SessionMeter::player[0].timeouts;
                SessionMeter::checkHealth(0);
            }
            assert(LocalSession::target(0)==60 && LocalSession::target(1)==60);
            for(int i=0;i<200;i++) SessionMeter::checkHealth(0);
            assert(LocalSession::target(0)==60);
            ++SessionMeter::player[1].drops;
            SessionMeter::checkHealth(1);
            for(int i=0;i<179;i++) for(int n:{0,1}) SessionMeter::checkHealth(n);
            assert(LocalSession::target(0)==60);
            for(int n:{0,1}) SessionMeter::checkHealth(n);
            assert(LocalSession::target(0)==rate && LocalSession::target(1)==rate);
            for(int i=0;i<3;i++) {
                ++SessionMeter::player[1].timeouts;
                SessionMeter::checkHealth(1);
            }
            for(int i=0;i<180;i++) for(int n:{0,1}) SessionMeter::checkHealth(n);
            assert(LocalSession::target(1)==60);
            SessionMeter::rearm();
            assert(LocalSession::target(0)==rate && LocalSession::target(1)==rate);
            SessionMeter::pair(false);
        }
    }
    LocalSession::fastForward=false;
    assert(LocalSession::target(0)==60 && LocalSession::target(1)==60);
    assert(LocalSession::target(1)==60);
    for (bool disconnect : {false,true}) {
        SessionMeter::pair(true);
        SessionMeter::player[0].cycles+=3*560190;
        std::thread wake([disconnect] {
            std::this_thread::sleep_for(2ms);
            if (disconnect) SessionMeter::pair(false);
            else {
                SessionMeter::player[1].cycles+=3*560190;
                SessionMeter::pace(1);
            }
        });
        SessionMeter::pace(0);
        wake.join();
        SessionMeter::pair(false);
    }
    SessionMeter::pair(true);
    SessionMeter::player[0].cycles+=3*560190;
    SessionMeter::pace(0);
    assert(SessionMeter::player[0].pacing.load()>=15000000);
    SessionMeter::pair(false);
    FrameUploadPolicy adaptive;
    adaptive.observe(30000000);
    assert(adaptive.show(false,false,2,-1,0));
    assert(!adaptive.show(false,false,2,-1,1));
    assert(!adaptive.show(true,false,2,-1,2));
    assert(adaptive.show(false,false,2,-1,3));
    assert(adaptive.show(false,false,0,0,4));
    FrameUploadPolicy policy;
    for (int profile : {1,2}) {
        FrameUploadPolicy slow;
        slow.observe(36000000);
        int count = 0;
        for (int i=0;i<20;i++) count += slow.show(false,true,profile,-1,i*36000000LL);
        assert(count==10);
        assert(!slow.show(true,true,profile,-1,721000000));
        assert(slow.show(false,true,profile,-1,722000000));
        assert(slow.show(false,true,profile,0,723000000));
    }
    int uploads = 0;
    for (int i=0;i<240;++i) {
        assert(!policy.upload(true,false,0));
        uploads += policy.upload(false,true,i*1000000000LL/240);
    }
    assert(uploads == 60);
    assert(policy.upload(false,false,0));
    using namespace melonDS::Platform;
    FrameUploadPolicy maximum;
    int submitted=0;
    for (int i=0;i<240;i++) submitted+=maximum.show(false,true,1,-1,i*1000000000LL/240);
    assert(submitted==30);
    FrameUploadPolicy turbo; int sent=0;
    for(int i=0;i<240;++i) sent+=turbo.show(false,true,2,-1,i*1000000000LL/240);
    assert(sent==45);
    assert(turbo.show(false,false,2,-1,999999999));
    assert(!maximum.show(true,true,1,-1,1000000000LL));
    assert(maximum.show(false,true,1,-1,1000000001LL));
    SessionMeter::measuring = &SessionMeter::player[1];
    auto* sem = Semaphore_Create();
    assert(!Semaphore_TryWait(sem));
    auto start = std::chrono::steady_clock::now();
    assert(!Semaphore_TryWait(sem, 10));
    assert(timedOutWaits == 1);
    assert(std::chrono::steady_clock::now() - start >= 9ms);
    std::thread wake([&]{ std::this_thread::sleep_for(5ms); Semaphore_Post(sem); });
    assert(Semaphore_TryWait(sem, 1500));
    wake.join();
    assert(SessionMeter::player[1].semaphoreNs.load()>=9000000);
    std::atomic<int> tokens{0};
    auto take=[&]{ Semaphore_Wait(sem); ++tokens; };
    std::thread a(take), b(take), c(take);
    std::this_thread::sleep_for(3ms);
    Semaphore_Post(sem);
    Semaphore_Post(sem,2);
    a.join(); b.join(); c.join();
    assert(tokens==3 && !Semaphore_TryWait(sem));
    Semaphore_Free(sem);
    auto* mutex=Mutex_Create();
    std::atomic_bool held{false};
    std::thread owner([&] {
        Mutex_Lock(mutex);
        held=true;
        std::this_thread::sleep_for(5ms);
        Mutex_Unlock(mutex);
    });
    while (!held) std::this_thread::yield();
    Mutex_Lock(mutex);
    Mutex_Unlock(mutex);
    owner.join();
    Mutex_Free(mutex);
    SessionMeter::measuring=nullptr;

    LocalMP mp;
    u8 in[kMaxFrameSize]{}, out[15*1024]{};
    u64 ts{};
    for (int i=0; i<100; ++i) {
        int host=i%2, client=1-host;
        mp.Begin(host);
        mp.Begin(client);
        assert(mp.SendCmd(host,in,8,100)==8);
        assert(mp.RecvHostPacket(client,out,&ts)==8 && ts==100);
        assert(!mp.SendReply(client,in,1025,100,1));
        assert(!mp.SendReply(client,in,8,100,0));
        assert(mp.SendReply(client,in,8,100,1)==8);
        assert(mp.RecvReplies(host,out,100,2)==2);
        mp.End(host);
        assert(mp.RecvHostPacket(client,out,&ts)==-1);
        mp.End(client);
    }
    mp.Begin(0);
    mp.Begin(1);
    int count=0;
    while (mp.SendPacket(0,in,sizeof(in),count)) {
        assert(++count < 32);
        assert(!mp.RecvPacket(0,out,&ts));
    }
    for (int i=0;i<count;++i)
        assert(mp.RecvPacket(1,out,&ts)==sizeof(in) && ts==u64(i));
    assert(count>0 && !mp.RecvPacket(1,out,&ts));
    auto worker=[&](int id) {
        u8 src[64]{}, dst[kMaxFrameSize]{};
        src[0]=id;
        for (int i=0;i<10000;++i) {
            mp.SendPacket(id,src,sizeof(src),i);
            while (mp.RecvPacket(id,dst,nullptr)) assert(dst[0]==1-id);
        }
    };
    std::thread peer(worker,1);
    worker(0);
    peer.join();
    mp.End(1);
    mp.End(0);
}
