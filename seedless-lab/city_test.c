#include "city.h"
#include <assert.h>
int main(void){
    lab_set_pair(11);
    assert(lab_limit(25000,0,0)==11 && lab_limit(25000,1,0)==6 && lab_limit(25000,0,1)==6);
    assert(lab_limit(1,0,0)==6 && lab_limit(50000,0,0)==6);
    lab_set_pair(3);
    assert(lab_limit(25000,0,0)==3 && lab_next(10,3)==0);
    lab_set_pair(-1);
    assert(lab_limit(25000,0,0)==6);
    assert(lab_limit(1,0,0)==6);
    for(int fps=-1;fps<=3000;fps++){
        lab_adjust(fps);
        unsigned n=lab_limit(1,0,0);
        assert(n>=6 && n<=10);
        if(fps<400)assert(n==6);
        if(fps>=550)assert(n==10);
        if(n>6)assert(fps/(n+1)>=50);
        assert(lab_limit(2,0,0)==6 && lab_limit(1,1,0)==6 && lab_limit(1,0,1)==6);
    }
    unsigned count=0;
    for(unsigned n=6;n<=10;n++){
        unsigned shown=0;
        for(unsigned i=0;i<100*(n+1);i++){shown+=count==0;count=lab_next(count,n);}
        assert(shown==100);
        for(unsigned i=0;i<256;i++)assert(lab_next(i,n)<=n);
    }
    lab_adjust(0);
    assert(lab_limit(1,0,0)==6);
}