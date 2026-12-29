// SPDX-License-Identifier: GPL-3.0-or-later
package com.seedlessds.app.emu

import android.content.Context
import android.net.Uri
import android.os.FileObserver
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.documentfile.provider.DocumentFile
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

internal object SaveVault {
    data class Item(val name:String,val peer:Boolean,val draft:Boolean)
    private class Folder(val ctx:Context,val dir:DocumentFile):History.Store {
        private val map=dir.listFiles().associateBy { it.name.orEmpty() }.toMutableMap()
        override fun names()=map.keys.toList()
        override fun read(name:String):ByteArray {
            val f=map.getValue(name)
            check(f.length() in 1L..8388608L)
            return requireNotNull(ctx.contentResolver.openInputStream(f.uri)).use { stream ->
                val data=ByteArray(f.length().toInt().also { require(it in 1..8388608) })
                java.io.DataInputStream(stream).readFully(data)
                check(stream.read()==-1)
                data
            }
        }
        override fun create(name:String,bytes:ByteArray){
            check(name !in map)
            val f=requireNotNull(dir.createFile("application/octet-stream",name))
            check(f.name==name)
            requireNotNull(ctx.contentResolver.openOutputStream(f.uri,"w")).use { it.write(bytes) }
            map[name]=f
        }
        override fun remove(name:String){check(map.getValue(name).delete())}
    }
    private fun folder(ctx:Context,rom:Uri,peer:Boolean,draft:Boolean,create:Boolean):Folder? {
        require(android.provider.DocumentsContract.isTreeUri(rom)) { "Adicione a pasta do jogo à biblioteca para ativar o histórico." }
        val file=LabSave.slot(ctx,rom,peer)
        val key=Profiles.userSub(ctx)+"|"+file.name
        val title=file.nameWithoutExtension.map { if(it.isLetterOrDigit() || it=='-') it else '_' }.joinToString("").take(32)
        val sub=title+"-"+History.hash(key.toByteArray()).take(16)
        var root=requireNotNull(DocumentFile.fromTreeUri(ctx,rom))
        val slot=(if(peer) "P2" else "P1")+(if(draft) "-dupla" else "")
        for(n in listOf("Seedless Saves",sub,slot)){
            require(root.canRead()) { "Sem acesso à pasta. Adicione a pasta do jogo novamente." }
            val child=root.findFile(n) ?: if(!create) return null else
                requireNotNull(root.createDirectory(n) ?: root.findFile(n)) { "Sem acesso de gravação à pasta." }
            check(child.isDirectory && child.name==n)
            root=child
        }
        return Folder(ctx,root)
    }
    @Synchronized fun history(ctx:Context,rom:Uri):List<Item> {
        val out=mutableListOf<Item>()
        for(peer in listOf(false,true)) for(draft in listOf(false,true)){
            val f=folder(ctx,rom,peer,draft,false) ?: continue
            out+=History.entries(f).map { Item(it,peer,draft) }
        }
        return out
    }
    @Synchronized fun recover(ctx:Context,rom:Uri,peer:Boolean,save:File):Boolean {
        if(save.exists())return false
        val f=folder(ctx,rom,peer,false,false) ?: return false
        val bytes=History.newest(f) ?: return false
        LabCopy.install(bytes.inputStream(),save,replace=false)
        return true
    }
    @Synchronized fun archive(ctx:Context,rom:Uri,peer:Boolean,save:File,draft:Boolean=false){
        if(!save.exists()) return
        check(save.isFile && save.length() in 1..8388608L)
        val data=save.readBytes()
        recordBytes(ctx,rom,peer,data,draft)
    }
    @Synchronized fun recordBytes(ctx:Context,rom:Uri,peer:Boolean,data:ByteArray,draft:Boolean){
        check(History.valid(data))
        val f=requireNotNull(folder(ctx,rom,peer,draft,true))
        History.record(f,data)
    }
    @Synchronized fun restore(ctx:Context,rom:Uri,item:Item) {
        val f=requireNotNull(folder(ctx,rom,item.peer,item.draft,false))
        val data=History.verified(f,item.name)
        val dst=LabSave.slot(ctx,rom,item.peer)
        if(dst.exists()) {
            require(dst.length()==data.size.toLong()) { "Tamanho incompatível com o save atual." }
            archive(ctx,rom,item.peer,dst)
        }
        LabCopy.install(data.inputStream(),dst)
        archive(ctx,rom,item.peer,dst)
        if(!item.peer) LabSave.useRaw(ctx,dst)
    }
    fun warn(ctx:Context){
        Handler(Looper.getMainLooper()).post {
            Toast.makeText(ctx.applicationContext,"Cópia externa não confirmada. Exporte o .sav antes de desinstalar.",Toast.LENGTH_LONG).show()
        }
    }
}

internal class SaveWatch(private val ctx:Context,private val rom:Uri,private val side:File?,private val peer:Boolean){
    private val worker=Executors.newSingleThreadScheduledExecutor()
    private var watcher:FileObserver?=null
    private var save:File?=null
    private var warned=false
    private var last=""
    private var stamp=0L
    private var polls=0
    @Volatile private var changed=0L
    private fun warn(){ if(!warned){warned=true;SaveVault.warn(ctx)} }
    init {
        worker.execute {
            try{
                val base=LabSave.slot(ctx,rom,peer)
                val file=if(side==null) base else File(side,"user/backup/"+base.name)
                save=file
                val dir=requireNotNull(file.parentFile)
                check(dir.isDirectory || dir.mkdirs())
                @Suppress("DEPRECATION")
                val observer=object:FileObserver(dir.absolutePath,FileObserver.CLOSE_WRITE or FileObserver.MOVED_TO or FileObserver.MODIFY){
                    override fun onEvent(event:Int,path:String?){
                        if(path==file.name) changed=android.os.SystemClock.elapsedRealtime()
                    }
                }
                watcher=observer
                observer.startWatching()
                if(side!=null && file.isFile && file.length() in 1L..8388608L) last=History.hash(file.readBytes())
            }catch(_:Exception){warn()}
        }
        worker.scheduleWithFixedDelay({ snapshot(false) },1,1,TimeUnit.SECONDS)
    }
    private fun snapshot(force:Boolean){
        try{
            val f=save ?: return
            val event=changed
            if(!f.isFile || f.length()==0L) return
            if(!force && event!=0L && android.os.SystemClock.elapsedRealtime()-event<750) return
            if(!force && event==0L && f.lastModified()==stamp && ++polls%15!=0) return
            check(f.length() in 1L..8388608L)
            val modified=f.lastModified()
            val bytes=f.readBytes()
            val hash=History.hash(bytes)
            if(hash!=last) {
                if(!History.valid(bytes)) { if(force) warn();return }
                Thread.sleep(200)
                if(!f.isFile || modified!=f.lastModified() || !bytes.contentEquals(f.readBytes()))return
                SaveVault.recordBytes(ctx,rom,peer,bytes,side!=null)
                last=hash
            }
            stamp=modified
            if(changed==event) changed=0
        } catch(_:Exception){warn()}
    }
    fun pause(){ if(!worker.isShutdown) runCatching { worker.execute {snapshot(true)} } }
    fun finish(){
        worker.execute { watcher?.stopWatching(); snapshot(true) }
        worker.shutdown()
        if(!worker.awaitTermination(6,TimeUnit.SECONDS))warn()
    }
}
