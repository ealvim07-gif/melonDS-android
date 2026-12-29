package com.seedlessds.app.emu

internal class PairState {
    private val shown=BooleanArray(2)
    private val radio=BooleanArray(2)
    var last=-1
        private set
    var turbo=false
        private set
    val running get()=shown.any { it }
    val busy get()=radio.any { it }
    fun visible(role:Int,on:Boolean){
        shown[role]=on
        if(on) last=role
    }
    fun link(role:Int,on:Boolean){
        radio[role]=on
        if(busy) turbo=false
    }
    fun toggle(role:Int){
        if(shown[role] && !busy) turbo=!turbo
    }
    fun resumeTask(tasks:IntArray):Int {
        if(last<0) return -1
        return tasks[last].takeIf { it>=0 } ?: tasks[1-last]
    }
}
