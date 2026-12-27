#include "SessionMeter.h"
#include "FrameUploadPolicy.h"
#include <cassert>
#include <cstdio>
int main() {
    using namespace SessionMeter;
    for(int i=0;i<2;i++) {
        pair(true);
        int peer=1-i;
        player[i].cycles+=560190*5;
        {
            RadioReceive wait(peer);
            pace(i);
            assert(assisted[peer]);
            assert(!canAdvanceLocked(i,560190*5));
        }
        {
            RadioReceive again(peer);
            assert(!canAdvanceLocked(i,560190*5));
        }
        pace(peer);
        assert(!assisted[peer] && !receiving[peer]);
        assert(!canAdvanceLocked(i,560190*5));
        assert(canAdvanceLocked(i,560190*2));
        for(int n=0;n<3;++n){ ++player[i].timeouts; checkHealth(i); }
        assert(guarded);
        for(int n=0;n<180;++n){checkHealth(i);checkHealth(peer);}
        assert(!guarded);
        pair(false);
    }
    // Use the real pace() and opposite worker on two OS threads.
    for(int sender=0;sender<2;++sender) {
        const int receiver=1-sender;
        pair(true);
        player[sender].cycles+=560190*3;
        std::atomic<int> ready{0},done{0};
        std::thread radio([&]{
            for(int n=1;n<=1000;++n) {
                pace(receiver);
                RadioReceive request(receiver);
                ready=n;
                while(done.load()<n) std::this_thread::yield();
            }
        });
        for(int n=1;n<=1000;++n) {
            while(ready.load()<n) std::this_thread::yield();
            pace(sender);
            assert(assisted[receiver]);
            done=n;
        }
        radio.join();
        assert(!receiving[receiver]);
        pair(false);
    }
    FrameUploadPolicy f;
    int64_t t=1000000000;
    auto run=[&](int ms,int rate) {
        for(int i=0;i<500;i++) {
            f.show(false,true,0,-1,t,960,true);
            f.observe(ms*1000000);
            t+=ms*1000000;
        }
        assert(f.displayLimit==rate);
    };
    run(3,30); run(4,30); run(5,24); run(8,20); run(5,24);
    assert(!f.show(true,true,0,-1,t,960,true));
    assert(f.show(false,false,0,-1,t,60,true) && !f.displayLimit);
    puts("FF30 radio credits, guard/recovery and adaptive display OK");
}