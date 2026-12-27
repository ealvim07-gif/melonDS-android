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