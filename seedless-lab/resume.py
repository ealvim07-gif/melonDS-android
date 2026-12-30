# SPDX-License-Identifier: GPL-3.0-or-later
shutil.copy(here/"PairState.kt",emu)
player=emu/"PhantomPlayer.kt"
gl=emu/"DsGlView.kt"
edit(settings,'@Volatile var labOnline=false','''@Volatile var labOnline=false
    @Volatile var labPairTurbo=false''')
edit(settings,'if (SettingsRepo.fastForward && !SettingsRepo.labOnline && !MultiplayerSession.active)',
    'if (SettingsRepo.labPairTurbo || (SettingsRepo.fastForward && !SettingsRepo.labOnline && !MultiplayerSession.active))')
edit(settings,'((ffwdSpeed.toLong() and 15L)', '(((if (SettingsRepo.labPairTurbo) 2 else ffwdSpeed).toLong() and 15L)')
edit(controls,'        FilledTonalButton(onClick = { player.notify(PhantomPlayer.SWITCH) },','''        FilledTonalButton(onClick = { player.notify(PhantomPlayer.TOGGLE) },
            enabled = !player.busy.value,
            modifier = Modifier.align(Alignment.TopStart).statusBarsPadding()) {
            Text(if (player.waiting.value) "▶▶ …" else if (player.busy.value) "▶▶ · 1×" else if (player.turbo.value) player.speedLabel.value else "▶▶")
        }
        FilledTonalButton(onClick = { player.notify(PhantomPlayer.SWITCH) },''')
edit(player,'const val RUN = 9','''const val RUN = 9
        const val TOGGLE = 10
        const val SPEED = 11
        const val BUSY = 12
        const val IDLE = 13
        const val WAITING = 14
        const val RATE = 15
        const val RATES = 16''')
edit(player,'    private var visible = false','''    val turbo=androidx.compose.runtime.mutableStateOf(false)
    val speedLabel=androidx.compose.runtime.mutableStateOf("▶▶ …")
    private val sample=PairSample()
    private var budget=PairBudget()
    private fun fmt(rate:Int)=if(rate<0) "…" else String.format(java.util.Locale.ROOT,"%.2f×",rate/100.0).replace('.',',')
    val busy=androidx.compose.runtime.mutableStateOf(true)
    val waiting=androidx.compose.runtime.mutableStateOf(true)
    private var visible = false
    private var monitor: kotlinx.coroutines.Job?=null
    private fun monitorLink() {
        if(monitor?.isActive==true) return
        monitor=activity.lifecycleScope.launch {
            sample.reset()
            var reported=-1
            while(!closing) {
                val state=try {
                    val status=MultiplayerSession.status()
                    if(!status.optBoolean("game",false)) 2 else status.optInt("lab_guard",2)
                } catch(e:kotlinx.coroutines.CancellationException){throw e}
                  catch(_:Exception){2}
                if(state!=reported){
                    reported=state
                    notify(when(state){0->IDLE;1->BUSY;else->WAITING})
                }
                if(turbo.value && state==0) {
                    sample.rate(activity.pairFrames(),android.os.SystemClock.elapsedRealtimeNanos())?.let {
                        notify(RATE,it.toString())
                    }
                } else sample.reset()
                kotlinx.coroutines.delay(if(turbo.value) 100L else 250L)
            }
        }
    }''')
edit(player,'import kotlinx.coroutines.Dispatchers','''import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import androidx.lifecycle.lifecycleScope''')
edit(player,'            RUN -> {','''            RATES -> if(turbo.value){
                speedLabel.value="P1 "+fmt(msg.arg1)+"  P2 "+fmt(msg.arg2)
                activity.pairBudget(budget.limit(msg.arg1,msg.arg2))
            }
            SPEED -> {
                waiting.value=msg.arg2==2
                busy.value=msg.arg2!=0
                turbo.value=msg.arg1!=0 && !busy.value
                if(!turbo.value){
                    sample.reset()
                    speedLabel.value="▶▶ …"
                    budget=PairBudget()
                }
                activity.applyPairSpeed(turbo.value)
            }
            RUN -> {
                if(msg.arg1==1) monitorLink() else { monitor?.cancel(); monitor=null }''')
edit(activity,'    internal fun refreshPauseState() {','''    internal fun pairFrames()=labMeter.frames()
    internal fun pairBudget(limit:Int){
        if(phantom!=null && inited && !isClosing)
            labMeter.pairLimit(if(!SettingsRepo.labPairTurbo) 6 else if(!appForeground) 11 else limit)
    }
    internal fun applyPairSpeed(on:Boolean,force:Boolean=false) {
        if(phantom==null || isClosing || (!force && SettingsRepo.labPairTurbo==on)) return
        SettingsRepo.labPairTurbo=on
        if(inited && ::glView.isInitialized) {
            glView.applyFastForward()
            if(!appForeground) SeedlessCore.audioVolume(0)
            pairBudget(6)
        }
    }

    internal fun refreshPauseState() {''')
edit(host,'    private val visible = BooleanArray(2)','''    private val pair=PairState()
    private val rates=intArrayOf(-1,-1)
    private val pauseBoth=Runnable {
        if(!closing && !pair.running) {
            pair.background()
            broadcastSpeed()
            for(endpoint in players.filterNotNull()) {
                try {endpoint.send(Message.obtain(null,PhantomPlayer.RUN,0,0))}
                catch(_:android.os.RemoteException){end();break}
            }
        }
    }
    private val restorePlayer=Runnable {
        if(!closing && !isFinishing && dialog==null && lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) {
            val target=pair.resumeTask(tasks)
            if(target>=0) bringToFront(target)
        }
    }
    override fun onResume() {
        super.onResume()
        main.removeCallbacks(restorePlayer)
        if(pair.last>=0) main.postDelayed(restorePlayer,120)
    }
    override fun onPause(){
        main.removeCallbacks(restorePlayer)
        super.onPause()
    }
    private fun broadcastSpeed(){
        if(!pair.turbo) rates.fill(-1)
        for(endpoint in players.filterNotNull()) {
            try {
                endpoint.send(Message.obtain(null, PhantomPlayer.SPEED, if(pair.turbo) 1 else 0, pair.guard))
            } catch(_:android.os.RemoteException){ end(); return }
        }
    }''')
edit(host,'                visible[role] = msg.what == PhantomPlayer.VISIBLE','''                pair.visible(role,msg.what==PhantomPlayer.VISIBLE)
                main.removeCallbacks(pauseBoth)
                if(!pair.running) {
                    main.postDelayed(pauseBoth,350)
                    return
                }
                if(msg.what==PhantomPlayer.VISIBLE) broadcastSpeed()''')
edit(host,'if (visible.any { it }) 1 else 0','if (pair.running) 1 else 0')
edit(host,'            PhantomPlayer.SWITCH -> if (!closing) bringToFront(tasks[1 - role])','''            PhantomPlayer.RATE -> if(!closing && pair.turbo) {
                rates[role]=msg.data.getString("detail")?.toIntOrNull() ?: -1
                for(endpoint in players.filterNotNull()) {
                    try { endpoint.send(Message.obtain(null,PhantomPlayer.RATES,rates[0],rates[1])) }
                    catch(_:android.os.RemoteException){end();break}
                }
            }
            PhantomPlayer.TOGGLE -> if(!closing && players.all { it!=null }) {
                pair.toggle(role,android.os.SystemClock.elapsedRealtime())
                broadcastSpeed()
            }
            PhantomPlayer.BUSY, PhantomPlayer.IDLE, PhantomPlayer.WAITING -> if(!closing) {
                pair.link(role,when(msg.what){PhantomPlayer.IDLE->0;PhantomPlayer.BUSY->1;else->2})
                broadcastSpeed()
            }
            PhantomPlayer.SWITCH -> if (!closing) {
                val next=pair.requestSwitch(role,tasks,android.os.SystemClock.elapsedRealtime())
                if(next>=0) bringToFront(next)
            }''')

# Re-arm both the native frame wait and Android's presentation surface.
edit(gl,'    fun onResume() = thread.setPaused(false)','''    fun onResume() {
        thread.setPaused(false)
        if(holder.surface.isValid && width>0 && height>0) {
            thread.ensureSurface(holder.surface,width,height)
        }
        SeedlessCore.signalScreen()
        thread.requestOverlayRedraw()
    }''')
edit(gl,'        fun onSurfaceGone() {','''        fun ensureSurface(surface: Surface,w:Int,h:Int) = synchronized(lock) {
            if(!exiting && pending==null && surface.isValid) {
                pending=surface; pendingW=w; pendingH=h; surfaceChanged=true
                lock.notifyAll()
            }
        }

        fun onSurfaceGone() {''')
edit(gl,'                    runCatching { lock.wait(100) }','''                    runCatching { lock.wait(50) }
                    if(dropWindow) SeedlessCore.signalScreen()''')
edit(gl,'                job?.run()','''                if(synchronized(lock){exiting || paused || dropWindow || pending !== surface}) {
                    if(job!=null) synchronized(lock){ if(!exiting) events.addFirst(job!!) }
                    continue
                }
                job?.run()''')
edit(gl,'                egl.eglSwapBuffers(dpy, win)','''                if(!egl.eglSwapBuffers(dpy, win)) {
                    val error=egl.eglGetError()
                    destroyWindow()
                    if(error==0x300E) {
                        teardown()
                    }
                    runCatching { sleep(16) }
                    continue
                }''')
edit(activity,'        if (hasFocus && !isFrontendEntry) enterImmersive()','''        if (hasFocus && !isFrontendEntry) {
            enterImmersive()
            if(appForeground && inited && !isClosing && ::glView.isInitialized) {
                refreshPauseState()
                glView.onResume()
                if(phantom==null && !MultiplayerSession.active) labMeter.attach()
            }
        }''')
edit(activity,'        val wasForeground = appForeground','''        val wasForeground = appForeground
        if(::glView.isInitialized) {
            glView.clearInput()
            keyL=false
            keyR=false
            glView.onPause()
        }''')
edit(activity,'''            if (::glView.isInitialized) {
                glView.clearInput()
                keyL = false
                keyR = false
            }
''','')
edit(activity,'        if (::glView.isInitialized) glView.onPause()','')
edit(activity,'''        if (::glView.isInitialized) glView.onResume()
        if (::glView.isInitialized && !MultiplayerSession.active) labMeter.attach()
''','')
edit(activity,'''        refreshPauseState()
        refreshExternalMode()
    }

    private fun showResumeNotification''','''        refreshPauseState()
        if(::glView.isInitialized) {
            glView.onResume()
            phantom?.let { applyPairSpeed(it.turbo.value,true) }
            if(phantom==null && !MultiplayerSession.active) labMeter.attach()
        }
        refreshExternalMode()
    }

    private fun showResumeNotification''')

edit(activity,'        appForeground = false\n        phantom?.let {','        appForeground = false\n        phantom?.let {\n            pairBudget(6)')
