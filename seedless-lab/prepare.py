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
edit(gradle, 'applicationId = "com.seedlessds.app"', 'applicationId = "me.magnum.seedlesslab.a1"')
edit(gradle, 'signingConfig = signingConfigs.getByName(if (qaSigning) "shared" else "release")','signingConfig = signingConfigs.getByName("debug")')
edit("app/src/main/res/values/strings.xml", 'name="app_name" translatable="false">"SeedlessDS"', 'name="app_name" translatable="false">"Seedless Lab A1"')
emu=Path("app/src/main/java/com/seedlessds/app/emu")
shutil.copy(here/"LabMeter.kt",emu)
activity=emu/"EmulatorActivity.kt"
edit(activity,'override fun onResume() {','private val labMeter by lazy { LabMeter(this) }\n    override fun onResume() {')
edit(activity,'if (::glView.isInitialized) glView.onResume()', 'if (::glView.isInitialized) glView.onResume()\n        if (::glView.isInitialized && !MultiplayerSession.active) labMeter.attach()')
edit(activity,'override fun onPause() {','override fun onPause() {\n        labMeter.detach()')
shutil.copy(here/"counter.h","core/src/debug/")
edit("core/src/debug/control.c","void nds_control_frame_boundary(void)\n{",'#include "counter.h"\nvoid nds_control_frame_boundary(void)\n{\n    lab_tick();')
