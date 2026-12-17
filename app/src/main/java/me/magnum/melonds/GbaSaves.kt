package me.magnum.melonds

import android.content.Context
import android.net.Uri
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import java.util.UUID

internal fun gbaSaveSizeAllowed(code: String, size: Int): Boolean {
    val flash = size == 131072 || size == 131088
    if (code.take(3) in setOf("AXV","AXP","BPE","BPR","BPG")) return flash
    return flash || size in setOf(512, 8192, 32768, 65536)
}

internal class GbaSaves(context: Context, ds: Uri, gba: Uri) {
    private val key = MessageDigest.getInstance("SHA-256").digest("$ds\u0000$gba".toByteArray())
        .joinToString("") { "%02x".format(it) }
    private val folder = File(context.filesDir, "slot2/$key")
    fun copies() = folder.listFiles()?.filter { it.extension == "sav" && it.length() in 512L..131088L }
        ?.sortedByDescending { it.lastModified() }.orEmpty()

    fun importCopy(code: String, input: InputStream): Uri {
        val buffer = ByteArray(131089)
        var n = 0
        while (n < buffer.size) {
            val read = input.read(buffer, n, buffer.size - n)
            if (read < 0) break
            require(read > 0)
            n += read
        }
        require(gbaSaveSizeAllowed(code, n))
        check(folder.isDirectory || folder.mkdirs())
        val file = File(folder, "${UUID.randomUUID()}.sav")
        val save = PlayerSave(file, 0, n)
        save.install(save.read(buffer.inputStream(0, n)), false) { true }
        return Uri.fromFile(file)
    }

    fun owns(uri: Uri) = uri.scheme == "file" && uri.path?.let {
        val file = File(it)
        file.parentFile == folder && file.name.endsWith(".sav") && file.canonicalFile == file
    } == true
}
