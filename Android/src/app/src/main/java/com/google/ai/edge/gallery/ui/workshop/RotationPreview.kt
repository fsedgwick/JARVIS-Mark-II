package com.google.ai.edge.gallery.ui.workshop

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.withContext
import kotlin.math.sqrt

internal data class Orbit(val yaw: Float = -30f, val pitch: Float = 22f) {
    fun drag(delta: Offset, span: Float): Orbit {
        val degrees = 180f/span.coerceAtLeast(1f)
        return Orbit((yaw+delta.x*degrees)%360f,(pitch-delta.y*degrees)%360f)
    }
}

private data class OrbitFrame(val faces: List<Face>, val camera: BenchView, val pivot: Offset)

@Composable
internal fun RotationPreview(project: Project, groups: List<LineGroup>, unit: Metric, close: ()->Unit) {
    var angle by remember { mutableStateOf(Orbit()) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    val pivot=remember(project) {
        val parts=project.parts
        if(parts.isEmpty()) Vertex(0f,0f,0f) else Vertex(
            (parts.minOf { it.x }+parts.maxOf { it.x })/2,
            (parts.minOf { it.y }+parts.maxOf { it.y })/2,
            (parts.minOf { it.z }+parts.maxOf { it.z })/2)
    }
    val radius=remember(project) {
        fun length(x: Float,y: Float,z: Float)=sqrt(x*x+y*y+z*z)
        project.parts.maxOfOrNull {
            length(it.x-pivot.x,it.y-pivot.y,it.z-pivot.z)+length(it.width,it.height,it.depth)/2
        }?.coerceAtLeast(.001f) ?: 1f
    }
    val labels=remember(groups,unit) { groups.map { group ->
        group.copy(lines=group.lines.map { it.copy(metric=it.metric ?: unit) })
    } }
    var frame by remember { mutableStateOf<OrbitFrame?>(null) }
    LaunchedEffect(project) {
        snapshotFlow { angle }.conflate().collect { pose ->
            frame=withContext(Dispatchers.Default) {
                val camera=BenchView(pose.yaw,pose.pitch)
                OrbitFrame(project.copy(yaw=pose.yaw,pitch=pose.pitch).faces(),camera,
                    camera.project(pivot.x,pivot.y,pivot.z))
            }
        }
    }
    Dialog(close,properties=DialogProperties(usePlatformDefaultWidth=false)) {
        Column(Modifier.fillMaxSize().background(Color(0xff04111e)).safeDrawingPadding().padding(12.dp)) {
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                BoardButton("Back to board",true,close)
                BoardButton("Fit") { angle=Orbit(); pan=Offset.Zero; zoom=1f }
            }
            Canvas(Modifier.weight(1f).fillMaxWidth().clipToBounds().pointerInput(project) {
                awaitEachGesture {
                    awaitFirstDown()
                    do {
                    val event=awaitPointerEvent()
                    val delta=event.calculatePan()
                    val factor=event.calculateZoom()
                    if(event.changes.count { it.pressed }>=2) {
                        pan+=delta
                        zoom=(zoom*factor).coerceIn(.3f,8f)
                    } else angle=angle.drag(delta,minOf(size.width,size.height).toFloat())
                    event.changes.forEach { it.consume() }
                    } while(event.changes.any { it.pressed })
                }
            }) {
                val scene=frame ?: return@Canvas
                val scale=size.minDimension*.45f*zoom/radius
                val shift=pan-scene.pivot*scale
                val cyan=Color(0xff62edff)
                val stroke=Stroke(1.dp.toPx())
                translate(shift.x,shift.y) {
                    for(face in scene.faces) {
                        val path=Path()
                        face.vertices.forEachIndexed { i,v ->
                            val p=center+Offset(v.x,v.y)*scale
                            if(i==0) path.moveTo(p.x,p.y) else path.lineTo(p.x,p.y)
                        }
                        path.close()
                        drawPath(path,cyan.copy(alpha=.08f))
                        drawPath(path,cyan.copy(alpha=.6f),style=stroke)
                    }
                    drawSavedLines(labels,scene.camera,scale)
                }
            }
            Text("Drag to rotate • Two fingers to pan and zoom • Return to the board to measure",color=Color.White)
        }
    }
}
