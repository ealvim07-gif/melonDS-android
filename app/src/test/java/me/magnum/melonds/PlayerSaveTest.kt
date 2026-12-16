package me.magnum.melonds

import org.junit.Test
import org.junit.Assert.*
import java.io.File
import java.nio.file.Files

class PlayerSaveTest {
    @Test fun importCloneAndRecover() {
        val dir = Files.createTempDirectory("sram").toFile()
        try {
            val file = File(dir, "p2.sav")
            val save = PlayerSave(file, 1, 524288)
            val original = ByteArray(save.size) { it.toByte() }
            for (size in listOf(0, save.size - 1, save.size + 1, save.size))
                assertTrue(runCatching { save.read(ByteArray(size).inputStream()) }.isFailure)
            val bytes = save.read(original.inputStream())
            assertTrue(save.install(bytes, false) { true })
            bytes[0] = 42
            assertArrayEquals(original, file.readBytes())
            assertTrue(runCatching { save.install(bytes, false) { true } }.isFailure)
            assertFalse(save.install(bytes, true) { false })
            assertArrayEquals(original, file.readBytes())
            assertTrue(save.install(bytes, true) { true })
            assertTrue(PlayerSave(file, 1, save.size).install(null, false) { file.readBytes().contentEquals(bytes) })
            assertTrue(dir.listFiles()!!.filter { it.extension == "bak" }.size == 2)
            assertTrue(save.install(ByteArray(0), true) { true })
            assertEquals(0L, file.length())
        } finally { dir.deleteRecursively() }
    }
}
