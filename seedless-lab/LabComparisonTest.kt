package com.seedlessds.app.emu
import org.junit.Test
class LabComparisonTest {
    @Test fun comparison(){
        val c=LabComparison()
        for(i in 0..3){
            check(c.block==i && c.hidden==(i in 1..2))
            c.sample(9999,1.0)
            val dt=if(i==0)2.0 else 1.0
            repeat(if(i==0)8 else 15){ c.sample(if(c.hidden)600L else 300L,dt) }
        }
        check(c.done && !c.hidden)
        check(kotlin.math.abs(c.mean(true)-600/59.8261)<0.00001)
        check(kotlin.math.abs(c.mean(false)-6900/31.0/59.8261)<0.00001)
        check(runCatching{c.sample(1,1.0)}.isFailure)
    }
    @Test fun rejectStalls(){
        val c=LabComparison()
        check(runCatching{c.sample(10,3.0)}.isFailure)
        check(runCatching{c.sample(0,1.0)}.isFailure)
    }
}
