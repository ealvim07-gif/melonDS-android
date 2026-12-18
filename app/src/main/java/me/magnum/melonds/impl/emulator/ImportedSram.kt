package me.magnum.melonds.impl.emulator

import android.content.Context
import android.net.Uri
import me.magnum.melonds.PlayerSave
import me.magnum.melonds.SecondaryMelonEmulator
import java.io.DataInputStream
import java.io.File
import java.security.MessageDigest
import java.util.UUID

// Each import has its own writable file. Never hand the source document to the core.
internal class ImportedSram(private val context: Context, private val rom: Uri) {
    private val key = MessageDigest.getInstance("SHA-256").digest(rom.toString().toByteArray())
        .joinToString("") { "%02x".format(it) }
    private val directory = File(context.filesDir, "player1/$key")
    private val prefs = context.getSharedPreferences("imported_sram", Context.MODE_PRIVATE)

    fun active(): File? {
        val name = prefs.getString(key, null) ?: return null
        return File(directory, name).takeIf { it.isFile && it.length() > 0 }
            ?: throw SramLoadException("Cópia indisponível. Revise o save nos detalhes do jogo.")
    }

    fun copies() = directory.listFiles()?.filter { it.extension == "sav" && it.length() > 0 }
        ?.sortedByDescending { it.lastModified() }.orEmpty()

    fun select(file: File?) {
        require(file == null || (file.parentFile == directory && file.length() > 0))
        check(prefs.edit().putString(key, file?.name).commit())
    }

    private fun identify(): Pair<Int, Int> {
        val resolver = context.contentResolver
        val code = DataInputStream(requireNotNull(resolver.openInputStream(rom))).use {
            it.readFully(ByteArray(12))
            Integer.reverseBytes(it.readInt())
        }
        val size = SecondaryMelonEmulator.saveSize(code)
        require(size > 0) { "Não foi possível confirmar o tamanho. Use uma ROM .nds descompactada e reconhecida." }
        return code to size
    }

    fun previousCopies() = me.magnum.melonds.otherPlayerCopies(directory, identify().second)
    fun activateVisit(bytes: ByteArray, stillCurrent: () -> Boolean) {
        val (code, size) = identify()
        require(size == 524288 && bytes.size == size)
        check(directory.isDirectory || directory.mkdirs())
        val save = PlayerSave(File(directory, "${UUID.randomUUID()}.sav"), code, size)
        check(save.install(bytes, false) { save.file.readBytes().contentEquals(bytes) })
        if (!stillCurrent()) {
            save.file.delete()
            throw IllegalArgumentException("O jogo ou save mudou durante a entrega.")
        }
        select(save.file)
    }


    fun importCopy(source: Uri, name: String) {
        val resolver = context.contentResolver
        val (code, size) = identify()
        check(directory.isDirectory || directory.mkdirs())
        val save = PlayerSave(File(directory, "${UUID.randomUUID()}.sav"), code, size)
        val data = me.magnum.melonds.VerifiedBackup.open(context, source, name, "Player1.sav", size).use {
            try { save.read(it) } catch (_: IllegalArgumentException) {
                throw IllegalArgumentException("Save vazio ou incompatível. Esperados $size bytes.")
            }
        }
        save.install(data, false) { true }
        select(save.file)
    }
}
