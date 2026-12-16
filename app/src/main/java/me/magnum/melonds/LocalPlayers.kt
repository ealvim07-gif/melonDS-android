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
    private val history = java.util.ArrayDeque<Pair<Long,String>>()
    private val meters = arrayOf(FrameSample(), FrameSample())
    private var paused = true
    var profile = 0
        private set
    var skip = -1
        private set

    @Synchronized fun configure(value: Int, frames: Int) {
        profile = value
        skip = frames
        SecondaryMelonEmulator.performance(value, frames)
        record("profile=$value skip=$frames")
    }

    private fun record(event: String) {
        if (history.size >= 100) history.removeFirst()
        history.addLast(android.os.SystemClock.elapsedRealtime() to "${System.currentTimeMillis()} $event")
    }

    private var pending: Context? = null
    private var measuring: Context? = null
    private var started = 0L
    private var baseline = emptyList<LongArray>()
    private var result = ""
    private var memoryAt = -10000L
    private var memory = 0L

    private fun thermal(context: Context): String {
        val battery = context.registerReceiver(null, android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED))
        val temp = battery?.takeIf { it.hasExtra("temperature") }?.getIntExtra("temperature", 0)?.div(10.0)
        val level = if (android.os.Build.VERSION.SDK_INT >= 29)
            (context.getSystemService(Context.POWER_SERVICE) as android.os.PowerManager).currentThermalStatus else null
        return "batteryC=$temp thermalStatus=$level"
    }

    @Synchronized fun measure(context: Context) {
        pending = context.applicationContext
        if (!paused) beginMeasurement()
    }

    private fun beginMeasurement() {
        val context = pending ?: return
        pending = null
        measuring = context
        result = "benchmark profile=$profile skip=$skip selected=${if (second) 2 else 1} start " + thermal(context)
        record(result)
        baseline = (0..(if (active) 1 else 0)).map { SecondaryMelonEmulator.counters(it) }
        started = android.os.SystemClock.elapsedRealtime()
        SecondaryMelonEmulator.benchmark(true)
    }

    private fun finishMeasurement(interrupted: Boolean) {
        val context = measuring ?: return
        measuring = null
        SecondaryMelonEmulator.benchmark(false)
        result += " interrupted=$interrupted end " + thermal(context)
        baseline.forEachIndexed { id, before ->
            val summary = FrameSample()
            summary.update(before)
            result += "\nP${id+1} " + summary.update(SecondaryMelonEmulator.counters(id))
        }
        record("benchmark ended interrupted=$interrupted")
    }

    @Synchronized fun sample(): Float {
        if (active && SecondaryMelonEmulator.wasStopped()) {
            record("P2 stopped by core")
            close()
        }
        val p1 = meters[0].update(SecondaryMelonEmulator.counters(0))
        val p2 = if (active) meters[1].update(SecondaryMelonEmulator.counters(1)) else "off"
        val now = android.os.SystemClock.elapsedRealtime()
        if (measuring != null && now-started >= 30000) finishMeasurement(false)
        if (now-memoryAt >= 5000) {
            memory = android.os.Debug.getPss()
            memoryAt = now
        }
        record("paused=$paused selected=${if (second) 2 else 1} pssKiB=$memory pssAgeMs=${now-memoryAt} P1 $p1 P2 $p2 " +
            SecondaryMelonEmulator.radioStats().trim().replace('\n', ' '))
        return if (paused) 0f else meters[if (second) 1 else 0].fps
    }

    @Synchronized fun diagnostics(): String {
        val now = android.os.SystemClock.elapsedRealtime()
        return "Android ${android.os.Build.VERSION.SDK_INT} ${android.os.Build.MODEL} profile=$profile skip=$skip\n" +
            "epochMs; ageMs=last frame age; presentFPS=new textures only; JIT -1 pending 0 off 1 on; SRAM 0 unloaded 1 new 2 loaded\n" +
            "cpuMs=emulator thread only; wirelessMs and paceMs included in waitMs; rasterSubmit within LCD; gpuIntervalMs=GL elapsed incl. idle, not GPU utilization\n$result\n" +
            SecondaryMelonEmulator.radioStats() + history.joinToString("\n") { (t, line) -> "sampleAgeMs=${now-t} $line" }
    }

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
            meters[1].clear()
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
        finishMeasurement(true)
        if (second) switchPlayer()
        record("P2 closed " + SecondaryMelonEmulator.radioStats())
        active = false
        SecondaryMelonEmulator.stopEmulation()
        buffer = null
    }

    @Synchronized fun stop() {
        pending = null
        finishMeasurement(true)
        close()
        meters.forEach { it.clear() }
        held.clear()
        MelonEmulator.stopEmulation()
    }

    @Synchronized fun pause() {
        finishMeasurement(true)
        paused = true
        MelonEmulator.pauseEmulation()
        if (active) SecondaryMelonEmulator.pauseEmulation()
    }

    @Synchronized fun resume() {
        if (paused) {
            paused = false
            for (id in 0..(if (active) 1 else 0)) {
                meters[id].clear()
                meters[id].update(SecondaryMelonEmulator.counters(id))
            }
        }
        beginMeasurement()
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
