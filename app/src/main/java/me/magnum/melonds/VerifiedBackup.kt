package me.magnum.melonds

import android.content.ContentResolver
import android.net.Uri
import java.io.OutputStream
import java.security.DigestInputStream
import java.security.DigestOutputStream
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

internal object VerifiedBackup {
    private fun sha() = MessageDigest.getInstance("SHA-256")

    fun encode(output: OutputStream, files: Map<String, ByteArray>, archive: Boolean) {
        require(files.isNotEmpty() && files.keys.all { it in setOf("Player1.sav","Player2.sav","GBA.sav") })
        require(files.values.all { it.size in 1..67108864 })
        if (!archive) {
            output.write(files.values.single())
            return
        }
        ZipOutputStream(output).use { zip ->
            val manifest = StringBuilder("melonDS backup v1\nSHA256 bytes file\n")
            files.forEach { (name, data) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(data)
                zip.closeEntry()
                val hash = sha().digest(data).joinToString("") { "%02x".format(it) }
                manifest.append("$hash ${data.size} $name\n")
            }
            zip.putNextEntry(ZipEntry("manifest.txt"))
            zip.write(manifest.toString().toByteArray())
            zip.closeEntry()
        }
    }

    fun write(resolver: ContentResolver, target: Uri, files: Map<String, ByteArray>, archive: Boolean) {
        val expected = sha()
        DigestOutputStream(checkNotNull(resolver.openOutputStream(target, "wt")), expected).use {
            encode(it, files, archive)
        }
        val actual = sha()
        DigestInputStream(checkNotNull(resolver.openInputStream(target)), actual).use {
            val block = ByteArray(65536)
            var total = 0L
            val limit = files.values.sumOf { data -> data.size.toLong() } + 1048576
            while (true) {
                val n = it.read(block)
                if (n < 0) break
                total += n
                check(n > 0 && total <= limit)
            }
        }
        check(MessageDigest.isEqual(expected.digest(), actual.digest()))
    }
}
