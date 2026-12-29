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
edit(gradle, 'applicationId = "com.seedlessds.app"', 'applicationId = "me.magnum.seedlesslab.a4"')
edit(gradle, 'signingConfig = signingConfigs.getByName(if (qaSigning) "shared" else "release")','signingConfig = signingConfigs.getByName("debug")')
edit("app/src/main/res/values/strings.xml", 'name="app_name" translatable="false">"SeedlessDS"', 'name="app_name" translatable="false">"Seedless Lab A4"')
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
edit(main,"super.onCreate(savedInstanceState)",'super.onCreate(savedInstanceState)\n        waitingRom=savedInstanceState?.getString("lab_rom")?.let { Uri.parse(it) }')
launch='        startActivity(Intent(this, GameActivity::class.java).apply {'
edit(main,launch,'        labChoice(uri,name,loadSlot)\n    }\n\n    private fun labStart(uri: Uri, loadSlot: Int) {\n'+launch)
settings=emu/"DsSettings.kt"
edit(settings,'val rawSavFormat: Boolean = false','val rawSavFormat: Boolean = true')
edit(settings,'val ffwdSpeed: Int = 2,','val ffwdSpeed: Int = 5,')
edit(settings,'val saveLocation: Int = 0,','val saveLocation: Int = 1,')
tests=Path("app/src/test/java/com/seedlessds/app/emu")
tests.mkdir(parents=True,exist_ok=True)
shutil.copy(here/"LabCopyTest.kt",tests)
with open(gradle,"a") as g:
    g.write('\ndependencies { testImplementation("junit:junit:4.13.2") }\n')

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
for key in ("lbtn","rbtn"):
    edit(screen,'.ctrl("'+key+'").padding(12.dp).size(64.dp, 44.dp)', '.ctrl("'+key+'").padding(6.dp).size(70.dp, 48.dp)')
for key in ("select","start"):
    edit(screen,'.size(96.dp, 34.dp).partBounds("'+key+'")','.size(96.dp, 42.dp).partBounds("'+key+'")')

shutil.copy(here/"ClassicPad.kt",emu)
edit(screen,"private fun dpadMask(","internal fun dpadMask(")
marker="            if (!editingControls && pieces != null && seam == null &&"
edit(screen,marker,'''            val classic = canvasPx.height > canvasPx.width && canvasPx.width > 0 &&
                !editingControls && pieces == null && seam == null && pair == null &&
                !MultiplayerSession.active && settings.padStyle == 0 &&
                hiddenSet.values.none { it } && offsets.values.all { it.first == 0f && it.second == 0f } &&
                scales.values.all { it == 1f }
            if (classic) {
                if (!hideAll) ClassicPad(glView, settings, hideControls, mapped.buttons) { overlay=Overlay.MENU }
            } else if (!editingControls && pieces != null && seam == null &&''')
# The lab toolbar already shows fast-forward state.
edit(settings,"val showFfwdIndicator: Boolean = true","val showFfwdIndicator: Boolean = false")
# Native 256x192 instead of the default double-resolution 3D renderer.
edit(settings,"val hires3D: Boolean = true","val hires3D: Boolean = false")
