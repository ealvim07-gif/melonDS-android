package com.seedlessds.app.emu

internal class PairState {
    private val shown=BooleanArray(2)
    private val radio=IntArray(2){2}
    private var switchUntil=0L
    private var toggleUntil=0L
    val guard get()=maxOf(radio[0],radio[1])
    fun requestSwitch(role:Int,tasks:IntArray,now:Long):Int {
        if(!shown[role] || role!=last || now<switchUntil || tasks[1-role]<0) return -1
        switchUntil=now+300
        return tasks[1-role]
    }
    fun background(){
        if(!running) {
            turbo=false
            radio.fill(2)
        }
    }
    var last=-1
        private set
    var turbo=false
        private set
    val running get()=shown.any { it }
    val busy get()=guard!=0
    fun visible(role:Int,on:Boolean){
        shown[role]=on
        if(on) last=role
    }
    fun link(role:Int,state:Int){
        radio[role]=if(state in 0..2) state else 2
        if(busy) turbo=false
    }
    fun toggle(role:Int,now:Long){
        if(shown[role] && role==last && !busy && now>=toggleUntil) {
            turbo=!turbo
            toggleUntil=now+250
        }
    }
    fun resumeTask(tasks:IntArray):Int {
        if(last<0) return -1
        return tasks[last].takeIf { it>=0 } ?: tasks[1-last]
    }
}
