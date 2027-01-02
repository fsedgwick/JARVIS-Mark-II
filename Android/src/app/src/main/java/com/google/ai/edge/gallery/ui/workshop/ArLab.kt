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
    var model by remember { mutableStateOf(labDemo()) }
    var drawer by remember { mutableStateOf(false) }
    var tools by remember { mutableStateOf(false) }
    var focus by remember { mutableStateOf(false) }
    var mode by remember { mutableStateOf(LabMode.Virtual) }
    var panel by remember { mutableStateOf("") }
    var trial by remember { mutableStateOf(Trial.Motors) }
    var settings by remember { mutableStateOf(Conditions()) }
    var result by remember { mutableStateOf<LabResult?>(null) }
    var playing by remember { mutableStateOf(false) }
    var slow by remember { mutableStateOf(false) }
    var explode by remember { mutableStateOf(false) }
    var hologram by remember { mutableStateOf(false) }
    var wire by remember { mutableStateOf(false) }
    var grip by remember { mutableStateOf<LabGrip?>(null) }
    var fitting by remember { mutableStateOf(false) }
    var hands by remember { mutableStateOf(false) }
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
        grip=null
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
        drawer=false
        title=key
        model=projects.getValue(key)
        fitting=model.bodyPlacement in bodySites
        if(fitting) {
            move=false
            if(!mode.manualCamera) mode=LabMode.Camera
            hands=false
            grip=null
            wire=false
        }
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
                    drawer=true
                    focus=false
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
        val entry="${title.ifBlank { "Demo arm" }} • ${trial.title} estimate\n${Date()}\n${report.text}"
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
    fun operate(action:WorkshopAction,voice:Boolean=false) {
        val (next,feedback)=model.copy(selected=picked).joint(action)
        clear()
        explode=false
        model=next
        notice(feedback,voice)
    }
    val handler by rememberUpdatedState<(String)->Unit> { body ->
        val joint=motionCommand(body)?.takeIf { it.verb in setOf("lift","swing","grip","drive") }
        when {
            joint!=null -> operate(joint,true)
            body in listOf("close augmented reality","close ar lab","go home") -> close()
            body.startsWith("load ") -> load(body.removePrefix("load ").removePrefix("my ").removePrefix("project "),true)
            body in listOf("place it on my desk","place it on the desk","place it on the table","place it here") -> {
                grip=null
                mode=LabMode.AR
                move=true
                notice("Scan the desk and tap the surface.",true)
            }
            body=="turn off hand tracking" -> { hands=false; fitting=false }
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
    val demo=title.isBlank()
    val name=if(demo) "Robotic arm  /  Demo" else title
    val summary=remember(model) { "${model.parts.size} PARTS   /   ${model.total.fmt()} g\n${model.extents}" }
    Dialog({ if(panel.isNotEmpty()) panel="" else if(drawer) drawer=false else close() },properties=DialogProperties(usePlatformDefaultWidth=false)) {
        Box(Modifier.fillMaxSize().background(Color(0xff020b16)).safeDrawingPadding()) {
            val isolated=if(mode==LabMode.Inspection && explode) model.parts.getOrNull(picked) else null
            key(title,reset,isolated) {
                if(isolated!=null) LabStage(Project(listOf(isolated)),mode,move,false,wire,
                    -1,null,false,false,focus,hands,null,hologram) { picked=-1 }
                else LabStage(model,mode,move,explode,wire,picked,result?.simulation,playing,slow,focus,hands,grip,hologram,fitting && mode.manualCamera) { picked=it }
            }
            if(!focus) {
                Row(Modifier.fillMaxWidth().padding(12.dp).glass().padding(horizontal=6.dp),
                    verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                    HudKey("Home") { close() }
                    HudKey(when(mode) { LabMode.Camera -> "Rear"; LabMode.AR -> "AR • 1:1"; else -> mode.name }+"  ▾",panel=="View") { panel="View" }
                    Column(Modifier.weight(1f),horizontalAlignment=Alignment.CenterHorizontally) {
                        Text("JARVIS   /   AR WORKSHOP",color=accent,fontSize=11.sp,letterSpacing=2.sp,maxLines=1)
                        Text(name,color=Color.White,fontSize=16.sp,maxLines=1)
                    }
                    if(mode.manualCamera && model.bodyPlacement in bodySites) HudKey("Try on",fitting) {
                        fitting=!fitting
                        hands=false
                        grip=null
                        wire=false
                        move=false
                    }
                    if(mode==LabMode.AR || mode.manualCamera) HudKey("Hands",hands) { fitting=false; hands=!hands }
                    HudKey("Projects") { panel="Projects" }
                }
                if(tools || picked>=0 || message.isNotBlank()) {
                    Column(Modifier.padding(start=14.dp,top=78.dp).widthIn(max=224.dp).glass().padding(10.dp)) {
                        if(tools) Text(summary,color=Color(0xffb6e6ff),fontSize=12.sp,lineHeight=18.sp)
                        model.parts.getOrNull(picked)?.let {
                            Text("${it.name}  /  ${it.material}\n${it.grams.fmt()} g   •   ${dimensions(it.width,it.height,it.depth)}",color=accent,fontSize=13.sp)
                        }
                        if(message.isNotBlank()) Text(message,color=Color.White,fontSize=12.sp,maxLines=3)
                    }
                }
                Row(Modifier.align(Alignment.BottomCenter).padding(10.dp).glass().padding(5.dp),
                    verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(5.dp)) {
                    HudKey("Interact",grip!=null) {
                        fitting=false
                        if(grip!=null) { grip=null; message="" }
                        else {
                            clear()
                            drawer=false; panel=""; move=false; explode=false
                            message="Press or pinch a part • drag and release"
                            grip=LabGrip(model) { scene,label ->
                                if(grip!=null) { model=scene; picked=scene.selected; message=label }
                            }
                        }
                    }
                    Box(Modifier.weight(1f,fill=false)) {
                        LabRow {
                            HudKey(if(move) "Rotate" else "Move",move) { fitting=false; grip=null; move=!move }
                            HudKey("Parts",panel=="Parts") { grip=null; drawer=false; panel=if(panel=="Parts") "" else "Parts" }
                            if(result?.simulation!=null) HudKey(if(playing) "Pause" else "Resume",playing) { playing=!playing; explode=false }
                            else HudKey("Run simulation",true) { runTest(trial) }
                            HudKey("${trial.title}  ▴",drawer) { panel=""; drawer=!drawer }
                        }
                    }
                    HudKey("Tools",tools) { tools=!tools }
                }
                if(tools) Box(Modifier.align(Alignment.BottomCenter).padding(bottom=148.dp).glass()) {
                    LabRow {
                        HudKey("Hologram",hologram) { hologram=!hologram; wire=false }
                        HudKey("X-ray",wire) { fitting=false; wire=!wire; hologram=false }
                        HudKey("Explode",explode) { grip=null; explode=!explode; playing=false; picked=-1 }
                        HudKey("¼ speed",slow) { slow=!slow }
                        HudKey("History") { panel="History" }
                        HudKey("Workshop") { workshop() }
                        HudKey("Reset") {
                            model=projects[title] ?: labDemo()
                            clear(); reset++; picked=-1; explode=false; move=false; slow=false; settings=Conditions()
                        }
                    }
                }
            }
            HudKey(if(focus) "Show HUD" else "Focus",focus,Modifier.align(Alignment.TopEnd).padding(top=76.dp,end=12.dp).glass()) {
                panel=""
                focus=!focus
                drawer=false
            }
            androidx.compose.animation.AnimatedVisibility(drawer,Modifier.align(Alignment.CenterEnd),
                enter=androidx.compose.animation.slideInHorizontally { it },
                exit=androidx.compose.animation.slideOutHorizontally { it }) {
                Column(Modifier.padding(top=66.dp,bottom=82.dp,end=10.dp).width(310.dp).fillMaxHeight()
                    .glass().padding(10.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment=Alignment.CenterVertically) {
                        Text("TESTS  /  ESTIMATES",Modifier.weight(1f),color=accent,letterSpacing=1.sp)
                        HudKey("Hide") { drawer=false }
                    }
                    Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(6.dp)) {
                        result?.let {
                            HudKey("Save results") { save() }
                            Text(it.text,color=Color.White,fontSize=14.sp)
                        }
                        Trial.entries.chunked(2).forEach { pair ->
                            Row(horizontalArrangement=Arrangement.spacedBy(4.dp)) {
                                pair.forEach { kind ->
                                    HudKey(kind.title,kind==trial,Modifier.weight(1f)) { clear(); trial=kind }
                                }
                            }
                        }
                        LabControls(trial,settings) { clear(); settings=it }
                        if(mode==LabMode.Inspection) {
                            HudKey("All parts",picked<0) { picked=-1; explode=true; playing=false }
                            model.parts.forEachIndexed { i,p ->
                                HudKey(p.name,picked==i) { picked=i; explode=true; playing=false }
                            }
                        }
                    }
                }
            }
            if(panel=="Parts") Column(Modifier.align(Alignment.CenterEnd).padding(top=68.dp,bottom=82.dp,end=8.dp)
                .width(244.dp).glass().padding(8.dp)) {
                HudKey("Hide parts") { panel="" }
                LazyColumn(verticalArrangement=Arrangement.spacedBy(6.dp)) {
                        if(model.parts.any { it.role()=="Elbow" }) item {
                            Column {
                                Row {
                                    HudKey("Raise") { operate(WorkshopAction("lift",amount=15f)) }
                                    HudKey("Lower") { operate(WorkshopAction("lift",amount=-15f)) }
                                }
                                Row {
                                    HudKey("Left") { operate(WorkshopAction("swing",amount=15f)) }
                                    HudKey("Right") { operate(WorkshopAction("swing",amount=-15f)) }
                                }
                            }
                        }
                        if(model.parts.any { it.role()=="Wrist" || it.shape=="Claw" }) item {
                            Row {
                                HudKey("Open claw") { operate(WorkshopAction("grip","open")) }
                                HudKey("Close claw") { operate(WorkshopAction("grip","close")) }
                            }
                        }
                        if(model.parts.getOrNull(picked)?.shape in drives) item {
                            HudKey("Turn drive") { operate(WorkshopAction("drive",amount=45f)) }
                        }
                        items(model.parts.size) { i ->
                            val part=model.parts[i]
                            HudKey("${part.name}  /  ${part.material}",i==picked) { picked=i; panel="" }
                        }

                }
            }
        }
        if(panel.isNotEmpty() && panel!="Parts") AlertDialog(onDismissRequest={panel=""},title={Text(panel)},
            confirmButton={ TextButton(onClick={panel=""}) { Text("Close") } },
            containerColor=Color(0xff081b29),titleContentColor=accent,textContentColor=Color.White,
            text={
                LazyColumn(verticalArrangement=Arrangement.spacedBy(10.dp)) {
                    if(panel=="View") {
                        items(LabMode.entries.toList()) { m ->
                            HudKey(when(m) {
                                LabMode.AR -> "AR • 1:1   /   Track surface"
                                LabMode.Camera -> "Rear   /   Manual placement"
                                LabMode.Front -> "Front   /   Mirror"
                                else -> m.name
                            },mode==m,Modifier.fillMaxWidth()) {
                                grip=null; mode=m; fitting=m.manualCamera && model.bodyPlacement in bodySites && !hands; if(fitting) wire=false; panel=""; drawer=false; tools=false; move=false
                                explode=m==LabMode.Inspection
                                if(explode) { playing=false; picked=-1 }
                            }
                        }
                    } else if(panel=="Projects") {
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

private fun Modifier.glass()=background(Color(0xcb0c1823),androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
    .border(1.dp,accent.copy(.35f),androidx.compose.foundation.shape.RoundedCornerShape(12.dp))

@Composable
internal fun HudKey(label:String,active:Boolean=false,modifier:Modifier=Modifier,click:()->Unit) {
    val shape=androidx.compose.foundation.shape.RoundedCornerShape(8.dp)
    Box(modifier.heightIn(min=48.dp).background(if(active) accent else Color.Transparent,shape)
        .clickable(onClick=click).padding(horizontal=12.dp,vertical=6.dp),
        contentAlignment=Alignment.Center) {
        Text(label,color=if(active) Color(0xff001529) else Color(0xffc5f7ff),fontSize=14.sp,maxLines=1)
    }
}
