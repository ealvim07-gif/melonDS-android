package me.magnum.melonds.ui.emulator

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.Gravity
import android.view.MotionEvent
import android.widget.FrameLayout
import android.widget.TextView
import kotlin.math.*

/** Eight focusable shortcuts and a central resume key. Index zero is north. */
internal class ControlWheel(context: Context, labels: List<String>, icons: IntArray, private val select: (Int) -> Unit) : FrameLayout(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ring = RectF()
    private var pressedSector = -1

    init {
        setWillNotDraw(false)
        labels.forEachIndexed { i, label ->
            addView(TextView(context).apply {
                text = label
                if (i < icons.size) {
                    val icon = context.getDrawable(icons[i])?.mutate()
                    icon?.setTint(0xff152c38.toInt())
                    setCompoundDrawables(null,icon,null,null)
                }
                gravity = Gravity.CENTER
                setTextColor(0xff122632.toInt())
                typeface = android.graphics.Typeface.DEFAULT_BOLD
                isFocusable = true
                setOnClickListener { select(i) }
            })
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val size = min(MeasureSpec.getSize(widthMeasureSpec),MeasureSpec.getSize(heightMeasureSpec))
        setMeasuredDimension(size,size)
        for (i in 0..8) {
            val spec = MeasureSpec.makeMeasureSpec((size*.245f).toInt(),MeasureSpec.EXACTLY)
            val label = getChildAt(i) as TextView
            label.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, size * if (i == 8) .082f else .036f)
            label.compoundDrawables[1]?.let { icon ->
                val side = (size*.084f).toInt()
                if (icon.bounds.width() != side) {
                    icon.setBounds(0,0,side,side)
                    label.setCompoundDrawables(null,icon,null,null)
                    label.compoundDrawablePadding = size/120
                }
            }
            label.measure(spec,spec)
        }
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        for (i in 0..8) {
            val child = getChildAt(i)
            val r = if (i == 8) 0.0 else width*.348
            val angle = i*PI/4
            val x = (width/2 + sin(angle)*r).roundToInt()-child.measuredWidth/2
            val y = (height/2 - cos(angle)*r).roundToInt()-child.measuredHeight/2
            child.layout(x,y,x+child.measuredWidth,y+child.measuredHeight)
        }
    }

    override fun onDraw(canvas: Canvas) {
        val mid = width/2f
        val r = width*.348f
        ring.set(mid-r,mid-r,mid+r,mid+r)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = width*.282f
        for (i in 0..7) {
            paint.color = if (pressedSector == i || getChildAt(i).hasFocus()) 0xff65e0dc.toInt()
                else if (i%2==0) 0xffedf2f4.toInt() else 0xffccd8df.toInt()
            canvas.drawArc(ring,i*45f-111.5f,43f,false,paint)
        }
        paint.style = Paint.Style.FILL
        paint.color = if (pressedSector==8) 0xff62e4ff.toInt() else 0xffa5e4ed.toInt()
        canvas.drawCircle(mid,mid,width*.166f,paint)
    }

    // Delegate taps to the actual child for accessibility and click feedback.
    override fun onInterceptTouchEvent(ev: MotionEvent) = true
    override fun onTouchEvent(event: MotionEvent): Boolean {
        val hit = sector(event.x-width/2f,event.y-height/2f,width.toFloat())
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> pressedSector = hit
            MotionEvent.ACTION_UP -> {
                if (hit >= 0 && hit == pressedSector) getChildAt(hit).performClick()
                pressedSector = -1
            }
            MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_DOWN -> pressedSector = -1
        }
        invalidate()
        return true
    }
}
