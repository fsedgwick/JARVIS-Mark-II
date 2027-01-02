package com.google.ai.edge.gallery.ui.workshop

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.conflate
import com.google.ai.edge.gallery.ui.common.LiveCameraView
import com.google.ai.edge.gallery.ui.common.LiveCameraFrameMode

internal enum class LabMode { Virtual, Camera, Inspection }

internal fun ScaleFrame.calibrated(span:Float):ScaleFrame {
    val next=span*MM/100f
    val bounds=faces.flatMap { it.vertices }
    val anchor=Offset((bounds.minOf { it.x }+bounds.maxOf { it.x })/2,bounds.maxOf { it.y })
    return copy(origin=origin+anchor*(scale-next),scale=next)
}

@Composable
internal fun LabStage(model:Project,mode:LabMode,move:Boolean,explode:Boolean,wire:Boolean,
    picked:Int,sim:Simulation?,playing:Boolean,slow:Boolean,select:(Int)->Unit) {
    var orbit by remember { mutableStateOf(Orbit()) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    var bounds by remember { mutableStateOf(IntSize.Zero) }
    var span by remember(bounds) { mutableFloatStateOf(0f) }
    var measuring by remember(bounds) { mutableStateOf(false) }
    var first by remember(bounds) { mutableStateOf<Offset?>(null) }
    var seconds by remember(sim) { mutableFloatStateOf(0f) }
    var failed by remember { mutableStateOf(false) }
    var rest by remember { mutableStateOf(emptyList<Face>()) }
    var faces by remember { mutableStateOf(emptyList<Face>()) }
    val cog=remember(model) { if(model.total>0) model.centre() else null }
    val rate by rememberUpdatedState(if(slow) .25f else 1f)
    LaunchedEffect(playing,sim,explode) {
        if(!playing || sim==null || explode) return@LaunchedEffect
        var last=withFrameNanos { it }
        while(seconds<sim.runtimeSeconds) {
            delay(24)
            val now=withFrameNanos { it }
            seconds=minOf(sim.runtimeSeconds,seconds+(now-last)*1e-9f*rate)
            last=now
        }
    }
    LaunchedEffect(model,sim,explode) {
        var previous:Orbit?=null
        snapshotFlow { orbit to seconds }.conflate().collect { (angle,time) ->
            val scene=(sim?.scene ?: model).copy(yaw=angle.yaw,pitch=angle.pitch)
            val base=if(explode) scene.exploded() else scene
            if(previous!=angle) {
                rest=withContext(Dispatchers.Default) { base.faces() }
                previous=angle
            }
            faces=if(sim==null || explode) rest else withContext(Dispatchers.Default) {
                (if(scene.hasFreeArm()) scene.previewArms(time) else scene).faces(time)
            }
        }
    }
    val frame=remember(rest,bounds,pan,zoom,span) {
        scaleFrame(rest,bounds,pan,zoom)?.let { if(span>0) it.calibrated(span) else it }
    }?.copy(faces=faces)
    val latest by rememberUpdatedState(frame)
    val choose by rememberUpdatedState(select)
    Box(Modifier.fillMaxSize().clipToBounds().onSizeChanged { bounds=it }) {
        if(mode==LabMode.Camera && !failed) LiveCameraView(
            modifier=Modifier.fillMaxSize(),
            frameMode=LiveCameraFrameMode.Gpu(),
            cameraSelector=androidx.camera.core.CameraSelector.DEFAULT_BACK_CAMERA,
            onError={ failed=true },
            permissionDeniedContent={ Text("Camera permission needed • switch to Virtual",color=Color.White) })
        Canvas(Modifier.fillMaxSize().pointerInput(move,measuring,bounds) {
            awaitEachGesture {
                val down=awaitFirstDown()
                var dragged=false
                do {
                    val event=awaitPointerEvent()
                    val multi=event.changes.size>1
                    if(multi || (event.changes.first().position-down.position).getDistance()>viewConfiguration.touchSlop) dragged=true
                    if(dragged && !measuring) {
                        val delta=event.calculatePan()
                        if(multi || move) {
                            pan+=delta
                            if(multi) {
                                val factor=event.calculateZoom()
                                if(span>0) span=(span*factor).coerceIn(4f,10000f)
                                else zoom=(zoom*factor).coerceIn(.15f,12f)
                            }
                        } else orbit=orbit.drag(delta,minOf(size.width,size.height).toFloat())
                    }
                    event.changes.forEach { it.consume() }
                } while(event.changes.any { it.pressed })
                if(!dragged) {
                    val start=first
                    if(measuring) {
                        if(start==null) first=down.position
                        else if((start-down.position).getDistance()>8f) {
                            span=(start-down.position).getDistance()
                            first=null
                            measuring=false
                        }
                    } else if(move) pan=down.position-Offset(size.width*.5f,size.height*.79f)
                    else choose(latest?.pick(down.position) ?: -1)
                }
            }
        }) {
            if(mode!=LabMode.Camera || failed) {
                drawRect(Brush.radialGradient(listOf(Color(0xff103453),Color(0xff020b16))))
                val step=32.dp.toPx()
                for(i in 0..(size.width/step).toInt())
                    drawLine(accent.copy(.09f),Offset(i*step,0f),Offset(i*step,size.height))
                for(i in 0..(size.height/step).toInt())
                    drawLine(accent.copy(.09f),Offset(0f,i*step),Offset(size.width,i*step))
            }
            val path=Path()
            val edge=Stroke(1.dp.toPx())
            frame?.let { f ->
                for(face in f.faces) {
                    path.reset()
                    face.vertices.forEachIndexed { i,v ->
                        val p=f.origin+Offset(v.x,v.y)*f.scale
                        if(i==0) path.moveTo(p.x,p.y) else path.lineTo(p.x,p.y)
                    }
                    path.close()
                    val part=model.parts[face.index]
                    val tint=when {
                        face.index==picked -> Color.Yellow
                        wire -> accent
                        else -> Color(colours[face.tint ?: part.colour] ?: 0xff29dfff)
                    }
                    if(wire) drawPath(path,tint.copy(.065f))
                    else drawPath(path,lerp(Color.Black,tint,face.shade.coerceIn(.25f,1f)))
                    drawPath(path,tint.copy(if(wire) .68f else .3f),style=edge)
                }
                if(!explode && sim==null && cog!=null) {
                    val at=f.origin+BenchView(orbit.yaw,orbit.pitch).project(cog.x,cog.y,cog.z)*f.scale
                    drawCircle(Color.Black,6.dp.toPx(),at)
                    drawCircle(Color(0xffff9955),4.dp.toPx(),at)
                }
            }
            first?.let { drawCircle(Color.Yellow,5.dp.toPx(),it) }
        }
        if(mode==LabMode.Camera) {
            BoardButton(if(measuring) "Cancel" else "100 mm reference",measuring) {
                measuring=!measuring
                first=null
            }
        }
        val hint=when {
            failed -> "Camera unavailable • virtual fallback"
            measuring -> "Tap two points 100 mm apart in the same plane"
            mode==LabMode.Camera -> "Screen overlay • no tracking • "+if(span>0) "${span.toInt()} px / 100 mm" else "fit to view"
            sim!=null && !explode -> "${seconds.fmt()} s • simulation"
            move -> "Tap to place • drag to move"
            else -> "Drag to orbit • pinch to zoom • tap a part"
        }
        Text(hint,Modifier.align(Alignment.BottomCenter).background(Color.Black.copy(.76f)).padding(6.dp),color=accent)
    }
}
