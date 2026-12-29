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
            Text(if (player.busy.value) "▶▶ · 1×" else if (player.turbo.value) "▶▶ 2×" else "▶▶")
        }
        FilledTonalButton(onClick = { player.notify(PhantomPlayer.SWITCH) },''')
edit(player,'const val RUN = 9','''const val RUN = 9
        const val TOGGLE = 10
        const val SPEED = 11
        const val BUSY = 12
        const val IDLE = 13''')
edit(player,'    private var visible = false','''    val turbo=androidx.compose.runtime.mutableStateOf(false)
    val busy=androidx.compose.runtime.mutableStateOf(false)
    private var visible = false
    private var monitor: kotlinx.coroutines.Job?=null
    private fun monitorLink() {
        if(monitor?.isActive==true) return
        monitor=activity.lifecycleScope.launch {
            var previous=-1L
            var quietAt=0L
            var reported=false
            while(!closing) {
                val count=try {
                    val status=MultiplayerSession.status()
                    status.getLong("sent")+status.getLong("received")+status.getLong("replies")
                } catch(e:kotlinx.coroutines.CancellationException){throw e}
                  catch(_:Exception){-1L}
                val now=android.os.SystemClock.elapsedRealtime()
                if(count<0 || (previous>=0 && previous!=count)) quietAt=now+1800L
                previous=count
                val active=now<quietAt
                if(active!=reported){
                    reported=active
                    notify(if(active) BUSY else IDLE)
                }
                kotlinx.coroutines.delay(if(turbo.value) 120L else 350L)
            }
        }
    }''')
edit(player,'import kotlinx.coroutines.Dispatchers','''import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import androidx.lifecycle.lifecycleScope''')
edit(player,'            RUN -> {','''            SPEED -> {
                busy.value=msg.arg2!=0
                turbo.value=msg.arg1!=0 && !busy.value
                activity.applyPairSpeed(turbo.value)
            }
            RUN -> {
                if(msg.arg1==1) monitorLink() else { monitor?.cancel(); monitor=null }''')
edit(player,'            var reported=false','            var reported=lastReport')
edit(player,'    private fun monitorLink()', '    private var lastReport=false\n    private fun monitorLink()')
edit(player,'                    reported=active','                    lastReport=active\n                    reported=active')
edit(activity,'    internal fun refreshPauseState() {','''    internal fun applyPairSpeed(on:Boolean) {
        if(phantom==null || isClosing || SettingsRepo.labPairTurbo==on) return
        SettingsRepo.labPairTurbo=on
        if(inited && ::glView.isInitialized) glView.applyFastForward()
    }

    internal fun refreshPauseState() {''')
edit(host,'    private val visible = BooleanArray(2)','''    private val pair=PairState()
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
        for(endpoint in players.filterNotNull()) {
            try {
                endpoint.send(Message.obtain(null, PhantomPlayer.SPEED, if(pair.turbo) 1 else 0, if(pair.busy) 1 else 0))
            } catch(_:android.os.RemoteException){ end(); return }
        }
    }''')
edit(host,'                visible[role] = msg.what == PhantomPlayer.VISIBLE','''                pair.visible(role,msg.what==PhantomPlayer.VISIBLE)
                if(msg.what==PhantomPlayer.VISIBLE) broadcastSpeed()''')
edit(host,'if (visible.any { it }) 1 else 0','if (pair.running) 1 else 0')
edit(host,'            PhantomPlayer.SWITCH -> if (!closing) bringToFront(tasks[1 - role])','''            PhantomPlayer.TOGGLE -> if(!closing && players.all { it!=null }) {
                pair.toggle(role)
                broadcastSpeed()
            }
            PhantomPlayer.BUSY, PhantomPlayer.IDLE -> if(!closing) {
                pair.link(role,msg.what==PhantomPlayer.BUSY)
                broadcastSpeed()
            }
            PhantomPlayer.SWITCH -> if (!closing) bringToFront(tasks[1 - role])''')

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
            if(phantom==null && !MultiplayerSession.active) labMeter.attach()
        }
        refreshExternalMode()
    }

    private fun showResumeNotification''')
