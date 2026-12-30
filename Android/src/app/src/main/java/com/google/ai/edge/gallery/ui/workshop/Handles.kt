package com.google.ai.edge.gallery.ui.workshop

import androidx.compose.ui.geometry.Offset
import kotlin.math.atan2

internal data class Handles(val center: Offset, val corners: List<Offset>, val rotate: Offset) {
    fun hit(at: Offset, radius: Float): Offset? =
        (corners + rotate).minByOrNull { (it-at).getDistanceSquared() }
            ?.takeIf { (it-at).getDistance() <= radius }

    fun transform(part: Part, grip: Offset, delta: Offset): Part {
        val start=grip-center
        val end=start+delta
        if (grip==rotate) {
            val angle=atan2(start.x*end.y-start.y*end.x, start.x*end.x+start.y*end.y)
            return part.copy(rz=part.rz-Math.toDegrees(angle.toDouble()).toFloat())
        }
        val min=.1f/minOf(part.width,part.height,part.depth)
        val max=6f/maxOf(part.width,part.height,part.depth)
        if (min>max) return part
        val factor=((end.x*start.x+end.y*start.y)/start.getDistanceSquared()).coerceIn(min,max)
        return part.copy(width=part.width*factor,height=part.height*factor,depth=part.depth*factor)
    }
}

// Share the actual projected mesh bounds between drawing and hit testing.
internal fun List<Face>.handles(index: Int, origin: Offset, scale: Float, dp: Float): Handles? {
    var left=Float.POSITIVE_INFINITY
    var top=Float.POSITIVE_INFINITY
    var right=Float.NEGATIVE_INFINITY
    var bottom=Float.NEGATIVE_INFINITY
    for (face in this) if(face.index==index) for(v in face.vertices) {
        left=minOf(left,v.x*scale)
        right=maxOf(right,v.x*scale)
        top=minOf(top,v.y*scale)
        bottom=maxOf(bottom,v.y*scale)
    }
    if(!left.isFinite()) return null
    val center=origin+Offset((left+right)/2,(top+bottom)/2)
    val x=maxOf(32*dp,(right-left)/2+9*dp)
    val y=maxOf(32*dp,(bottom-top)/2+9*dp)
    val direction=if (center.y-y<54*dp) 1 else -1
    return Handles(center,listOf(Offset(-x,-y),Offset(x,-y),Offset(x,y),Offset(-x,y)).map { it+center },
        center+Offset(0f,direction*(y+36*dp)))
}
