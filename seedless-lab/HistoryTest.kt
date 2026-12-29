package com.seedlessds.app.emu
import org.junit.Test
import org.junit.Assert.*

class HistoryTest {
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
