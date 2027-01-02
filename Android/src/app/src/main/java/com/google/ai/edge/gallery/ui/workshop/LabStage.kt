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
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.conflate
import com.google.ai.edge.gallery.ui.common.LiveCameraView
import com.google.ai.edge.gallery.ui.common.LiveCameraFrameMode

internal enum class LabMode { Virtual, AR, Camera, Front, Inspection;
    val manualCamera get()=this==Camera || this==Front
}

internal fun ScaleFrame.calibrated(span:Float):ScaleFrame {
    val next=span*MM/100f
    val bounds=faces.flatMap { it.vertices }
    val anchor=Offset((bounds.minOf { it.x }+bounds.maxOf { it.x })/2,bounds.maxOf { it.y })
    return copy(origin=origin+anchor*(scale-next),scale=next)
}

@Composable
internal fun LabStage(model:Project,mode:LabMode,move:Boolean,explode:Boolean,wire:Boolean,
    picked:Int,sim:Simulation?,playing:Boolean,slow:Boolean,focus:Boolean,hands:Boolean,grip:LabGrip?,hologram:Boolean,fitting:Boolean=false,select:(Int)->Unit) {
    var orbit by remember { mutableStateOf(Orbit()) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    var bounds by remember { mutableStateOf(IntSize.Zero) }
    var span by remember(bounds) { mutableFloatStateOf(0f) }
    var measuring by remember(bounds) { mutableStateOf(false) }
    var first by remember(bounds) { mutableStateOf<Offset?>(null) }
    var seconds by remember(sim) { mutableFloatStateOf(0f) }
    var failed by remember(mode) { mutableStateOf(false) }
    var rest by remember { mutableStateOf(emptyList<Face>()) }
    var faces by remember { mutableStateOf(emptyList<Face>()) }
    val spread by androidx.compose.animation.core.animateFloatAsState(if(explode) 1f else 0f,
        animationSpec=androidx.compose.animation.core.tween(460),label="Component spread")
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
    if(mode==LabMode.AR) {
        DeskStage(model,move,wire,picked,sim,seconds,focus,hands,explode,grip,hologram,select)
        return
    }
    LaunchedEffect(model,sim,explode) {
        var previous:Pair<Orbit,Float>?=null
        snapshotFlow { (orbit to spread) to seconds }.conflate().collect { (pose,time) ->
            val (angle,fraction)=pose
            val scene=(sim?.scene ?: model).copy(yaw=angle.yaw,pitch=angle.pitch)
            val base=scene.spread(fraction)
            if(previous!=pose) {
                rest=withContext(Dispatchers.Default) { base.faces() }
                previous=pose
            }
            faces=if(sim==null || explode || fraction>0) rest else withContext(Dispatchers.Default) {
                (if(scene.hasFreeArm()) scene.previewArms(time) else scene).faces(time)
            }
        }
    }
    val context=androidx.compose.ui.platform.LocalContext.current.applicationContext
    var tracker by remember { mutableStateOf<LabHands?>(null) }
    var handHint by remember { mutableStateOf("") }
    var cursor by remember { mutableStateOf<Pinch?>(null) }
    var cameraSize by remember { mutableStateOf(IntSize.Zero) }
    val tracking=hands || fitting
    var fit by remember(mode,fitting,model.bodyPlacement) { mutableStateOf<BodyFit?>(null) }
    var fitZoom by remember { mutableFloatStateOf(1f) }
    DisposableEffect(mode,hands,fitting,model.bodyPlacement) {
        val worker=if(mode.manualCamera && tracking) LabHands(context,fitting && !model.bodyPlacement.usesHand()) { handHint=it } else null
        tracker=worker
        onDispose { worker?.close(); tracker=null; cursor=null }
    }
    LaunchedEffect(tracker,bounds,cameraSize,fitting) {
        fit=null
        if(!fitting || cameraSize.width==0 || bounds.width==0) return@LaunchedEffect
        val w=cameraSize.width.toFloat()
        val h=cameraSize.height.toFloat()
        val ratio=maxOf(bounds.width/w,bounds.height/h)
        tracker?.landmarks?.collect { list ->
            val screen=list.map { p -> p?.let {
                Offset(bounds.width*.5f+(it.x-.5f)*w*ratio,bounds.height*.5f+(it.y-.5f)*h*ratio)
            } }
            fit=bodyFit(model.bodyPlacement,screen,mode==LabMode.Front)?.smooth(fit)
        }
    }
    val fixed=remember(grip) { rest }
    // Translating a fitted image needs only a draw offset, not a new depth pass.
    // Retain full-scene rasterisation for zoomed or calibrated designs to avoid clipping.
    val translated=zoom<=1f && span==0f && !wire
    val offset=if(translated) pan else Offset.Zero
    val viewport=if(fitting) Offset.Zero else pan-offset
    val frame=remember(rest,bounds,viewport,zoom,span,grip,faces,fitting) {
        scaleFrame(if(grip!=null && fixed.isNotEmpty()) fixed else rest,bounds,viewport,if(fitting) 1f else zoom)?.let {
            (if(span>0 && !fitting) it.calibrated(span) else it).copy(faces=faces)
        }
    }
    val extent=remember(frame,fitting) {
        if(!fitting || frame==null) null else {
            val vertices=frame.faces.flatMap { it.vertices }
            if(vertices.isEmpty()) null else {
                val left=vertices.minOf { it.x }
                val right=vertices.maxOf { it.x }
                val centre=Offset((left+right)/2f,(vertices.minOf { it.y }+vertices.maxOf { it.y })/2f)
                (frame.origin+centre*frame.scale) to ((right-left)*frame.scale).coerceAtLeast(1f)
            }
        }
    }
    val solid=rememberSurface(if(wire) null else frame,model,bounds,picked,hologram)
    val shift by rememberUpdatedState(offset)
    val surface by rememberUpdatedState(solid)
    val latest by rememberUpdatedState(frame)
    val choose by rememberUpdatedState(select)
    fun hit(p:Offset):Int? {
        val at=p-shift
        val bitmap=surface
        return if(bitmap!=null) bitmap.hit(at) else latest?.pick(at)
    }
    LaunchedEffect(tracker,bounds,cameraSize,grip,fitting) {
        if(fitting) return@LaunchedEffect
        val worker=tracker ?: return@LaunchedEffect
        if(cameraSize.width==0) return@LaunchedEffect
        val w=cameraSize.width.toFloat()
        val h=cameraSize.height.toFloat()
        var last:Offset?=null
        var orbiting=false
        worker.samples.collect { sample ->
            val pinch=sample?.screen(bounds.width.toFloat(),bounds.height.toFloat(),w,h)
            val pos=pinch?.point
            cursor=pinch
            val start=last
            if(grip!=null || pos==null || !pinch.closed || measuring) last=null
            else {
                if(start==null) orbiting=hit(pos)==null
                else if(orbiting) orbit=orbit.drag(pos-start,minOf(bounds.width,bounds.height).coerceAtLeast(1).toFloat())
                else pan+=pos-start
                last=pos
            }
        }
    }
    Box(Modifier.fillMaxSize().clipToBounds().onSizeChanged { bounds=it }) {
        LaunchedEffect(mode,focus,fitting) {
            if(fitting) { measuring=false; first=null }
            if(focus || !mode.manualCamera) { first=null; measuring=false }
            if(!mode.manualCamera) span=0f
        }
        if(mode.manualCamera && !failed) LiveCameraView(
            modifier=Modifier.fillMaxSize(),
            frameMode=LiveCameraFrameMode.Gpu(analyseFrames=tracking),
            analysisReady={ tracker?.ready==true },
            onBitmap={ bitmap,proxy ->
                try {
                    cameraSize=IntSize(bitmap.width,bitmap.height)
                    tracker?.offer {
                        val ratio=384f/maxOf(bitmap.width,bitmap.height)
                        if(ratio<1f) android.graphics.Bitmap.createScaledBitmap(bitmap,
                            (bitmap.width*ratio).toInt(),(bitmap.height*ratio).toInt(),true)
                        else bitmap.copy(android.graphics.Bitmap.Config.ARGB_8888,false)
                    }
                } finally { proxy.close() }
            },
            cameraSelector=if(mode==LabMode.Front) androidx.camera.core.CameraSelector.DEFAULT_FRONT_CAMERA
                else androidx.camera.core.CameraSelector.DEFAULT_BACK_CAMERA,
            onError={ failed=true },
            permissionDeniedContent={ Text("Camera permission needed • switch to Virtual",color=Color.White) })
        Canvas(Modifier.fillMaxSize().pointerInput(move,measuring,bounds,mode,fitting) {
            if(fitting) {
                detectTransformGestures { _,delta,factor,_ ->
                    fitZoom=(fitZoom*factor).coerceIn(.2f,5f)
                    orbit=orbit.drag(delta,minOf(size.width,size.height).coerceAtLeast(1).toFloat())
                }
                return@pointerInput
            }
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
                    else {
                        val index=hit(down.position)
                        if(mode.manualCamera && index==null)
                            pan=down.position-Offset(size.width*.5f,size.height*.79f)
                        else choose(index ?: -1)
                    }
                }
            }
        }) {
            labFloor(mode.manualCamera && !failed)
            if(fitting) {
                val placement=fit ?: return@Canvas
                val (pivot,width)=extent ?: return@Canvas
                val factor=placement.width*fitZoom/width
                if(solid!=null) withTransform({
                    translate(placement.centre.x-pivot.x,placement.centre.y-pivot.y)
                    rotate(placement.angle,pivot)
                    scale(factor,factor,pivot)
                }) { drawImage(solid.bitmap,dstSize=bounds) }
                return@Canvas
            }
            if(!explode && frame!=null && span==0f) {
                val foot=pan+Offset(center.x,size.height*.79f)
                if(!mode.manualCamera) emitter(foot,size.minDimension*.34f*zoom)
                contactShadow(foot,size.minDimension*.26f*zoom)
            }
            val path=Path()
            val edge=Stroke(1.dp.toPx())
            frame?.let { f ->
                if(solid!=null) drawImage(solid.bitmap,dstOffset=IntOffset(offset.x.toInt(),offset.y.toInt()),dstSize=bounds)
                if(wire) for(face in f.faces) {
                    path.reset()
                    face.vertices.forEachIndexed { i,v ->
                        val p=f.origin+Offset(v.x,v.y)*f.scale
                        if(i==0) path.moveTo(p.x,p.y) else path.lineTo(p.x,p.y)
                    }
                    path.close()
                    val tint=if(face.index==picked) Color.Yellow else accent
                    drawPath(path,lerp(Color(0xff043a73),tint,face.shade*.74f).copy(.10f+.22f*face.shade))
                    if(f.faces.size<1600) drawPath(path,tint.copy(.11f),style=Stroke(3.dp.toPx()))
                    drawPath(path,lerp(tint,Color.White,face.shade*.5f).copy(.36f+face.shade*.53f),style=edge)
                }
                if(!focus && !explode && sim==null && cog!=null && mode==LabMode.Virtual) {
                    val at=offset+f.origin+BenchView(orbit.yaw,orbit.pitch).project(cog.x,cog.y,cog.z)*f.scale
                    drawCircle(Color.Black,6.dp.toPx(),at)
                    drawCircle(Color(0xffff9955),4.dp.toPx(),at)
                }
            }
            cursor?.let { drawGesture(it) }
            first?.let { drawCircle(Color.Yellow,5.dp.toPx(),it) }
        }
        if(grip!=null) {
            SideEffect {
                grip.scale=frame?.scale ?: 200f
                grip.yaw=orbit.yaw
                grip.pitch=orbit.pitch
            }
            InteractionLayer(grip,cursor) { hit(it) }
        }
        if(!fitting && grip==null && mode.manualCamera && !focus) Box(Modifier.align(Alignment.TopCenter).padding(top=72.dp)) {
            HudKey(if(measuring) "Cancel" else "100 mm reference",measuring,Modifier.background(Color(0xcc061824),androidx.compose.foundation.shape.RoundedCornerShape(8.dp))) {
                measuring=!measuring
                first=null
            }
        }
        val hint=when {
            failed -> "Camera unavailable • virtual fallback"
            grip!=null -> "Interact • press or pinch, pull and release"
            measuring -> "Tap two points 100 mm apart in the same plane"
            fitting -> model.bodyPlacement+" • "+when {
                fit!=null -> "Tracking • pinch screen for size • drag to rotate"
                handHint.startsWith("Pinch") -> "Show your hand and wrist"
                else -> handHint
            }
            hands && mode.manualCamera -> "Pinch model to move • pinch beside it to rotate"
            mode.manualCamera -> (if(mode==LabMode.Front) "Front" else "Rear")+" • tap empty space to place • screen overlay • "+if(span>0) "${span.toInt()} px / 100 mm" else "fit to view"
            sim!=null && !explode -> "${seconds.fmt()} s • simulation"
            move -> "Tap to place • drag to move"
            else -> "Drag to orbit • pinch to zoom • tap a part"
        }
        if(!focus || measuring || (fitting && fit==null)) Text(hint+(if(hands && mode.manualCamera) " • $handHint" else ""),Modifier.align(Alignment.BottomCenter).padding(bottom=84.dp).background(Color.Black.copy(.76f)).padding(6.dp),color=accent)
    }
}
