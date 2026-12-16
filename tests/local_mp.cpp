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
}
using namespace melonDS;
using namespace std::chrono_literals;

int main() {
    FrameUploadPolicy policy;
    int uploads = 0;
    for (int i=0;i<240;++i) {
        assert(!policy.upload(true,false,0));
        uploads += policy.upload(false,true,i*1000000000LL/240);
    }
    assert(uploads == 60);
    assert(policy.upload(false,false,0));
    using namespace melonDS::Platform;
    auto* sem = Semaphore_Create();
    assert(!Semaphore_TryWait(sem));
    auto start = std::chrono::steady_clock::now();
    assert(!Semaphore_TryWait(sem, 10));
    assert(std::chrono::steady_clock::now() - start >= 9ms);
    std::thread wake([&]{ std::this_thread::sleep_for(5ms); Semaphore_Post(sem); });
    assert(Semaphore_TryWait(sem, 1500));
    wake.join();
    Semaphore_Free(sem);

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
