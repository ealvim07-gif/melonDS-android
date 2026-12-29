// SPDX-License-Identifier: GPL-3.0-or-later
package com.seedlessds.app.emu
import java.io.File
import java.io.InputStream

internal object LabCopy {
    fun matches(title:String,name:String):Boolean {
        val stem=name.substringBeforeLast('.', "")
        return name.substringAfterLast('.').lowercase() in setOf("sav","dsv") &&
            (stem.equals(title,true) || stem.equals("$title.nds",true))
    }
    private fun stripFooter(file:File,length:Long):Long {
        val start="|<--Snip above here to create a raw sav by excluding this DeSmuME savedata footer:".toByteArray()
        val end="|-DESMUME SAVE-|".toByteArray()
        val data=length-start.size-24-end.size
        if(data<=0 || data.and(data-1)!=0L) return length
        java.io.RandomAccessFile(file,"rw").use { f ->
            f.seek(data)
            val marker=ByteArray(start.size)
            f.readFully(marker)
            require(start.contentEquals(marker)){"Rodapé DSV inválido."}
            val used=Integer.reverseBytes(f.readInt())
            val padded=Integer.reverseBytes(f.readInt())
            f.skipBytes(12)
            val version=f.readInt()
            val cookie=ByteArray(end.size)
            f.readFully(cookie)
            require(end.contentEquals(cookie) && version==0 && padded.toLong()==data && used>=0 && used<=padded){"DSV incompatível ou incompleto."}
            f.setLength(data)
            f.fd.sync()
        }
        return data
    }
    fun install(input: InputStream, save: File, dsv:Boolean=false, replace:Boolean=true): Boolean {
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
                    require(size <= 8388608L + (if(dsv) 256 else 0)) { "Save maior que 8 MiB." }
                    if (!nonBlank) for (i in 0 until n) {
                        if (buf[i].toInt()!=0 && buf[i].toInt()!=-1) { nonBlank=true; break }
                    }
                    out.write(buf,0,n)
                }
                out.fd.sync()
            }
            if(dsv){
                val raw=stripFooter(tmp,size)
                if(raw!=size) {
                    size=raw
                    nonBlank=tmp.inputStream().buffered().use { stream ->
                        var b=stream.read()
                        while(b==0 || b==255) b=stream.read()
                        b>=0
                    }
                }
            }
            require(size in setOf(512L,8192L,32768L,65536L,131072L,262144L,524288L,1048576L,2097152L,4194304L,8388608L) && nonBlank) {
                "Tamanho ou conteúdo inválido. Para Pokémon DS use o .sav bruto de 512 KiB."
            }
            val existed = save.exists()
            require(!existed || replace){"Já existe progresso interno."}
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
