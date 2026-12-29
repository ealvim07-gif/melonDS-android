// SPDX-License-Identifier: GPL-3.0-or-later
package com.seedlessds.app.emu

import android.graphics.*
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

internal object ClassicOptions {
    var scale by mutableStateOf(1f)
    var shift by mutableStateOf(0f)
    var opacity by mutableStateOf(-1f)
    fun reload(ctx:android.content.Context){
        val p=ctx.getSharedPreferences("lab6",0)
        scale=floatArrayOf(.87f,1f,1.05f)[p.getInt("size",1)]
        shift=(p.getInt("height",1)-1)*.03f
        opacity=floatArrayOf(.35f,-1f,.8f)[p.getInt("alpha",1)]
    }
}
@Composable
internal fun ClassicPad(view: DsGlView, prefs: DsSettings, hidden: Boolean, mapped: Set<Int>, menu: () -> Unit) {
    val c = EmulatorActivity
    BoxWithConstraints(Modifier.fillMaxSize().navigationBarsPadding()) {
        val width = minOf(maxWidth, maxHeight * .52f)
        val left = (maxWidth-width)/2
        val h = maxHeight
        val opacity = ClassicOptions.opacity.takeIf { it>=0f } ?: prefs.controllerAlpha.coerceIn(0f,1f)
        val scale=ClassicOptions.scale
        val host = LocalView.current
        val open by rememberUpdatedState(menu)
        @Composable fun key(label:String, id:Int, x:Float, y:Float, w:Float, height:Float) {
            if (id >= 0 && id in mapped) return
            val cross = label=="D"
            val menuKey = label=="▲"
            val factor=if(menuKey)1f else if(cross)minOf(1.03f,scale) else scale
            val ww = width*w*factor
            val hh = width*height*factor
            val hit = if (cross || height>.1f) hh else maxOf(hh,minOf(44.dp,width*.13f))
            val baseY=h*(y+ClassicOptions.shift)
            val cy = when {
                menuKey -> h-hit/2-3.dp
                cross -> minOf(baseY,h-width*.125f-6.dp-hit/2)
                else -> baseY
            }
            val down = remember { mutableIntStateOf(0) }
            val blocked = if (cross) mapped.filter { it in 0..3 }.fold(0){ m,k -> m or (1 shl k) } else 0
            if (blocked==15) return
            val a = if(menuKey) .56f else opacity
            Box(Modifier.offset(left+width*x.coerceIn(w*factor/2,1f-w*factor/2)-ww/2,cy-hit/2).size(ww,hit)
                .semantics { contentDescription=when(label){"D"->"Direcional";"▲"->"Menu";else->label} }
                .pointerInput(view,id,blocked,prefs.noDiagonals,prefs.hapticFeedback){
                    fun update(next:Int) {
                        val prev=down.intValue
                        if(prev==next) return
                        down.intValue=next
                        if(cross) {
                            for(k in 0..3) if(((prev xor next) and (1 shl k))!=0)
                                view.setButton(k,(next and (1 shl k))!=0)
                        } else if(!menuKey) view.setButton(id,next!=0)
                        if(prev==0 && next!=0 && prefs.hapticFeedback)
                            host.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
                    }
                    try {
                        awaitPointerEventScope {
                            while(true){
                                val ev=awaitPointerEvent()
                                var next=0
                                for(ch in ev.changes) {
                                    val p=ch.position
                                    val inside=p.x>=0 && p.y>=0 && p.x<size.width && p.y<size.height
                                    if(ch.pressed && inside) next=next or if(cross) dpadMask(p,size,prefs.noDiagonals) else 1
                                    if(menuKey && !ch.pressed && ch.previousPressed && inside && down.intValue!=0) open()
                                    ch.consume()
                                }
                                update(next and blocked.inv())
                            }
                        }
                    } finally { update(0) }
                }.drawWithCache {
                    val b=size.width
                    val t=minOf(size.height,hh.toPx())
                    val top=(size.height-t)*.5f
                    val path=Path()
                    val line=Path()
                    if(cross){
                        val u=b/3f
                        path.moveTo(u,0f)
                        path.lineTo(2*u,0f);path.lineTo(2*u,u);path.lineTo(b,u)
                        path.lineTo(b,2*u);path.lineTo(2*u,2*u);path.lineTo(2*u,b)
                        path.lineTo(u,b);path.lineTo(u,2*u);path.lineTo(0f,2*u)
                        path.lineTo(0f,u);path.lineTo(u,u);path.close()
                        for(i in 0..3){
                            line.moveTo(b*.5f,b*.1f);line.lineTo(b*.5f,b*.29f)
                            line.transform(Matrix().apply {setRotate(90f,b/2,b/2)})
                        }
                    } else if(b<=t*1.05f) {
                        path.addCircle(b/2,t/2,minOf(b,t)*.49f,Path.Direction.CW)
                        if(menuKey){
                            line.moveTo(.33f*b,.58f*t);line.lineTo(.5f*b,.37f*t)
                            line.lineTo(.67f*b,.58f*t);line.close()
                        }
                    } else {
                        val outer=t*.47f
                        val l=if(label=="L")outer else t*.23f
                        val r=if(label=="R")outer else t*.23f
                        path.addRoundRect(RectF(1f,1f,b-1,t-1),floatArrayOf(l,l,r,r,r,r,l,l),Path.Direction.CW)
                    }
                    val body=Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        if(cross) pathEffect=CornerPathEffect(b*.055f)
                        shader=LinearGradient(0f,0f,0f,t,intArrayOf(0xffacadb0.toInt(),0xffeeeeef.toInt(),0xffdfdfe1.toInt(),0xffd4d4d6.toInt(),0xff838488.toInt()),floatArrayOf(0f,.05f,.16f,.91f,1f),Shader.TileMode.CLAMP)
                    }
                    val rim=Paint(body).apply {
                        shader=null;style=Paint.Style.STROKE;strokeWidth=t*(if(cross).024f else .045f)
                        color=0x44000000
                    }
                    val ink=Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        textAlign=Paint.Align.CENTER;typeface=Typeface.DEFAULT_BOLD
                        textSize=t*(if(label.length>1).62f else if(b>t*2).75f else .49f)
                        textScaleX=if(label.length>1)1.03f else 1.12f
                        color=0xff191a1c.toInt()
                        if(cross||menuKey){style=Paint.Style.STROKE;strokeWidth=b*(if(cross).02f else .042f);strokeJoin=Paint.Join.ROUND}
                    }
                    val baseline=t/2-(ink.ascent()+ink.descent())/2
                    onDrawBehind {
                        val canvas=drawContext.canvas.nativeCanvas
                        canvas.save()
                        canvas.translate(0f,top)
                        val pressed=down.intValue!=0
                        body.alpha=(255*a*(if(pressed)1f else .78f)).toInt()
                        ink.alpha=(a*185).toInt()
                        rim.alpha=(a*95).toInt()
                        canvas.drawPath(path,body);canvas.drawPath(path,rim)
                        if(cross||menuKey) canvas.drawPath(line,ink)
                        else canvas.drawText(label,b/2,baseline,ink)
                        canvas.restore()
                    }
                })
        }
        if(!hidden) {
            key("L",c.L,.15f,.52f,.25f,.08f)
            key("R",c.R,.85f,.52f,.25f,.08f)
            if(prefs.showStartSelect){
                key("START",c.START,.41f,.504f,.15f,.038f)
                key("SELECT",c.SELECT,.59f,.504f,.15f,.038f)
            }
            key("D",-1,.237f,.796f,.458f,.458f)
            val gap=width.value/h.value*.142f*scale
            key("X",c.X,.741f,.822f-gap,.14f,.14f)
            key("Y",c.Y,.741f-.142f*scale,.822f,.14f,.14f)
            key("A",c.A,.741f+.142f*scale,.822f,.14f,.14f)
            key("B",c.B,.741f,.822f+gap,.14f,.14f)
        }
        key("▲",-2,.5f,1f,.125f,.125f)
    }
}

