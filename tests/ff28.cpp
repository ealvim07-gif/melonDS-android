#include "Turbo28.h"
#include "FrameUploadPolicy.h"
#include <cassert>
#include <cstdio>
struct Fake {
    int count=0;
    int64_t target=16666666, work=0;
    void updateTargetWorkDuration(int64_t ns){target=ns;}
    void reportActualWorkDuration(int64_t ns){count++;work=ns;}
};
int main(){
    using namespace Turbo28;
    HintBlock block; Fake fake;
    assert(!mute(960));
    block.send(&fake,960,123);
    assert(fake.count==1 && fake.work==123 && fake.target==1041666);
    options=Quiet|Hints;
    assert(!mute(60) && mute(120) && mute(0));
    for(int i=0;i<4;i++) block.send(&fake,960,100+i);
    assert(fake.count==2 && fake.work==406 && fake.target==4166666);
    block.send(&fake,480,800);
    block.send(&fake,60,20);
    assert(fake.count==3 && fake.work==20 && fake.target==16666666);
    block.send(&fake,240,50); block.reset(); block.send(&fake,240,90);
    block.send(&fake,240,100); assert(fake.work==190);
    FrameUploadPolicy p;
    int sent=0;
    int64_t now=1000000000LL;
    for(int i=0;i<1000;i++,now+=1000000) {
        sent+=p.show(false,true,0,-1,now,960,true);
        assert(p.displayLimit==20);
    }
    assert(sent==20);
    assert(!p.show(true,true,0,-1,now,960,true));
    assert(p.show(false,true,0,0,now,960,true) && !p.displayLimit);
    assert(p.show(false,true,0,-1,now,480,true));
    assert(p.show(false,false,0,-1,now,60,true) && !p.displayLimit);
    assert(p.show(false,true,0,-1,now,960,false) && p.displayLimit==30);
    options=0;
    assert(!mute(960));
    FrameUploadPolicy a,b;
    for(int i=0;i<30000;i++,now+=1100000){
        const int hz=i%99<75?960:60;
        assert(a.show(false,hz!=60,0,-1,now,hz)==b.show(false,hz!=60,0,-1,now,hz,false));
    }
    puts("2.8 hints, mute policy, 20 Hz, hidden player, manual mode, baseline OK");
}