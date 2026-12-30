package com.seedlessds.app.emu
import org.junit.Test
import org.junit.Assert.*

class HistoryTest {
    @get:org.junit.Rule val tmp=org.junit.rules.TemporaryFolder()
    @Test fun repairExistingFileAndReopen(){
        val f=tmp.newFile("HeartGold.sav")
        val folder=tmp.newFolder("P1")
        val local=History.Disk(folder)
        assertNull(History.stable(f))
        f.writeBytes(data(1))
        val name=History.record(local,History.stable(f)!!)
        assertEquals(name,History.record(local,History.stable(f)!!))
        assertEquals(name,History.canonical(name+".bin"))
        assertEquals(name,History.canonical(name.removeSuffix(".sav")+".bin"))
        assertNull(History.canonical("normal.sav"))
        f.writeBytes(data(2))
        val second=History.record(local,History.stable(f)!!)
        val reopened=History.Disk(folder)
        assertEquals(listOf(second,name),History.inspect(reopened))
        assertArrayEquals(data(2),History.newest(reopened))
        java.io.File(folder,second).writeBytes(data(3))
        assertEquals(listOf(name),History.inspect(reopened))
        assertArrayEquals(data(1),History.newest(reopened))
        assertArrayEquals(data(2),f.readBytes())
        assertThrows(IllegalArgumentException::class.java){reopened.read("../HeartGold.sav")}
    }
    private class Mem:History.Store{
        val files=mutableMapOf<String,ByteArray>()
        var broken=false
        override fun names()=files.keys.toList()
        override fun read(name:String)=files.getValue(name)
        override fun create(name:String,bytes:ByteArray){
            check(name !in files)
            files[name]=if(broken) bytes.copyOf(2) else bytes.copyOf()
        }
        override fun remove(name:String){files.remove(name)}
    }
    private fun data(n:Int)=ByteArray(524288){n.toByte()}
    @Test fun retentionAndRestore(){
        val s=Mem()
        s.files["original.sav"]=data(44)
        for(i in 1..15) History.record(s,data(i),1700000000000L-i)
        assertEquals(10,History.entries(s).size)
        assertArrayEquals(data(15),History.newest(s))
        val old=History.verified(s,History.entries(s).last())
        assertArrayEquals(data(6),old)
        History.record(s,old)
        History.record(s,old)
        assertEquals(10,History.entries(s).size)
        assertArrayEquals(data(6),History.newest(s))
        assertArrayEquals(data(15),History.verified(s,History.entries(s)[1]))
        assertArrayEquals(data(44),s.files["original.sav"])
    }
    @Test fun failedWrite(){
        val s=Mem()
        for(i in 1..10) History.record(s,data(i))
        s.broken=true
        assertThrows(IllegalStateException::class.java){History.record(s,data(11))}
        assertEquals(11,s.files.size)
        assertArrayEquals(data(10),History.newest(s))
        assertThrows(IllegalArgumentException::class.java){History.record(s,data(0))}
        assertThrows(IllegalArgumentException::class.java){History.record(s,ByteArray(24))}
        s.broken=false
        History.record(s,data(12))
        assertArrayEquals(data(12),History.newest(s))
    }
    @Test fun soloPeerAndDraft(){
        val slots=List(4){Mem()}
        slots.forEachIndexed { i,s -> History.record(s,data(i+1)) }
        slots.forEachIndexed { i,s -> assertArrayEquals(data(i+1),History.newest(s)) }
        assertNull(History.newest(Mem()))
    }
}
