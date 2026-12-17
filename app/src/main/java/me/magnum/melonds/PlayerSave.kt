package me.magnum.melonds

import java.io.File
import java.io.FileOutputStream
import java.io.InputStream

internal class PlayerSave(val file: File, val code: Int, val size: Int) {
    fun backups(): List<File> = file.parentFile?.listFiles()?.filter {
        it.name.startsWith(file.name + "-") && it.extension == "bak" &&
            it.length() == size.toLong() && size > 0
    }?.sortedByDescending { it.lastModified() }.orEmpty()

    fun read(input: InputStream): ByteArray {
        require(size in 512..67108864)
        val bytes = ByteArray(size)
        var offset = 0
        while (offset < size) {
            val count = input.read(bytes, offset, size - offset)
            require(count > 0)
            offset += count
        }
        require(input.read() == -1)
        require(bytes.any { it != 0.toByte() } && bytes.any { it != (-1).toByte() })
        return bytes
    }

    private fun replace(destination: File, data: ByteArray) {
        val temp = File.createTempFile("sram-", ".tmp", file.parentFile)
        try {
            FileOutputStream(temp).use { it.write(data); it.fd.sync() }
            check(temp.renameTo(destination))
        } finally {
            temp.delete()
        }
    }

    // The original remains available until the replacement is durable.
    fun install(bytes: ByteArray?, confirmed: Boolean, boot: () -> Boolean): Boolean {
        if (bytes == null) {
            require(file.isFile && file.length() > 0 && (size == 0 || file.length() == size.toLong()))
            return boot()
        }
        require(bytes.isEmpty() || (size > 0 && bytes.size == size))
        val old = if (file.length() > 0) {
            check(confirmed && file.length() <= 67108864)
            file.readBytes().also {
                val backup = File.createTempFile(file.name + "-", ".bak", file.parentFile)
                replace(backup, it)
            }
        } else null
        replace(file, bytes)
        var success = false
        try {
            success = boot()
            return success
        } finally {
            if (!success) replace(file, old ?: ByteArray(0))
        }
    }
}

internal fun acceptsSave(name: String): Boolean =
    name.endsWith(".sav", true) || name.endsWith(".srm", true)

internal fun matchingSave(expected: String, names: List<String>): String? {
    val exact = names.filter { it == expected }
    val matches = exact.ifEmpty { names.filter { it.equals(expected, true) } }
    if (matches.size > 1) throw me.magnum.melonds.impl.emulator.SramLoadException("Vários saves com o mesmo nome. Selecione o arquivo nos detalhes do jogo.")
    return matches.singleOrNull()
}

// A path change is not proof of ROM identity. Only offer candidates for explicit copying.
internal fun otherPlayerCopies(current: File, size: Int): List<File> {
    require(size in 512..67108864)
    val key = Regex("[a-f0-9]{64}")
    return current.parentFile?.listFiles().orEmpty().asSequence()
        .filter { it != current && it.isDirectory && key.matches(it.name) }
        .flatMap { it.listFiles().orEmpty().asSequence() }
        .filter { it.isFile && it.extension == "sav" && it.length() == size.toLong() }
        .sortedByDescending { it.lastModified() }.toList()
}
