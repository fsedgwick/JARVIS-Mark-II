package com.google.ai.edge.gallery.ui.workshop

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color

internal enum class LineInk(val tint: Color) {
    Gold(Color(0xffffce7a)), Cyan(Color(0xff56edff)), Pink(Color(0xffff85bc)), Green(Color(0xff6bffac))
}

internal data class LineKey(val group: String?, val index: Int)
internal data class BoardLine(val key: LineKey, val data: DimensionLine, val segment: Segment)

internal fun BoardLine.distance(point: Offset): Float {
    val (a,b)=segment
    val c=Offset(b.x,a.y)
    fun distance(start: Offset, end: Offset): Float {
        val v=end-start
        val d=point-start
        val t=((d.x*v.x+d.y*v.y)/v.getDistanceSquared().coerceAtLeast(1e-12f)).coerceIn(0f,1f)
        return (d-v*t).getDistance()
    }
    return minOf(distance(a,b),distance(a,c),distance(c,b))
}

internal fun List<LineGroup>.editLine(key: LineKey, replacement: DimensionLine?) = mapNotNull { group ->
    if(group.name!=key.group) group else {
        val lines=group.lines.toMutableList()
        if(replacement==null) lines.removeAt(key.index) else lines[key.index]=replacement
        if(lines.isEmpty()) null else group.copy(lines=lines)
    }
}

internal fun ProjectLibrary.updateLines(name: String, expected: Project, changes: List<LineGroup>) {
    check(read().getValue(name)==expected)
    save(name,expected.copy(measurements=changes),replace=true)
}
