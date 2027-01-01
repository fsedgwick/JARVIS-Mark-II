package com.google.ai.edge.gallery.ui.workshop

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.io.File
import java.util.Locale
import kotlin.math.*
import kotlinx.coroutines.*

private val ice = Color(0xff62edff)
private val navy = Color(0xff04111e)

internal enum class Metric(val divisor: Float, private val places: Int) {
    M(1000f,5), CM(10f,3), MM(1f,2);
    fun display(mm: Float) = String.format(Locale.ROOT,"%.${places}f",mm/divisor)
        .trimEnd('0').trimEnd('.') + " " + name.lowercase()
}

internal data class BoardFit(val width: Float, val height: Float, val scale: Float, val origin: Offset) {
    fun screen(point: Offset) = origin + point * scale
    fun pick(pixel: Offset, tolerance: Float): Offset {
        val local = (pixel-origin)/scale
        fun snap(v: Float, end: Float): Float {
            val nearest = if (v < end/2) 0f else end
            return if (abs(v-nearest)*scale <= tolerance) nearest else v
        }
        return Offset(snap(local.x,width),snap(local.y,height))
    }
}

// The projection is orthographic. Keep both axes in scene units until display.
internal fun fitBoard(faces: List<Face>, size: IntSize): BoardFit? {
    if (faces.isEmpty() || size.width<=0 || size.height<=0) return null
    val points = faces.flatMap { it.vertices }
    val w = points.maxOf { it.x } - points.minOf { it.x }
    val h = points.maxOf { it.y } - points.minOf { it.y }
    val scale = .78f * min(size.width/w,size.height/h)
    if (!scale.isFinite() || scale<=0) return null
    return BoardFit(w,h,scale,Offset((size.width-w*scale)/2,(size.height-h*scale)/2))
}

@Composable
private fun BoardButton(label: String, active: Boolean=false, click: ()->Unit) {
    val shape = RoundedCornerShape(12.dp)
    Box(Modifier.defaultMinSize(54.dp,48.dp).background(if(active) ice else Color(0xff0b2539),shape)
        .border(1.dp,ice.copy(.32f),shape).clickable(onClick=click).padding(10.dp), Alignment.Center) {
        Text(label,color=if(active) navy else ice,fontSize=15.sp)
    }
}

@Composable
internal fun MeasureBoard(close: ()->Unit) {
    val directory = LocalContext.current.noBackupFilesDir
    var picker by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<Pair<String,Project>?>(null) }
    var unit by remember { mutableStateOf(Metric.MM) }
    var view by remember { mutableStateOf("Top") }
    var size by remember { mutableStateOf(IntSize.Zero) }
    var marks by remember(selected,view) { mutableStateOf<Pair<Offset,Offset>?>(null) }
    val faces by produceState<List<Face>?>(null,selected,view) {
        value = null
        val project = selected?.second ?: return@produceState
        value = withContext(Dispatchers.Default) {
            project.copy(yaw=if(view=="Side") 90f else 0f,pitch=if(view=="Top") 90f else 0f).faces()
        }
    }
    val fit = remember(faces,size) { fitBoard(faces.orEmpty(),size) }
    val paths = remember(fit,faces) {
        val vertices = faces.orEmpty().flatMap { it.vertices }
        if (fit==null) emptyList() else {
            val left = vertices.minOf { it.x }
            val top = vertices.minOf { it.y }
            faces.orEmpty().map { face ->
                Path().apply {
                    face.vertices.forEachIndexed { i,v ->
                        val p = fit.screen(Offset(v.x-left,v.y-top))
                        if(i==0) moveTo(p.x,p.y) else lineTo(p.x,p.y)
                    }
                    this.close()
                }
            }
        }
    }
    Dialog(close,properties=DialogProperties(usePlatformDefaultWidth=false)) {
        Column(Modifier.fillMaxSize().background(navy).safeDrawingPadding().padding(12.dp),
            verticalArrangement=Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                BoardButton("Home",click=close)
                Text(selected?.first ?: "Online Measuring Tool",Modifier.weight(1f).padding(horizontal=12.dp),
                    color=Color.White,fontSize=19.sp,maxLines=2)
                BoardButton("Projects",true) { picker=true }
            }
            Row(Modifier.weight(1f),horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                Box(Modifier.weight(1f).fillMaxHeight().background(Brush.radialGradient(listOf(Color(0xff09334a),navy)))
                    .border(1.dp,ice.copy(.25f)).onSizeChanged { size=it },Alignment.Center) {
                    if (fit==null) {
                        Text(when {
                            selected==null -> "Choose a Workshop design in Projects"
                            faces==null -> "Preparing view…"
                            else -> "No geometry in this view"
                        },color=ice,modifier=Modifier.padding(20.dp))
                    } else {
                        Canvas(Modifier.fillMaxSize().pointerInput(fit,selected,view) {
                            awaitEachGesture {
                                val down=awaitFirstDown()
                                down.consume()
                                val start=fit.pick(down.position,8.dp.toPx())
                                marks=start to start
                                do {
                                    val change=awaitPointerEvent().changes.firstOrNull { it.id==down.id } ?: break
                                    marks=start to fit.pick(change.position,8.dp.toPx())
                                    change.consume()
                                } while(change.pressed)
                            }
                        }) {
                            val outline=Stroke(1.dp.toPx())
                            for(path in paths) {
                                drawPath(path,ice.copy(.055f))
                                drawPath(path,ice.copy(.52f),style=outline)
                            }
                            drawRect(ice.copy(.4f),fit.origin,Size(fit.width*fit.scale,fit.height*fit.scale),
                                style=Stroke(1.dp.toPx(),pathEffect=PathEffect.dashPathEffect(floatArrayOf(10f,8f))))
                            marks?.let { (start,end) ->
                                val a=fit.screen(start)
                                val b=fit.screen(end)
                                val corner=Offset(b.x,a.y)
                                val gold=Color(0xffffce7a)
                                drawLine(gold,a,corner,2.dp.toPx())
                                drawLine(gold,corner,b,2.dp.toPx())
                                drawLine(Color.White,a,b,1.dp.toPx())
                                drawCircle(gold,5.dp.toPx(),a)
                                drawCircle(gold,5.dp.toPx(),b)
                            }
                        }
                    }
                }
                Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                    Metric.entries.forEach { BoardButton(it.name,it==unit) { unit=it } }
                }
            }
            val span=marks?.let { it.second-it.first } ?: fit?.let { Offset(it.width,it.height) }
            if (span!=null) {
                fun read(v:Float)=unit.display(abs(v)*MM)
                Text((if(marks==null) "Overall" else "Selection")+"   •   Length ↔ ${read(span.x)}    Width ↕ ${read(span.y)}    Diagonal ${read(span.getDistance())}",
                    color=Color.White,fontSize=17.sp)
                Text("Drag to measure  •  Snaps to dashed edges",color=ice,fontSize=13.sp)
            }
            Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                listOf("Top","Front","Side").forEach { BoardButton(it,it==view) { view=it } }
                BoardButton("Clear") { marks=null }
            }
        }
        if (picker) {
            val library by produceState<Result<Map<String,Project>>?>(null) {
                value=withContext(Dispatchers.IO) { runCatching { ProjectLibrary(File(directory,"workshop.json")).read() } }
            }
            Dialog({ picker=false }) {
                Column(Modifier.fillMaxWidth().background(navy,RoundedCornerShape(18.dp)).padding(18.dp)) {
                    Row(verticalAlignment=Alignment.CenterVertically) {
                        Text("Workshop projects",Modifier.weight(1f),color=ice,fontSize=18.sp)
                        BoardButton("Close") { picker=false }
                    }
                    val projects=library?.getOrNull().orEmpty()
                    if(projects.isEmpty()) Text(when {
                        library==null -> "Loading…"
                        library?.isFailure==true -> "Couldn’t read saved projects."
                        else -> "Save a design in Workshop first."
                    },color=Color.White,modifier=Modifier.padding(vertical=16.dp))
                    LazyColumn(Modifier.weight(1f,fill=false)) {
                        items(projects.keys.sortedWith(String.CASE_INSENSITIVE_ORDER)) { name ->
                            Text(name,Modifier.fillMaxWidth().clickable {
                                selected=name to projects.getValue(name)
                                marks=null
                                picker=false
                            }.padding(vertical=18.dp),color=Color.White)
                        }
                    }
                }
            }
        }
    }
}
