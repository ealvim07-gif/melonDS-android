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
}
