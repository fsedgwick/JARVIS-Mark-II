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
            (1-(m[1]*x+m[5]*y+m[9]*z+m[13])/w)*size.height/2,if(m[3]==0f && m[7]==0f && m[11]==0f) y*sin(.33f)+z*cos(.33f) else 1f/w)
    }
    fun faces(input:List<Face>)=input.mapNotNull { face ->
        val vs=face.vertices.map { point(it) ?: return@mapNotNull null }
        val a=vs.first(); val b=vs[1]; val d=vs.last()
        if((b.x-a.x)*(d.y-a.y)>=(b.y-a.y)*(d.x-a.x)) null else face.copy(vertices=vs)
    }.sortedBy { it.depth/it.vertices.size }
}

@Composable
internal fun DeskStage(model:Project,move:Boolean,wire:Boolean,picked:Int,sim:Simulation?,
    time:Float,focus:Boolean,hands:Boolean,explode:Boolean,grip:LabGrip?,hologram:Boolean,select:(Int)->Unit) {
    val context=LocalContext.current.applicationContext
    val controls=remember { TrackingControls() }
    var matrix by remember { mutableStateOf<FloatArray?>(null) }
    var preview by remember { mutableStateOf<Offset?>(null) }
    var status by remember { mutableStateOf("Starting AR • Google Play Services for AR required") }
    var gesture by remember { mutableStateOf("") }
    var bounds by remember { mutableStateOf(IntSize.Zero) }
    var yaw by remember { mutableFloatStateOf(-.44f) }
    val base=remember { model.footprint() }
    val clock by rememberUpdatedState(time)
    val choose by rememberUpdatedState(select)
    var frame by remember { mutableStateOf(emptyList<Face>()) }
    var mesh by remember { mutableStateOf(emptyList<Face>()) }
    val span=remember {
        maxOf(base.height,model.parts.maxOfOrNull { (abs(it.x-base.x)+it.envelope().width/2)*1.65f } ?: 1f)
    }
    val view=remember(matrix,preview,bounds) {
        matrix ?: preview?.let { previewMatrix(bounds,it,span) }
    }
    val liveView by rememberUpdatedState(view)
    val current by rememberUpdatedState(frame)
    val solid=rememberSurface(if(wire || view==null || frame.isEmpty()) null else ScaleFrame(frame,Offset.Zero,1f),model,bounds,picked,hologram)
    val surface by rememberUpdatedState(solid)
    var liveHand by remember { mutableStateOf<Pinch?>(null) }
    DisposableEffect(hands) {
        if(hands) controls.hand=LabHands(context) { gesture=it }
        onDispose { val old=controls.hand; controls.hand=null; old?.close(); gesture=""; liveHand=null }
    }
    LaunchedEffect(hands) {
        controls.hand?.samples?.collect { liveHand=it }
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
        snapshotFlow { Triple(liveView,yaw,mesh) }.conflate().collect { (m,angle,geometry) ->
            frame=if(m==null) emptyList() else withContext(Dispatchers.Default) {
                DeskLens(m,bounds,base,angle).faces(geometry)
            }
        }
    }
    Box(Modifier.fillMaxSize().onSizeChanged { bounds=it }) {
        DeskCamera(Modifier.fillMaxSize(),controls) { m,msg -> matrix=m; status=msg; if(m!=null) preview=null }
        Canvas(Modifier.fillMaxSize().pointerInput(move) {
            detectTapGestures { p ->
                val part=surface?.hit(p) ?: current.lastOrNull { it.contains(p.x,p.y) }?.index
                if(move || part==null) {
                    if(matrix==null) preview=p
                    controls.tap=p
                } else choose(part)
            }
        }.pointerInput(move) {
            if(!move) detectDragGestures { change,delta -> change.consume(); yaw+=delta.x*5f/size.width }
        }) {
            val m=view
            if(m==null) {
                controls.hovered=false
                liveHand?.let { drawGesture(it.screen(size.width,size.height)) }
                return@Canvas
            }
            val lens=DeskLens(m,bounds,base,yaw)
            fun grid(x:Float,z:Float)=lens.point(Vertex(base.x+x,-base.floor,base.z+z))?.let { Offset(it.x,it.y) }
            val origin=grid(0f,0f)
            if(origin!=null && !explode) {
                val radius=max(grid(1f,0f)?.minus(origin)?.getDistance() ?: 0f,
                    grid(0f,1f)?.minus(origin)?.getDistance() ?: 0f)
                contactShadow(origin,radius*1.48f)
            }
            if(!focus && !explode) for(i in -5..5) {
                val u=i*.5f
                for(axis in 0..1) {
                    val a=if(axis==0) grid(u,-2.5f) else grid(-2.5f,u)
                    val b=if(axis==0) grid(u,2.5f) else grid(2.5f,u)
                    if(a!=null && b!=null) drawLine(accent.copy(.48f),a,b,1.dp.toPx())
                }
            }
            if(!focus && !explode && frame.isNotEmpty() && matrix!=null) {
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
            if(solid!=null) drawImage(solid.bitmap,dstSize=bounds)
            for(face in frame) {
                if(!wire) {
                    if(face.index==picked) pin=face.vertices.first().let { Offset(it.x,it.y) }
                    continue
                }
                path.reset()
                face.vertices.forEachIndexed { i,p -> if(i==0) path.moveTo(p.x,p.y) else path.lineTo(p.x,p.y) }
                path.close()
                val highlight=picked==face.index
                val color=if(highlight) Color.Yellow else accent
                drawPath(path,color.copy(.14f))
                drawPath(path,color.copy(.9f),style=stroke)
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
            val hand=liveHand
            controls.hovered=false
            if(hand!=null) {
                val p=Offset(size.width*hand.point.x,size.height*hand.point.y)
                controls.hovered=grip==null && (if(solid!=null) solid.hit(p)!=null else frame.any { it.contains(p.x,p.y) })
                drawGesture(hand.screen(size.width,size.height))
            }
        }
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
            InteractionLayer(grip,liveHand?.screen(bounds.width.toFloat(),bounds.height.toFloat())) { p ->
                surface?.hit(p) ?: current.lastOrNull { it.contains(p.x,p.y) }?.index
            }
        }
        if(!focus || matrix==null) Text((if(preview!=null && matrix==null) "Screen preview • " else "")+status+if(hands) " • $gesture" else "",
            Modifier.align(Alignment.BottomCenter).padding(bottom=84.dp).background(Color.Black.copy(.76f)).padding(6.dp),color=accent)
    }
}
