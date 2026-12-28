package me.magnum.melonds

import java.util.Locale

/** Counter snapshots are monotonic nanoseconds. No emulator callbacks are needed per frame. */
internal class FrameSample {
    private var previous: LongArray? = null
    var fps = 0f
        private set
    var speed = 0.0
        private set

    var fresh = false
        private set
    fun clear() { fresh = false; previous = null; fps = 0f; speed = 0.0 }

    fun update(v: LongArray): String {
        val old = previous
        previous = v
        val age = if (v[7] == 0L) -1 else (v[0] - v[7]).coerceAtLeast(0) / 1_000_000
        val renderer = listOf("SW", "OpenGL", "Compute").getOrNull(v[9].toInt()) ?: "pending"
        val requested = if (v[18] <= 0) "unlimited" else "${v[18]/60.0}x"
        val status = "ageMs=$age renderer=$renderer JIT=${v[8]} requested=$requested paired=${v[19]} " +
            "sram=${v[10]} writes=${v[11]} writeErrors=${v[12]} eglErrors=${v[13]} jniErrors=${v[14]} " +
            "tx=${v[20]} rx=${v[21]} txRejected=${v[15]} timeouts=${v[16]} ackTx=${v[17]}"
        fresh = false
        if (old == null || v[0] <= old[0] || v[1] < old[1] || v[3] < old[3]) {
            fps = 0f
            speed = 0.0
            return "baseline $status"
        }
        val seconds = (v[0] - old[0]) / 1e9
        fun delta(i: Int) = (v[i] - old[i]).coerceAtLeast(0)
        fps = (delta(1) / seconds).toFloat()
        speed = delta(3) / seconds / 33513982.0
        fresh = age in 0L..1500L && delta(1)>0 && delta(3)>0
        val count = delta(29)
        val detail = if (count == 0L) "" else {
            val names = listOf("arm9","arm7","dma","timers","geometry","other","lcd","spu","wifi","rasterSubmit","ra","saveCheck","rewindCheck","prepare")
            val ms = names.indices.map { delta(30+it)/1e6/count }
            val top = names.indices.filter { it != 9 }.maxByOrNull { ms[it] }
            names.indices.joinToString(" ", " samples=$count top=${top?.let { names[it] }} wallMs/frame ") {
                "${names[it]}=" + String.format(Locale.ROOT, "%.3f", ms[it])
            }
        }
        val gpu = if (delta(45) > 0) (delta(44)/1e6/delta(45)).toString() else "NA"
        val p95 = when (val value = v.getOrNull(56)) {
            null, 0L -> "NA"
            101L -> ">100"
            else -> "<=$value"
        }
        val turbo = if (v.size >= 62 && old.size >= 62)
            " ffDisplayLimit=${v[57]} ffOverBudget=${delta(58)} ffWork25ms=${delta(59)} ffRewindDeferred=${delta(60)} ffLateWake500us=${delta(61)}" else ""
        val cpuPct = String.format(Locale.ROOT, "%.1f", delta(4) / (seconds * 1e7))
        val work = " threadCpuPct=$cpuPct fresh=$fresh runFrameP95ms=$p95 txDelta=${delta(20)} rxDelta=${delta(21)} timeoutDelta=${delta(16)} rejectedDelta=${delta(15)} omitted=${delta(22)} wirelessMs=${delta(23)/1e6} paceMs=${delta(24)/1e6}" +
            " compiled=${delta(25)} invalidated=${delta(26)} fastMem=${v[27]} block=${v[28]}"
        return String.format(Locale.ROOT,
            "dt=%.3fs emuFPS=%.2f presentFPS=%.2f speed=%.1f%% actual=%.3fx cpuMs=%.2f renderSubmitMs=%.2f waitMs=%.2f ",
            seconds, fps, delta(2)/seconds, speed*100, speed, delta(4)/1e6, delta(5)/1e6, delta(6)/1e6) + status + work + turbo + detail +
            " gpuIntervalMs=$gpu gpuSamples=${delta(45)} repeats=${delta(46)}" +
            " semaphoreMs=${delta(47)/1e6} mutexMs=${delta(48)/1e6} hidden=${delta(49)} threaded3D=${v[50]}" +
            " published=${delta(51)} rewindDraws=${delta(52)} targetFPS=${v[53]} fallback=${v[54]} preset=${v[55]}" +
            (if (v.size > 62 && v[62] >= 0) " sampledCore=${v[62]}" else "") +
            (if (v.size >= 72 && old.size >= 72 && v[62] >= 0) " cores0to7Other=" + (63..71).joinToString(",") { delta(it).toString() } else "")
    }
}
