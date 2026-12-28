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
    private val targets = LongArray(2)

    @Synchronized fun speedReadout(): String {
        val id = if (second) 1 else 0
        val m = meters[id]
        if (paused || !m.fresh) return ""
        val target = targets[id]
        val suffix = when {
            target <= 0 -> " · sem limite"
            target > 60 -> " · meta %.1f×".format(target / 60.0)
            else -> ""
        }
        return " · %.2f× real".format(m.speed) + suffix
    }
    var profile = 0
        private set
    var skip = -1
        private set

    @Synchronized fun configure(context: Context, value: Int, frames: Int) {
        require(value in 0..3 && frames in -1..3)
        prefs(context).edit().putInt("profile",value).putInt("skip",frames).apply()
        applyProfile(value,frames)
    }

    private fun applyProfile(value: Int, frames: Int) {
        if (measuring != null) mixed = true
        profile = value
        skip = frames
        SecondaryMelonEmulator.performance(value, frames)
        record("profile=$value skip=$frames")
    }

    private fun record(event: String) {
        if (history.size >= 100) history.removeFirst()
        history.addLast(android.os.SystemClock.elapsedRealtime() to "${System.currentTimeMillis()} $event")
    }

    @Volatile var options28 = 0
        private set
    @Volatile private var monitorContext: Context? = null
    @Volatile private var monitorText = ""
    @Volatile private var sampledAt = -5000L

    @Synchronized fun setOptions28(context: Context, value: Int) {
        prefs(context).edit().putInt("turbo28", value and 63).apply()
        applyOptions28(context, value)
    }

    private fun applyOptions28(context: Context, value: Int) {
        val bits = value and 63
        if (measuring != null && bits != options28) mixed = true
        options28 = bits
        monitorContext = if (bits and 16 != 0) context.applicationContext else null
        monitorText = ""
        sampledAt = -5000L
        SecondaryMelonEmulator.turboOptions(bits)
        record("turbo28=$bits")
    }

    private fun experimentLabel() = listOf("20–30 FPS","ADPF","Mudo","GPU","Monitor","3D em blocos")
        .filterIndexed { index, _ -> options28 and (1 shl index) != 0 }
        .joinToString(" + ").ifEmpty { "Sem extras" }

    private var pending: Context? = null
    private var measuring: Context? = null
    private var started = 0L
    private class SpeedWindows(var last: LongArray) {
        var total = 0
        var atEight = 0
        var minimum = Double.POSITIVE_INFINITY
        var belowFour = 0
        var elapsedMs = 0L
        fun add(v: LongArray) {
            val elapsed = v[0] - last[0]
            if (elapsed < 800_000_000L) return
            val cycles = v[3] - last[3]
            last = v
            if (cycles < 0) return
            val speed = cycles * 1e9 / elapsed / 33513982.0
            if (speed < 4.0) belowFour++
            elapsedMs += elapsed/1_000_000L
            total++
            if (speed >= 8.0) atEight++
            minimum = minOf(minimum, speed)
        }
        fun report() = " windowMs=$elapsedMs below4x=$belowFour/$total windows8x=$atEight/$total minWindowX=" +
            (if (total == 0) "NA" else "%.3f".format(java.util.Locale.ROOT, minimum))
    }
    private var windows = emptyList<SpeedWindows>()
    private var baseline = emptyList<LongArray>()
    private var result = ""
    private var minPeakMHz = Long.MAX_VALUE
    private var maxPeakMHz = 0L
    private var freqSamples = 0
    private var memoryAt = -10000L
    private var memory = 0L

    private fun thermal(context: Context): String {
        val battery = context.registerReceiver(null, android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED))
        val temp = battery?.takeIf { it.hasExtra("temperature") }?.getIntExtra("temperature", 0)?.div(10.0)
        val level = if (android.os.Build.VERSION.SDK_INT >= 29)
            (context.getSystemService(Context.POWER_SERVICE) as android.os.PowerManager).currentThermalStatus else null
        return "batteryC=$temp thermalStatus=$level"
    }

    fun profileName() = listOf("Equilibrado", "Máximo", "Multiplayer", "Economia")[profile]

    val speedFallback = kotlinx.coroutines.flow.MutableStateFlow(false)

    fun pinned(context: Context) = prefs(context).getBoolean("pinnedSpeed", false)

    fun pin(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean("pinnedSpeed", enabled).apply()
        if (measuring != null) mixed = true
    }

    fun speedFactor(context: Context, id: Int) = prefs(context).getInt("factor$id",16)

    @Synchronized fun setSpeedFactor(context: Context, id: Int, factor: Int) {
        require(id in 0..1 && factor in listOf(0,2,3,4,8,16))
        if (measuring != null) mixed = true
        prefs(context).edit().putInt("factor$id",factor).apply()
        SecondaryMelonEmulator.speedPreset(id,factor)
    }

    private var primaryGroup = ""
    private var peerGroup = ""
    // Only used locally to avoid ranking unrelated ROMs against one another.
    @Synchronized fun restoreSpeeds(context: Context, rom: Uri? = null) {
        primaryGroup = MessageDigest.getInstance("SHA-256").digest((rom?.toString() ?: "firmware").toByteArray())
            .joinToString("") { "%02x".format(it) }
        peerGroup = ""
        val saved = prefs(context)
        applyOptions28(context, saved.getInt("turbo28", 0))
        applyProfile(saved.getInt("profile",0).coerceIn(0,3), saved.getInt("skip",-1).coerceIn(-1,3))
        speedFallback.value = false
        for (id in 0..1) SecondaryMelonEmulator.speedPreset(id,speedFactor(context,id))
    }

    fun speedMessage(): String {
        val v = SecondaryMelonEmulator.counters(if (second) 1 else 0)
        val speed = if (v[53] <= 0L) "ilimitado" else "${v[53]/60.0}×"
        val who = if (v[19] == 1L) "P1 + P2" else if (second) "P2" else "P1"
        return if (v[54] != 0L) "$who · proteção wireless · 60 FPS temporários" else "$who · alvo $speed"
    }

    fun paired() = active && SecondaryMelonEmulator.counters(0)[19] != 0L

    private fun revisions(context: Context) = runCatching {
        context.assets.open("build-revisions.txt").bufferedReader().use { it.readText().trim() }
    }.getOrDefault("local")

    private fun deviceSample(context: Context, memorySample: Boolean = true): String {
        val mhz = (0..15).mapNotNull { id ->
            runCatching {
                val khz = File("/sys/devices/system/cpu/cpu$id/cpufreq/scaling_cur_freq").readText().trim().toLong()
                "$id=" + khz/1000
            }.getOrNull()
        }
        return thermal(context) + (if (memorySample) " pssKiB=" + android.os.Debug.getPss() else "") +
            " cpuMHz=" + mhz.joinToString(",").ifEmpty { "NA" }
    }

    private fun prefs(context: Context) = context.getSharedPreferences("performance_v1", Context.MODE_PRIVATE)
    private fun previous(context: Context) = org.json.JSONArray(prefs(context).getString("runs", "[]") ?: "[]")
    private var mixed = false
    private var startPlayer = 1
    private var startLabel = ""
    private var buildLabel = ""
    private val tracked = listOf(8, 9, 18, 19, 27, 50, 53, 54)
    private fun changed(id: Int, data: LongArray) =
        baseline.getOrNull(id)?.let { start -> tracked.any { start[it] != data[it] } } ?: true

    @Synchronized fun summary(context: Context): String {
        val live = (0..(if (active) 1 else 0)).joinToString("\n") { id ->
            val v = SecondaryMelonEmulator.counters(id)
            val renderer = listOf("Software","OpenGL","Compute").getOrNull(v[9].toInt()) ?: "?"
            fun flag(i: Int) = when(v[i]) { 1L -> "sim"; 0L -> "não"; else -> "?" }
            val m = meters[id]
            val liveSpeed = if (!paused && m.fresh && v[7] > 0 && v[0]-v[7] in 0L..1500000000L)
                "%.1f FPS · %.1f%% · %.2f×".format(m.fps, m.speed*100, m.speed) else "sem amostra recente"
            val ff = if (v.size >= 62 && v[53] != 60L) {
                val limit = if (v[57] > 0) "tela até ${v[57]} FPS" else "tela manual ou oculta"
                "\nAvanço · $limit · ${v[59]} quadros ≥ 25 ms desde o início"
            } else ""
            "P${id+1} · $liveSpeed\n$renderer · JIT ${flag(8)} · memória rápida ${flag(27)}$ff"
        }
        val status = if (measuring != null) "Medindo · ${(android.os.SystemClock.elapsedRealtime()-started)/1000} s" else profileName()
        val runs = previous(context)
        val recent = (0 until runs.length()).map { runs.getJSONObject(it) }
        val prefix = "v2/$primaryGroup/${if (active) peerGroup else ""}/${if (second) 2 else 1}/"
        val key = recent.firstOrNull { it.getBoolean("valid") && it.getString("group").startsWith(prefix) }?.getString("group")
        val best = recent.filter { it.getBoolean("valid") && it.getString("group")==key }.maxByOrNull { it.getDouble("score") }
        val ranking = best?.let { "Maior velocidade do grupo · " + it.getString("label") }
            ?: "Sem medição comparável. Mantenha a mesma cena durante o teste."
        val info = revisions(context)
        val mode = info.substringAfter("mode=arm64-","local").substringBefore(" ")
        val run = info.substringAfter("run=","?").substringBefore(" ")
        return "${speedMessage()}\n$mode · build $run\n${experimentLabel()}\n$monitorText\n$status · frameskip ${if (skip < 0) "auto" else skip.toString()}\n$live\n\n$ranking\n\nRecentes · mais nova primeiro\n" +
            recent.joinToString("\n") { it.getString("label") }
    }

    @Synchronized fun measure(context: Context) {
        if (measuring != null || pending != null) return
        pending = context.applicationContext
        if (!paused) beginMeasurement()
    }

    private fun beginMeasurement() {
        val context = pending ?: return
        pending = null
        measuring = context
        minPeakMHz = Long.MAX_VALUE; maxPeakMHz = 0L; freqSamples = 0
        mixed = false
        startPlayer = if (second) 2 else 1
        startLabel = experimentLabel() + " · " + profileName() + " · FS " + (if (skip < 0) "auto" else skip.toString())
        val stamp = revisions(context)
        buildLabel = stamp.substringAfter("mode=arm64-","local").substringBefore(" ")
        result = stamp + " package=${context.packageName} epochMs=${System.currentTimeMillis()} benchmark turbo28=$options28 profile=$profile skip=$skip selected=${if (second) 2 else 1} start " + deviceSample(context)
        record(result)
        baseline = (0..(if (active) 1 else 0)).map { SecondaryMelonEmulator.counters(it) }
        val selected = baseline.getOrNull(startPlayer - 1) ?: baseline.first()
        val backend = listOf("Software","OpenGL","Compute").getOrNull(selected[9].toInt()) ?: "?"
        val goal = if (selected[18] > 0L) "%.1f×".format(selected[18]/60.0) else "livre"
        startLabel = "$backend · meta $goal · $startLabel"
        windows = baseline.map { SpeedWindows(it) }
        started = android.os.SystemClock.elapsedRealtime()
        SecondaryMelonEmulator.benchmark(true)
    }

    private fun finishMeasurement(interrupted: Boolean) {
        val context = measuring ?: return
        measuring = null
        if (freqSamples > 0) result += " peakMHzMin=$minPeakMHz peakMHzMax=$maxPeakMHz freqSamples=$freqSamples"
        result += " interrupted=$interrupted end " + deviceSample(context)
        val speeds = mutableListOf<Double>()
        baseline.forEachIndexed { id, before ->
            val summary = FrameSample()
            summary.update(before)
            val end = SecondaryMelonEmulator.counters(id)
            mixed = mixed || changed(id,end)
            result += "\nP${id+1} " + summary.update(end) + windows[id].report()
            if (!summary.fresh || end[0]-before[0] !in 29000000000L..33000000000L) mixed = true
            speeds.add(summary.speed * 100)
        }
        SecondaryMelonEmulator.benchmark(false)
        val valid = !interrupted && !mixed && baseline.size == (if (active) 2 else 1)
        val label = "$buildLabel · $startLabel · " + speeds.mapIndexed { i, speed ->
            "P${i+1} %.2f×".format(speed/100)
        }.joinToString(" · ") + windows.joinToString(" / ", prefix = " · ≥8× ") { "${it.atEight}/${it.total}" } + if (valid) "" else " (parcial)"
        val group = "v2/$primaryGroup/${if (active) peerGroup else ""}/$startPlayer/$profile/$skip/$options28/" + baseline.joinToString("/") { v -> tracked.joinToString(",") { v[it].toString() } }
        val runs = org.json.JSONArray()
        runs.put(org.json.JSONObject().put("label",label).put("valid",valid).put("group",group)
            .put("score",speeds.minOrNull() ?: 0.0).put("report",result))
        val old = previous(context)
        for (i in 0 until minOf(old.length(),7)) runs.put(old.getJSONObject(i))
        prefs(context).edit().putString("runs",runs.toString()).apply()
        if (!interrupted) android.os.Handler(android.os.Looper.getMainLooper()).post {
            android.widget.Toast.makeText(context,label,android.widget.Toast.LENGTH_LONG).show()
        }
        record("benchmark ended interrupted=$interrupted")
    }

    // Debug.getPss can block on Android. Never hold the input/presentation
    // monitor while sampling process memory.
    fun sample(): Float {
        val now = android.os.SystemClock.elapsedRealtime()
        val readMemory = synchronized(this) { now-memoryAt >= 5000 }
        val pss = if (readMemory) android.os.Debug.getPss() else null
        val ctx = monitorContext
        if (ctx != null && now-sampledAt >= 2500) {
            val reading = runCatching { deviceSample(ctx, false) }.getOrDefault("thermal=NA")
            synchronized(this) {
                if (ctx === monitorContext) {
                    sampledAt = now
                    monitorText = reading
                    if (measuring != null) {
                        val peak = reading.substringAfter("cpuMHz=", "").split(',')
                            .mapNotNull { it.substringAfter('=', "").toLongOrNull() }.maxOrNull() ?: 0L
                        if (peak > 0L) {
                            freqSamples++
                            minPeakMHz = minOf(minPeakMHz, peak)
                            maxPeakMHz = maxOf(maxPeakMHz, peak)
                        }
                    }
                    record("monitor28 $reading")
                }
            }
        }
        return sampleCounters(pss)
    }

    @Synchronized private fun sampleCounters(pss: Long?): Float {
        if (active && SecondaryMelonEmulator.wasStopped()) {
            record("P2 stopped by core")
            close()
        }
        fun read(id: Int): String {
            val data = SecondaryMelonEmulator.counters(id)
            if (id == 0) speedFallback.value = data[54] != 0L
            if (measuring != null && changed(id,data)) mixed = true
            if (measuring != null) windows.getOrNull(id)?.add(data)
            targets[id] = data[53]
            val line = meters[id].update(data)
            if (measuring != null && !meters[id].fresh) mixed = true
            return line
        }
        val p1 = read(0)
        val p2 = if (active) read(1) else "off"
        val now = android.os.SystemClock.elapsedRealtime()
        if (measuring != null && now-started >= 30000) finishMeasurement(false)
        if (pss != null) {
            memory = pss
            memoryAt = now
        }
        record("paused=$paused selected=${if (second) 2 else 1} pssKiB=$memory pssAgeMs=${now-memoryAt} P1 $p1 P2 $p2 " +
            SecondaryMelonEmulator.radioStats().trim().replace('\n', ' '))
        val current = meters[if (second) 1 else 0]
        return if (paused || !current.fresh) 0f else current.fps
    }

    @Synchronized fun diagnostics(context: Context): String {
        val runs = previous(context)
        val reports = (0 until runs.length()).joinToString("\n") { runs.getJSONObject(it).getString("report") }
        val now = android.os.SystemClock.elapsedRealtime()
        return "$reports\nAndroid ${android.os.Build.VERSION.SDK_INT} ${android.os.Build.MODEL} profile=$profile skip=$skip turbo28=$options28\n" +
            "epochMs; ageMs=last frame age; presentFPS=new textures only; JIT -1 pending 0 off 1 on; SRAM 0 unloaded 1 new 2 loaded\n" +
            "cpuMs=emulator thread only; semaphoreMs and mutexMs=platform waits on that thread during benchmark, may overlap wireless; wirelessMs and paceMs included in waitMs; rasterSubmit within LCD; runFrameP95ms=upper bucket of runFrame wall time only during benchmark, excluding limiter and pacing. gpuIntervalMs=GL elapsed incl. idle, not GPU utilization\n$result\n" +
            SecondaryMelonEmulator.radioStats() + history.joinToString("\n") { (t, line) -> "sampleAgeMs=${now-t} $line" }
    }

    private val held = mutableSetOf<Input>()

    private var currentCode = 0

    @Synchronized fun backup(includePair: Boolean, gba: Boolean): Map<String, ByteArray> {
        check(paused && !paired() && SecondaryMelonEmulator.awaitPrimaryPause())
        val files = linkedMapOf<String, ByteArray>()
        if (!gba || includePair) files["Player1.sav"] = checkNotNull(SecondaryMelonEmulator.snapshotPrimary(false))
        if (includePair && active) files["Player2.sav"] = exportSave()
        if (gba) files["GBA.sav"] = checkNotNull(SecondaryMelonEmulator.snapshotPrimary(true))
        return files
    }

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
        if (ok) {
            currentCode = save.code
            peerGroup = save.file.nameWithoutExtension
        }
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
        if (measuring != null) mixed = true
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
