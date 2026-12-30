// SPDX-License-Identifier: GPL-3.0-or-later
package com.seedlessds.app.emu

import java.security.MessageDigest
import java.util.Locale
import java.io.File

internal object History {
    interface Store {
        fun names():List<String>
        fun read(name:String):ByteArray
        fun create(name:String,bytes:ByteArray)
        fun remove(name:String)
    }
    private val pattern=Regex("""[0-9]{10}_[0-9]{13}_[0-9a-f]{64}\.sav""")
    // Providers may append the default extension for application/octet-stream.
    fun canonical(name:String):String? {
        if(pattern.matches(name)) return name
        val base=name.removeSuffix(".bin")
        return listOf(base,base+".sav",name.removeSuffix(".sav")).firstOrNull { pattern.matches(it) }
    }
    class Disk(private val dir:File):Store {
        private fun file(name:String):File {
            require(pattern.matches(name))
            return File(dir,name)
        }
        override fun names()=dir.list()?.toList().orEmpty()
        override fun read(name:String):ByteArray {
            val f=file(name)
            check(f.length() in 1L..8388608L)
            return f.readBytes()
        }
        override fun create(name:String,bytes:ByteArray){
            check(dir.isDirectory || dir.mkdirs())
            val dst=file(name)
            val tmp=File.createTempFile("saving-",".tmp",dir)
            try {
                tmp.outputStream().use { it.write(bytes); it.fd.sync() }
                check(!dst.exists() && tmp.renameTo(dst))
            } finally {tmp.delete()}
        }
        override fun remove(name:String){ check(file(name).delete()) }
    }
    fun stable(file:File):ByteArray? {
        if(!file.isFile || file.length()==0L) return null
        require(file.length() in 1L..8388608L)
        val stamp=file.lastModified()
        val bytes=file.readBytes()
        require(valid(bytes)) { "Save vazio ou incompatível." }
        Thread.sleep(200)
        check(file.isFile && file.lastModified()==stamp && bytes.contentEquals(file.readBytes())) {
            "Save em gravação. Tente de novo após sair do jogo."
        }
        return bytes
    }
    fun inspect(store:Store):List<String> = entries(store).filter { runCatching {verified(store,it)}.isSuccess }
    fun hash(bytes:ByteArray):String = MessageDigest.getInstance("SHA-256").digest(bytes)
        .joinToString("") { "%02x".format(Locale.ROOT,it.toInt() and 255) }
    fun valid(data:ByteArray):Boolean = data.size in setOf(512,8192,32768,65536,131072,262144,524288,1048576,2097152,4194304,8388608) &&
        data.any { it.toInt()!=0 && it.toInt()!=-1 }
    fun entries(store:Store)=store.names().filter { pattern.matches(it) }.sortedDescending()
    fun verified(store:Store,name:String):ByteArray {
        require(pattern.matches(name))
        val data=store.read(name)
        check(valid(data) && hash(data)==name.substringAfterLast('_').removeSuffix(".sav")) {
            "Cópia incompleta ou alterada."
        }
        return data
    }
    fun newest(store:Store):ByteArray? {
        val list=entries(store)
        for(n in list) {
            try { return verified(store,n) } catch(_:IllegalStateException) {}
        }
        check(list.isEmpty()) { "As cópias disponíveis estão incompletas. Confira o histórico." }
        return null
    }
    fun record(store:Store,data:ByteArray,now:Long=System.currentTimeMillis()):String {
        require(valid(data)) { "Save vazio ou incompleto." }
        val list=entries(store)
        val digest=hash(data)
        val top=list.firstOrNull()
        if(top!=null && top.endsWith("_"+digest+".sav") &&
            runCatching { verified(store,top).contentEquals(data) }.getOrDefault(false)) return top
        val index=(top?.substringBefore('_')?.toLong()?:0L)+1
        val name=String.format(Locale.ROOT,"%010d_%013d_%s.sav",index,now,digest)
        require(pattern.matches(name))
        store.create(name,data)
        check(verified(store,name).contentEquals(data))
        if(list.size>=10){
            var good=1
            for(old in list){
                if(runCatching { verified(store,old) }.isSuccess && ++good>10) store.remove(old)
            }
        }
        return name
    }
}
