package com.google.ai.edge.gallery.ui.workshop

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.conflate
import kotlin.math.*

internal data class DeskFootprint(val x:Float,val floor:Float,val z:Float,val height:Float)

internal fun Project.footprint():DeskFootprint {
    val boxes=parts.map { it.envelope() }
    if(boxes.isEmpty()) return DeskFootprint(0f,0f,0f,0f)
    val floor=boxes.minOf { it.y-it.height/2 }
    val feet=boxes.filter { it.y-it.height/2<=floor+.001f }
    return DeskFootprint((feet.minOf { it.x-it.width/2 }+feet.maxOf { it.x+it.width/2 })/2,
        floor,(feet.minOf { it.z-it.depth/2 }+feet.maxOf { it.z+it.depth/2 })/2,
        boxes.maxOf { it.y+it.height/2 }-floor)
}

// Workshop faces at yaw=pitch=0 have screen-down Y. ARCore uses metres and Y up.
internal class DeskLens(val m:FloatArray,val size:IntSize,val base:DeskFootprint,yaw:Float) {
    private val c=cos(yaw)
    private val s=sin(yaw)
    fun point(v:Vertex):Vertex? {
        val dx=(v.x-base.x)*MM/1000
        val dz=(v.z-base.z)*MM/1000
        val x=dx*c+dz*s
        val z=dz*c-dx*s
        val y=(-v.y-base.floor)*MM/1000
        val w=m[3]*x+m[7]*y+m[11]*z+m[15]
        if(w<=.025f) return null
        return Vertex((1+(m[0]*x+m[4]*y+m[8]*z+m[12])/w)*size.width/2,
            (1-(m[1]*x+m[5]*y+m[9]*z+m[13])/w)*size.height/2,-w)
    }
    fun faces(input:List<Face>)=input.mapNotNull { face ->
        val vs=face.vertices.map { point(it) ?: return@mapNotNull null }
        val a=vs.first(); val b=vs[1]; val d=vs.last()
        if((b.x-a.x)*(d.y-a.y)>=(b.y-a.y)*(d.x-a.x)) null else face.copy(vertices=vs)
    }.sortedBy { it.depth/it.vertices.size }
}

@Composable
internal fun DeskStage(model:Project,move:Boolean,wire:Boolean,picked:Int,sim:Simulation?,
    time:Float,focus:Boolean,hands:Boolean,explode:Boolean,grip:LabGrip?,select:(Int)->Unit) {
    val context=LocalContext.current.applicationContext
    val controls=remember { TrackingControls() }
    var matrix by remember { mutableStateOf<FloatArray?>(null) }
    var preview by remember { mutableStateOf<Offset?>(null) }
    var status by remember { mutableStateOf("Starting AR • Google Play Services for AR required") }
    var gesture by remember { mutableStateOf("") }
    var bounds by remember { mutableStateOf(IntSize.Zero) }
    var yaw by remember { mutableFloatStateOf(0f) }
    val base=remember { model.footprint() }
    val clock by rememberUpdatedState(time)
    val choose by rememberUpdatedState(select)
    var frame by remember { mutableStateOf(emptyList<Face>()) }
    var mesh by remember { mutableStateOf(emptyList<Face>()) }
    val current by rememberUpdatedState(frame)
    DisposableEffect(hands) {
        if(hands) controls.hand=LabHands(context) { gesture=it }
        onDispose { val old=controls.hand; controls.hand=null; old?.close(); gesture="" }
    }
    LaunchedEffect(model,sim,explode) {
        controls.height=base.height*MM/1000
        val scene=(sim?.scene ?: model).copy(yaw=0f,pitch=0f)
        snapshotFlow { if(sim==null || explode) null else clock }.conflate().collect { t ->
            mesh=withContext(Dispatchers.Default) {
                val pose=when {
                    explode -> scene.exploded()
                    t!=null && scene.hasFreeArm() -> scene.previewArms(t)
                    else -> scene
                }
                pose.faces(t,allSides=true)
            }
        }
    }
    LaunchedEffect(bounds,base) {
        snapshotFlow { Triple(matrix,yaw,mesh) }.conflate().collect { (m,angle,geometry) ->
            frame=if(m==null) emptyList() else withContext(Dispatchers.Default) {
                DeskLens(m,bounds,base,angle).faces(geometry)
            }
        }
    }
    Box(Modifier.fillMaxSize().onSizeChanged { bounds=it }) {
        DeskCamera(Modifier.fillMaxSize(),controls) { m,msg -> matrix=m; status=msg; if(m!=null) preview=null }
        Canvas(Modifier.fillMaxSize().pointerInput(move) {
            detectTapGestures { p ->
                val part=current.lastOrNull { it.contains(p.x,p.y) }
                if(move || matrix==null || part==null) {
                    if(matrix==null) preview=p
                    controls.tap=p
                } else choose(part.index)
            }
        }.pointerInput(move) {
            if(!move) detectDragGestures { change,delta -> change.consume(); yaw+=delta.x*5f/size.width }
        }) {
            val m=matrix
            if(m==null) {
                controls.hovered=false
                controls.hand?.latest?.let { drawGesture(it.screen(size.width,size.height)) }
                val tap=preview ?: return@Canvas
                val ghost=scaleFrame(mesh,bounds,tap-Offset(size.width*.5f,size.height*.79f),.55f) ?: return@Canvas
                val outline=Path()
                val edge=Stroke(1.dp.toPx())
                for(face in mesh) {
                    outline.reset()
                    face.vertices.forEachIndexed { i,v ->
                        val p=ghost.origin+Offset(v.x,v.y)*ghost.scale
                        if(i==0) outline.moveTo(p.x,p.y) else outline.lineTo(p.x,p.y)
                    }
                    outline.close()
                    drawPath(outline,accent.copy(.5f),style=edge)
                }
                drawCircle(accent,8.dp.toPx(),tap,style=Stroke(2.dp.toPx()))
                return@Canvas
            }
            val lens=DeskLens(m,bounds,base,yaw)
            fun grid(x:Float,z:Float)=lens.point(Vertex(base.x+x,-base.floor,base.z+z))?.let { Offset(it.x,it.y) }
            for(i in -5..5) {
                val u=i*.5f
                for(axis in 0..1) {
                    val a=if(axis==0) grid(u,-2.5f) else grid(-2.5f,u)
                    val b=if(axis==0) grid(u,2.5f) else grid(2.5f,u)
                    if(a!=null && b!=null) drawLine(accent.copy(.48f),a,b,1.dp.toPx())
                }
            }
            if(!focus && !explode && frame.isNotEmpty()) {
                val top=lens.point(Vertex(base.x-2.5f,-base.floor-base.height,base.z))
                val foot=lens.point(Vertex(base.x-2.5f,-base.floor,base.z))
                if(top!=null && foot!=null) {
                    val start=Offset(top.x,top.y)
                    val end=Offset(foot.x,foot.y)
                    val tick=Offset(10.dp.toPx(),0f)
                    drawLine(accent,start,end,1.dp.toPx())
                    drawLine(accent,start-tick,start+tick,2.dp.toPx())
                    drawLine(accent,end-tick,end+tick,2.dp.toPx())
                    val paint=android.graphics.Paint(1).apply {
                        textSize=15.sp.toPx()
                        color=android.graphics.Color.WHITE
                        setShadowLayer(5f,1f,2f,android.graphics.Color.BLACK)
                    }
                    drawContext.canvas.nativeCanvas.drawText("${(base.height*MM).fmt()} mm",start.x+tick.x,
                        (start.y+end.y)/2,paint)
                }
            }
            val path=Path()
            val stroke=Stroke(1.dp.toPx())
            var pin:Offset?=null
            for(face in frame) {
                val part=model.parts.getOrNull(face.index) ?: continue
                path.reset()
                face.vertices.forEachIndexed { i,p -> if(i==0) path.moveTo(p.x,p.y) else path.lineTo(p.x,p.y) }
                path.close()
                val highlight=picked==face.index
                val color=if(highlight || wire) accent else Color(colours[face.tint ?: part.colour] ?: 0xffa8bad0)
                drawPath(path,if(wire) color.copy(.14f) else lerp(Color(0xff121621),color,face.shade))
                drawPath(path,color.copy(if(highlight || wire) .9f else .18f),style=stroke)
                if(highlight) pin=face.vertices.first().let { Offset(it.x,it.y) }
            }
            if(!focus) pin?.let { p ->
                val end=Offset(if(p.x<center.x) size.width*.73f else size.width*.27f,size.height*.36f)
                drawCircle(accent,16.dp.toPx(),p,style=Stroke(2.dp.toPx()))
                drawLine(accent,p,end,1.dp.toPx())
                val part=model.parts.getOrNull(picked) ?: return@let
                val paint=android.graphics.Paint(1).apply { textSize=14.sp.toPx(); color=android.graphics.Color.WHITE }
                val label="${part.name}  /  ${part.material}  /  Z ${part.rz.fmt()}°"
                val w=paint.measureText(label)+24.dp.toPx()
                val left=(end.x-w/2).coerceIn(0f,max(0f,size.width-w))
                drawRoundRect(Color(0xdc071c2c),Offset(left,end.y-22.dp.toPx()),Size(w,44.dp.toPx()),CornerRadius(8.dp.toPx()))
                drawContext.canvas.nativeCanvas.drawText(label,left+12.dp.toPx(),end.y+5.dp.toPx(),paint)
            }
            val hand=controls.hand?.latest
            controls.hovered=false
            if(hand!=null) {
                val p=Offset(size.width*hand.point.x,size.height*hand.point.y)
                controls.hovered=grip==null && frame.any { it.contains(p.x,p.y) }
                drawGesture(hand.screen(size.width,size.height))
            }
        }
        val view=matrix
        if(grip!=null && view!=null) {
            val lens=DeskLens(view,bounds,base,yaw)
            val foot=lens.point(Vertex(base.x,-base.floor,base.z))
            val top=lens.point(Vertex(base.x,-base.floor-1f,base.z))
            SideEffect {
                if(foot!=null && top!=null) {
                    val right=lens.point(Vertex(base.x+1f,-base.floor,base.z))
                    val forward=lens.point(Vertex(base.x,-base.floor,base.z+1f))
                    if(right!=null && forward!=null) {
                        grip.scale=hypot(right.x-foot.x,forward.x-foot.x).coerceAtLeast(8f)
                        grip.yaw=atan2(forward.x-foot.x,right.x-foot.x)*180f/PI.toFloat()
                        grip.pitch=atan2(hypot(right.y-foot.y,forward.y-foot.y),foot.y-top.y)*180f/PI.toFloat()
                    }
                }
            }
            InteractionLayer(grip,controls.hand?.latest?.screen(bounds.width.toFloat(),bounds.height.toFloat())) { p ->
                current.lastOrNull { it.contains(p.x,p.y) }?.index
            }
        }
        if(!focus || matrix==null) Text((if(preview!=null && matrix==null) "Preview only • " else "")+status+if(hands) " • $gesture" else "",
            Modifier.align(Alignment.BottomCenter).padding(bottom=84.dp).background(Color.Black.copy(.76f)).padding(6.dp),color=accent)
    }
}
