package com.google.ai.edge.gallery.ui.workshop

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.io.File
import kotlinx.coroutines.*
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.Date

private class LabHistory(file:File) {
    private val store=android.util.AtomicFile(file)
    fun read():List<String> = try {
        Json.decodeFromString<List<String>>(store.readFully().decodeToString())
    } catch(_:java.io.FileNotFoundException) { emptyList() }

    fun save(entry:String):List<String> {
        val next=listOf(entry)+read().take(49)
        val stream=store.startWrite()
        try {
            stream.write(Json.encodeToString(next).encodeToByteArray())
            store.finishWrite(stream)
        } catch(e:Exception) {
            store.failWrite(stream)
            throw e
        }
        return next
    }
}

@Composable
private fun LabRow(content:@Composable RowScope.()->Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp),
        verticalAlignment=Alignment.CenterVertically,content=content)
}

@Composable
internal fun ArLab(state:WorkshopState,close:()->Unit) {
    val dir=LocalContext.current.noBackupFilesDir
    val library=remember { ProjectLibrary(File(dir,"workshop.json")) }
    val history=remember { LabHistory(File(dir,"lab-results.json")) }
    val scope=rememberCoroutineScope()
    var projects by remember { mutableStateOf(emptyMap<String,Project>()) }
    var records by remember { mutableStateOf(emptyList<String>()) }
    var title by remember { mutableStateOf("") }
    var model by remember { mutableStateOf(Project()) }
    var mode by remember { mutableStateOf(LabMode.Virtual) }
    var panel by remember { mutableStateOf("") }
    var trial by remember { mutableStateOf(Trial.Gravity) }
    var settings by remember { mutableStateOf(Conditions()) }
    var result by remember { mutableStateOf<LabResult?>(null) }
    var playing by remember { mutableStateOf(false) }
    var slow by remember { mutableStateOf(false) }
    var explode by remember { mutableStateOf(false) }
    var wire by remember { mutableStateOf(true) }
    var move by remember { mutableStateOf(false) }
    var picked by remember { mutableIntStateOf(-1) }
    var reset by remember { mutableIntStateOf(0) }
    var generation by remember { mutableIntStateOf(0) }
    var message by remember { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }
    fun notice(text:String,voice:Boolean=false) {
        message=text
        if(voice) state.speak(text)
    }
    fun clear() {
        generation++
        result=null
        playing=false
        message=""
    }
    fun load(name:String,voice:Boolean=false) {
        val key=projects.keys.firstOrNull { it.equals(name,true) }
        if(key==null) {
            panel="Projects"
            return notice("Choose a saved Workshop project.",voice)
        }
        clear()
        title=key
        model=projects.getValue(key)
        panel=""
        picked=-1
        explode=false
        reset++
        notice(if(model.parts.isEmpty()) "This project is empty." else "Loaded $key.",voice)
    }
    LaunchedEffect(Unit) {
        try { projects=withContext(Dispatchers.IO) { library.read() } }
        catch(_:Exception) { notice("Could not read Workshop projects.") }
        try { records=withContext(Dispatchers.IO) { history.read() } }
        catch(_:Exception) { notice("Could not read lab history.") }
    }
    fun runTest(kind:Trial,voice:Boolean=false) {
        if(model.parts.isEmpty()) return notice("Choose a project with parts first.",voice)
        clear()
        trial=kind
        panel=""
        explode=false
        val ticket=generation
        val snapshot=model
        val conditions=settings
        message="Calculating…"
        scope.launch {
            try {
                val computed=withContext(Dispatchers.Default) { snapshot.evaluateLab(kind,conditions) }
                if(ticket==generation) {
                    result=computed
                    playing=kind.animated
                    val summary=if(kind==Trial.Structure && conditions.load==0f)
                        "Set an extra load to check bending stress."
                    else if(kind==Trial.Structure) computed.text.lineSequence().drop(3).firstOrNull().orEmpty()
                    else "${kind.title} estimate ready."
                    notice(summary,voice)
                }
            } catch(e:CancellationException) { throw e }
            catch(_:Exception) { if(ticket==generation) notice("Test unavailable for this design.",voice) }
        }
    }
    fun save(voice:Boolean=false) {
        val report=result ?: return notice("Run a test first.",voice)
        if(saving) return
        saving=true
        val entry="$title • ${trial.title} estimate\n${Date()}\n${report.text}"
        scope.launch {
            try {
                records=withContext(Dispatchers.IO) { history.save(entry) }
                notice("Saved to lab history.",voice)
            } catch(e:CancellationException) { throw e }
            catch(_:Exception) { notice("Could not save this result.",voice) }
            finally { saving=false }
        }
    }
    fun workshop() {
        if(title.isBlank()) return notice("Choose a saved project first.",true)
        state.library=projects
        state.visible=true
        state.act(WorkshopAction("open",title))
        close()
    }
    val handler by rememberUpdatedState<(String)->Unit> { body ->
        when {
            body in listOf("close augmented reality","close ar lab","go home") -> close()
            body.startsWith("load ") -> load(body.removePrefix("load ").removePrefix("my ").removePrefix("project "),true)
            body in listOf("place it on my desk","place it on the desk","place it on the table","place it here") -> {
                mode=LabMode.Camera
                move=true
                notice("Camera overlay. Tap the screen to place the model.",true)
            }
            body.startsWith("pause") -> playing=false
            body.startsWith("resume") -> playing=result?.simulation!=null
            body.startsWith("save") && ("test" in body || "result" in body) -> save(true)
            body.endsWith("workshop") && (body.startsWith("send") || body.startsWith("open")) -> workshop()
            body.startsWith("run ") || "stress" in body -> runTest(spokenTrial(body) ?: trial,true)
            else -> notice("Try run a motor simulation or open Workshop.",true)
        }
    }
    DisposableEffect(state) {
        state.labCommand={ handler(it) }
        onDispose { state.labCommand=null }
    }
    Dialog(close,properties=DialogProperties(usePlatformDefaultWidth=false)) {
        Column(Modifier.fillMaxSize().background(Color(0xff020b16)).safeDrawingPadding().padding(10.dp),
            verticalArrangement=Arrangement.spacedBy(6.dp)) {
            Row(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                BoardButton("Home") { close() }
                Box(Modifier.weight(1f)) {
                    LabRow {
                        LabMode.entries.forEach { m ->
                            BoardButton(m.name,mode==m) {
                                mode=m
                                move=false
                                explode=m==LabMode.Inspection
                                if(explode) { playing=false; picked=-1 }
                            }
                        }
                        BoardButton("History") { panel="History" }
                        BoardButton("Workshop") { workshop() }
                    }
                }
                BoardButton("Projects",true) { panel="Projects" }
            }
            LabRow {
                Trial.entries.forEach { kind ->
                    BoardButton(kind.title,kind==trial) { clear(); trial=kind }
                }
            }
            Row(Modifier.weight(1f),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    val isolated=if(mode==LabMode.Inspection && explode) model.parts.getOrNull(picked) else null
                    key(title,mode,reset,isolated) {
                        if(isolated!=null) LabStage(Project(listOf(isolated)),mode,move,false,wire,
                            -1,null,false,false) { picked=-1 }
                        else LabStage(model,mode,move,explode,wire,picked,result?.simulation,playing,slow) { picked=it }
                    }
                    if(title.isBlank()) Box(Modifier.align(Alignment.Center)) { BoardButton("Choose a project") { panel="Projects" } }
                }
                Column(Modifier.fillMaxWidth(.32f).fillMaxHeight().deck()
                    .verticalScroll(rememberScrollState()).padding(12.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
                    Text(title.ifBlank { "J.A.R.V.I.S.  /  LAB" },color=accent,fontSize=19.sp)
                    Text("ESTIMATES ONLY",color=Color(0xffffbb77),fontSize=12.sp)
                    if(message.isNotBlank()) Text(message,color=accent)
                    model.parts.getOrNull(picked)?.let {
                        Text("${it.name} • ${it.material}\n${it.grams.fmt()} g\n${dimensions(it.width,it.height,it.depth)}",color=Color.Yellow)
                    }
                    if(result!=null) {
                        BoardButton("Save results") { save() }
                        Text(result!!.text,color=Color.White)
                    } else if(model.parts.isNotEmpty()) {
                        Text("${model.total.fmt()} g\n${model.extents}\nOrange • centre of mass",color=Color.White)
                    }
                    LabControls(trial,settings) { clear(); settings=it }
                    if(mode==LabMode.Inspection) {
                        BoardButton("All parts",picked<0) { picked=-1; explode=true; playing=false }
                        model.parts.forEachIndexed { i,p ->
                            BoardButton(p.name,picked==i) { picked=i; explode=true; playing=false }
                        }
                    }
                }
            }
            LabRow {
                BoardButton("Run simulation",true) { runTest(trial) }
                if(result?.simulation!=null) {
                    BoardButton(if(playing) "Pause" else "Resume") { playing=!playing; explode=false }
                    BoardButton("¼ speed",slow) { slow=!slow }
                }
                BoardButton(if(move) "Rotate" else "Move",move) { move=!move }
                BoardButton("X-ray",wire) { wire=!wire }
                BoardButton("Explode",explode) { explode=!explode; playing=false }
                BoardButton("Reset") {
                    clear(); reset++; picked=-1; explode=false; move=false; slow=false; settings=Conditions()
                }
            }
        }
        if(panel.isNotEmpty()) AlertDialog(onDismissRequest={panel=""},title={Text(panel)},
            confirmButton={ TextButton(onClick={panel=""}) { Text("Close") } },
            text={
                LazyColumn(verticalArrangement=Arrangement.spacedBy(10.dp)) {
                    if(panel=="Projects") {
                        if(projects.isEmpty()) item { Text("Save a project in Workshop first.") }
                        items(projects.keys.sorted()) { name -> BoardButton(name,name==title) { load(name) } }
                    } else {
                        if(records.isEmpty()) item { Text("Run a test and save the result here.") }
                        items(records) { Text(it); HorizontalDivider() }
                    }
                }
            })
    }
}

@Composable
private fun LabControls(trial:Trial,c:Conditions,change:(Conditions)->Unit) {
    @Composable fun control(label:String,value:Float,range:ClosedFloatingPointRange<Float>,set:(Float)->Conditions) {
        Text("$label  ${value.fmt()}",color=accent)
        Slider(value,{ change(set(it)) },valueRange=range)
    }
    if(trial in listOf(Trial.Gravity,Trial.Balance,Trial.Structure))
        control("Gravity m/s²",c.gravity,0f..25f) { c.copy(gravity=it) }
    if(trial in listOf(Trial.Gravity,Trial.Balance,Trial.Structure,Trial.Water))
        control("Extra load kg",c.load,0f..50f) { c.copy(load=it) }
    if(trial==Trial.Structure)
        control("Stress limit MPa",c.limit,1f..250f) { c.copy(limit=it) }
    if(trial==Trial.Balance) {
        control("Wind ← m/s →",c.wind,-30f..30f) { c.copy(wind=it) }
        control("Static friction",c.friction,0f..1f) { c.copy(friction=it) }
    }
    if(trial==Trial.Temperature) {
        control("Temperature °C",c.temperature,-40f..120f) { c.copy(temperature=it) }
        control("Expansion µm/m·K",c.expansion,0f..200f) { c.copy(expansion=it) }
    }
}
