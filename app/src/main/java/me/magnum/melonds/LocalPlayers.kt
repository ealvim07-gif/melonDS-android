package me.magnum.melonds

import android.content.Context
import android.net.Uri
import me.magnum.melonds.domain.model.Input
import me.magnum.melonds.ui.emulator.render.FrameRenderCallback
import java.io.File
import java.nio.ByteBuffer
import java.security.MessageDigest

/** Owns the native secondary buffer until the render callback and worker have both exited. */
object LocalPlayers {
    private var buffer: ByteBuffer? = null
    @Volatile var active = false
        private set
    @Volatile var second = false
        private set
    private val history = java.util.ArrayDeque<String>()
    private fun record(event: String) {
        if (history.size >= 100) history.removeFirst()
        history.addLast("${android.os.SystemClock.elapsedRealtime()} $event")
    }

    @Synchronized fun sample(): Float {
        if (active && SecondaryMelonEmulator.wasStopped()) {
            record("P2 stopped by core")
            close()
        }
        val fps = MelonEmulator.getFPS()
        val other = if (active) SecondaryMelonEmulator.getFPS() else 0f
        record("P1=$fps P2=$other selected=${if (second) 2 else 1}")
        return if (second) other else fps
    }

    @Synchronized fun diagnostics(): String =
        "Android ${android.os.Build.VERSION.SDK_INT} ${android.os.Build.MODEL}\n" +
            SecondaryMelonEmulator.radioStats() + history.joinToString("\n")

    private val held = mutableSetOf<Input>()

    private var currentCode = 0

    @Synchronized fun exportSave(): ByteArray {
        check(active && SecondaryMelonEmulator.awaitPrimaryPause())
        return checkNotNull(SecondaryMelonEmulator.snapshot(1, currentCode))
    }

    internal fun saveFor(context: Context, uri: Uri): PlayerSave {
        val header = ByteArray(16)
        val digest = MessageDigest.getInstance("SHA-256")
        val chunk = ByteArray(65536)
        var bytes = 0L
        requireNotNull(context.contentResolver.openInputStream(uri)).use { stream ->
            while (true) {
                val n = stream.read(chunk)
                if (n < 0) break
                if (bytes < 16) chunk.copyInto(header, bytes.toInt(), 0, minOf(n, 16 - bytes.toInt()))
                bytes += n
                require(bytes <= 512L * 1024 * 1024)
                digest.update(chunk, 0, n)
            }
        }
        require(bytes >= 512)
        val key = digest.digest().joinToString("") { "%02x".format(it) }
        val dir = File(context.filesDir, "player2")
        check(dir.isDirectory || dir.mkdirs())
        val code = ByteBuffer.wrap(header).order(java.nio.ByteOrder.LITTLE_ENDIAN).getInt(12)
        return PlayerSave(File(dir, "$key.sav"), code, SecondaryMelonEmulator.saveSize(code))
    }

    @Synchronized internal fun open(uri: Uri, save: PlayerSave, mode: Int, imported: ByteArray?, confirmed: Boolean): Boolean {
        if (active || !SecondaryMelonEmulator.awaitPrimaryPause()) return false
        val data = when (mode) {
            0 -> null
            1 -> checkNotNull(SecondaryMelonEmulator.snapshot(0, save.code)).also {
                require(it.any { b -> b != (-1).toByte() } && it.any { b -> b != 0.toByte() })
            }
            2 -> checkNotNull(imported)
            3 -> ByteArray(0)
            else -> error("Unsupported save source")
        }
        val ok = save.install(data, confirmed) { boot(uri, save.file) }
        if (ok) currentCode = save.code
        record("SRAM source=$mode boot=$ok")
        return ok
    }

    private fun boot(uri: Uri, save: File): Boolean {
        val memory = ByteBuffer.allocateDirect(256 * 384 * 4)
        buffer = memory
        try {
            SecondaryMelonEmulator.setupEmulator(memory)
            if (SecondaryMelonEmulator.loadRom(uri, save.absolutePath).isTerminal ||
                !SecondaryMelonEmulator.startEmulation()) return false
            active = true
            switchPlayer()
            return true
        } finally {
            if (!active) {
                SecondaryMelonEmulator.stopEmulation()
                buffer = null
            }
        }
    }

    @Synchronized fun switchPlayer() {
        if (!active) return
        held.toList().forEach { onInputUp(it) }
        onScreenRelease()
        second = !second
        SecondaryMelonEmulator.selectSecond(second)
        record(if (second) "P2 selected" else "P1 selected")
    }

    @Synchronized fun close() {
        if (!active) return
        if (second) switchPlayer()
        record("P2 closed " + SecondaryMelonEmulator.radioStats())
        active = false
        SecondaryMelonEmulator.stopEmulation()
        buffer = null
    }

    @Synchronized fun stop() {
        close()
        held.clear()
        MelonEmulator.stopEmulation()
    }

    @Synchronized fun pause() {
        MelonEmulator.pauseEmulation()
        if (active) SecondaryMelonEmulator.pauseEmulation()
    }

    @Synchronized fun resume() {
        if (active) SecondaryMelonEmulator.resumeEmulation()
        MelonEmulator.resumeEmulation()
    }

    @Synchronized fun present(deadline: Long, callback: FrameRenderCallback) {
        if (second) SecondaryMelonEmulator.presentFrame(deadline, callback)
        else MelonEmulator.presentFrame(deadline, callback)
    }

    @Synchronized fun onInputDown(key: Input) {
        if (!key.isSystemInput) return
        held.add(key)
        if (second) SecondaryMelonEmulator.onInputDown(key) else MelonEmulator.onInputDown(key)
    }

    @Synchronized fun onInputUp(key: Input) {
        if (!held.remove(key)) return
        if (second) SecondaryMelonEmulator.onInputUp(key) else MelonEmulator.onInputUp(key)
    }

    @Synchronized fun onScreenTouch(x: Int, y: Int) {
        if (second) SecondaryMelonEmulator.onScreenTouch(x, y) else MelonEmulator.onScreenTouch(x, y)
    }

    @Synchronized fun onScreenRelease() {
        if (second) SecondaryMelonEmulator.onScreenRelease() else MelonEmulator.onScreenRelease()
    }
}
