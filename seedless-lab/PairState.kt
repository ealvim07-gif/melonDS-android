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

internal class PairSample {
    private var start=-1L
    private var base=0L
    fun reset(){ start=-1L }
    fun rate(frames:Long, now:Long):Int? {
        val elapsed=now-start
        if(start>=0 && elapsed in 0L..899999999L && frames>=base) return null
        val delta=frames-base
        val valid=start>=0 && elapsed in 900000000L..2500000000L && delta>=0
        base=frames
        start=now
        return if(valid) (delta*1e11/elapsed/59.8261+0.5).toInt() else null
    }
}

internal class PairBudget {
    private var good=0
    fun limit(a:Int,b:Int):Int {
        val slow=minOf(a,b)
        good=if(slow>=195) minOf(good+1,6) else 0
        return when {
            slow in 0..184 -> 8
            good>=6 -> 3
            good>=4 -> 4
            else -> 6
        }
    }
}
