# SPDX-License-Identifier: GPL-3.0-or-later
from pathlib import Path
import shutil
here = Path(__file__).resolve().parent
def edit(name, before, after):
    f=Path(name)
    s=f.read_text()
    if s.count(before)!=1:
        raise ValueError(f'Unexpected source: {name} {before}')
    f.write_text(s.replace(before,after))
gradle="app/build.gradle.kts"
edit(gradle, 'applicationId = "com.seedlessds.app"', 'applicationId = "me.magnum.seedlesslab.a7"')
edit(gradle, 'signingConfig = signingConfigs.getByName(if (qaSigning) "shared" else "release")','signingConfig = signingConfigs.getByName("debug")')
edit("app/src/main/res/values/strings.xml", 'name="app_name" translatable="false">"SeedlessDS"', 'name="app_name" translatable="false">"Seedless Lab A7"')
emu=Path("app/src/main/java/com/seedlessds/app/emu")
shutil.copy(here/"LabMeter.kt",emu)
activity=emu/"EmulatorActivity.kt"
edit(activity,'override fun onResume() {','private val labMeter by lazy { LabMeter(this) { glView.applyFastForward() } }\n    override fun onResume() {')
edit(activity,'if (::glView.isInitialized) glView.onResume()', 'if (::glView.isInitialized) glView.onResume()\n        if (::glView.isInitialized && !MultiplayerSession.active) labMeter.attach()')
edit(activity,'override fun onPause() {','override fun onPause() {\n        labMeter.detach()')
shutil.copy(here/"counter.h","core/src/debug/")
edit("core/src/debug/control.c","void nds_control_frame_boundary(void)\n{",'#include "counter.h"\nvoid nds_control_frame_boundary(void)\n{\n    lab_tick();')

for file in ("LabCopy.kt","LabSave.kt"):
    shutil.copy(here/file,emu)
main=emu.parent/"MainActivity.kt"
edit(main,"import android.content.Intent","import android.content.Intent\\nimport androidx.lifecycle.lifecycleScope".replace("\\n","\n"))
edit(main,"class MainActivity : ComponentActivity() {","class MainActivity : ComponentActivity() {\n"+(here/"main.inc").read_text())
edit(main,"super.onCreate(savedInstanceState)",'super.onCreate(savedInstanceState)\n        labCheck()\n        waitingRom=savedInstanceState?.getString("lab_rom")?.let { Uri.parse(it) }')
launch='        startActivity(Intent(this, GameActivity::class.java).apply {'
edit(main,launch,'        labAuto(uri,name,loadSlot)\n    }\n\n    private fun labStart(uri: Uri, loadSlot: Int) {\n'+launch)
settings=emu/"DsSettings.kt"
edit(settings,'val rawSavFormat: Boolean = false','val rawSavFormat: Boolean = true')
edit(settings,'val ffwdSpeed: Int = 2,','val ffwdSpeed: Int = 5,')
edit(settings,'val saveLocation: Int = 0,','val saveLocation: Int = 1,')
tests=Path("app/src/test/java/com/seedlessds/app/emu")
tests.mkdir(parents=True,exist_ok=True)
shutil.copy(here/"LabCopyTest.kt",tests)
with open(gradle,"a") as g:
    g.write('\ndependencies { testImplementation("junit:junit:4.13.2") }\n')


shutil.copy(here/"LabComparison.kt",emu)
shutil.copy(here/"LabComparisonTest.kt",tests)
screen=emu/"EmulatorScreen.kt"
shutil.copy(here/"LabWheel.kt",emu)
edit(screen,"internal fun EmulatorScreen(","internal fun EmulatorScreen(\n    toolsLab: LabMeter? = null,")
edit(activity,"                EmulatorScreen(","                EmulatorScreen(\n                    toolsLab = labMeter,")
edit(screen,"enum class Overlay { NONE, MENU,","enum class Overlay { NONE, WHEEL, MENU,")
marker="    BackHandler(enabled = overlay == Overlay.MENU)"
edit(screen,marker,(here/"wheel.inc").read_text()+"\n"+marker)
marker="            Overlay.MENU -> GameMenu("
edit(screen,marker,(here/"actions.inc").read_text()+"\n"+marker)
edit(settings,"val menuButtonPos: Int = 0,","val menuButtonPos: Int = 3,")
edit(settings,"val controllerAlpha: Float = 0.45f,","val controllerAlpha: Float = 0.58f,")
shutil.copy(here/"ClassicPad.kt",emu)
edit(screen,"private fun dpadMask(","internal fun dpadMask(")
marker="            if (!editingControls && pieces != null && seam == null &&"
edit(screen,marker,'''            val classic = canvasPx.height > canvasPx.width && canvasPx.width > 0 &&
                !editingControls && pieces == null && seam == null && pair == null &&
                !MultiplayerSession.active && settings.padStyle == 0 &&
                hiddenSet.values.none { it } && offsets.values.all { it.first == 0f && it.second == 0f } &&
                scales.values.all { it == 1f }
            val canCompare = classic && !hideAll && !hideControls && settings.controllerAlpha>0f
            androidx.compose.runtime.DisposableEffect(toolsLab,canCompare){
                toolsLab?.classicReady=canCompare
                onDispose { toolsLab?.leavePad() }
            }
            if (classic) {
                if (!hideAll && toolsLab?.padHidden?.value != true) ClassicPad(glView, settings, hideControls, mapped.buttons) { overlay=Overlay.MENU }
            } else if (!editingControls && pieces != null && seam == null &&''')


shutil.copy(here/"city.h","core/src/core/")
pacer="core/src/core/pacer.c"
edit(pacer,"static uint64_t raster_budget;",'#include "city.h"\nstatic uint64_t raster_budget;')
edit(pacer,"mode = 1; lim = 6;", "mode = 1; lim = lab_limit(step,client_pacing || nds_control_requires_fixed_pacing(),step == 1 && wifi_core_active());")
edit(pacer,"uint32_t n = lim + 1u;\n        uint32_t mark", "uint32_t mark")
edit(pacer,"uint32_t updated = (n == ((v + 1u) & 0xffu)) ? 0u : (v + 1u);","uint32_t updated = lab_next(v,lim);")

shutil.copy(here/"LabNetwork.kt",emu)
library=emu/"LibraryScreen.kt"
edit(library,"title = uiContext.getString(R.string.library_start_game),",'title = "Jogo e saves",')
edit(library,"desc = uiContext.getString(R.string.library_start_a_new_game_from_the_beginning),",'desc = "Jogar, importar ou exportar o progresso",')
edit(library,"onClick = onPlayNew,",'''onClick = {
                    val mainHost=ctx as? com.seedlessds.app.MainActivity
                    if(mainHost==null) onPlayNew() else {
                        onDismiss()
                        mainHost.labChoice(entry.uri,entry.name,-1)
                    }
                },''')
network=emu/"MultiplayerDirectNetwork.kt"
edit(network,'checkNotNull(route(active, hosting, active.name))','checkNotNull(LabNetwork.resolveRoute { route(active, hosting, active.name) })')
edit(network,'checkNotNull(route(Owner(manager, channel, ""), hosting, null))','checkNotNull(LabNetwork.resolveRoute { route(Owner(manager, channel, ""), hosting, null) })')
mp=emu/"MultiplayerSession.kt"
edit(mp,'if (!route.admits(mode, address)) {','''if (!route.admits(mode, address)) {
                        if (managed) withContext(NonCancellable) { closeGroup() }''')
edit(mp,'if (managed && result != 0) closeGroup()', 'if (managed && result != 0) withContext(NonCancellable) { closeGroup() }')
edit(mp,'if (result == 0) {\n                group = null\n                closeGroup()', 'if (result == 0) {\n                group = null\n                withContext(NonCancellable) { closeGroup() }')
edit(settings,"object SettingsRepo {", """object SettingsRepo {
    @Volatile var turboLite=false
    fun renderSettings():DsSettings {
        val s=current
        return if(turboLite && s.hires3D) s.copy(hires3D=false) else s
    }
    fun activeScale():Int=if(turboLite) 1 else scaleRequested()
""")
edit(settings,'if (hires3D)             v =','if (hires3D && !SettingsRepo.turboLite) v =')
gl=emu/"DsGlView.kt"
for marker in ["val n = if (!SettingsRepo.current.hires3D)", "texHires = SettingsRepo.current.hires3D;", "if (!nativeDelivery() || !SettingsRepo.current.hires3D)"]:
    edit(gl,marker,marker.replace("SettingsRepo.current.hires3D","(SettingsRepo.current.hires3D && !SettingsRepo.turboLite)"))
for marker in ["val stored = routing.settings(SettingsRepo.current)","val cfg = panelRouting.settings(SettingsRepo.current)"]:
    edit(gl,marker,marker.replace("SettingsRepo.current","SettingsRepo.renderSettings()"))
edit(gl,'''    fun applyFastForward() {
        SeedlessCore.applyConfig(SettingsRepo.current.pack())
    }''','''    fun applyFastForward() {
        queueEvent {
            val lite=SettingsRepo.fastForward && SettingsRepo.current.ffwdSpeed==5 &&
                !MultiplayerSession.active && !ExternalSurface.attached && SettingsRepo.current.hires3D
            val changed=SettingsRepo.turboLite!=lite
            SettingsRepo.turboLite=lite
            SeedlessCore.applyConfig(SettingsRepo.current.pack())
            if(changed) renderer.reapplyDisplay()
        }
    }''')
edit(activity,'SettingsRepo.activateFor(this, gameBase)','SettingsRepo.turboLite=false\n        SettingsRepo.activateFor(this, gameBase)')
