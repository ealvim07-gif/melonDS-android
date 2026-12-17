package me.magnum.melonds.ui.common.componentbuilders

import android.content.Context
import android.graphics.*
import android.view.View
import me.magnum.melonds.domain.model.Input
import me.magnum.melonds.domain.model.layout.LayoutComponent as Key
import kotlin.math.min

/** Drawn in the input view itself so the editor, touch bounds and opacity agree. */
class GlassPad(context: Context, private val key: Key) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        strokeCap = Paint.Cap.ROUND
    }
    private val face = LinearGradient(0f, -1f, 0f, 1f, 0xfff9fbff.toInt(), 0xff939ca7.toInt(), Shader.TileMode.CLAMP)
    private val glow = LinearGradient(0f, -1f, 0f, 1f, 0xffbaffff.toInt(), 0xff58ceeb.toInt(), Shader.TileMode.CLAMP)
    private val cross = Path().apply {
        moveTo(-.33f,-.98f); lineTo(.33f,-.98f); lineTo(.33f,-.33f)
        lineTo(.98f,-.33f); lineTo(.98f,.33f); lineTo(.33f,.33f)
        lineTo(.33f,.98f); lineTo(-.33f,.98f); lineTo(-.33f,.33f)
        lineTo(-.98f,.33f); lineTo(-.98f,-.33f); lineTo(-.33f,-.33f); close()
    }
    private val rounding = CornerPathEffect(.095f)
    private var held = 0L
    private fun down(input: Input) = held and (1L shl input.ordinal) != 0L
    fun highlight(keys: List<Input>) {
        var bits = 0L
        for (i in keys.indices) bits = bits or (1L shl keys[i].ordinal)
        if (bits != held) { held = bits; invalidate() }
    }
    private fun fill(active: Boolean) {
        paint.style = Paint.Style.FILL
        paint.shader = if (active) glow else face
    }
    private fun ink(width: Float = 0f) {
        paint.shader = null
        paint.color = 0xff17222e.toInt()
        paint.style = if (width > 0) Paint.Style.STROKE else Paint.Style.FILL
        paint.strokeWidth = width
    }
    private fun Canvas.cap(x: Float, y: Float, input: Input) {
        save()
        translate(x,y)
        val r = if (down(input)) .286f else .31f
        scale(r,r)
        fill(down(input)); drawCircle(0f,0f,1f,paint)
        ink(.06f); drawCircle(0f,0f,.97f,paint)
        ink(); scale(.01f,.01f); paint.textSize = 98f
        drawText(input.name,0f,35.5f,paint)
        restore()
    }
    private fun Canvas.mark(angle: Float, input: Input) {
        save(); rotate(angle)
        ink(.042f)
        if (down(input)) paint.color = 0xff00faff.toInt()
        drawLine(0f,-.79f,0f,-.46f,paint)
        restore()
    }
    override fun onDraw(canvas: Canvas) = with(canvas) {
        save()
        translate(this@GlassPad.width/2f,this@GlassPad.height/2f)
        val size = min(this@GlassPad.width,this@GlassPad.height).coerceAtLeast(1)*.49f
        scale(size,size)
        when (key) {
            Key.DPAD -> {
                paint.pathEffect = rounding
                fill(held != 0L); drawPath(cross,paint)
                ink(.024f); drawPath(cross,paint)
                paint.pathEffect = null
                mark(0f,Input.UP); mark(90f,Input.RIGHT); mark(180f,Input.DOWN); mark(270f,Input.LEFT)
            }
            Key.BUTTONS -> {
                cap(0f,-.67f,Input.X); cap(.67f,0f,Input.A)
                cap(0f,.67f,Input.B); cap(-.67f,0f,Input.Y)
            }
            else -> {
                val wide = key == Key.BUTTON_START || key == Key.BUTTON_SELECT
                val half = this@GlassPad.width*.48f / size
                val h = if (wide) .54f else .76f
                fill(isPressed); drawRoundRect(-half,-h,half,h,h*.56f,h*.56f,paint)
                ink(.042f); drawRoundRect(-half,-h,half,h,h*.56f,h*.56f,paint)
                ink()
                val label = if (key == Key.BUTTON_PAUSE) "▴" else key.name.removePrefix("BUTTON_")
                scale(.01f,.01f)
                paint.textSize = 100f * if (wide) min(.62f,half*.41f) else 1.1f
                drawText(label,0f,paint.textSize*.35f,paint)
            }
        }
        restore()
    }
}
