package com.google.ai.edge.gallery.ui.workshop

import android.content.Context
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.currentStateAsState
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.ai.edge.gallery.ui.llmchat.memoryUnlocked
import java.io.File
import kotlinx.coroutines.*

private val cyan = Color(0xff60eaff)
private val ink = Color(0xff04101e)

internal class WorkshopState(private val context: Context, private val scope: CoroutineScope) {
    var visible by mutableStateOf(false)
    var project by mutableStateOf(Project())
    var library by mutableStateOf(emptyMap<String, Project>())
    var name by mutableStateOf("")
    var message by mutableStateOf("Drag to orbit • Pinch to zoom • Tap a part")
    var saving by mutableStateOf(false)
    var confirm by mutableStateOf<WorkshopAction?>(null)
    var libraryOpen by mutableStateOf(false)
    private val storage = ProjectLibrary(File(context.noBackupFilesDir, "workshop.json"))
    private var savedName = ""
    private var saved by mutableStateOf(Project())
    val dirty get() = saved != project

    suspend fun load() {
        try {
            library = withContext(Dispatchers.IO) { storage.read() }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            message = "Could not load projects."
        }
    }

    fun command(text: String): Boolean {
        val action = workshopCommand(text, visible) ?: return false
        if (context.memoryUnlocked()) act(action)
        return true
    }

    fun act(action: WorkshopAction, approved: Boolean = false) {
        if (saving || confirm != null) return
        visible = true
        val value = action.value.trim()
        val key = library.keys.find { it.equals(value, true) }
        val p = project
        val index = if (value.equals("it", true)) p.selected else p.parts.indexOfFirst { it.name.equals(value, true) }
        if (!approved && ((dirty && action.verb in listOf("new","open","close")) ||
                (action.verb == "save" && key != null && library[key] != p))) {
            confirm = action
            return
        }
        message = ""
        when (action.verb) {
            "close" -> { visible = false; libraryOpen = false; project = saved; name = savedName }
            "new" -> { name = ""; savedName = ""; project = Project(); saved = project; libraryOpen = false }
            "open" -> {
                if (key == null) { message = "Project not found"; return }
                name = key
                savedName = key
                project = library.getValue(key)
                saved = project
                libraryOpen = false
                message = "Opened $key"
            }
            "save" -> {
                if (value.length !in 1..48) { message = "Enter a project name (1–48 characters)"; return }
                saving = true
                scope.launch {
                    try {
                        library = withContext(Dispatchers.IO) { storage.save(key ?: value, p, replace = approved) }
                        saved = p
                        name = key ?: value
                        savedName = name
                        message = "Saved $name on this tablet"
                    } catch (e: Exception) {
                        if (e is CancellationException) throw e
                        message = "Could not save project"
                    } finally { saving = false }
                }
            }
            "add" -> {
                libraryOpen = false
                project = p.add(value)
                if (project == p) message = "Limit of 32 parts per project"
            }
            "show" -> libraryOpen = false
            "rotate" -> project = p.copy(yaw = p.yaw + value.toFloat())
            "colour" -> if (p.current != null) project = p.change { it.copy(colour = value) }
                else message = "Select a part first"
            "select", "widen" -> {
                if (index < 0) { message = "Select an existing part"; return }
                project = p.copy(selected = index)
                if (action.verb == "widen") project = project.change { it.copy(width = (it.width * 2).coerceAtMost(6f)) }
            }
        }
    }
}

@Composable
internal fun rememberWorkshop(): WorkshopState {
    val context = androidx.compose.ui.platform.LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val state = remember { WorkshopState(context, scope) }
    LaunchedEffect(state) { state.load() }
    return state
}

@Composable
internal fun Workshop(state: WorkshopState) {
    val life by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    if (!state.visible || life != Lifecycle.State.RESUMED) return
    fun act(verb: String, value: String = "") = state.act(WorkshopAction(verb, value))
    Dialog(onDismissRequest = { act("close") }, properties = DialogProperties(
        usePlatformDefaultWidth = false, securePolicy = SecureFlagPolicy.SecureOn
    )) {
        Surface(color = ink, contentColor = Color.White, modifier = Modifier.fillMaxSize()) {
            Column(Modifier.safeDrawingPadding().imePadding().padding(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("JARVIS  /  3D", color = cyan, letterSpacing = 1.sp, modifier = Modifier.weight(1f))
                    TextButton(onClick = { state.libraryOpen = !state.libraryOpen }) {
                        Text(if (state.libraryOpen) "Bench" else "Projects", color = cyan)
                    }
                    TextButton(onClick = { act("new") }) { Text("New", color = cyan) }
                    TextButton(onClick = { act("close") }) { Text("Close", color = cyan) }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(state.name, { state.name = it.take(48) }, Modifier.weight(1f),
                        label = { Text("Project name") }, singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White, unfocusedLabelColor = cyan, focusedLabelColor = cyan))
                    TextButton(onClick = { act("save", state.name) }, enabled = !state.saving) {
                        Text(if (state.saving) "Saving…" else if (state.dirty) "Save •" else "Save", color = cyan)
                    }
                }
                if (state.message.isNotBlank()) Text(state.message, color = cyan, fontSize = 13.sp)
                if (state.libraryOpen) {
                    Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                        Text("SAVED ON THIS TABLET   /   ${state.library.size}", Modifier.padding(vertical = 16.dp))
                        if (state.library.isEmpty()) Text("Name your project and tap Save to keep it here.")
                        state.library.forEach { (name, project) ->
                            TextButton(onClick = { act("open", name) }) {
                                Text("$name    •    ${project.parts.size} parts", color = cyan)
                            }
                        }
                    }
                } else {
                    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                        if (maxWidth > maxHeight && maxWidth > 540.dp) {
                            Row {
                                Viewport(state, Modifier.weight(1f).fillMaxHeight())
                                Tools(state, Modifier.width(260.dp).fillMaxHeight())
                            }
                        } else {
                            Column {
                                Viewport(state, Modifier.weight(1f).fillMaxWidth())
                                Tools(state, Modifier.heightIn(max = 210.dp).fillMaxWidth())
                            }
                        }
                    }
                }
            }
        }
        state.confirm?.let { pending ->
            val overwrite = pending.verb == "save"
            AlertDialog(onDismissRequest = { state.confirm = null },
                title = { Text(if (overwrite) "Replace ${pending.value}?" else "Discard unsaved changes?") },
                confirmButton = { TextButton(onClick = {
                    state.confirm = null
                    state.act(pending, true)
                }) { Text(if (overwrite) "Replace" else "Discard") } },
                dismissButton = { TextButton(onClick = { state.confirm = null }) { Text("Cancel") } })
        }
    }
}

@Composable
private fun Tools(state: WorkshopState, modifier: Modifier) {
    val p = state.project
    Column(modifier.verticalScroll(rememberScrollState()).padding(horizontal = 8.dp)) {
        Text("ADD PART", color = cyan, fontSize = 12.sp)
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            listOf("Cube", "Cylinder", "Sphere", "Arm").forEach { shape ->
                TextButton(onClick = { state.act(WorkshopAction("add", shape)) }) { Text(shape, color = Color.White) }
            }
        }
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            TextButton(onClick = { state.project = p.copy(yaw = -30f, pitch = 22f, zoom = 1f) }) { Text("Reset view", color = cyan) }
            p.parts.forEachIndexed { i, part ->
                TextButton(onClick = { state.project = p.copy(selected = i) }) {
                    Text(part.name, color = if (p.selected == i) cyan else Color.White)
                }
            }
        }
        val part = p.current ?: return@Column
        Text("EDIT   /   ${part.name}", color = cyan)
        Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
            colours.forEach { (name, rgb) ->
                Box(Modifier.size(38.dp).clickable { state.act(WorkshopAction("colour", name)) }
                    .semantics { contentDescription = name }.padding(6.dp).background(Color(rgb), CircleShape)
                    .border(1.dp, if (name == part.colour) Color.White else ink, CircleShape))
            }
            TextButton(onClick = { state.project = p.remove() }) { Text("Remove", color = Color(0xffff8792)) }
        }
        @Composable fun axis(label: String, n: Float, range: ClosedFloatingPointRange<Float>, edit: (Part, Float) -> Part) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(label, Modifier.width(58.dp), fontSize = 13.sp)
                Slider(n, { v -> state.project = state.project.change { edit(it, v) } },
                    Modifier.weight(1f), valueRange = range)
                Text("%.1f".format(n), fontSize = 12.sp)
            }
        }
        axis("Width", part.width, .1f..6f) { a,v -> a.copy(width = v) }
        axis("Height", part.height, .1f..6f) { a,v -> a.copy(height = v) }
        axis("Depth", part.depth, .1f..6f) { a,v -> a.copy(depth = v) }
        axis("X", part.x, -7f..7f) { a,v -> a.copy(x = v) }
        axis("Y", part.y, -7f..7f) { a,v -> a.copy(y = v) }
        axis("Z", part.z, -7f..7f) { a,v -> a.copy(z = v) }
    }
}

@Composable
private fun Viewport(state: WorkshopState, modifier: Modifier) {
    val p = state.project
    val faces = remember(p.parts, p.yaw, p.pitch) { p.faces() }
    val latestFaces by rememberUpdatedState(faces)
    Box(modifier.background(Color(0xff081d30), RoundedCornerShape(14.dp))) {
        Canvas(Modifier.fillMaxSize().semantics { contentDescription = "3D project. Drag to rotate and pinch to zoom." }
            .pointerInput(state) {
                detectTransformGestures { _, pan, zoom, _ ->
                    val old = state.project
                    state.project = old.copy(yaw = old.yaw + pan.x * .35f,
                        pitch = (old.pitch - pan.y * .35f).coerceIn(-89f,89f),
                        zoom = (old.zoom * zoom).coerceIn(.18f, 5f))
                }
            }.pointerInput(state) {
                detectTapGestures { tap ->
                    val old = state.project
                    val scale = minOf(size.width, size.height) * old.zoom / 5
                    val hit = latestFaces.lastOrNull {
                        it.contains((tap.x - size.width / 2f) / scale, (tap.y - size.height / 2f) / scale)
                    }
                    state.project = old.copy(selected = hit?.index ?: -1)
                }
            }) {
            val scale = size.minDimension * p.zoom / 5
            val grid = 28.dp.toPx()
            val line = cyan.copy(alpha = .08f)
            for (i in 0..(size.width/grid).toInt()) {
                val x = center.x % grid + grid*i
                drawLine(line, Offset(x,0f), Offset(x,size.height))
            }
            for (i in 0..(size.height/grid).toInt()) {
                val y = center.y % grid + grid*i
                drawLine(line, Offset(0f,y), Offset(size.width,y))
            }
            drawCircle(cyan.copy(alpha = .14f), size.minDimension*.41f, style = Stroke(1.dp.toPx()))
            faces.forEach { face ->
                val part = p.parts[face.index]
                val rgb = Color(colours.getValue(part.colour))
                val path = Path()
                face.vertices.forEachIndexed { i, point ->
                    val x = center.x + point.x*scale
                    val y = center.y + point.y*scale
                    if (i == 0) path.moveTo(x,y) else path.lineTo(x,y)
                }
                path.close()
                val shade = face.shade
                drawPath(path, Color(rgb.red*shade, rgb.green*shade, rgb.blue*shade))
                val selected = face.index == p.selected
                drawPath(path, if (selected) Color.White.copy(alpha = if (part.shape == "Cube") .9f else .24f)
                    else rgb.copy(alpha = .34f), style = Stroke(if (selected) 1.4f else 1f))
            }
        }
        if (p.parts.isEmpty()) {
            TextButton(onClick = { state.act(WorkshopAction("add","Arm")) }, modifier = Modifier.align(Alignment.Center)) {
                Text("+  Build a robotic arm", color = cyan)
            }
        }
        Text("${p.parts.size} PARTS    /    ${(p.zoom*100).toInt()}%", Modifier.align(Alignment.BottomStart).padding(12.dp),
            color = cyan, fontSize = 11.sp)
    }
}
