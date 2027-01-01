package com.google.ai.edge.gallery.ui.workshop

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.drawscope.withTransform

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.geometry.isSpecified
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

internal data class BoardCamera(val pan: Offset = Offset.Zero, val zoom: Float = 1f) {
    fun transform(focus: Offset, delta: Offset, factor: Float, size: IntSize, fit: BoardFit): BoardCamera {
        val next = (zoom * factor).coerceIn(.35f, 8f)
        val offset = focus + delta - (focus - pan) * (next / zoom)
        fun limit(value: Float, board: Int, extent: Float, start: Float): Float {
            val length = extent * fit.scale * next
            val margin = min(length * .5f, board * .12f)
            return value.coerceIn(margin - length - start * next, board - margin - start * next)
        }
        return BoardCamera(Offset(limit(offset.x,size.width,fit.width,fit.origin.x),
            limit(offset.y,size.height,fit.height,fit.origin.y)),next)
    }

    fun applyTo(fit: BoardFit) = fit.copy(origin=fit.origin*zoom+pan, scale=fit.scale*zoom)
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
internal fun BoardButton(label: String, active: Boolean=false, click: ()->Unit) {
    val shape = RoundedCornerShape(12.dp)
    Box(Modifier.defaultMinSize(54.dp,48.dp).background(if(active) ice else Color(0xff0b2539),shape)
        .border(1.dp,ice.copy(.32f),shape).clickable(onClick=click).padding(10.dp), Alignment.Center) {
        Text(label,color=if(active) navy else ice,fontSize=15.sp)
    }
}

@Composable
internal fun MeasureBoard(session: WorkshopState?=null, close: ()->Unit) {
    val boardContext=LocalContext.current
    val directory = boardContext.noBackupFilesDir
    var picker by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<Pair<String,Project>?>(null) }
    var unit by remember { mutableStateOf(Metric.MM) }
    var view by remember { mutableStateOf("Top") }
    var size by remember { mutableStateOf(IntSize.Zero) }
    var snapping by remember { mutableStateOf(true) }
    var guide by remember(selected,view,snapping) { mutableStateOf<EdgeLock?>(null) }
    var marks by remember(selected,view) { mutableStateOf<Pair<Offset,Offset>?>(null) }
    val scope=rememberCoroutineScope()
    var naming by remember { mutableStateOf(false) }
    var label by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }
    var groups by remember { mutableStateOf(emptyList<LineGroup>()) }
    var hidden by remember(selected) { mutableStateOf(emptySet<String>()) }
    val drafts=remember(selected) { mutableMapOf<String,MutableState<List<DimensionLine>>>() }
    val selections=remember(selected) { mutableMapOf<String,MutableState<Set<Int>>>() }
    var drawn by drafts.getOrPut(view) { mutableStateOf(emptyList()) }
    var picked by selections.getOrPut(view) { mutableStateOf(emptySet()) }
    var moving by remember { mutableStateOf(false) }
    var rotating by remember(selected) { mutableStateOf(false) }
    var camera by remember(selected,view,size) { mutableStateOf(BoardCamera()) }
    val faces by key(selected,view) { produceState<List<Face>?>(null,selected,view) {
        value = null
        val project = selected?.second ?: return@produceState
        value = withContext(Dispatchers.Default) {
            project.copy(yaw=if(view=="Side") 90f else 0f,pitch=if(view=="Top") 90f else 0f).faces()
        }
    } }
    val plane=remember(faces,view) { faces?.takeIf { it.isNotEmpty() }?.let { MeasurePlane(view,it) } }
    val pending=remember(plane,picked,drawn) {
        if(plane==null) emptyList() else drawn+picked.map { plane.bounds(it,selected!!.second.parts[it].name) }
    }
    var cursor by remember(selected) { mutableStateOf(false) }
    var listing by remember { mutableStateOf(false) }
    var active by remember(selected) { mutableStateOf<LineKey?>(null) }
    var baseline by remember { mutableStateOf(emptyList<LineGroup>()) }
    val changed=baseline!=groups
    val lines=remember(groups,hidden,plane,pending,view) {
        if(plane==null) emptyList() else groups.filter { it.plane==view && it.name !in hidden }
            .flatMap { group -> group.lines.mapIndexed { i,line ->
                BoardLine(LineKey(group.name,i),line,plane.local(line))
            } } + pending.mapIndexed { i,line -> BoardLine(LineKey(null,i),line,plane.local(line)) }
    }
    val latest by rememberUpdatedState(lines)
    val target=lines.find { it.key==active }
    fun replace(key: LineKey, line: DimensionLine?) {
        if(saving) return
        if(key.group==null) {
            val list=latest.filter { it.key.group==null }.map { it.data }.toMutableList()
            if(line==null) list.removeAt(key.index) else list[key.index]=line
            drawn=list
            picked=emptySet()
        } else groups=groups.editLine(key,line)
        if(line==null) active=null
    }
    fun saveEdits() {
        val entry=selected ?: return
        val expected=entry.second.copy(measurements=baseline)
        val changes=groups
        saving=true
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    ProjectLibrary(File(directory,"workshop.json")).updateLines(entry.first,expected,changes)
                }
                baseline=changes
                lineRevision.intValue++
                android.widget.Toast.makeText(boardContext,"Lines saved",android.widget.Toast.LENGTH_SHORT).show()
            } catch(e: CancellationException) { throw e }
            catch(e: Exception) {
                android.widget.Toast.makeText(boardContext,"Could not save edits. Reopen the project.",android.widget.Toast.LENGTH_LONG).show()
            } finally { saving=false }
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
    var leaving by remember { mutableStateOf(false) }
    fun leave() {
        if(!saving) { if(changed) leaving=true else close() }
    }
    fun respond(text: String) {
        if(session?.speak?.invoke(text)!=true)
            android.widget.Toast.makeText(boardContext,text,android.widget.Toast.LENGTH_SHORT).show()
    }

    fun saveGroup(input: String, voice: Boolean) {
        val name=input.trim()
        val entry=selected
        fun fail(reason: String) {
            error=reason
            if(voice) respond(reason)
        }
        if(saving) return fail("A save is already in progress.")
        if(entry==null) return fail("Choose a project first.")
        if(changed) return fail("Save or discard your line edits first.")
        if(pending.isEmpty()) return fail("Draw a line or select a part in this view first.")
        if(name.isBlank() || name.length>40) return fail("Use a name between one and forty characters.")
        if(groups.any { it.name.equals(name,true) }) return fail("That name is already saved. Choose another name.")
        saving=true
        val group=LineGroup(name,view,pending)
        scope.launch {
            try {
                val updated=withContext(Dispatchers.IO) {
                    ProjectLibrary(File(directory,"workshop.json")).appendLines(entry.first,entry.second,group)
                }
                groups=updated.measurements
                baseline=groups
                active=null
                lineRevision.intValue++
                drawn=emptyList()
                picked=emptySet()
                naming=false
                if(voice) respond("Saved $name in ${entry.first}.")
            } catch(e: CancellationException) {
                throw e
            } catch(e: Exception) {
                fail("Could not save. Reopen the project and try again.")
            } finally { saving=false }
        }
    }

    val handleVoice by rememberUpdatedState<(MeasurementVoice)->Unit> { action ->
        when(action) {
            MeasurementVoice.Open -> Unit
            is MeasurementVoice.Save -> if(picker) respond("Choose a project first.") else saveGroup(action.name,true)
            MeasurementVoice.Close -> when {
                saving -> respond("Please wait for the save to finish.")
                changed || drafts.values.any { it.value.isNotEmpty() } || selections.values.any { it.value.isNotEmpty() } ->
                    respond("You have unsaved measurements. Save or clear them before closing.")
                else -> {
                    close()
                    respond("Online Measurements closed.")
                }
            }
        }
    }
    DisposableEffect(session) {
        session?.boardCommand={ handleVoice(it) }
        onDispose { session?.boardCommand=null }
    }
    Dialog(::leave,properties=DialogProperties(usePlatformDefaultWidth=false)) {
        Column(Modifier.fillMaxSize().background(navy).safeDrawingPadding().padding(12.dp),
            verticalArrangement=Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                Box(Modifier.size(48.dp).background(if(cursor) ice else Color(0xff0b2539),RoundedCornerShape(9.dp))
                    .semantics { contentDescription="Select and edit lines" }
                    .clickable { cursor=!cursor; moving=false; active=null },Alignment.Center) {
                    Canvas(Modifier.size(26.dp)) {
                        val w=this.size.width
                        drawPath(Path().apply {
                            moveTo(w*.1f,w*.05f)
                            lineTo(w*.9f,w*.53f)
                            lineTo(w*.58f,w*.59f)
                            lineTo(w*.78f,w*.91f)
                            lineTo(w*.61f,w)
                            lineTo(w*.41f,w*.65f)
                            lineTo(w*.2f,w*.9f)
                            this.close()
                        },if(cursor) navy else ice)
                    }
                }
                Spacer(Modifier.width(6.dp))
                BoardButton("Home",click=::leave)
                Spacer(Modifier.width(6.dp))
                BoardButton(if(saving) "Saving…" else if(changed) "Save edits" else "Save",changed || pending.isNotEmpty()) {
                    if(saving) return@BoardButton
                    if(changed) { saveEdits(); return@BoardButton }
                    label=""
                    error=""
                    naming=true
                }
                Spacer(Modifier.width(6.dp))
                BoardButton("Edit Lines",listing) { listing=true }
                Text(selected?.first ?: "Online Measuring Tool",Modifier.weight(1f).padding(horizontal=12.dp),
                    color=Color.White,fontSize=19.sp,maxLines=2)
                BoardButton("Projects",true) { if(changed) leaving=true else if(!saving) picker=true }
            }
            Row(Modifier.weight(1f),horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                Box(Modifier.weight(1f).fillMaxHeight().background(Brush.radialGradient(listOf(Color(0xff09334a),navy)))
                    .border(1.dp,ice.copy(.25f)).onSizeChanged { size=it },Alignment.Center) {
                    if (fit==null || plane==null) {
                        Text(when {
                            selected==null -> "Choose a Workshop design in Projects"
                            faces==null -> "Preparing view…"
                            else -> "No geometry in this view"
                        },color=ice,modifier=Modifier.padding(20.dp))
                    } else {
                        Canvas(Modifier.fillMaxSize().clipToBounds().pointerInput(fit,selected,view,moving,cursor,plane,saving,snapping) {
                            awaitEachGesture {
                                val down=awaitFirstDown()
                                down.consume()
                                val original=marks
                                val location=camera.applyTo(fit)
                                val hitPoint=(down.position-location.origin)/location.scale
                                val tolerance=if(snapping) 24.dp.toPx()/location.scale else 0f
                                val initial=plane.acquire(hitPoint,tolerance)
                                val start=initial.point
                                guide=if(cursor || moving) null else initial
                                var held: EdgeLock?=null
                                fun endpoint(raw: Offset,anchor: Offset): Offset {
                                    val lock=plane.acquire(raw,tolerance,anchor,held)
                                    held=lock
                                    guide=lock
                                    return lock.point
                                }
                                val hit=if(cursor) latest.asReversed().minByOrNull { it.distance(hitPoint) }
                                    ?.takeIf { it.distance(hitPoint)<=16.dp.toPx()/location.scale } else null
                                if(cursor) active=hit?.key
                                val handle=hit?.let {
                                    val first=(hitPoint-it.segment.first).getDistance()
                                    val last=(hitPoint-it.segment.second).getDistance()
                                    if(minOf(first,last)>14.dp.toPx()/location.scale) 0 else if(first<last) 1 else 2
                                }
                                var navigating=moving
                                while (true) {
                                    val event=awaitPointerEvent()
                                    if (!navigating && event.changes.count { it.pressed } >= 2) {
                                        navigating=true
                                        guide=null
                                        marks=original
                                        if(hit!=null) replace(hit.key,hit.data)
                                    }
                                    if (navigating) {
                                        val focus=event.calculateCentroid(useCurrent=false)
                                        if (focus.isSpecified) camera=camera.transform(focus,event.calculatePan(),
                                            event.calculateZoom(),size,fit)
                                    } else {
                                        val change=event.changes.first { it.id==down.id }
                                        val raw=(change.position-location.origin)/location.scale
                                        if(cursor) {
                                            if(hit!=null && (change.position-down.position).getDistance()>=viewConfiguration.touchSlop) {
                                                val (a,b)=hit.segment
                                                val delta=raw-hitPoint
                                                val next=when(handle) {
                                                    1 -> endpoint(a+delta,b) to b
                                                    2 -> a to endpoint(b+delta,a)
                                                    else -> plane.moveWithSnap(hit.segment,delta,tolerance).let { (segment,lock) ->
                                                        guide=lock
                                                        segment
                                                    }
                                                }
                                                if(next.first!=next.second) replace(hit.key,plane.reposition(hit.data,next))
                                            }
                                        } else {
                                        val end=endpoint(raw,start)
                                        marks=start to end
                                        if(!change.pressed) {
                                            if((change.position-down.position).getDistance()<viewConfiguration.touchSlop) {
                                                plane.hit(hitPoint)?.let { index ->
                                                    picked=if(index in picked) picked-index else picked+index
                                                }
                                            } else if(start!=end) drawn=drawn+plane.manual(start to end)
                                            marks=null
                                        }
                                        }
                                    }
                                    event.changes.forEach { it.consume() }
                                    if (event.changes.none { it.pressed }) { guide=null; break }
                                }
                            }
                        }) {
                            val current=camera.applyTo(fit)
                            val outline=Stroke(1.dp.toPx()/camera.zoom)
                            withTransform({
                                translate(camera.pan.x,camera.pan.y)
                                scale(camera.zoom,camera.zoom,Offset.Zero)
                            }) {
                                for((index,path) in paths.withIndex()) {
                                    if(faces!![index].index in picked) {
                                        drawPath(path,Color.Yellow.copy(.32f))
                                        drawPath(path,Color.Yellow,style=outline)
                                        continue
                                    }
                                    drawPath(path,ice.copy(.055f))
                                    drawPath(path,ice.copy(.52f),style=outline)
                                }
                            }
                            drawRect(ice.copy(.4f),current.origin,Size(current.width*current.scale,current.height*current.scale),
                                style=Stroke(1.dp.toPx(),pathEffect=PathEffect.dashPathEffect(floatArrayOf(10f,8f))))
                            for(i in 0..lines.size) {
                                val item=lines.getOrNull(i)
                                val (start,end)=item?.segment ?: marks ?: continue
                                val style=item?.data
                                val thickness=(if(style?.bold==true) 4.dp else 2.dp).toPx()
                                val a=current.screen(start)
                                val b=current.screen(end)
                                val corner=Offset(b.x,a.y)
                                val gold=style?.ink?.tint ?: LineInk.Gold.tint
                                if(cursor && item!=null && item.key==active) {
                                    drawCircle(Color.White,10.dp.toPx(),a,style=Stroke(2.dp.toPx()))
                                    drawCircle(Color.White,10.dp.toPx(),b,style=Stroke(2.dp.toPx()))
                                }
                                drawLine(gold,a,corner,thickness)
                                drawLine(gold,corner,b,thickness)
                                drawLine(Color.White,a,b,1.dp.toPx())
                                drawCircle(gold,5.dp.toPx(),a)
                                drawCircle(gold,5.dp.toPx(),b)
                                val paint=android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                                    textSize=14.sp.toPx()
                                    textAlign=android.graphics.Paint.Align.CENTER
                                    color=android.graphics.Color.WHITE
                                }
                                fun ruler(from: Offset, to: Offset, mm: Float, horizontal: Boolean) {
                                    val length=(to-from).getDistance()
                                    if(length<4.dp.toPx()) return
                                    val normal=if(horizontal) Offset(0f,1f) else Offset(1f,0f)
                                    val divisions=(length/12.dp.toPx()).toInt().coerceIn(1,100)
                                    for(i in 0..divisions) {
                                        val tick=from+(to-from)*(i.toFloat()/divisions)
                                        drawLine(gold,tick,tick+normal*(if(i%5==0) 9.dp else 5.dp).toPx(),1.dp.toPx())
                                    }
                                    val label=(style?.metric ?: unit).display(mm)
                                    val half=paint.measureText(label)/2+9.dp.toPx()
                                    val h=paint.textSize*.9f
                                    val mid=(from+to)/2f
                                    val x=(mid.x+if(horizontal) 0f else half+12.dp.toPx()).coerceIn(half,max(half,this.size.width-half))
                                    val y=(mid.y-if(horizontal) h+8.dp.toPx() else 0f).coerceIn(h,max(h,this.size.height-h))
                                    drawRoundRect(Color(0xff125486),Offset(x-half,y-h),Size(half*2,h*2),
                                        androidx.compose.ui.geometry.CornerRadius(6.dp.toPx()))
                                    drawContext.canvas.nativeCanvas.drawText(label,x,y-(paint.ascent()+paint.descent())/2,paint)
                                }
                                ruler(a,corner,abs(end.x-start.x)*MM,true)
                                ruler(corner,b,abs(end.y-start.y)*MM,false)
                            }
                            guide?.takeIf { it.locked }?.let { lock ->
                                val green=Color(0xff65ffad)
                                lock.x?.let {
                                    val x=current.screen(Offset(it,0f)).x
                                    drawLine(green,Offset(x,0f),Offset(x,this.size.height),2.dp.toPx())
                                }
                                lock.y?.let {
                                    val y=current.screen(Offset(0f,it)).y
                                    drawLine(green,Offset(0f,y),Offset(this.size.width,y),2.dp.toPx())
                                }
                                drawCircle(green,13.dp.toPx(),current.screen(lock.point),style=Stroke(2.dp.toPx()))
                            }
                        }
                    }
                }
                Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.width(94.dp),Alignment.Center) {
                        BoardButton(if(guide?.locked==true) "Locked" else if(snapping) "Snap on" else "Snap off",snapping) { snapping=!snapping }
                    }
                    Metric.entries.forEach { metric ->
                        BoardButton(metric.name,metric==(target?.data?.metric ?: unit)) {
                            if(target==null) unit=metric else replace(target.key,target.data.copy(metric=metric))
                        }
                    }
                }
            }
            if(cursor) Row(Modifier.heightIn(min=48.dp).horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp),
                verticalAlignment=Alignment.CenterVertically) {
                if(target==null) Text("Tap a line to edit it",color=ice) else {
                    Text((target.key.group ?: "Draft")+" #"+(target.key.index+1),color=ice)
                    LineInk.entries.forEach { ink ->
                        BoardButton(ink.name,target.data.ink==ink) { replace(target.key,target.data.copy(ink=ink)) }
                    }
                    BoardButton("Bold",target.data.bold) { replace(target.key,target.data.copy(bold=!target.data.bold)) }
                    BoardButton("Delete") { replace(target.key,null) }
                }
                if(changed) BoardButton("Discard edits") { groups=baseline; active=null }
            } else if(groups.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                groups.forEach { group ->
                    BoardButton(group.name+" · "+group.plane,group.plane==view && group.name !in hidden) {
                        if(view!=group.plane) {
                            view=group.plane
                            hidden=hidden-group.name
                        } else hidden=if(group.name in hidden) hidden-group.name else hidden+group.name
                    }
                }
            }
            val span=(marks ?: target?.segment ?: lines.lastOrNull()?.segment)?.let { it.second-it.first } ?: fit?.let { Offset(it.width,it.height) }
            if (span!=null) {
                fun read(v:Float)=(target?.data?.metric ?: unit).display(abs(v)*MM)
                Text((if(marks==null && lines.isEmpty()) "Overall" else "Selection")+"   •   Length ↔ ${read(span.x)}    Width ↕ ${read(span.y)}    Diagonal ${read(span.getDistance())}",
                    color=Color.White,fontSize=17.sp)
                Text(if(cursor) "Drag a line to move it or a ring to resize it" else if(moving) "Drag to move  •  Pinch to zoom" else "Tap parts or drag lines  •  ${pending.size} unsaved  •  Two fingers to move or zoom",color=ice,fontSize=13.sp)
            }
            Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                BoardButton("Measure",!moving && !cursor) { moving=false; cursor=false; active=null }
                BoardButton("Move",moving) { moving=true; cursor=false; active=null }
                BoardButton("Rotate",rotating) { if(selected!=null) rotating=true }
                BoardButton("Fit") { camera=BoardCamera() }
                listOf("Top","Front","Side").forEach { BoardButton(it,it==view) { view=it } }
                if(!cursor) BoardButton("Undo") {
                    if(picked.isNotEmpty()) picked=picked-picked.last() else drawn=drawn.dropLast(1)
                }
                if(!cursor) BoardButton("Clear") { marks=null; drawn=emptyList(); picked=emptySet() }
            }
        }
        if(rotating) selected?.second?.let { model ->
            val visible=groups.filter { it.name !in hidden }
            val draft=if(pending.isEmpty()) emptyList() else listOf(LineGroup("Draft",view,pending))
            RotationPreview(model,visible+draft,unit) { rotating=false }
        }
        if(leaving) androidx.compose.material3.AlertDialog(
            onDismissRequest={ leaving=false },
            title={ Text("Discard unsaved line edits?") },
            confirmButton={ BoardButton("Discard") { groups=baseline; active=null; leaving=false } },
            dismissButton={ BoardButton("Keep editing") { leaving=false } }
        )
        if(listing) Dialog({ listing=false }) {
            Column(Modifier.fillMaxWidth().background(navy,RoundedCornerShape(16.dp)).padding(16.dp)) {
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Text("Edit Lines",Modifier.weight(1f),color=ice,fontSize=20.sp)
                    BoardButton("Close") { listing=false }
                }
                if(groups.isEmpty()) Text("Open a project with saved lines first.",color=Color.White)
                LazyColumn(Modifier.weight(1f,fill=false)) {
                    groups.forEach { group ->
                        items(group.lines.size) { index ->
                            val data=group.lines[index]
                            Text(group.name+" #"+(index+1)+"  ·  "+group.plane+"  ·  "+(data.metric ?: unit).name+
                                (data.part?.let { "  ·  $it" } ?: ""),
                                Modifier.fillMaxWidth().clickable {
                                    view=group.plane
                                    hidden=hidden-group.name
                                    cursor=true
                                    moving=false
                                    active=LineKey(group.name,index)
                                    camera=BoardCamera()
                                    listing=false
                                }.padding(vertical=16.dp),color=data.ink.tint)
                        }
                    }
                }
            }
        }
        if(naming) {
            androidx.compose.material3.AlertDialog(
                onDismissRequest={ if(!saving) naming=false },
                containerColor=navy,
                title={ Text("Save measurements",color=ice) },
                text={
                    Column {
                        Text(if(pending.isEmpty()) "Tap parts or draw lines first." else "${pending.size} lines • $view",color=Color.White)
                        androidx.compose.material3.OutlinedTextField(label,{ label=it.take(40) },
                            singleLine=true,enabled=!saving,label={ Text("Line group name",color=ice) },
                            colors=androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                                focusedTextColor=Color.White,unfocusedTextColor=Color.White))
                        if(error.isNotEmpty()) Text(error,color=Color.Yellow)
                    }
                },
                dismissButton={ if(!saving) BoardButton("Cancel") { naming=false } },
                confirmButton={
                    if(!saving && pending.isNotEmpty()) BoardButton("Save",true) {
                        saveGroup(label,false)
                    }
                }
            )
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
                                camera=BoardCamera()
                                if(selected?.first==name) {
                                    picker=false
                                    return@clickable
                                }
                                selected=name to projects.getValue(name)
                                groups=projects.getValue(name).measurements
                                baseline=groups
                                cursor=false
                                active=null
                                view=groups.lastOrNull()?.plane ?: "Top"
                                hidden=emptySet()
                                drawn=emptyList()
                                picked=emptySet()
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
