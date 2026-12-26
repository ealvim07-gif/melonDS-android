#include "DisplayWork.h"
#include <cassert>
#include <random>
#include <cstdio>
using namespace melonDS;
int main(){
    for(unsigned i=0;i<16;i++) for(unsigned l=0;l<=192;l++){
        bool omit=i&1, secondary=i&2, capture=i&4, irregular=i&8;
        bool skip=SkipSpritePixels(omit,l,irregular?220:l?l-1:262,secondary,capture);
        if(!omit || !l || l==192 || irregular || (!secondary && capture)) assert(!skip);
        else assert(skip);
    }
    std::mt19937 rng(123);
    PolygonBands bins;
    int t[2048], e[2048];
    for(int pass=0;pass<100;pass++){
        bins.reset();
        int n=pass==1?0:2048;
        for(int i=0;i<n;i++){
            t[i]=pass?int(rng()%260)-32:0;
            e[i]=pass?t[i]+int(rng()%80)-2:192;
            bins.add(i,t[i],e[i]);
        }
        for(int y=0;y<192;y++){
            int b=y/8,k=0;
            auto hit=[&](int i){return y>=t[i] && (y<e[i] || (y==t[i] && e[i]==t[i]));};
            for(int i=0;i<n;i++) if(hit(i)){
                while(k<bins.counts[b] && !hit(bins.ids[b][k])) k++;
                assert(k<bins.counts[b] && bins.ids[b][k++]==i);
            }
            while(k<bins.counts[b]) assert(!hit(bins.ids[b][k++]));
        }
    }
    puts("Sprite gates and ordered polygon coverage OK");
}
