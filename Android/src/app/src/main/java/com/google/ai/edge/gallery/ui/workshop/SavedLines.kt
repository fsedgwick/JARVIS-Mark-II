package com.google.ai.edge.gallery.ui.workshop

import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.serialization.Serializable
import kotlin.math.abs

internal val lineRevision = mutableIntStateOf(0)

@Serializable
internal data class LineGroup(val name: String, val plane: String, val lines: List<DimensionLine>)

@Serializable
internal data class DimensionLine(val start: Vertex, val end: Vertex, val part: String? = null,
    val metric: Metric? = null, val ink: LineInk = LineInk.Gold, val bold: Boolean = false)

internal typealias Segment = Pair<Offset,Offset>

// Place projected measurements in the selected part's centre plane.
internal fun worldPoint(plane: String, p: Offset, depth: Float): Vertex = when(plane) {
    "Top" -> Vertex(p.x,depth,p.y)
    "Side" -> Vertex(-depth,-p.y,p.x)
    else -> Vertex(p.x,-p.y,depth)
}

internal class MeasurePlane(private val plane: String, private val faces: List<Face>) {
    private val points = faces.flatMap { it.vertices }
    private val offset = Offset(points.minOf { it.x },points.minOf { it.y })
    private val depth = (points.minOf { it.z } + points.maxOf { it.z })/2
    private val byPart = faces.groupBy { it.index }
    private val projection = BenchView(if(plane=="Side") 90f else 0f,if(plane=="Top") 90f else 0f)

    private val edges = byPart.keys.map { local(bounds(it,"")) }

    // Re-evaluate from the raw pointer each frame so a drag can leave a snapped edge.
    fun snap(raw: Offset, tolerance: Float, start: Offset?=null): Offset {
        var x=raw.x
        var y=raw.y
        var dx=tolerance
        var dy=tolerance
        for((a,b) in edges) {
            if(raw.y in (a.y-tolerance)..(b.y+tolerance)) {
                val edge=if(raw.x<(a.x+b.x)/2) a.x else b.x
                if(abs(edge-raw.x)<=dx) { x=edge; dx=abs(edge-raw.x) }
            }
            if(raw.x in (a.x-tolerance)..(b.x+tolerance)) {
                val edge=if(raw.y<(a.y+b.y)/2) a.y else b.y
                if(abs(edge-raw.y)<=dy) { y=edge; dy=abs(edge-raw.y) }
            }
        }
        if(start!=null) {
            if(abs(raw.x-start.x)<dx) x=start.x
            if(abs(raw.y-start.y)<dy) y=start.y
        }
        return Offset(x,y)
    }

    fun reposition(line: DimensionLine, segment: Segment): DimensionLine {
        fun move(v: Vertex,p: Offset)=worldPoint(plane,p+offset,when(plane) {
            "Top" -> v.y
            "Side" -> -v.x
            else -> v.z
        })
        return line.copy(start=move(line.start,segment.first),end=move(line.end,segment.second))
    }

    fun hit(local: Offset): Int? {
        val p=local+offset
        return faces.lastOrNull { it.contains(p.x,p.y) }?.index
    }

    fun manual(segment: Segment) = DimensionLine(worldPoint(plane,segment.first+offset,depth),
        worldPoint(plane,segment.second+offset,depth))

    fun bounds(index: Int, name: String): DimensionLine {
        val vertices=byPart.getValue(index).flatMap { it.vertices }
        val d=(vertices.minOf { it.z } + vertices.maxOf { it.z })/2
        val a=Offset(vertices.minOf { it.x },vertices.minOf { it.y })
        val b=Offset(vertices.maxOf { it.x },vertices.maxOf { it.y })
        return DimensionLine(worldPoint(plane,a,d),worldPoint(plane,b,d),name)
    }

    fun local(line: DimensionLine): Segment {
        fun point(v: Vertex)=projection.project(v.x,v.y,v.z)-offset
        return point(line.start) to point(line.end)
    }
}

internal fun ProjectLibrary.appendLines(key: String, model: Project, group: LineGroup): Project {
    val latest=read().getValue(key)
    check(latest.copy(measurements=model.measurements)==model)
    require(group.name.isNotBlank() && group.lines.isNotEmpty())
    require(latest.measurements.none { it.name.equals(group.name,true) })
    val updated=latest.copy(measurements=latest.measurements+group)
    return save(key,updated,replace=true).getValue(key)
}

internal fun DrawScope.drawSavedLines(groups: List<LineGroup>, view: BenchView, scale: Float) {

    val paint=android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        textSize=12.sp.toPx()
        color=android.graphics.Color.WHITE
        textAlign=android.graphics.Paint.Align.CENTER
        setShadowLayer(4f,0f,0f,android.graphics.Color.BLACK)
    }
    fun pixel(v: Vertex)=center+view.project(v.x,v.y,v.z)*scale
    for(group in groups) for(line in group.lines) {
        val gold=line.ink.tint
        val thickness=(if(line.bold) 4.dp else 2.dp).toPx()
        val metric=line.metric ?: Metric.MM
        val a=line.start
        val b=line.end
        val corner=if(group.plane=="Side") a.copy(z=b.z) else a.copy(x=b.x)
        val start=pixel(a)
        val end=pixel(b)
        val elbow=pixel(corner)
        drawLine(gold,start,elbow,thickness)
        drawLine(gold,elbow,end,thickness)
        drawLine(Color.White,start,end,1.dp.toPx())
        drawCircle(gold,4.dp.toPx(),start)
        drawCircle(gold,4.dp.toPx(),end)
        val w=abs(if(group.plane=="Side") b.z-a.z else b.x-a.x)
        val h=abs(if(group.plane=="Top") b.z-a.z else b.y-a.y)
        val label=group.name+"  "+metric.display(w*MM)+" × "+metric.display(h*MM)
        drawContext.canvas.nativeCanvas.drawText(label,(start.x+end.x)/2,(start.y+end.y)/2-6.dp.toPx(),paint)
    }
}
