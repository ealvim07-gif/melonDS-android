package com.seedlessds.app.emu
import java.io.File
import org.junit.Test

class LabCopyTest {
    @Test fun rawSaveAndBackup() {
        val dir=java.nio.file.Files.createTempDirectory("lab").toFile()
        try {
            val save=File(dir,"HeartGold.sav")
            val first=ByteArray(524288){ (it%253).toByte() }
            check(!LabCopy.install(first.inputStream(),save))
            check(first.contentEquals(save.readBytes()))
            for (invalid in listOf(ByteArray(0), ByteArray(524288), ByteArray(512){-1},ByteArray(524287){4},ByteArray(8388609){5})) {
                check(runCatching { LabCopy.install(invalid.inputStream(),save) }.isFailure)
                check(first.contentEquals(save.readBytes()))
            }
            val second=ByteArray(524288){ 7 }
            check(LabCopy.install(second.inputStream(),save))
            check(second.contentEquals(save.readBytes()))
            check(first.contentEquals(dir.listFiles()!!.single { it.extension=="bak" }.readBytes()))
            check(dir.listFiles()!!.none { it.extension=="part" })
        } finally { dir.deleteRecursively() }
    }

    @Test fun autoNamesAndDsv(){
        check(LabCopy.matches("HeartGold","HeartGold.nds.DSV"))
        check(LabCopy.matches("HEARTGOLD","HeartGold.sav"))
        check(!LabCopy.matches("HeartGold","HeartGold 2.sav"))
        check(!LabCopy.matches("HeartGold","HeartGold.sav.bak"))
        val data=ByteArray(524288){(it%199).toByte()}
        val marker="|<--Snip above here to create a raw sav by excluding this DeSmuME savedata footer:".toByteArray()
        val words=java.nio.ByteBuffer.allocate(24).order(java.nio.ByteOrder.LITTLE_ENDIAN)
            .putInt(data.size).putInt(data.size).putInt(0).putInt(3).putInt(data.size).putInt(0).array()
        val dsv=data+marker+words+"|-DESMUME SAVE-|".toByteArray()
        val dir=java.nio.file.Files.createTempDirectory("dsv").toFile()
        try {
            val save=File(dir,"HG.sav")
            check(!LabCopy.install(dsv.inputStream(),save,true,false))
            check(save.readBytes().contentEquals(data))
            check(runCatching{LabCopy.install(data.inputStream(),save,false,false)}.isFailure)
            dsv[dsv.lastIndex]=1
            check(runCatching{LabCopy.install(dsv.inputStream(),save,true)}.isFailure)
            check(save.readBytes().contentEquals(data))
            check(LabCopy.install(data.inputStream(),save,true))
        }finally{dir.deleteRecursively()}
    }
    @Test fun retryRoute()=kotlinx.coroutines.runBlocking {
        var calls=0
        check(LabNetwork.resolveRoute{ if(++calls==2)"ok" else null }=="ok")
        check(calls==2)
    }
    @Test fun serverFingerprint(){
        for(tag in listOf("X-Island: abc","X-Other: abc")){
            java.net.ServerSocket(0,1,java.net.InetAddress.getByName("127.0.0.1")).use { server ->
                server.soTimeout=3000
                val t=kotlin.concurrent.thread {
                    server.accept().use { sock ->
                        sock.soTimeout=2000
                        val br=sock.getInputStream().bufferedReader()
                        while(!br.readLine().isNullOrEmpty()){}
                        sock.getOutputStream().write("HTTP/1.1 401 Unauthorized\r\n$tag\r\n\r\n".toByteArray())
                    }
                }
                check(LabNetwork.available(server.localPort)==tag.startsWith("X-Island"))
                t.join(3000)
            }
        }
    }
}
