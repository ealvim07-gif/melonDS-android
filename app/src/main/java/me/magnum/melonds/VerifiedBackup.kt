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

    fun accepts(name: String) = acceptsSave(name) || name.endsWith(".zip", true)

    // Stage only the compressed archive. No entry name becomes a filesystem path.
    fun open(context: android.content.Context, uri: Uri, name: String, target: String, expected: Int): java.io.InputStream {
        require(accepts(name))
        val input = checkNotNull(context.contentResolver.openInputStream(uri))
        if (!name.endsWith(".zip", true)) return input
        return input.use {
            val tmp = java.io.File.createTempFile("restore-", ".zip", context.cacheDir)
            try {
                tmp.outputStream().use { out -> transfer(input, 135266304L, out) }
                restore(tmp, target, expected).inputStream()
            } finally { tmp.delete() }
        }
    }

    private fun transfer(input: java.io.InputStream, limit: Long, output: OutputStream) {
        val block = ByteArray(32768)
        var left = limit
        while (true) {
            val n = input.read(block)
            if (n < 0) break
            require(n > 0 && n <= left)
            output.write(block, 0, n)
            left -= n
        }
    }

    fun restore(file: java.io.File, target: String, expected: Int): ByteArray {
        return java.util.zip.ZipFile(file).use { zip ->
            require(zip.size() in 2..4)
            val names = mutableSetOf<String>()
            val manifest = StringBuilder("melonDS backup v1\nSHA256 bytes file\n")
            var saved: ByteArray? = null
            var declared: String? = null
            val entries = zip.entries()
            while (entries.hasMoreElements()) {
                val entry = entries.nextElement()
                val name = entry.name
                require(names.add(name))
                if (name == "manifest.txt") {
                    val buffer = java.io.ByteArrayOutputStream()
                    zip.getInputStream(entry).use { transfer(it, 1024, buffer) }
                    declared = buffer.toString("UTF-8")
                    continue
                }
                require(name in setOf("Player1.sav","Player2.sav","GBA.sav"))
                val limit = if (name == "GBA.sav") 131088L else 67108864L
                require(entry.size in 1L..limit)
                if (name == target && expected > 0) require(entry.size == expected.toLong())
                val hash = sha()
                val bytes = if (target == name) ByteArray(entry.size.toInt()) else null
                DigestInputStream(zip.getInputStream(entry), hash).use { stream ->
                    if (bytes != null) {
                        java.io.DataInputStream(stream).readFully(bytes)
                        require(stream.read() == -1)
                        saved = bytes
                    } else {
                        var remaining = entry.size
                        val block = ByteArray(32768)
                        while (remaining > 0) {
                            val n = stream.read(block)
                            require(n > 0 && n <= remaining)
                            remaining -= n
                        }
                        require(stream.read() == -1)
                    }
                }
                val digest = hash.digest().joinToString("") { "%02x".format(it) }
                manifest.append("$digest ${entry.size} $name\n")
            }
            require(declared == manifest.toString())
            requireNotNull(saved)
        }
    }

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
