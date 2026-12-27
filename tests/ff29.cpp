#include "Fast29.h"
#include <cassert>
#include <thread>
#include <semaphore>
#include <cstdio>
using namespace melonDS;
int main() {
    for(unsigned m=0;m<256;m++) for(unsigned base: {0u,4u}){
        unsigned order=0, expected=0;
        for(unsigned i=0;i<4;i++) if(m&(1u<<i)) expected=expected*10+base+i+1;
        Fast29::timers(m,base,[&](unsigned i){order=order*10+i+1;});
        assert(order==expected);
    }
    Fast29::Rows rows;
    int pixels[192]{};
    std::counting_semaphore<256> ready(0);
    std::binary_semaphore start(0), done(0);
    std::thread worker([&]{
        for(int frame=1;frame<=5000;frame++){
            start.acquire();
            if(frame%7==0) ready.release(rows.tokens());
            else {
                for(int y=0;y<192;y++){
                    pixels[y]=frame;
                    if(rows.signal(y)) ready.release();
                }
            }
            done.release();
        }
    });
    for(int f=1;f<=5000;f++){
        rows.begin(f%3!=0);
        start.release();
        int waits=0;
        for(int y=0;y<192;y++){
            if(rows.wait(y)){ready.acquire(); waits++;}
            assert(pixels[y]==(f%7?f:f-1));
        }
        done.acquire();
        assert(waits==(f%3?24:192));
        assert(!ready.try_acquire());
    }
    worker.join();
    puts("512 timer masks and 5000 threaded frames OK");
}