// SPDX-License-Identifier: GPL-3.0-or-later
package com.seedlessds.app.emu

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import android.provider.DocumentsContract as DC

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
    @Synchronized fun auto(ctx:Context,rom:Uri,peer:Boolean=false):Boolean {
        if(SettingsRepo.global.saveLocation!=SaveLocation.APP_STORAGE || !DC.isTreeUri(rom)) return false
        val save=slot(ctx,rom,peer)
        if(save.exists()){
            if(save.isFile && save.length()>0L) {
                try { SaveVault.archive(ctx,rom,peer,save) } catch(_:Exception){SaveVault.warn(ctx)}
            }
            return false
        }
        if(SaveVault.recover(ctx,rom,peer,save)){
            if(!peer) useRaw(ctx,save)
            return false
        }
        val title=save.nameWithoutExtension + (if(peer) ".p2" else "")
        val id=DC.getDocumentId(rom)
        val root=DC.getTreeDocumentId(rom)
        val parent=if(rom.authority=="com.android.externalstorage.documents" && '/' in id) id.substringBeforeLast('/') else root
        val found=linkedSetOf<Uri>()
        val folders=linkedSetOf<String>()
        fun scan(folder:String,recursive:Boolean){
            val cols=arrayOf(DC.Document.COLUMN_DOCUMENT_ID,DC.Document.COLUMN_DISPLAY_NAME,DC.Document.COLUMN_MIME_TYPE)
            ctx.contentResolver.query(DC.buildChildDocumentsUriUsingTree(rom,folder),cols,null,null,null)?.use { cursor ->
                while(cursor.moveToNext()){
                    val name=cursor.getString(1)?:continue
                    val child=cursor.getString(0)?:continue
                    if(cursor.getString(2)==DC.Document.MIME_TYPE_DIR){
                        if(recursive && name.lowercase() in setOf("save","saves","backup","battery"))folders.add(child)
                    }else if(LabCopy.matches(title,name)) found.add(DC.buildDocumentUriUsingTree(rom,child))
                }
            }
        }
        scan(parent,true)
        if(root!=parent)scan(root,true)
        folders.forEach{scan(it,false)}
        if(found.size>1)return true
        val source=found.singleOrNull()?:return false
        importCopy(ctx,rom,source,false,peer)
        return false
    }
    internal fun slot(ctx:Context,rom:Uri,peer:Boolean):File {
        val main=file(ctx,rom)
        return if(peer) DualSaves.target(ctx.noBackupFilesDir,Profiles.userSub(ctx),main.name) else main
    }
    @Synchronized fun export(ctx:Context,rom:Uri,target:Uri,peer:Boolean=false){
        val save=slot(ctx,rom,peer)
        require(save.isFile && save.length()>0){"Salve dentro do jogo antes de exportar."}
        require(target.scheme=="content")
        val bytes=save.inputStream().use { input ->
            requireNotNull(ctx.contentResolver.openOutputStream(target,"wt")).use { output -> input.copyTo(output) }
        }
        check(bytes==save.length())
    }
    @Synchronized fun importCopy(ctx:Context,rom:Uri,source:Uri,replace:Boolean=true,peer:Boolean=false):Boolean {
        val ext=display(ctx,source).substringAfterLast('.').lowercase()
        require(source.scheme=="content" && ext in setOf("sav","dsv")){"Escolha .sav ou .dsv da mesma edição."}
        val save=slot(ctx,rom,peer)
        if(save.exists()){
            require(replace) { "Já existe progresso interno." }
            SaveVault.archive(ctx,rom,peer,save)
        }
        val input = ctx.contentResolver.openInputStream(source) ?: error("Não foi possível ler o arquivo.")
        val replaced = input.use { LabCopy.install(it,save,ext=="dsv",replace) }
        if(!peer) useRaw(ctx,save)
        try { SaveVault.archive(ctx,rom,peer,save) } catch(_:Exception){ SaveVault.warn(ctx) }
        return replaced
    }
    internal fun useRaw(ctx:Context,save:File){
        val title=save.nameWithoutExtension
        SettingsRepo.savePerGame(ctx,title,SettingsRepo.perGame(ctx,title).copy(rawSavFormat=true,autoload=false))
    }
}

