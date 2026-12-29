#include "city.h"
#include <assert.h>
int main(void){
    assert(lab_limit(1,0,0)==6);
    lab_city=1;
    assert(lab_limit(1,0,0)==10);
    assert(lab_limit(2,0,0)==6 && lab_limit(1,1,0)==6 && lab_limit(1,0,1)==6);
    for(unsigned limit=6;limit<=10;limit+=4){
        unsigned count=0, shown=0;
        for(int i=0;i<770;i++){shown+=count==0; count=lab_next(count,limit);}
        assert(shown==770/(limit+1));
        for(unsigned i=0;i<256;i++)assert(lab_next(i,limit)<=limit);
    }
}