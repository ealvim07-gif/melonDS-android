package me.magnum.melonds

import org.junit.Test
import org.junit.Assert.*
import java.io.File
import java.nio.file.Files

class PlayerSaveTest {
    @Test fun movedRomNeverReusesOriginalWriter() {
        val root = Files.createTempDirectory("moved").toFile()
        try {
            val old = File(root, "a".repeat(64)).apply { mkdir() }
            val current = File(root, "b".repeat(64)).apply { mkdir() }
            val source = File(old, "old.sav").apply { writeBytes(ByteArray(512) { 3 }) }
            File(old, "partial.sav").writeBytes(ByteArray(511))
            File(old, "stage.tmp").writeBytes(ByteArray(512))
            val target = PlayerSave(File(current, "new.sav"), 0, 512)
            val bytes = otherPlayerCopies(current, 512).single().inputStream().use(target::read)
            assertTrue(target.install(bytes, false) { true })
            assertTrue(target.install(ByteArray(512) { 4 }, true) { true })
            assertEquals(listOf(source), otherPlayerCopies(current, 512))
            assertArrayEquals(source.readBytes(), target.backups().single().readBytes())
            assertTrue(target.install(target.backups().single().inputStream().use(target::read), true) { true })
            assertArrayEquals(ByteArray(512) { 3 }, target.file.readBytes())
        } finally { root.deleteRecursively() }
    }
    @Test fun counterAgesAndResets() {
        val meter = FrameSample()
        val v = LongArray(57)
        meter.update(v.copyOf())
        v[7]=1000000000L
        v[0]=v[7]
        v[1]=60
        v[3]=33513982
        v[56]=17
        assertTrue(meter.update(v.copyOf()).contains("runFrameP95ms=<=17"))
        assertTrue(meter.fresh)
        v[0]+=2000000000L
        v[1]++
        v[3]++
        meter.update(v.copyOf())
        assertFalse(meter.fresh)
        v[0]++
        v[3]=1
        assertTrue(meter.update(v).startsWith("baseline"))
        assertEquals(0.0,meter.speed,0.0)
    }

    @Test fun portableBackups() {
        val data = mapOf("Player1.sav" to byteArrayOf(1,2), "Player2.sav" to byteArrayOf(3,4), "GBA.sav" to byteArrayOf(5,6))
        val output = java.io.ByteArrayOutputStream()
        VerifiedBackup.encode(output, data, true)
        val staged = File.createTempFile("backup", ".zip")
        try {
            staged.writeBytes(output.toByteArray())
            for ((name, bytes) in data) assertArrayEquals(bytes, VerifiedBackup.restore(staged, name, 2))
            assertTrue(runCatching { VerifiedBackup.restore(staged, "Player1.sav", 3) }.isFailure)
            assertTrue(runCatching { VerifiedBackup.restore(staged, "missing.sav", 0) }.isFailure)
            staged.writeBytes(output.toByteArray().copyOf(24))
            assertTrue(runCatching { VerifiedBackup.restore(staged, "Player1.sav", 2) }.isFailure)
            java.util.zip.ZipOutputStream(staged.outputStream()).use { zip ->
                for (name in listOf("Player1.sav", "manifest.txt")) {
                    zip.putNextEntry(java.util.zip.ZipEntry(name))
                    zip.write(byteArrayOf(1,2))
                    zip.closeEntry()
                }
            }
            assertTrue(runCatching { VerifiedBackup.restore(staged, "Player1.sav", 2) }.isFailure)
        } finally { staged.delete() }
        val restored = mutableMapOf<String, ByteArray>()
        java.util.zip.ZipInputStream(output.toByteArray().inputStream()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                restored[entry.name] = zip.readBytes()
            }
        }
        val manifest = String(restored.getValue("manifest.txt"))
        assertEquals(data.keys + "manifest.txt", restored.keys)
        for ((name, bytes) in data) {
            assertArrayEquals(bytes, restored[name])
            val hash = java.security.MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
            assertTrue(manifest.contains("$hash 2 $name"))
        }
        assertTrue(runCatching { VerifiedBackup.encode(output, mapOf("../bad" to byteArrayOf(1)), true) }.isFailure)
        assertTrue(runCatching { VerifiedBackup.encode(output, emptyMap(), true) }.isFailure)
    }

    @Test fun gbaSaveFormats() {
        for (code in listOf("BPEE","AXVE","AXPE","BPRE","BPGJ")) {
            assertTrue(gbaSaveSizeAllowed(code, 131072))
            assertTrue(gbaSaveSizeAllowed(code, 131088))
            assertFalse(gbaSaveSizeAllowed(code, 65536))
            assertFalse(gbaSaveSizeAllowed(code, 524288))
        }
        assertTrue(gbaSaveSizeAllowed("TEST", 32768))
        assertFalse(gbaSaveSizeAllowed("TEST", 0))
    }
    @Test fun existingSaveNames() {
        assertTrue(acceptsSave("outro nome.SAV"))
        assertTrue(acceptsSave("a.SrM"))
        assertFalse(acceptsSave("a.sav.bak"))
        val names = listOf("Gold.SAV", "Gold.sav", "Silver.sav")
        assertEquals("Gold.sav", matchingSave("Gold.sav", names))
        assertEquals("Gold.SAV", matchingSave("gold.sav", listOf("Gold.SAV")))
        assertNull(matchingSave("HG.sav", names))
        assertTrue(runCatching { matchingSave("gold.sav", names) }.isFailure)
    }
    @Test fun wheelMatchesTouchDirections() {
        val points = listOf(0 to -35, 25 to -25, 35 to 0, 25 to 25, 0 to 35, -25 to 25, -35 to 0, -25 to -25, 0 to 0)
        points.forEachIndexed { i, (x,y) -> assertEquals(i, me.magnum.melonds.ui.emulator.sector(x.toFloat(),y.toFloat(),100f)) }
        assertEquals(-1, me.magnum.melonds.ui.emulator.sector(48f,48f,100f))
    }
    @Test fun sampleDoesNotRepeatStaleFps() {
        val meter = FrameSample()
        val data = LongArray(56)
        meter.update(data.copyOf())
        data[0]=1000000000L; data[1]=120; data[3]=67027964
        meter.update(data.copyOf())
        assertEquals(120f, meter.fps, 0.01f)
        assertEquals(2.0, meter.speed, 0.001)
        data[0]+=1000000000L
        meter.update(data)
        assertEquals(0f, meter.fps, 0.01f)
        assertEquals(0.0, meter.speed, 0.001)
    }
    @Test fun profileSeparatesRepeatsAndSampledTimes() {
        val meter = FrameSample()
        val v = LongArray(56)
        meter.update(v.copyOf())
        v[0]=1000000000L
        v[1]=60
        v[2]=30
        v[22]=30
        v[29]=2
        v[30]=6000000
        v[44]=5000000
        v[45]=2
        v[46]=30
        val report = meter.update(v.copyOf())
        listOf("presentFPS=30.00", "repeats=30", "top=arm9", "arm9=3.000", "gpuIntervalMs=2.5").forEach {
            assertTrue(report, report.contains(it))
        }
        v[0]+=1000000000L
        assertTrue(meter.update(v).contains("gpuIntervalMs=NA"))
    }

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
            assertEquals(2, save.backups().size)
            assertArrayEquals(original, save.backups().first().inputStream().use(save::read))
            assertTrue(save.install(ByteArray(0), true) { true })
            assertEquals(0L, file.length())
        } finally { dir.deleteRecursively() }
    }
}
