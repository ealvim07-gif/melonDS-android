// SPDX-License-Identifier: GPL-3.0-or-later
package com.seedlessds.app.emu

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

@Composable
internal fun LabWheel(hidden:Boolean, fast:Boolean, select:(Int)->Unit) {
    Dialog(onDismissRequest={select(-1)}, properties=DialogProperties(usePlatformDefaultWidth=false)) {
        BoxWithConstraints(Modifier.fillMaxSize().clickable { select(-1) }, contentAlignment=Alignment.Center) {
            val size=minOf(maxWidth,maxHeight,360.dp)*0.97f
            val keys=listOf("Salvar","Carregar","Telas",if(hidden) "Exibir" else "Ocultar",
                "Menu","Sopro",if(fast) "Normal" else "Acelerar","Ajustes")
            Box(Modifier.size(size).background(Color(0xEA102331),CircleShape),contentAlignment=Alignment.Center) {
                for(i in 0..8) {
                    val a=i*0.7853981634
                    val r=if(i==8) 0.dp else size*0.365f
                    Box(Modifier.offset(x=r*kotlin.math.sin(a).toFloat(),y=r*(-kotlin.math.cos(a)).toFloat())
                        .size(size*0.25f).clip(CircleShape)
                        .background(if(i==8) Color(0xFF05665B) else Color(0xFF284658))
                        .clickable { select(if(i==8) -1 else i) },contentAlignment=Alignment.Center) {
                        Text(keys.getOrNull(i) ?: "Voltar",color=Color.White,fontSize=12.sp,
                            textAlign=TextAlign.Center,maxLines=2)
                    }
                }
            }
        }
    }
}
