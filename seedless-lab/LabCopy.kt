// SPDX-License-Identifier: GPL-3.0-or-later
package com.seedlessds.app.emu
import java.io.File
import java.io.InputStream

internal object LabCopy {
    fun install(input: InputStream, save: File): Boolean {
        val dir = requireNotNull(save.parentFile)
        check(dir.isDirectory || dir.mkdirs())
        val tmp = File.createTempFile("lab-", ".part",dir)
        try {
            var size = 0L
            var nonBlank = false
            tmp.outputStream().use { out ->
                val buf = ByteArray(16384)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    size += n
                    require(size <= 8388608) { "Save maior que 8 MiB." }
                    if (!nonBlank) for (i in 0 until n) {
                        if (buf[i].toInt()!=0 && buf[i].toInt()!=-1) { nonBlank=true; break }
                    }
                    out.write(buf,0,n)
                }
                out.fd.sync()
            }
            require(size in setOf(512L,8192L,32768L,65536L,131072L,262144L,524288L,1048576L,2097152L,4194304L,8388608L) && nonBlank) {
                "Tamanho ou conteúdo inválido. Para Pokémon DS use o .sav bruto de 512 KiB."
            }
            val existed = save.exists()
            if (existed) {
                val backup = File.createTempFile("anterior-", ".bak",dir)
                save.inputStream().use { original ->
                    backup.outputStream().use { out -> original.copyTo(out); out.fd.sync() }
                }
                check(backup.length()==save.length())
            }
            check(tmp.renameTo(save)) { "Falha ao instalar a cópia do save." }
            return existed
        } finally { tmp.delete() }
    }
}
