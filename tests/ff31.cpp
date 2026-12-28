#include "FrameUploadPolicy.h"
#include <cassert>
#include <cstdio>
struct Hint {
    int calls=0;
    int64_t duration=0,work=0;
    void updateTargetWorkDuration(int64_t t){duration=t;}
    void reportActualWorkDuration(int64_t t){work=t; ++calls;}
};
int main(){
    using namespace Turbo28;
    options=Rows|Hints|Light;
    for(int fps:{-60,0,480,960}) {
        assert(groupedRows(fps,true,false));
        assert(!groupedRows(fps,true,true) && !groupedRows(fps,false,false));
        Hint h;
        HintBlock block;
        for(int i=0;i<4;++i) block.send(&h,fps,3000000);
        assert(h.calls==1 && h.work==12000000);
        assert(h.duration==(fps<=0?4000000:4000000000LL/fps));
        block.send(&h,fps,500);
        block.send(&h,60,750);
        assert(h.work==750 && h.duration==16666666);
        FrameUploadPolicy f;
        int64_t t=1000000000;
        auto step=[&](int ms){
            f.show(false,true,1,-1,t,fps,true);
            f.observe(ms*1000000LL); t+=ms*1000000LL;
        };
        for(int i=0;i<400;i++) step(3);
        assert(f.displayLimit==30);
        while(t<f.reviewAt) step(3);
        step(3);
        for(int i=0;i<3;i++) step(14);
        for(int i=0;i<75;i++) step(3);
        assert(f.displayLimit==20);
        for(int i=0;i<300;i++) step(3);
        assert(f.displayLimit==30);
        assert(!f.show(true,true,1,-1,t,fps,true));
        assert(f.show(false,true,1,0,t,fps,true) && !f.lightActive);
        TurboTiming timer;
        if(fps<=0) assert(!timer.plan(fps,263,t,t+1));
    }
    for(int fps:{60,120,180,240}) assert(!groupedRows(fps,true,false));
    options=0;
    assert(!groupedRows(-60,true,false));
    Hint h; HintBlock b; b.send(&h,-60,42);
    assert(h.calls==1 && h.duration==1000000);
    puts("Unlimited timing, adaptive light, grouped 3D, ADPF and exclusions OK");
}