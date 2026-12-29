// SPDX-License-Identifier: GPL-3.0-or-later
package com.seedlessds.app.emu

internal class LabComparison {
    private val counts=LongArray(4)
    private val seconds=DoubleArray(4)
    var block=0
        private set
    val done get()=block==4
    val hidden get()=block==1 || block==2
    private var settling=true
    fun sample(delta:Long, dt:Double){
        require(!done && delta>0 && dt>0 && dt<=2.5)
        if(settling){settling=false;return}
        counts[block]+=delta
        seconds[block]+=dt
        if(seconds[block]>=15.0){
            block++
            settling=true
        }
    }
    fun speed(i:Int)=counts[i]/seconds[i]/59.8261
    fun mean(hidden:Boolean):Double{
        check(done)
        val a=if(hidden)1 else 0
        val b=3-a
        return (counts[a]+counts[b])/(seconds[a]+seconds[b])/59.8261
    }
}
