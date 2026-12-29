# SPDX-License-Identifier: GPL-3.0-or-later
shutil.copy(here/"DualSaves.kt",emu)
shutil.copy(here/"DualTest.kt",tests)
saves=emu/"PhantomSaves.kt"
controls=emu/"PhantomControls.kt"
host=emu/"PhantomActivity.kt"
edit(library,'uiContext.getString(R.string.phantom_title)','"Dois jogadores"')
edit(library,'uiContext.getString(R.string.phantom_action_description)','"Mesmo jogo em duas sessões locais. Salve em cada uma antes de sair."')
edit(controls,"import androidx.compose.material3.TextButton","import androidx.compose.material3.FilledTonalButton\nimport androidx.compose.foundation.layout.statusBarsPadding")
s=controls.read_text()
edit(controls,s[s.index('        Box(Modifier.align(Alignment.BottomStart))'):s.index('\n    }\n}',s.index('        Box(Modifier.align(Alignment.BottomStart))'))],'''        FilledTonalButton(onClick = { player.notify(PhantomPlayer.SWITCH) },
            modifier = Modifier.align(Alignment.TopEnd).statusBarsPadding()) {
            Text(if (player.primary) "P1 → P2" else "P2 → P1")
        }''')
edit(host,'.setTitle(R.string.phantom_result_title)','.setTitle("Encerrar a dupla")')
edit(host,'getString(R.string.phantom_result_body)','"Guardar mantém os dois saves separados. Descartar desfaz o progresso desta sessão nos dois jogos."')
edit(host,'setPositiveButton(R.string.phantom_keep)','setPositiveButton("Guardar")')
edit(host,'setNegativeButton(R.string.phantom_discard)','setNegativeButton("Descartar")')
edit(host,'                Toast.makeText(this@PhantomActivity, if (keep) R.string.phantom_kept else R.string.phantom_discarded, Toast.LENGTH_SHORT).show()\n','')
edit(activity,'SettingsRepo.activateFor(this, gameBase)','''SettingsRepo.activateFor(this, gameBase)
        if (phantom != null) {
            SettingsRepo.fastForward=false
            SettingsRepo.runtimeUpdate(SettingsRepo.current.copy(hires3D=false, autoload=false,
                saveLocation=SaveLocation.APP_STORAGE, rawSavFormat=true))
        }''')
edit(saves,'val settings = SettingsRepo.perGame(context, entry.title)','''require(SettingsRepo.global.saveLocation==SaveLocation.APP_STORAGE) { "Use o armazenamento interno do aplicativo para a dupla." }
        check(!LabSave.auto(context,rom)) { "Mais de um save P1. Importe em Jogo e saves." }
        val settings = SettingsRepo.perGame(context, entry.title)
        require(settings.rawSavFormat) { "Importe o .dsv ou .sav em Jogo e saves para usar o formato bruto." }''')
edit(saves,'error(context.getString(R.string.phantom_missing_save))','error("Salve dentro do jogo solo ou importe o save P1 antes de abrir a dupla.")')
edit(saves,'for (side in listOf("primary", "peer")) {','''check(!LabSave.auto(context,rom,peer=true)) { "Mais de um save P2. Importe em Jogo e saves." }
            val target=DualSaves.target(context.noBackupFilesDir,profile,filename)
            val peerSeed=DualSaves.seed(target,original,File(dir,"peerBefore"))
            for (side in listOf("primary", "peer")) {
                val seed=if(side=="primary") original else peerSeed''')
edit(saves,'val privateSave = original.copyTo','val privateSave = seed.copyTo')
edit(saves,'contentEquals(original.inputStream()','contentEquals(seed.inputStream()')
edit(saves,'require(selected.length() > 0)','''require(selected.length() == original.length() && original.length()>0) { "Save P1 incompleto. Sessão preservada." }
                            val filename=File(dir,"filename").readText()
                            val target=DualSaves.target(context.noBackupFilesDir,File(dir,"profile").readText(),filename)
                            val peer=File(dir,"peer/user/backup/"+filename)
                            val before=File(dir,"peerBefore")
                            DualSaves.verify(target,before,peer,publishing.exists(),keep,original.length())''')
edit(saves,'''                        }
                        check(dir.deleteRecursively())''','''                            if(!publishing.exists()) publishing.outputStream().use { it.fd.sync() }
                            DualSaves.publish(target,before,peer,keep) { dst,src -> write(Uri.fromFile(dst),src) }
                        }
                        check(dir.deleteRecursively())''')

edit("core/src/wifi/wifi_session.cpp","    const melonDS::LAN::GroupInterface group{local, owner, interface_index};",'''    // Phantom uses logical addresses .1/.2 for role validation. Both sockets
    // bind only to localhost. ENet assigns an ephemeral port to the guest.
    const bool pair = maximum == 2 && owner == htonl(INADDR_LOOPBACK) &&
        local == (mode == SEEDLESS_MP_HOST ? owner : htonl(0x7f000002u));
    const melonDS::LAN::GroupInterface group{pair ? owner : local, owner, pair ? 0u : interface_index};''')
edit(emu/"PhantomPlayer.kt",'''                val code = SeedlessCore.multiplayerStart(if (primary) 1 else 2, name.toByteArray(),
                    local, address.address, index, identity, 2)
                check(code == 0) { activity.getString(R.string.phantom_link_error, code) }
''','''                val detail = arrayOfNulls<String>(1)
                val code = SeedlessCore.multiplayerStartDiagnostic(if (primary) 1 else 2, name.toByteArray(),
                    local, address.address, index, identity, 2, detail)
                check(code == 0) {
                    val role = if(primary) "P1" else "P2"
                    "Falha na conexão local de $role ($code). " + (detail[0] ?: "Sem diagnóstico nativo.")
                }
''')
