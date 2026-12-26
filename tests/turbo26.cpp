#include <cassert>
#include <iostream>
#include "FrameUploadPolicy.h"
int main(){
    for (int hz : {120,180,240,480,960}){
        TurboTiming clock;
        int64_t base=1000000000, start=base, period=1000000000LL/hz;
        for(int i=0;i<10000;++i){
            int64_t due=clock.plan(hz,263,start,start+period/2);
            assert(due==base+(i+1)*period);
            start=due+(i%4)*50000;
        }
        assert(!clock.plan(hz,263,start,start+period*8));
        start+=period*8;
        assert(clock.plan(hz,263,start,start+1)==start+period);
        assert(!clock.plan(60,263,start,start+1));
        assert(!clock.plan(0,263,start,start+1));
        assert(!clock.plan(-60,263,start,start+1));
        clock.reset();
        assert(clock.plan(120,263,start,start+1)==start+8333333);
        assert(clock.plan(240,263,start,start+1)==start+4166666);
    }
    FrameUploadPolicy p;
    int64_t now=1000000000;
    int stressed=0;
    for(int i=0;i<200;i++){
        bool present=p.show(false,true,0,-1,now,120);
        if(i>=100)stressed+=present;
        p.observe(10000000);now+=10000000;
    }
    assert(p.displayLimit==30 && stressed>=29 && stressed<=31);
    for(int i=0;i<100;i++){p.show(false,true,0,-1,now,120);p.observe(4000000);now+=8333333;}
    assert(p.displayLimit==30);
    for(int i=0;i<400;i++){p.show(false,true,0,-1,now,120);p.observe(4000000);now+=8333333;}
    assert(p.displayLimit==60);
    assert(p.show(false,true,0,0,now,120)&&!p.displayLimit);
    assert(!p.show(true,true,0,-1,now,120));
    assert(p.show(false,false,0,-1,now)&&!p.displayLimit);
    for (int target : {480,960}) {
        FrameUploadPolicy h;
        int draws=0;
        for(int i=0;i<100;i++){
            draws+=h.show(false,true,0,-1,now,target);
            assert(h.displayLimit==30);
            h.observe(24000000); now+=24000000;
        }
        assert(draws==50);
        now+=60000000;
        assert(h.show(false,true,0,-1,now,target));
        assert(h.show(false,true,0,-1,now+60000000,target));
        assert(h.show(false,true,0,0,now+61000000,target));
        assert(h.show(false,false,0,-1,now+62000000,60));
    }
    TurboDisplay peak;
    for (int i=0;i<200;i++) {
        peak.rate(960,1,now); peak.observe(4200000); now+=4200000;
    }
    assert(peak.ceiling==24);
    for (int i=0;i<1500;i++) {
        peak.rate(960,1,now); peak.observe(1500000); now+=1500000;
    }
    assert(peak.ceiling==30);
    TurboRewind rewind;
    int saved=0;
    for(int i=1;i<=80;i++)saved+=rewind.accept(true,true,1,125000000LL*i);
    assert(saved==10);
    assert(rewind.accept(true,false,1,10000000001LL));
    assert(!rewind.accept(false,false,1,10000000002LL));
    std::cout<<"50000 deadlines OK; loaded uploads="<<stressed<<"/100; 8x rewind="<<saved<<"/80; recovery and manual modes OK\n";
}