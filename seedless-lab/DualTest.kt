package com.seedlessds.app.emu
import java.io.File
import org.junit.Test
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import org.junit.Assert.*

class DualTest {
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
