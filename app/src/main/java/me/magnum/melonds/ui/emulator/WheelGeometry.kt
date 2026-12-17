package me.magnum.melonds.ui.emulator

import kotlin.math.*

internal fun sector(x: Float, y: Float, size: Float): Int {
    val distance = hypot(x,y)
    if (distance <= size*.17f) return 8
    if (distance < size*.2f || distance > size*.5f) return -1
    return ((atan2(x.toDouble(),-y.toDouble())*4/PI).roundToInt()+8)%8
}
