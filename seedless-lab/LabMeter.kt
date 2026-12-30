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
internal class LabMeter(private val host: Activity, private val applySpeed: () -> Unit) : Runnable {
    private external fun tune(fps:Int)
    private val options=host.getSharedPreferences("lab6",0)
    private fun optionsDialog(){
        if(running) { notice("Termine ou cancele o teste primeiro.");return }
        val items=arrayOf("Tamanho dos botões","Altura dos controles","Opacidade dos controles","Restaurar controles")
        android.app.AlertDialog.Builder(host).setTitle("Controles").setItems(items){_,i->
            when(i+2){
                5 -> {
                    options.edit().remove("size").remove("height").remove("alpha").apply()
                    ClassicOptions.reload(host)
                }
                else -> {
                    val key=listOf("size","height","alpha")[i]
                    val labels=when(i+2){
                        2->arrayOf("Compacto","Original","Grande")
                        3->arrayOf("Mais alto","Original","Mais baixo")
                        else->arrayOf("35%","Do aplicativo","80%")
                    }
                    android.app.AlertDialog.Builder(host).setTitle(items[i]).setSingleChoiceItems(labels,options.getInt(key,1)){dialog,index->
                        options.edit().putInt(key,index).apply()
                        ClassicOptions.reload(host)
                        dialog.dismiss()
                    }.show()
                }
            }
        }.show()
    }
    var bridgeReady=false
    private external fun networkBusy():Boolean
    private val handler=android.os.Handler(android.os.Looper.getMainLooper())
    private val radioMonitor=object:Runnable {
        override fun run(){
            if(!resumed || !bridgeReady) return
            val busy=networkBusy()
            if(busy!=SettingsRepo.labOnline){
                SettingsRepo.labOnline=busy
                if(running) stop()
                applySpeed()
                if(allowed) refresh()
            }
            handler.postDelayed(this,200)
        }
    }
    external fun setWfc(on:Boolean)
    external fun frames(): Long
    external fun pairLimit(limit:Int)
    val padHidden=androidx.compose.runtime.mutableStateOf(false)
    var classicReady=false
    private var comparison:LabComparison?=null
    fun leavePad(){
        classicReady=false
        if(comparison!=null) stop()
    }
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
        text = "30 s"
        contentDescription="Toque para medir 30 s. Segure para comparar controles. Toque no resultado para compartilhar"
        textSize = 12f
        setTextColor(0xffffffff.toInt())
        setBackgroundColor(0xd91b3547.toInt())
        gravity = Gravity.CENTER
        setPadding(0,0,0,0)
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
        setOnLongClickListener {
            when {
                running || result.isNotEmpty() -> stop()
                !classicReady -> notice("Use os controles padrão visíveis em retrato.")
                !SettingsRepo.fastForward || SettingsRepo.current.ffwdSpeed!=5 -> notice("Ative o turbo em Máx. primeiro.")
                else -> {
                    comparison=LabComparison()
                    begin()
                }
            }
            true
        }
    }
    private val speed = TextView(host).apply {
        val dp=resources.displayMetrics.density
        gravity=Gravity.CENTER
        textSize=12f
        setSingleLine(true)
        setTextColor(0xffffffff.toInt())
        setPadding(0,0,0,0)
        setOnClickListener {
            if (!MultiplayerSession.active && !SettingsRepo.labOnline) {
                SettingsRepo.fastForward = !SettingsRepo.fastForward
                if (running) stop()
                applySpeed()
                refresh()
            }
        }
        setOnLongClickListener {
            android.app.AlertDialog.Builder(host).setTitle("Limite do avanço rápido")
                .setItems(arrayOf("2×","4×","6×","8×","12×","16×","Ilimitado")) { _,idx ->
                    if (!MultiplayerSession.active && !SettingsRepo.labOnline) {
                        if (running) stop()
                        SettingsRepo.runtimeUpdate(SettingsRepo.current.copy(ffwdSpeed=intArrayOf(2,4,7,8,10,11,5)[idx]))
                        SettingsRepo.fastForward=true
                        applySpeed()
                        refresh()
                    }
                }.show()
            true
        }
    }
    private var lastFrames=0L
    private var lastNanos=0L
    private val live=object:Runnable{
        override fun run(){
            if(!resumed || !allowed || !SettingsRepo.fastForward || MultiplayerSession.active){
                tune(0)
                speed.text="▶▶"
                return
            }
            val now=SystemClock.elapsedRealtimeNanos()
            val count=frames()
            val dt=(now-lastNanos)/1e9
            val fps=if(dt in 0.5..2.5 && count>lastFrames)(count-lastFrames)/dt else 0.0
            lastFrames=count
            lastNanos=now
            tune(if(SettingsRepo.current.ffwdSpeed==5)fps.toInt() else 0)
            val label=if(fps>0) String.format(Locale.ROOT,"%.1f×",fps/59.8261) else "▶▶…"
            if(label!=speed.text.toString())speed.text=label
            speed.postDelayed(this,1000)
        }
    }
    private fun limitLabel():String =
        listOf("0,5×","1,5×","2×","3×","4×","Máx.","5×","6×","8×","10×","12×","16×","20×")
            .getOrNull(SettingsRepo.current.ffwdSpeed) ?: "Turbo"
    private fun refresh() {
        val active=SettingsRepo.fastForward && !SettingsRepo.labOnline
        speed.isEnabled=!SettingsRepo.labOnline
        speed.setSingleLine(!SettingsRepo.labOnline)
        speed.text=if(SettingsRepo.labOnline) "▶▶\nWFC" else if(active) "▶▶…" else "▶▶"
        speed.removeCallbacks(live)
        if(active){
            lastFrames=runCatching { tune(0); frames() }.getOrDefault(0L)
            lastNanos=SystemClock.elapsedRealtimeNanos()
            speed.postDelayed(live,1000)
        } else runCatching { tune(0) }
        speed.contentDescription=if(SettingsRepo.labOnline) "Turbo pausado durante a comunicação WFC" else if(active) "Desligar avanço rápido" else "Acelerar"
        speed.setBackgroundColor(if(active) 0xff00694f.toInt() else 0xff154f9c.toInt())
    }
    private val side=(48*host.resources.displayMetrics.density).toInt()
    private fun tool(icon:String,label:String) = TextView(host).apply {
        text=icon
        contentDescription=label
        gravity=Gravity.CENTER
        textSize=23f
        setTextColor(0xffffffff.toInt())
        setBackgroundColor(0xe01b3547.toInt())
    }
    private val menu=tool("☰","Menu circular")
    private val gear=tool("⚙","Configurações")
    private val bar=android.widget.LinearLayout(host).apply {
        for (v in listOf(menu,speed,gear,ui)) addView(v,android.widget.LinearLayout.LayoutParams(side,side))
        clipToOutline=true
        outlineProvider=object:android.view.ViewOutlineProvider(){
            override fun getOutline(v:android.view.View, o:android.graphics.Outline) {
                o.setRoundRect(0,0,v.width,v.height,side*0.45f)
            }
        }
    }
    private var allowed=false
    private var resumed=false
    fun toggleSpeed(){ speed.performClick() }
    fun showTools(open:()->Unit,settings:()->Unit) {
        menu.setOnClickListener { open() }
        gear.setOnClickListener { settings() }
        gear.setOnLongClickListener { optionsDialog();true }
        allowed=true
        display()
    }
    fun hideTools(){
        allowed=false
        remove()
    }
    fun attach(){
        resumed=true
        ClassicOptions.reload(host)
        handler.removeCallbacks(radioMonitor)
        if(bridgeReady) handler.post(radioMonitor)
        display()
    }
    fun detach(){ resumed=false; handler.removeCallbacks(radioMonitor); remove() }
    private fun display(){
        if(!allowed || !resumed || MultiplayerSession.active) return
        refresh()
        if(bar.parent!=null) { bar.bringToFront(); return }
        val root=host.window.decorView as FrameLayout
        root.addView(bar,FrameLayout.LayoutParams(-2,side,Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply {
            topMargin=(12*host.resources.displayMetrics.density).toInt()
        })
    }
    private fun remove(){
        speed.removeCallbacks(live)
        runCatching { tune(0) }
        if(running) stop()
        (bar.parent as? ViewGroup)?.removeView(bar)
    }
    private fun notice(msg:String){
        android.widget.Toast.makeText(host,msg,android.widget.Toast.LENGTH_LONG).show()
    }
    private fun stop() {
        comparison=null
        padHidden.value=false
        ui.removeCallbacks(this)
        result=""
        running=false
        ui.text="30 s"
    }
    private var initialHeat = "?"
    private fun heat():String {
        if(android.os.Build.VERSION.SDK_INT<29) return "?"
        return runCatching { host.getSystemService(android.os.PowerManager::class.java)?.currentThermalStatus?.toString() ?: "?" }.getOrDefault("?")
    }
    private fun begin() {
        initialHeat=heat()
        val n = runCatching { frames() }.getOrNull()
        if (n == null) { stop(); ui.text="Contador indisponível"; return }
        start=SystemClock.elapsedRealtimeNanos()
        base=n
        previous=n
        previousTime=start
        samples=0
        six=0
        low=Double.POSITIVE_INFINITY
        running=true
        ui.text=if(comparison==null)"30 s" else "1/4"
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
            ui.text="Repetir"
            return
        }
        val test=comparison
        if(test!=null){
            if(!classicReady || !SettingsRepo.fastForward || SettingsRepo.current.ffwdSpeed!=5){
                stop()
                return
            }
            test.sample(n-previous,dt)
            previous=n
            previousTime=now
            padHidden.value=test.hidden
            if(!test.done){
                val label="${test.block+1}/4"
                if(ui.text.toString()!=label) ui.text=label
                ui.postDelayed(this,1000)
                return
            }
            comparison=null
            running=false
            result=String.format(Locale.ROOT,"Seedless Lab A10.1 · FF Máx. · controles visíveis %.3f× · ocultos %.3f× · blocos V/O/O/V %.3f / %.3f / %.3f / %.3f× · térmico %s→%s · resolução %d×",
                test.mean(false),test.mean(true),test.speed(0),test.speed(1),test.speed(2),test.speed(3),initialHeat,heat(),SettingsRepo.scaleRequested())
            ui.text="V/O"
            notice(result)
            return
        }
        val x=(n-previous)/dt/59.8261
        low=minOf(low,x)
        samples++
        if (x>=6.0) six++
        previousTime=now
        previous=n
        if (elapsed<30.0) {
            ui.text=String.format(Locale.ROOT,"%d s",kotlin.math.ceil(30-elapsed).toInt())
            ui.postDelayed(this,1000)
            return
        }
        running=false
        val fps=(n-base)/elapsed
        result=String.format(Locale.ROOT,"Seedless Lab A10.1 · %.2f s · %d quadros · %.2f FPS emulados · média %.3f× · mínima por intervalo %.3f× · ≥6× em %d/%d intervalos",
            elapsed,n-base,fps,fps/59.8261,low,six,samples)
        val cfg=SettingsRepo.current
        val cap=if(SettingsRepo.fastForward) limitLabel() else "desligado"
        result+=" · FF $cap · térmico Android $initialHeat→${heat()} · skip configurado ${cfg.frameskipType}/${cfg.frameskipValue} · resolução ${SettingsRepo.scaleRequested()}× · 3D paralelo ${cfg.threaded3D}"
        ui.text=String.format(Locale.ROOT,"%.1f×",fps/59.8261)
    }
}

