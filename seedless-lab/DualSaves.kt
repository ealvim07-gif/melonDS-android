// SPDX-License-Identifier: GPL-3.0-or-later
package com.seedlessds.app.emu

import java.io.File

internal object DualSaves {
    fun target(root:File, profile:String, name:String):File {
        require(File(name).name==name && name.endsWith(".sav") && name.length>4)
        val base=File(root,"lab-peer").canonicalFile
        val file=File(File(base,profile),name).canonicalFile
        require(file.path.startsWith(base.path+File.separator))
        return file
    }

    fun seed(target:File, original:File, before:File):File {
        require(original.length()>0)
        if(!target.exists()) return original
        require(target.isFile && target.length()==original.length()) { "O tamanho do save P2 é incompatível com P1." }
        return target.copyTo(before).also { check(same(it,target)) }
    }

    private fun same(a:File,b:File) = a.isFile && b.isFile && a.length()==b.length() &&
        a.readBytes().contentEquals(b.readBytes())

    fun verify(target:File, before:File, peer:File, publishing:Boolean, keep:Boolean, length:Long) {
        if(keep) require(peer.isFile && peer.length()==length && length>0) { "Save P2 incompleto. Sessão preservada." }
        check((!before.exists() && !target.exists()) || same(target,before) ||
            (publishing && same(target,peer))) { "O save P2 foi alterado fora da sessão. Arquivos preservados." }
    }

    fun publish(target:File, before:File, peer:File, keep:Boolean, write:(File,File)->Unit) {
        val selected=if(keep) peer else before
        if(!keep && !before.exists()) {
            if(target.exists()) check(same(target,peer) && target.delete())
        } else if(!same(target,selected)) {
            check(target.parentFile!!.isDirectory || target.parentFile!!.mkdirs())
            write(target,selected)
            check(same(target,selected)) { "Falha ao gravar P2. Tente de novo." }
        }
    }
}
