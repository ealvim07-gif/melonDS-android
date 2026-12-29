#include "city.h"
#include <assert.h>
int main(void){
    assert(lab_limit(1,0,0)==6);
    for(int fps=-1;fps<=3000;fps++){
        lab_adjust(fps);
        unsigned n=lab_limit(1,0,0);
        assert(n>=6 && n<=14);
        if(fps<336)assert(n==6);
        if(fps>=630)assert(n==14);
        if(n>6)assert(fps/(n+1)>=42);
        assert(lab_limit(2,0,0)==6 && lab_limit(1,1,0)==6 && lab_limit(1,0,1)==6);
    }
    unsigned count=0;
    for(unsigned n=6;n<=14;n++){
        unsigned shown=0;
        for(unsigned i=0;i<100*(n+1);i++){shown+=count==0;count=lab_next(count,n);}
        assert(shown==100);
        for(unsigned i=0;i<256;i++)assert(lab_next(i,n)<=n);
    }
    lab_adjust(0);
    assert(lab_limit(1,0,0)==6);
}