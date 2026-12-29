// SPDX-License-Identifier: GPL-3.0-or-later
package com.seedlessds.app.emu

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File

internal object LabSave {
    private fun display(ctx: Context, uri: Uri): String =
        ctx.contentResolver.query(uri, null, null, null, null)?.use {
            val i = it.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (i >= 0 && it.moveToFirst()) it.getString(i) else null
        } ?: error("Nome indisponível. Escolha o arquivo pelo app Arquivos.")

    private fun file(ctx:Context,rom:Uri):File {
        require(rom.scheme=="content")
        val title = display(ctx,rom).substringBeforeLast('.')
        require(title.isNotBlank() && title !in setOf(".", "..") && File(title).name == title)
        require(SettingsRepo.global.saveLocation == SaveLocation.APP_STORAGE) {
            "Selecione armazenamento interno do aplicativo nas configurações de saves."
        }
        val profile = Profiles.userSub(ctx)
        val dir = File(File(File(EmuAssets.systemDir(ctx),"user"),profile),"backup")
        require(dir.canonicalPath.startsWith(ctx.filesDir.canonicalPath + File.separator))
        return File(dir,"$title.sav")
    }
    @Synchronized fun export(ctx:Context,rom:Uri,target:Uri){
        val save=file(ctx,rom)
        require(save.isFile && save.length()>0){"Salve dentro do jogo antes de exportar."}
        require(target.scheme=="content")
        val bytes=save.inputStream().use { input ->
            requireNotNull(ctx.contentResolver.openOutputStream(target,"wt")).use { output -> input.copyTo(output) }
        }
        check(bytes==save.length())
    }
    @Synchronized fun importCopy(ctx:Context,rom:Uri,source:Uri):Boolean {
        require(source.scheme=="content" && display(ctx,source).endsWith(".sav",true)){"Escolha o .sav da mesma edição."}
        val save=file(ctx,rom)
        val title=save.nameWithoutExtension
        val input = ctx.contentResolver.openInputStream(source) ?: error("Não foi possível ler o arquivo.")
        val replaced = input.use { LabCopy.install(it,save) }
        SettingsRepo.savePerGame(ctx,title,SettingsRepo.perGame(ctx,title).copy(rawSavFormat=true,autoload=false))
        return replaced
    }
}

