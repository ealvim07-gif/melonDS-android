#include "Turbo27.h"
#include <cassert>
#include <random>
#include <cstdio>
using namespace melonDS::Turbo27;
int main(){
    for(unsigned v=0;v<(1u<<17);++v){
        unsigned mask=v;
        for(unsigned i=0;i<17;i++) if(v&(1u<<i)) assert(popFirst(mask)==i);
        assert(!mask);
    }
    struct Clock { unsigned Counter,CycleShift; } timers[8]{};
    std::mt19937 rng(27);
    for(unsigned i=0;i<200000;++i) {
        unsigned distance=136+rng()%4000, mask=rng()%256;
        for(auto& t:timers) {
            t.Counter=(1u<<26)-1-rng()%(1u<<20);
            t.CycleShift=rng()%11;
        }
        unsigned span=idleSpan(distance,mask,timers);
        assert(span%64==0 && span>=64 && span<=1024 && span+8<=distance);
        if(span==64) continue;
        for(unsigned j=0;j<8;++j) if(mask&(1u<<j)){
            unsigned a=timers[j].Counter;
            for(unsigned n=0;n<span;n+=64) {
                a+=64u<<timers[j].CycleShift;
                assert(a<(1u<<26));
            }
            assert(a==timers[j].Counter+(span<<timers[j].CycleShift));
        }
    }
    puts("131072 masks + 200000 idle intervals OK");
}