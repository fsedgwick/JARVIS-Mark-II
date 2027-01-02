package com.google.ai.edge.gallery.ui.workshop

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.io.File
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.conflate

private val scaleNight=Color(0xff04111e)

@Composable
internal fun WeightStrip(model: Project) {
    Row(Modifier.fillMaxWidth().deck().horizontalScroll(rememberScrollState()).padding(10.dp),
        horizontalArrangement=Arrangement.spacedBy(22.dp)) {
        Text("Current estimate   "+ScaleUnit.G.format(model.total),color=accent)
        for(record in model.weights) Text(record.summary,color=Color.White)
    }
}

@Composable
internal fun VirtualScale(state: WorkshopState?=null, close: ()->Unit) {
    val context=LocalContext.current
    val library=remember { ProjectLibrary(File(context.noBackupFilesDir,"workshop.json")) }
    val scope=rememberCoroutineScope()
    var project by remember { mutableStateOf(Project()) }
    var key by remember { mutableStateOf("") }
    var unit by remember { mutableStateOf(ScaleUnit.G) }
    var picked by remember { mutableStateOf(emptySet<Int>()) }
    var cursor by remember { mutableStateOf(false) }
    var move by remember { mutableStateOf(false) }
    var reset by remember { mutableIntStateOf(0) }
    var dialog by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf<WeightRecord?>(null) }
    var label by remember { mutableStateOf("") }
    var editUnit by remember { mutableStateOf(ScaleUnit.G) }
    var refresh by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    val reading=remember(project,unit,picked) {
        if(project.parts.isEmpty()) null else project.weigh("",unit,picked)
    }
    fun notifyUser(message: String, voice: Boolean) {
        if(!voice || state?.speak?.invoke(message)!=true)
            android.widget.Toast.makeText(context,message,android.widget.Toast.LENGTH_SHORT).show()
    }
    fun edit(record: WeightRecord?) {
        editing=record
        editUnit=record?.unit ?: unit
        label=record?.name.orEmpty()
        refresh=false
        error=""
        dialog="edit"
    }
    fun store(old: WeightRecord?, next: WeightRecord?, voice: Boolean=false) {
        fun fail(message: String) {
            error=message
            if(voice) notifyUser(message,true)
        }
        if(busy) return fail("A save is in progress.")
        if(next!=null) {
            if(next.name.isBlank() || next.name.length>40) return fail("Choose a name of 1 to 40 characters.")
            if(project.weights.any { it!=old && it.name.equals(next.name,true) })
                return fail("That weight name is already saved. Choose another name.")
        }
        val expected=project
        val title=key
        busy=true
        scope.launch {
            try {
                project=withContext(Dispatchers.IO) { library.changeWeight(title,expected,old,next) }
                lineRevision.intValue++
                dialog=""
                notifyUser(if(next==null) "Weight removed." else "Saved ${next.name} in $title.",voice)
            } catch(e: CancellationException) { throw e }
            catch(e: Exception) { fail("Could not save. Reopen the project and try again.") }
            finally { busy=false }
        }
    }
    val handler by rememberUpdatedState<(ScaleVoice)->Unit> { action ->
        when {
            busy -> notifyUser("Please wait for the save to finish.",true)
            dialog.isNotEmpty() -> notifyUser("Please finish the open dialogue first.",true)
            action==ScaleVoice.Close -> { close(); notifyUser("Virtual weight closed.",true) }
            action is ScaleVoice.Save -> if(reading==null) notifyUser("Choose a project with parts first.",true)
                else store(null,reading.copy(name=action.name),true)
        }
    }
    DisposableEffect(state) {
        state?.scaleCommand={ handler(it) }
        onDispose { state?.scaleCommand=null }
    }
    Dialog({ if(!busy) close() },properties=DialogProperties(usePlatformDefaultWidth=false)) {
        Column(Modifier.fillMaxSize().background(scaleNight).safeDrawingPadding().padding(12.dp),
            verticalArrangement=Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp),
                verticalAlignment=Alignment.CenterVertically) {
                Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                    BoardButton("↖ Cursor",cursor) { cursor=!cursor; move=false }
                    if(reading!=null) BoardButton("Save Weight",true) { if(!busy) edit(null) }
                    if(project.weights.isNotEmpty()) BoardButton("Edit Weights") { if(!busy) dialog="list" }
                    BoardButton("Home") { if(!busy) close() }
                }
                BoardButton("Projects",true) { if(!busy) dialog="projects" }
            }
            Row(Modifier.weight(1f),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f).fillMaxHeight().deck().padding(10.dp),horizontalAlignment=Alignment.CenterHorizontally) {
                    Text(key.ifBlank { "VIRTUAL WEIGHT" },maxLines=1,color=accent,letterSpacing=2.sp)
                    androidx.compose.runtime.key(key,reset) {
                        ScaleStage(project,picked,cursor,move,Modifier.weight(1f).fillMaxWidth()) { index ->
                            picked=if(index in picked) picked-index else picked+index
                        }
                    }
                    Text(if(reading==null) "—" else unit.format(reading.grams),color=accent,
                        fontSize=30.sp,fontFamily=FontFamily.Monospace,maxLines=1)
                    Text(if(key.isEmpty()) "Choose a project to weigh" else if(reading==null) "This project has no parts"
                        else if(picked.isEmpty()) "Estimated project weight" else "Selected estimate  •  Project "+unit.format(project.total),
                        color=Color.White,fontSize=13.sp)
                    Row(Modifier.heightIn(min=26.dp).horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(16.dp)) {
                        picked.forEach { i ->
                            val part=project.parts[i]
                            Text(part.name+"  "+unit.format(part.grams),color=Color.Yellow)
                        }
                    }
                }
                Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(6.dp)) {
                    ScaleUnit.entries.forEach { u -> BoardButton("${u.title} (${u.symbol})",u==unit) { unit=u } }
                    BoardButton("Whole project") { picked=emptySet() }
                }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp),
                verticalAlignment=Alignment.CenterVertically) {
                BoardButton("Rotate",!cursor && !move) { cursor=false; move=false }
                BoardButton("Move",move) { cursor=false; move=true }
                BoardButton("Fit") { reset++ }
                Text(if(cursor) "Tap parts to select or deselect" else if(move) "Drag to move • Pinch to zoom" else "Drag to rotate • Pinch to zoom",color=accent)
            }
        }
        if(dialog=="projects" || dialog=="list") Dialog({ dialog="" }) {
            Column(Modifier.fillMaxWidth().deck().padding(16.dp)) {
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Text(if(dialog=="projects") "Workshop projects" else "Saved weights",Modifier.weight(1f),color=accent)
                    BoardButton("Close") { dialog="" }
                }
                if(dialog=="projects") {
                    val data by produceState<Result<Map<String,Project>>?>(null) {
                        value=withContext(Dispatchers.IO) { runCatching { library.read() } }
                    }
                    val entries=data?.getOrNull().orEmpty()
                    if(entries.isEmpty()) Text(when {
                        data==null -> "Loading…"
                        data?.isFailure==true -> "Could not read projects."
                        else -> "Save a project in Workshop first."
                    },color=Color.White)
                    LazyColumn(Modifier.weight(1f,fill=false)) {
                        items(entries.keys.sortedWith(String.CASE_INSENSITIVE_ORDER)) { name ->
                            Text(name,Modifier.fillMaxWidth().clickable {
                                key=name
                                project=entries.getValue(name)
                                picked=emptySet()
                                reset++
                                dialog=""
                            }.padding(vertical=16.dp),color=Color.White)
                        }
                    }
                } else LazyColumn(Modifier.weight(1f,fill=false)) {
                    items(project.weights) { record ->
                        Text(record.summary,Modifier.fillMaxWidth().clickable { edit(record) }.padding(vertical=16.dp),color=Color.White)
                    }
                }
            }
        }
        if(dialog=="edit" || dialog=="delete") AlertDialog(
            onDismissRequest={ if(!busy) dialog="" },containerColor=panel,
            title={ Text(when {
                dialog=="delete" -> "Delete ${editing?.name}?"
                editing==null -> "Name this weight"
                else -> "Edit weight"
            }, color=accent) },
            text={
                Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                    if(dialog=="edit") {
                        OutlinedTextField(label,{ label=it.take(40) },singleLine=true,label={ Text("Weight name",color=accent) },
                            colors=OutlinedTextFieldDefaults.colors(focusedTextColor=Color.White,unfocusedTextColor=Color.White))
                        Row(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                            ScaleUnit.entries.forEach { u -> BoardButton(u.symbol,editUnit==u) { editUnit=u } }
                        }
                        val sample=if(refresh || editing==null) reading else editing
                        if(sample!=null) Text(sample.copy(name=label,unit=editUnit).summary,color=Color.White)
                        if(editing!=null) {
                            if(reading!=null) BoardButton("Use current reading",refresh) { refresh=!refresh }
                            BoardButton("Delete") { dialog="delete" }
                        }
                    }
                    if(error.isNotEmpty()) Text(error,color=Color.Yellow)
                }
            },
            confirmButton={ if(!busy) BoardButton(if(dialog=="delete") "Delete" else "Save",true) {
                if(dialog=="delete") store(editing,null)
                else (if(refresh || editing==null) reading else editing)?.let {
                    store(editing,it.copy(name=label.trim(),unit=editUnit))
                }
            } },
            dismissButton={ if(!busy) BoardButton("Cancel") { dialog="" } }
        )
    }
}

internal data class ScaleFrame(val faces: List<Face>,val origin: Offset,val scale: Float) {
    fun pick(pixel: Offset): Int? {
        val local=(pixel-origin)/scale
        return faces.lastOrNull { it.contains(local.x,local.y) }?.index
    }
}

internal fun scaleFrame(faces: List<Face>, size: IntSize, pan: Offset, zoom: Float): ScaleFrame? {
    val points=faces.flatMap { it.vertices }
    if(points.isEmpty() || size.width<=0 || size.height<=0) return null
    val left=points.minOf { it.x }
    val right=points.maxOf { it.x }
    val bottom=points.maxOf { it.y }
    val scale=minOf(size.width*.7f/(right-left).coerceAtLeast(.001f),
        size.height*.70f/(bottom-points.minOf { it.y }).coerceAtLeast(.001f))*zoom
    return ScaleFrame(faces,pan+Offset(size.width*.5f-scale*(left+right)/2,size.height*.79f-scale*bottom),scale)
}

@Composable
private fun ScaleStage(model: Project, picked: Set<Int>, cursor: Boolean, move: Boolean,
    modifier: Modifier, select: (Int)->Unit) {
    var orbit by remember { mutableStateOf(Orbit()) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    var faces by remember { mutableStateOf(emptyList<Face>()) }
    var bounds by remember { mutableStateOf(IntSize.Zero) }
    val frame=remember(faces,bounds,pan,zoom) { scaleFrame(faces,bounds,pan,zoom) }
    val latest by rememberUpdatedState(frame)
    val choose by rememberUpdatedState(select)
    LaunchedEffect(model.parts) {
        snapshotFlow { orbit }.conflate().collect { angle ->
            faces=withContext(Dispatchers.Default) { model.copy(yaw=angle.yaw,pitch=angle.pitch).faces() }
        }
    }
    Canvas(modifier.clipToBounds().onSizeChanged { bounds=it }.pointerInput(cursor,move) {
        awaitEachGesture {
            val down=awaitFirstDown()
            var dragged=false
            do {
                val event=awaitPointerEvent()
                val multi=event.changes.size>1
                val touch=event.changes.first()
                if(multi || (touch.position-down.position).getDistance()>viewConfiguration.touchSlop) dragged=true
                if(dragged) {
                    val delta=event.calculatePan()
                    if(multi || move) {
                        pan+=delta
                        zoom=(zoom*event.calculateZoom()).coerceIn(.3f,6f)
                    } else if(!cursor) orbit=orbit.drag(delta,minOf(size.width,size.height).toFloat())
                }
                event.changes.forEach { it.consume() }
            } while(event.changes.any { it.pressed })
            if(!dragged) latest?.pick(down.position)?.let(choose)
        }
    }) {
        val width=size.width*.82f
        val height=size.height*.19f
        val top=Offset(center.x-width/2,size.height*.79f-height/2)
        drawOval(Color(0xff020a13),top+Offset(0f,height*.32f),Size(width,height))
        drawOval(Brush.verticalGradient(listOf(Color(0xff1d6078),Color(0xff071723)),top.y,top.y+height),top,Size(width,height))
        for(fraction in listOf(1f,.94f,.68f,.4f)) {
            val oval=Size(width*fraction,height*fraction)
            drawOval(accent.copy(if(fraction==1f) .94f else .32f),
                top+Offset((width-oval.width)/2,(height-oval.height)/2),oval,style=Stroke(1.dp.toPx()))
        }
        val path=Path()
        val stroke=Stroke(1.dp.toPx())
        frame?.let { f ->
            for(face in f.faces) {
                path.reset()
                face.vertices.forEachIndexed { i,v ->
                    val p=f.origin+Offset(v.x,v.y)*f.scale
                    if(i==0) path.moveTo(p.x,p.y) else path.lineTo(p.x,p.y)
                }
                path.close()
                val selected=face.index in picked
                val tint=if(selected) Color.Yellow else accent
                drawPath(path,tint.copy(if(selected) .48f else .09f+face.shade*.14f))
                drawPath(path,tint.copy(.8f),style=stroke)
            }
        }
    }
}
