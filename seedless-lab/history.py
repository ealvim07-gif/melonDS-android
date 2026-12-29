# SPDX-License-Identifier: GPL-3.0-or-later
for f in ["History.kt","SaveVault.kt"]:
    shutil.copy(here/f,emu)
shutil.copy(here/"HistoryTest.kt",tests)
edit(player,'    private val folder = File(File(File(activity.noBackupFilesDir','    internal val folder = File(File(File(activity.noBackupFilesDir')
edit(activity,'    private var libraryUri: Uri? = null','''    private var libraryUri: Uri? = null
    private var saveWatch: SaveWatch?=null''')
edit(activity,'        startEmulation(bootSlot, if (observeRom) raGeneration else 0L)','''        if(!firmwareBoot && !RuntimeControl.active && frontendProfile==null) {
            libraryUri?.let { uri ->
                if(SettingsRepo.global.saveLocation==SaveLocation.APP_STORAGE && SettingsRepo.current.rawSavFormat &&
                    android.provider.DocumentsContract.isTreeUri(uri)) {
                    saveWatch=SaveWatch(applicationContext,uri,phantom?.folder,phantom?.primary==false)
                } else SaveVault.warn(this)
            }
        }
        startEmulation(bootSlot, if (observeRom) raGeneration else 0L)''')
edit(activity,'        val wasForeground = appForeground','        saveWatch?.pause()\n        val wasForeground = appForeground')
edit(activity,'                emuThread?.join()','''                emuThread?.join()
                runCatching { saveWatch?.finish() }.onFailure { SaveVault.warn(this) }
                saveWatch=null''')
edit(saves,'                            DualSaves.verify(target,before,peer,publishing.exists(),keep,original.length())','''                            DualSaves.verify(target,before,peer,publishing.exists(),keep,original.length())
                            val game=Uri.parse(File(dir,"rom").readText())
                            if(keep && !publishing.exists()){
                                SaveVault.archive(context,game,false,original)
                                SaveVault.archive(context,game,true,before)
                            }''')
edit(saves,'                            DualSaves.publish(target,before,peer,keep) { dst,src -> write(Uri.fromFile(dst),src) }','''                            DualSaves.publish(target,before,peer,keep) { dst,src -> write(Uri.fromFile(dst),src) }
                            SaveVault.archive(context,game,false,selected)
                            SaveVault.archive(context,game,true,target)''')
