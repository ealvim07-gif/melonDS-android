#include "counter.h"
#include <assert.h>
int main(void) {
    assert(lab_read()==0);
    for(int test=1;test<=8;test++){
        uint64_t before=lab_read();
        for(int i=0;i<1795*test;i++) lab_tick();
        double x=(lab_read()-before)/30.0/59.8261;
        assert(x>test-0.01 && x<test+0.01);
    }
}
