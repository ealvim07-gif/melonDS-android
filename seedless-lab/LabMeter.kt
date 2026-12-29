// SPDX-License-Identifier: GPL-3.0-or-later
package com.seedlessds.app.emu

import android.app.Activity
import android.view.Gravity
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import android.os.SystemClock
import java.util.Locale

@androidx.annotation.Keep
internal class LabMeter(private val host: Activity) : Runnable {
    external fun frames(): Long
    private var start = 0L
    private var base = 0L
    private var previous = 0L
    private var previousTime = 0L
    private var low = Double.POSITIVE_INFINITY
    private var samples = 0
    private var six = 0
    private var running = false
    private var result = ""
    private val ui = TextView(host).apply {
        val dp = resources.displayMetrics.density
        text = "Medir 30 s"
        textSize = 13f
        setTextColor(0xffffffff.toInt())
        setBackgroundColor(0xd91b3547.toInt())
        gravity = Gravity.CENTER
        setPadding((10*dp).toInt(),0,(10*dp).toInt(),0)
        setOnClickListener {
            when {
                running -> stop()
                result.isNotEmpty() -> {
                    val send = android.content.Intent(android.content.Intent.ACTION_SEND)
                        .setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, result)
                    host.startActivity(android.content.Intent.createChooser(send,"Compartilhar teste"))
                }
                else -> begin()
            }
        }
        setOnLongClickListener { stop(); true }
    }
    fun attach() {
        if (ui.parent != null) return
        val dp = ui.resources.displayMetrics.density
        val root = host.window.decorView as FrameLayout
        root.addView(ui,FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
            (42*dp).toInt(),Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin=(28*dp).toInt() })
    }
    fun detach() {
        if (running) stop()
        (ui.parent as? ViewGroup)?.removeView(ui)
    }
    private fun stop() {
        ui.removeCallbacks(this)
        result=""
        running=false
        ui.text="Medir 30 s"
    }
    private fun begin() {
        val n = runCatching { frames() }.getOrNull()
        if (n == null) { ui.text="Contador indisponível"; return }
        start=SystemClock.elapsedRealtimeNanos()
        base=n
        previous=n
        previousTime=start
        samples=0
        six=0
        low=Double.POSITIVE_INFINITY
        running=true
        ui.text="30 s · cancelar"
        ui.postDelayed(this,1000)
    }
    override fun run() {
        if (!running) return
        val now=SystemClock.elapsedRealtimeNanos()
        val n=frames()
        val elapsed=(now-start)/1e9
        val dt=(now-previousTime)/1e9
        if (dt<=0 || dt>2.5 || n<=previous) {
            stop()
            ui.text="Interrompido · repetir"
            return
        }
        val x=(n-previous)/dt/59.8261
        low=minOf(low,x)
        samples++
        if (x>=6.0) six++
        previousTime=now
        previous=n
        if (elapsed<30.0) {
            ui.text=String.format(Locale.ROOT,"%.2f× · %d s",x,kotlin.math.ceil(30-elapsed).toInt())
            ui.postDelayed(this,1000)
            return
        }
        running=false
        val fps=(n-base)/elapsed
        result=String.format(Locale.ROOT,"Seedless Lab A1 · %.2f s · %d quadros · %.2f FPS emulados · média %.3f× · mínima por intervalo %.3f× · ≥6× em %d/%d intervalos",
            elapsed,n-base,fps,fps/59.8261,low,six,samples)
        ui.text=String.format(Locale.ROOT,"%.2f× · compartilhar",fps/59.8261)
    }
}
