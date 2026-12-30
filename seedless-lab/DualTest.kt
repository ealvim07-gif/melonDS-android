package com.seedlessds.app.emu
import java.io.File
import org.junit.Test
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import org.junit.Assert.*

class DualTest {
    @Test fun measuredPair(){
        val s=PairSample()
        assertNull(s.rate(0,0))
        assertNull(s.rate(60,500000000))
        assertEquals(200,s.rate(120,1003000000)?.toInt() ?: -1)
        assertEquals(150,s.rate(210,2006000000)?.toInt() ?: -1)
        assertEquals(0,s.rate(210,3009000000)?.toInt() ?: -1)
        assertNull(s.rate(300,7000000000))
        assertNull(s.rate(10,8000000000))
        s.reset()
        assertNull(s.rate(130,9000000000))
        val b=PairBudget()
        assertEquals(6,b.limit(-1,200))
        repeat(5){b.limit(200,198)}
        assertEquals(3,b.limit(200,199))
        assertEquals(8,b.limit(170,200))
        assertEquals(8,b.limit(200,155))
        assertEquals(6,b.limit(200,199))
    }
    @Test fun switchAndResume(){
        val s=PairState()
        val tasks=intArrayOf(42,67)
        assertEquals(-1,s.resumeTask(tasks))
        s.visible(0,true)
        s.link(0,0)
        s.toggle(0,0)
        assertFalse(s.turbo)
        s.link(1,0)
        s.toggle(0,10)
        s.toggle(0,20)
        assertTrue(s.turbo)
        assertEquals(67,s.requestSwitch(0,tasks,30))
        assertEquals(-1,s.requestSwitch(0,tasks,40))
        s.visible(0,false)
        s.visible(1,true)
        s.background()
        assertTrue(s.running && s.turbo)
        assertEquals(-1,s.requestSwitch(0,tasks,400))
        assertEquals(42,s.requestSwitch(1,tasks,401))
        s.link(0,1)
        s.toggle(1,500)
        assertFalse(s.turbo)
        s.link(1,2)
        s.link(0,0)
        assertTrue(s.busy)
        s.link(1,0)
        assertFalse(s.turbo)
        s.toggle(1,700)
        assertTrue(s.turbo)
        s.visible(1,false)
        s.background()
        assertFalse(s.turbo)
        assertEquals(2,s.guard)
        assertEquals(67,s.resumeTask(tasks))
        tasks[1]=-1
        assertEquals(42,s.resumeTask(tasks))
    }
    @get:Rule val dir=TemporaryFolder()
    private fun f(name:String)=File(dir.root,name)
    private fun put(dst:File,src:File){ src.copyTo(dst,overwrite=true) }
    @Test fun independent(){
        val main=f("main").apply{writeText("111")}
        val target=DualSaves.target(dir.root,"","game.sav")
        assertNotEquals(target,DualSaves.target(dir.root,"other","game.sav"))
        val before=f("before")
        val peer=DualSaves.seed(target,main,before).copyTo(f("peer"))
        peer.writeText("222")
        DualSaves.verify(target,before,peer,false,true,3)
        DualSaves.publish(target,before,peer,true,::put)
        assertEquals("111",main.readText())
        main.writeText("333")
        assertEquals("222",DualSaves.seed(target,main,f("snapshot")).readText())
        DualSaves.verify(target,before,peer,true,false,3)
        DualSaves.publish(target,before,peer,false,::put)
        assertFalse(target.exists())
    }
    @Test fun recover(){
        val target=f("target").apply{writeText("old")}
        val before=target.copyTo(f("before"))
        val peer=f("peer").apply{writeText("new")}
        DualSaves.publish(target,before,peer,true,::put)
        DualSaves.verify(target,before,peer,true,true,3)
        DualSaves.publish(target,before,peer,false,::put)
        assertEquals("old",target.readText())
        target.writeText("ext")
        assertThrows(IllegalStateException::class.java){DualSaves.verify(target,before,peer,true,true,3)}
        assertThrows(IllegalArgumentException::class.java){DualSaves.verify(target,before,peer,false,true,4)}
        assertThrows(IllegalArgumentException::class.java){DualSaves.target(dir.root,"../outside","game.sav")}
    }
}
