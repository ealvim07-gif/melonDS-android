// SPDX-License-Identifier: GPL-3.0-or-later
package com.seedlessds.app.emu
import java.net.InetSocketAddress
import java.net.Socket

internal object LabNetwork {
    // Probe only the known local WFC Reborn dashboard. Never submit a save or follow redirects.
    fun available(port:Int=18080):Boolean = runCatching {
        Socket().use { socket ->
            socket.connect(InetSocketAddress("127.0.0.1",port),400)
            socket.soTimeout=600
            socket.getOutputStream().write("GET /dashboard/profile HTTP/1.0\r\nHost: 127.0.0.1:18080\r\nConnection: close\r\n\r\n".toByteArray())
            val input=socket.getInputStream().buffered()
            val deadline=System.nanoTime()+800000000L
            val line=StringBuilder()
            var status=false
            var island=false
            var first=true
            repeat(8192){
                if(System.nanoTime()>deadline)return false
                val b=input.read()
                if(b<0)return false
                if(b==10){
                    val s=line.toString().trim()
                    if(s.isEmpty())return status && island
                    if(first){
                        status=s.startsWith("HTTP/") && s.split(" ").getOrNull(1)=="401"
                        first=false
                    }else if(s.startsWith("X-Island:",true) && s.substringAfter(':').isNotBlank()) island=true
                    line.clear()
                }else line.append(b.toChar())
            }
            false
        }
    }.getOrDefault(false)
    suspend fun <T:Any> resolveRoute(query:suspend ()->T?):T? {
        repeat(5){ index ->
            query()?.let{return it}
            if(index<4)kotlinx.coroutines.delay(200)
        }
        return null
    }
}
