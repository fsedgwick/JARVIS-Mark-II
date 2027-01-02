package com.google.ai.edge.gallery.ui.workshop

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalDensity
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
import androidx.compose.ui.graphics.graphicsLayer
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

internal class WorkshopState(
    private val storage: ProjectLibrary,
    private val scope: CoroutineScope,
    private val unlocked: () -> Boolean,
) {
    var searchFocused by mutableStateOf(false)
    var search by mutableStateOf("")
    var brush by mutableStateOf("Cursor")
    var paint by mutableStateOf("purple")
    var diameter by mutableFloatStateOf(15f)
    var through by mutableStateOf(false)
    val drawing get() = tool=="Tools" && brush!="Cursor"
    var snapping by mutableStateOf(true)
    var micActive by mutableStateOf(false)
    var speaking by mutableStateOf(false)
    var level by mutableFloatStateOf(0f)
    var focused by mutableStateOf(false)
    var showLines by mutableStateOf(false)
        private set

    fun toggleLines() {
        if(project.measurements.isEmpty()) return
        showLines=!showLines
        if(showLines) {
            running=false
            explode=false
        }
    }

    var testing by mutableStateOf(false)
    var labCommand: ((String)->Unit)? = null
    var weighing by mutableStateOf(false)
    var scaleCommand: ((ScaleVoice)->Unit)? = null
    var measuring by mutableStateOf(false)
    var boardCommand: ((MeasurementVoice)->Unit)? = null
    var wireframe by mutableStateOf(true)
    var spreadAmount by mutableFloatStateOf(1f)
    var explode by mutableStateOf(false)
    var tool by mutableStateOf("Add")
    var transition by mutableStateOf<Transition?>(null)
    private var displayed by mutableStateOf(false)
    var visible: Boolean
        get()=displayed
        set(value) {
            displayed=value
            if(!value) showLines=false
        }
    var project by mutableStateOf(Project())
    var library by mutableStateOf(emptyMap<String, Project>())
    var name by mutableStateOf("")
    var message by mutableStateOf("Try “Hey Jarvis, add a steel cylinder”. Drag a part to move it. Pinch to zoom.")
    var saving by mutableStateOf(false)
    var confirm by mutableStateOf<WorkshopAction?>(null)
    var libraryOpen by mutableStateOf(false)
    private var savedName = ""
    private var saved by mutableStateOf(Project())
    val dirty get() = saved != project

    suspend fun load() {
        try {
            library = withContext(Dispatchers.IO) { storage.read() }
            library[savedName]?.let { disk ->
                if (saved.copy(measurements=disk.measurements,weights=disk.weights)==disk) {
                    project=project.copy(measurements=disk.measurements,weights=disk.weights)
                    previous=previous?.copy(measurements=disk.measurements,weights=disk.weights)
                    saved=disk
                }
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            message = "Could not load projects."
        }
    }

    var returnHome: () -> Unit = {}
    var speak: (String) -> Boolean = { false }

    var previous by mutableStateOf<Project?>(null)
    var shopping by mutableStateOf(false)
    var market by mutableStateOf(Market.AU)
    var listings by mutableStateOf<Map<String, com.google.ai.edge.gallery.ui.llmchat.WebHit>>(emptyMap())
    var checking by mutableStateOf(false)
    private var lookup: Job? = null
    private var pendingVoice = false

    fun stamp(face: Face,x: Float,y: Float,trail: List<StrokeHit> = emptyList()) {
        if (building || saving || !unlocked() || carvingJob?.isActive==true) return
        cancelAdvice()
        val scene=project
        if (brush=="Paint") {
            project=scene.copy(selected=face.index).change { it.copy(colour=paint) }
            if (project.parts!=scene.parts) previous=scene
            message="Painted ${project.current?.name} $paint"
        } else if (brush=="Crater") {
            val width=diameter
            val slot=through
            val stroke=trail.toList()
            message="Carving…"
            carvingJob=scope.launch {
                val (result,notice)=withContext(Dispatchers.Default) {
                    scene.carve(face,x,y,width,slot,stroke)
                }
                if (project!=scene || !unlocked() || !visible || saving) return@launch
                if (result!=scene) previous=scene
                project=result
                message=notice
            }
        }
    }

    fun updatePart(edit: (Part) -> Part) {
        previous = project
        running=false
        project = project.change(edit).follow(project)
    }

    fun manage(old: String, replacement: String?) {
        if (saving) return
        saving=true
        scope.launch {
            try {
                library=withContext(Dispatchers.IO) { storage.manage(old,replacement) }
                if (savedName==old) {
                    savedName=replacement.orEmpty()
                    if (name==old) name=savedName
                    if (replacement==null) saved=Project()
                }
                message=if (replacement==null) "Deleted $old" else "Renamed $old to $replacement"
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                message="Could not update saved projects."
            } finally { saving=false }
        }
    }

    var guided by mutableStateOf(false)
    var building by mutableStateOf(false)
    var weightDialog by mutableStateOf(false)
    var running by mutableStateOf(false)
    var history: () -> List<String> = { emptyList() }
    var plan: suspend (List<String>) -> String = { "" }
    private var planning: Job? = null

    fun listening() = guided && visible && unlocked()

    var answer: suspend (String) -> String = { "" }
    var thinking by mutableStateOf(false)
    private var advice: Job? = null
    private var exchange = ""

    var carvingJob: Job? = null
        private set
    private fun cancelAdvice() {
        advice?.cancel()
        thinking=false
    }

    private var suggestion:WorkshopAction?=null
    private var proposedScene: Project? = null
    private var priorRequest: Pair<Project,String>? = null
    private fun ask(question: String, voice: Boolean, editing: Boolean=false, scene: Project=project, newTitle:String="") {
        if (priorRequest?.first?.sameDesign(scene)!=true) exchange=""
        suggestion=null
        priorRequest=scene to question
        val title=name
        val context=exchange
        thinking=true
        message=if(editing) "Checking the requested edit…" else "Reviewing the current design…"
        advice=scope.launch {
            val response=try {
                val target=if(newTitle.isEmpty()) scene else Project()
                val prompt=if(editing) target.editPrompt(question,if(newTitle.isEmpty()) context else "") else scene.questionPrompt(title,question,context)
                withTimeoutOrNull(45000L) {
                    val first=answer(prompt).trim()
                    if(editing && isBuildRequest(question) && modelRefusal(first)) {
                        // Retry as a standalone design. Only the validated proposal can be applied.
                        plan(listOf("User: $question")).trim()
                    } else first
                }.orEmpty()
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                ""
            }
            ensureActive()
            thinking=false
            if (!visible || !unlocked()) return@launch
            if (!scene.sameDesign(project)) {
                report("Parts or settings changed while I was checking. Please repeat the edit.",voice)
                return@launch
            }
            if (editing) {
                if (saving || building || confirm!=null) return@launch
                if ((if(newTitle.isEmpty()) scene else Project()).proposedEdit(response)==null) {
                    if(isBuildRequest(question)) report("Nothing changed. I couldn't get a complete build plan. What should the main part be?",voice)
                    else report("Nothing changed. Which part and what adjustment? Try ‘make the cylinder 5 millimetres wider’.",voice)
                    return@launch
                }
                proposedScene=scene
                confirm=WorkshopAction("proposal",response,projectTitle=newTitle)
                pendingVoice=voice
                report("Apply this edit? $response. Say confirm or cancel.",voice)
                return@launch
            }
            if(modelRefusal(response) && Regex("""(?i)\b(?:workshop|workspace|generate|build|create|modify|edit|design|model|physical|access)\b""").containsMatchIn(response)) return@launch report(workshopHelp,voice)
            suggestion=scene.adviceEdit(response)
            exchange=question.take(200)+" "+response.take(400)
            report(response.ifBlank { "I couldn't review this design. Please try again or name a part to edit." },voice)
        }
    }

    fun endSession() {
        focused=false
        explode=false
        carvingJob?.cancel()
        cancelAdvice()
        if (confirm?.verb=="proposal") confirm=null
        proposedScene=null
        priorRequest=null
        exchange=""
        lastRequest=""
        planning?.cancel()
        building=false
        guided=false
        running=false
    }

    private fun draft(voice: Boolean) {
        val dialogue = history()
        guided=true
        val snapshot=project
        val title=name
        building=true
        message="Building from ${dialogue.size} recent chat messages…"
        planning=scope.launch {
            val lastDesign=dialogue.lastOrNull { it.startsWith("User: ") }?.removePrefix("User: ")
            val known=lastDesign?.let { assemblyRequest(it) }
            val output = try {
                if(known!=null && known!="stage") requireNotNull(lastDesign)
                else if (dialogue.isEmpty()) "" else withTimeoutOrNull(60000) { plan(dialogue) }.orEmpty()
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                ""
            }
            ensureActive()
            building=false
            if (!visible || !unlocked()) return@launch endSession()
            if (!snapshot.sameDesign(project) || title!=name || saving) return@launch report("The project changed. Please try again.",voice)
            val (result, skipped) = draftFrom(output.lines())
            val fallback=result.parts.isEmpty()
            if(fallback && output.lines().any { it.trim().startsWith("PART ",true) })
                return@launch report("I couldn't fit or connect the full design. Nothing changed. Try fewer components.",voice)
            val local=if (fallback && !output.trim().equals("NONE",true)) describedAssembly(dialogue) else null
            val next=local ?: if (fallback && !output.trim().equals("NONE",true)) draftFrom(suggestedParts(dialogue)).first else result
            if (next.parts.isEmpty()) return@launch report("I need a starting shape. Try saying add a cylinder.",voice)
            exchange=""
            project=next
            previous=null
            saved=Project()
            name=""
            savedName=""
            tool="Parts"
            val note=when {
                local!=null -> "I used your last matching description. Please check the layout."
                fallback -> "I could only match part names. Check their placement."
                skipped>0 -> "I skipped $skipped unsupported or unchanged steps."
                else -> "Please check the layout."
            }
            report("Draft ready with ${next.parts.size} parts. $note",voice)
        }
    }

    fun report(text: String, voice: Boolean) {
        message = if (guided && confirm==null) "$text Any adjustments, sir?" else text
        if (voice && unlocked()) speak(message)
    }

    fun shop(voice: Boolean) {
        if (project.parts.isEmpty()) return report("Add a part first.",voice)
        lookup?.cancel()
        shopping = true
        libraryOpen = false
        listings = emptyMap()
        checking = true
        val materials = project.supplies(market)
        report("Checking Amazon for " + materials.joinToString { it.material } + ".",voice)
        lookup = scope.launch {
            listings = materials.map { supply -> async { supply.material to supply.findListing() } }
                .awaitAll().mapNotNull { (key,hit) -> hit?.let { key to it } }.toMap()
            checking = false
            if (!shopping) return@launch
            val prices = materials.mapNotNull { s ->
                listings[s.material]?.let { "${s.material} ${s.price(it)} per listing" }
            }
            report(if (prices.isEmpty()) "Amazon links are ready. I couldn't verify prices."
                else "Search estimates in ${market.unit}: ${prices.joinToString()}. Check pack sizes and current prices.", voice)
        }
    }

    var lastRequest by mutableStateOf("")
        private set

    fun setCamera(label:String) {
        val start=project
        project=start.cameraView(label)
        if(!running && !explode && start!=project) transition=Transition(start,project,WorkshopAction("orbit"))
    }

    private fun saveBuild(title:String,next:Project?,voice:Boolean) {
        if(next==null || next.parts.isEmpty()) return report("I couldn't build that project. Nothing changed.",voice)
        if(carvingJob?.isActive==true) return report("Please finish carving first.",voice)
        cancelAdvice()
        visible=true
        val original=project
        val originalName=name
        val draft=if(dirty && original.parts.isNotEmpty()) originalName to original else null
        saving=true
        scope.launch {
            try {
                val (key,entries)=withContext(Dispatchers.IO) { storage.saveBuild(title,next,draft) }
                library=entries
                if(!visible || !unlocked() || project!=original || name!=originalName) {
                    if(visible && unlocked()) report("Saved $key under Projects. Your current design stayed open.",voice)
                    return@launch
                }
                shopping=false
                libraryOpen=false
                running=false
                explode=false
                transition=null
                previous=Project()
                project=next
                saved=next
                name=key
                savedName=key
                tool=if(next.parts.any { it.shape=="Servo" }) "Motion" else "Parts"
                if(voice) guided=true
                report("Built and saved $key as a new project.",voice)
            } catch(e:Exception) {
                if(e is CancellationException) throw e
                report("Couldn't save a new project. Your original stays open.",voice)
            } finally { saving=false }
        }
    }

    fun command(text: String, voice: Boolean = false): Boolean {
        if(voice && (testing || opensLab(text))) {
            when {
                !unlocked() -> speak("Unlock the tablet to use the lab.")
                measuring || weighing -> speak("Close the current tool first.")
                opensLab(text) -> { testing=true; speak("Augmented reality is open.") }
                else -> labCommand?.invoke(requestBody(text)) ?: speak("The lab is opening.")
            }
            return true
        }
        if(voice) scaleVoice(text,weighing)?.let { action ->
            when {
                !unlocked() -> speak("Unlock the tablet to use the scale.")
                measuring -> speak("Close Online Measurements before opening the scale.")
                action==ScaleVoice.Open -> {
                    weighing=true
                    speak("Virtual weight is open.")
                }
                !weighing -> speak("The scale is already closed.")
                else -> scaleCommand?.invoke(action) ?: speak("Please wait for the scale.")
            }
            return true
        }
        if(voice) measurementVoice(text,measuring)?.let { action ->
            when {
                !unlocked() -> speak("Unlock your tablet to use Online Measurements.")
                weighing -> speak("Close virtual weight before opening Online Measurements.")
                action==MeasurementVoice.Open -> {
                    measuring=true
                    speak("Online Measurements is open.")
                }
                !measuring -> speak("Online Measurements is already closed.")
                else -> boardCommand?.invoke(action) ?: speak("Please wait for the measuring board.")
            }
            return true
        }
        if(visible && unlocked()) {
            val close=Regex("""close (?:the |my |this )?project(?: (.+))?""").matchEntire(requestBody(text))
            if(close!=null) {
                if(building) report("Please wait for the build to finish.",voice)
                else act(WorkshopAction("closeProject",close.groupValues[1]),voice=voice)
                return true
            }
        }
        val launch=if(!visible) workshopLaunch(text) else null
        if(launch!=null) {
            if(!unlocked()) {
                if(voice) speak("Unlock your tablet to build in Workshop.")
                return true
            }
            visible=true
            if(voice) guided=true
            if(saving || building || confirm!=null) {
                report(if(confirm!=null) "Please confirm or cancel." else "Please wait for the current project to finish.",voice)
                return true
            }
        }
        val routed=workshopRequest(launch ?: text,visible) ?: launch
        if(routed=="workshop help" && unlocked() && confirm==null && !building && !saving) {
            visible=true
            if(voice) guided=true
            report(workshopHelp,voice)
            return true
        }
        if(visible && unlocked() && !saving && !building && confirm==null && copyBuildRequest(requestBody(text)) && project.parts.isNotEmpty()) {
            lastRequest=text.take(500)
            saveBuild(name.ifBlank { "Model" },project,voice)
            return true
        }
        val fresh=projectBuild(routed ?: text)
        val command = fresh?.first ?: routed ?: if (visible && savedName.isNotEmpty()) {
            text.replace(Regex("(?i) (?:to|in|on) (?:the )?project " + Regex.escape(savedName) + "[.!?]*$"),"")
        } else text
        val cleaned = if (visible) command.trim().trimEnd('.', '!', '?', ',').replace(
            Regex("(?i) (?:to|into|in|on) (?:(?:my|this|the|our|the current) )?(?:project|design|model|workshop|workspace|workbench|scene)(?: please)?$"), ""
        ) else command
        val body=requestBody(cleaned)
        if(unlocked() && !building && !saving && confirm==null) assemblyRequest(body)?.let { kind ->
            if(visible || kind!="stage") {
                lastRequest=text.take(500)
                if(fresh!=null && kind!="stage") saveBuild(if(kind=="garage") "Garage door" else fresh.second,Project().generate(kind),voice)
                else act(WorkshopAction("generate",kind),voice=voice)
                return true
            }
        }
        if(unlocked() && !building && !saving && confirm==null) presentationCommand(body)?.let {
            lastRequest=text.take(500)
            act(it,voice=voice)
            return true
        }
        if (visible && unlocked() && confirm==null && !building && !saving) {
            val view=body.removePrefix("show ").removePrefix("the ").removeSuffix(" view")
            val percent=Regex("""expand(?: the model| it)?(?: to)? ([0-9]{1,3}) *(?:percent|%)""")
                .matchEntire(view)?.groupValues?.get(1)?.toIntOrNull()
            if(percent!=null) {
                if(project.parts.size<2 || percent !in 10..100) report("Use 10 to 100 percent with at least two parts.",voice)
                else {
                    running=false
                    spreadAmount=percent/100f
                    explode=true
                    report("Expanded to $percent percent.",voice)
                }
                return true
            }
            val status=when(view) {
                "wireframe","wire frame" -> { wireframe=true; "Wireframe view." }
                "solid" -> { wireframe=false; "Solid view." }
                "full screen","fullscreen","hide controls","hologram mode" -> {
                    focused=true
                    shopping=false
                    libraryOpen=false
                    if(view=="hologram mode") wireframe=true
                    "Full screen."
                }
                "controls","exit full screen","exit fullscreen","restore controls" -> { focused=false; "Controls restored." }
                "expand","expand mode","enter expand mode","turn on expand mode","expand the model","expand it","expand this model",
                "separate all the components","separate the parts","separate everything","explode","exploded","explode the model" -> {
                    spreadAmount=1f
                    explode=project.parts.size>1
                    if(explode) { running=false; "Exploded view." } else "Add at least two parts first."
                }
                "collapse","collapse the model","exit expand mode","collapse it","assemble","assembled","reassemble","reassemble everything" -> { explode=false; "Assembled view." }
                "arm controls","motion controls" -> { tool="Motion"; "Motion controls." }
                "front","top","side","3d" -> {
                    setCamera(view)
                    "$view view."
                }
                else -> null
            }
            if(status!=null) {
                lastRequest=text.take(500)
                report(status,voice)
                return true
            }
        }
        if(visible && unlocked() && !saving && !building && confirm==null) {
            flightAdvice(body)?.let { goal ->
                cancelAdvice()
                lastRequest=text.take(500)
                priorRequest=project to text
                suggestion=goal
                exchange="I can check whether a virtual balance adjustment reduces estimated tilt. This cannot guarantee level flight. Say do that yourself to try it."
                report(exchange,voice)
                return true
            }
        }
        if(visible && unlocked() && !saving && !building && confirm==null && weightAdvice.matches(body)) {
            cancelAdvice()
            val option=project.lighterOption()
            priorRequest=project to text
            suggestion=option?.first
            exchange=option?.second.orEmpty()
            report(option?.second ?: "Which part should I make lighter?",voice)
            return true
        }
        val follow=visible && followThrough.matches(body)
        if (follow && unlocked() && !building && confirm==null && !saving) {
            cancelAdvice()
            val prior=priorRequest
            if (prior==null || !prior.first.sameDesign(project)) {
                report("Which part should I change, and how?",voice)
                return true
            }
            val (scene,request)=prior
            val original=requestBody(request).replaceFirst(instructionPrefix,"")
            // The user is approving the last visible suggestion for its original target.
            val step=flightAdvice(requestBody(request)) ?: scene.proposedEdit(original) ?: suggestion
            if (step!=null) {
                project=project.copy(selected=scene.selected)
                act(step,voice=voice)
            } else ask(original,voice,true,scene)
            return true
        }
        if(visible && unlocked() && !building && confirm==null) quickAddition(body)?.let {
            lastRequest=text.take(500)
            act(it,voice=voice)
            return true
        }
        val explicitBench = !visible && routed!=null
        val spoken = spokenBuild(requestBody(command),visible || explicitBench)
        val build=openingBuild(requestBody(command)) ?: routed?.takeIf { explicitBench && spoken==null }
        val editing=build!=null || (visible && editIntent(body))
        val compound=body.replace(Regex("""[,]? and (?=(?:make|move|rotate|paint|add|change|set|adjust|increase|reduce|decrease|resize|connect) )""")," then ")
        val adviceOnly=visible && Regex("""^(?:how (?:can|could|do|would|should) (?:i|we)|should i|tell me how|explain|don't|do not|what if|what would)\b""").containsMatchIn(body)
        val action=when {
            adviceOnly -> null
            visible && confirm?.verb=="proposal" && ((follow && !body.startsWith("no")) || body in setOf("yes","yes please","apply")) -> WorkshopAction("confirm")
            visible && confirm?.verb=="proposal" && body in setOf("no","no thanks") -> WorkshopAction("cancel")
            spoken!=null -> spoken
            build!=null && workshopCommand(command,visible)?.verb!="draft" -> null
            editing && compound!=body -> workshopCommand(compound,true)
            else -> workshopCommand(command,visible)
                ?: cleaned.takeIf { it!=command }?.let { workshopCommand(it,true) }
                ?: body.takeIf { editing }?.let { workshopCommand(it,true) }
        }?.takeUnless { editing && it.verb=="measure" && !body.startsWith("give") }
        if(fresh!=null && (visible || build!=null || action!=null) && unlocked() && !building && !saving && confirm==null) {
            lastRequest=text.take(500)
            visible=true
            if(voice) guided=true
            if(action!=null && action.verb in setOf("add","sequence")) {
                saveBuild(fresh.second,Project().edit(action).first.fitAdditions(),voice)
                return true
            }
            if(action==null) {
                cancelAdvice()
                ask(build ?: body,voice,true,newTitle=fresh.second)
                return true
            }
        }
        if (action==null && build!=null && unlocked() && !building && !saving && confirm==null) {
            visible=true
            if (voice) guided=true
            lastRequest=text.take(500)
            cancelAdvice()
            ask(build,voice,true)
            return true
        }
        if (unlocked() && (visible || action!=null) && confirm==null && !building) {
            lastRequest=text.take(500)
        }
        if (visible && unlocked() && !building && confirm==null) {
            project.partAnswer(command)?.let {
                cancelAdvice()
                priorRequest=null
                suggestion=null
                report(it,voice)
                return true
            }
        }
        if (action==null) {
            if (!visible) return false
            if (!unlocked() || building) return true
            cancelAdvice()
            val calculation=com.google.ai.edge.gallery.ui.llmchat.arithmeticAnswer(text)
            when {
                confirm!=null -> report("Please confirm or cancel.",voice)
                calculation!=null -> report(calculation,voice)
                else -> {
                    val question=Regex("""^(?:how|what|why|where|when|who|which|is|are|does|did|should|would|could|can|tell|describe|show|recommend|suggest|help|give me advice)\b""").containsMatchIn(body)
                    val blocked=Regex("""\b(?:never|not|don't|explain|instructions|tutorial)\b""").containsMatchIn(body)
                    ask(routed ?: text,voice,!adviceOnly && !blocked && (editing || !question))
                }
            }
            return true
        }
        if (unlocked()) act(action, voice=voice)
        return true
    }

    fun act(action: WorkshopAction, approved: Boolean = false, voice: Boolean = false) {
        if (saving) return report("Still saving. Please repeat the edit when saving finishes.",voice)
        if(action.verb=="closeProject" && action.value.isNotBlank()) {
            val current=savedName.ifBlank { name }.ifBlank { "Untitled" }
            fun spoken(label:String)=label.lowercase().trim().replace(Regex("""[-_ ]+""")," ")
                .replace(Regex("""\b(one|two|three|four|five|six|seven|eight|nine|ten)$""")) {
                    (listOf("one","two","three","four","five","six","seven","eight","nine","ten").indexOf(it.value)+1).toString()
                }
            if(spoken(current)!=spoken(action.value))
                return report("The open project is $current. I left it open.",voice)
        }
        if (action.verb !in setOf("select","reset","orbit")) {
            cancelAdvice()
            priorRequest=null
            exchange=""
        }
        if (action.verb=="finish") {
            endSession()
            confirm=null
            return report("Editing finished. Your project stays open.",voice)
        }
        if (building) return
        confirm?.let { pending ->
            when (action.verb) {
                "confirm" -> { confirm = null; act(pending, true, voice || pendingVoice) }
                "cancel" -> { confirm = null; report("Cancelled.",voice) }
                else -> report("Please confirm or cancel.",voice)
            }
            return
        }
        if (action.verb=="proposal") {
            val snapshot=proposedScene
            proposedScene=null
            val target=if(action.projectTitle.isEmpty()) snapshot else Project()
            val step=if (approved && snapshot!=null && snapshot.sameDesign(project) && unlocked()) target?.proposedEdit(action.value) else null
            if (step==null || snapshot==null) return report("The design changed. Please ask again.",voice)
            if(action.projectTitle.isNotEmpty()) {
                val next=if(step.verb=="assemblyPlan") Project().applyAssemblyPlan(step.value)
                    else Project().edit(step).first.fitAdditions()
                return saveBuild(action.projectTitle,next,voice)
            }
            project=project.copy(selected=snapshot.selected)
            return act(step,voice=voice)
        }
        explode=false
        transition = null
        if (!visible && voice && action.verb in setOf("add","sequence")) guided=true
        visible = true
        val value = action.value.trim().ifEmpty { if (action.verb == "save") name.trim() else "" }
        val key = library.keys.find { it.equals(value, true) }
        val p = project
        if (action.verb == "open" && key == null) return report("Project not found.",voice)
        if (!approved && ((dirty && action.verb in listOf("new","open","close","closeProject","draft")) ||
                (action.verb == "save" && key != null && library[key] != p))) {
            confirm = action.copy(value=value)
            pendingVoice = voice
            report(if (action.verb == "save") "Replace $key? Say confirm or cancel."
                else "Discard changes? Say confirm or cancel.",voice)
            return
        }
        shopping = false
        libraryOpen = false
        if (action.verb!="reverse") running=false
        if (action.verb in listOf("close","closeProject","new","open")) endSession()
        when (action.verb) {
            "assemblyPlan" -> {
                val next=p.applyAssemblyPlan(value) ?: return report("I couldn't apply the full plan. Nothing changed.",voice)
                previous=p
                project=next
                tool="Parts"
                report("Applied the plan. Your design has ${next.parts.size} parts.",voice)
            }
            "generate" -> {
                if(value=="stage" && p.parts.isEmpty()) return report("Build a model before adding a powered base.",voice)
                val next=p.generate(value) ?: return report("Not enough room. Keep the build within 32 parts and the bench limits.",voice)
                previous=p
                project=next
                val powered=next.parts.drop(p.parts.size).any { it.shape=="Battery" }
                tool=if(value=="arm") "Motion" else if(powered) "Power" else "Parts"
                if(voice) guided=true
                val note=if(powered) " Check example ratings under Power." else ""
                report("Added ${next.parts.size-p.parts.size} linked parts.$note",voice)
            }
            "inspect" -> {
                val index=p.locate(value)
                if(index<0) return report("Which part should I highlight?",voice)
                project=p.copy(selected=index)
                val part=p.parts[index]
                tool="Edit"
                report("${part.name}, ${part.material}, ${dimensions(part.width,part.height,part.depth)}.",voice)
            }
            "swapDrive" -> {
                val (next,note)=p.replaceDrive(action)
                if(next!=p) {
                    previous=p
                    project=next
                    tool="Motion"
                }
                report(note,voice)
            }
            "optimise" -> {
                val title = name
                building = true
                message = "Comparing virtual weight placements…"
                planning = scope.launch {
                    val (result, summary) = withContext(Dispatchers.Default) { p.optimise(action) }
                    ensureActive()
                    building = false
                    if (!visible || !unlocked()) return@launch endSession()
                    if (!p.sameDesign(project) || name != title || saving) return@launch report("Project changed. Try again.", voice)
                    if (result != p) {
                        previous = p
                        project = result.copy(yaw=project.yaw,pitch=project.pitch,zoom=project.zoom)
                    }
                    report(summary, voice)
                }
            }
            "brush" -> {
                tool="Tools"
                brush=action.value
                report("$brush tool selected.",voice)
            }
            "snap" -> {
                snapping = action.value=="on"
                report("Snapping ${action.value}.",voice)
            }
            "guide" -> {
                guided=true
                report("Ready to edit.",voice)
            }
            "draft" -> draft(voice)
            "limits" -> {
                val low=action.value.toFloatOrNull()
                val high=action.target.toFloatOrNull()
                if (low==null || high==null || !low.isFinite() || !high.isFinite() || low<0 || high<=low)
                    return report("Use two gram values with the maximum above the minimum.",voice)
                previous=p
                project=p.copy(minimumGrams=low,maximumGrams=high)
                weightDialog=false
                report(project.weightCheck(),voice)
            }
            "start" -> {
                if (p.parts.isEmpty()) return report("Add a part first.",voice)
                val powered=p.withDrives()

                if (action.amount>=0) {
                    if (action.amount !in 1f..100f) return report("Choose 1 to 100 percent.",voice)
                    project=powered.copy(links=powered.links.map { it.copy(speed=if(it.speed<0) -action.amount else action.amount) })
                }
                if (p!=project) previous=p
                val result=project.simulation()
                running=result.scene.parts.any { it.shape=="LED" && it.output>0f } || result.scene.hasFreeArm() || result.scene.links.any { it.kind!="fixed" && it.speed!=0f }
                report((if(running) "Simulation running. " else "Static check. ")+result.report,voice)
            }
            "stop" -> report("Preview stopped.",voice)
            "closeProject" -> {
                visible=false
                project=Project()
                saved=project
                previous=null
                name=""
                savedName=""
                tool="Add"
                returnHome()
                report("Project closed.",voice)
            }
            "close" -> { visible = false; project = saved; name = savedName; previous = null; report("Workshop closed.",voice) }
            "new" -> { tool="Add"; name = ""; savedName = ""; project = Project(); saved = project; previous = null; report("New project.",voice) }
            "open" -> {
                showLines=false
                name = requireNotNull(key)
                savedName = name
                project = library.getValue(name)
                saved = project
                previous = null
                report("Opened $name.",voice)
            }
            "save" -> {
                if (value.length !in 1..48) return report("Enter a project name of 1 to 48 characters.",voice)
                saving = true
                scope.launch {
                    try {
                        library = withContext(Dispatchers.IO) { storage.save(key ?: value, p, replace = approved) }
                        saved = p
                        name = key ?: value
                        savedName = name
                        report("Project $name saved on this tablet, sir.",voice)
                    } catch (e: Exception) {
                        if (e is CancellationException) throw e
                        report("Could not save project.",voice)
                    } finally { saving = false }
                }
            }
            "reset" -> { project = p.copy(yaw=-30f,pitch=22f,zoom=1f); report("View reset.",voice) }
            "show" -> {
                if (voice) guided=true
                report("Workshop ready, sir.",voice)
            }
            "projects" -> { libraryOpen = true; report("${library.size} saved projects.",voice) }
            "shop" -> shop(voice)
            "undo" -> {
                project = previous ?: return report("Nothing to undo.",voice)
                previous = null
                report("Last change undone.",voice)
            }
            "cancel","confirm" -> report("Nothing pending.",voice)
            else -> {
                val (edited, answer) = p.edit(action)
                val next=if(action.verb in listOf("move","place")) edited.follow(p) else edited
                if (next.parts==p.parts && next.links==p.links && next.yaw==p.yaw &&
                    (answer.startsWith("All done") || answer.startsWith("Updated ") ||
                        answer.startsWith("Connected ") || answer.startsWith("Aligned ") ||
                        answer.startsWith("Detached ") || answer.startsWith("Mounted "))) {
                    return report("No change. The design already matches that setting.",voice)
                }
                if (next.parts != p.parts || next.links != p.links) {
                    // Speech can be unavailable or interrupted. Never gate an edit on playback.
                    if (voice && next.parts.size>p.parts.size) speak("Of course, sir. Adding it now.")
                    previous = p
                }
                if (next!=p && next.parts.size==p.parts.size && action.verb!="select") {
                    transition=Transition(p,next,action)
                }
                project = if (next.parts.size>p.parts.size) next.fitAdditions() else next
                if (next.parts.size>p.parts.size) {
                    tool=if (action.value in drives || action.value in listOf("Arm","Claw")) "Motion" else "Edit"
                } else if (action.verb=="select") tool="Edit"
                report(answer,voice)
            }
        }
    }

}

@Composable
internal fun rememberWorkshop(): WorkshopState {
    val context = androidx.compose.ui.platform.LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val state = remember {
        WorkshopState(ProjectLibrary(File(context.noBackupFilesDir, "workshop.json")), scope) {
            context.memoryUnlocked()
        }
    }
    val launcher=com.google.ai.edge.gallery.ui.home.LocalLauncher.current
    SideEffect {
        state.returnHome={ launcher?.open?.invoke(com.google.ai.edge.gallery.ui.home.Page.HOME) }
    }
    LaunchedEffect(state,lineRevision.intValue) { state.load() }
    return state
}

@Composable
internal fun Workshop(state: WorkshopState) {
    val export = rememberExport(state)
    val life by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    if (!state.visible || life != Lifecycle.State.RESUMED) return
    var correction by remember { mutableStateOf<String?>(null) }
    DisposableEffect(state) { onDispose { state.endSession() } }
    fun act(verb: String, value: String = "") = state.act(WorkshopAction(verb, value))
    Dialog(onDismissRequest = { act("close") }, properties = DialogProperties(
        usePlatformDefaultWidth = false, securePolicy = SecureFlagPolicy.SecureOn
    )) {
        val entrance=remember { androidx.compose.animation.core.Animatable(0f) }
        LaunchedEffect(Unit) { entrance.animateTo(1f,androidx.compose.animation.core.tween(220)) }
        Surface(color = ink, contentColor = Color.White, modifier = Modifier.fillMaxSize().graphicsLayer {
            alpha=entrance.value
            scaleX=.965f+.035f*entrance.value
            scaleY=scaleX
        }) {
            Column(Modifier.safeDrawingPadding().imePadding().padding(8.dp),verticalArrangement=Arrangement.spacedBy(4.dp)) {
                // Keep the focused field mounted even when the soft keyboard reduces height.
                val compact = state.searchFocused && WindowInsets.ime.getBottom(LocalDensity.current)>0
                val full=state.focused && !state.shopping && !state.libraryOpen
                if (!compact && !full) {
                    Row(Modifier.fillMaxWidth().deck().padding(horizontal=10.dp,vertical=4.dp),
                        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                        Column {
                            Text("J.A.R.V.I.S.",color=cyan,letterSpacing=2.sp,fontSize=14.sp)
                            Text("WORKSHOP",color=Color.White,fontSize=11.sp,letterSpacing=1.sp)
                        }
                        OutlinedTextField(state.name,{ state.name=it.take(48) },Modifier.weight(1f),
                            placeholder={ Text("Untitled",color=cyan) },singleLine=true,
                            colors=OutlinedTextFieldDefaults.colors(focusedTextColor=Color.White,unfocusedTextColor=Color.White))
                        StudioKey(if(state.saving) "Saving…" else if(state.dirty) "Save •" else "Save",true) {
                            if(!state.saving) act("save",state.name)
                        }
                        StudioKey("Close") { act("close") }
                    }
                    if(state.thinking || state.building || state.saving) LinearProgressIndicator(
                        modifier=Modifier.fillMaxWidth(),color=cyan,trackColor=panel)
                    if (state.lastRequest.isNotBlank()) Text("Heard • "+state.lastRequest,
                        Modifier.fillMaxWidth().clickable { correction=state.lastRequest },
                        color=Color.LightGray, fontSize=13.sp, maxLines=1,
                        overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    if (state.message.isNotBlank()) key(state.message) {
                        Text(state.message, Modifier.heightIn(max=88.dp).verticalScroll(rememberScrollState()), color=cyan, fontSize=13.sp)
                    }
                    Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment=Alignment.CenterVertically) {
                        StudioKey("Command",state.thinking) { correction=state.lastRequest }
                        TextButton(onClick={ state.shopping=false; state.libraryOpen=!state.libraryOpen }) {
                            Text(if(state.libraryOpen) "Bench" else "Projects",color=cyan)
                        }
                        TextButton(onClick={ act("new") }) { Text("New",color=cyan) }
                        if(state.guided) TextButton(onClick={ act("finish") }) { Text("Finish",color=cyan) }
                        Button(colors=ButtonDefaults.buttonColors(containerColor=cyan,contentColor=ink),onClick={ state.act(WorkshopAction(if(state.running) "stop" else "start",amount=-1f)) }) {
                            Text(if(state.running) "Stop simulation" else "Run simulation")
                        }
                        TextButton(onClick={ state.weightDialog=true }) { Text("Weight",color=cyan) }
                        if (!state.guided) TextButton(onClick={ act("guide") }) { Text("Guided edit",color=cyan) }
                        TextButton(onClick={ act("snap",if (state.snapping) "off" else "on") }) {
                            Text(if (state.snapping) "Snap on" else "Snap off",color=if(state.snapping) cyan else Color.White)
                        }
                        TextButton(onClick={ act("undo") }) { Text("Undo",color=cyan) }
                        TextButton(onClick={ act("balance") }) { Text("Balance",color=cyan) }
                        TextButton(onClick={ act("shop") }) { Text("Buy parts",color=cyan) }
                    }
                }
                if (state.shopping) {
                    Shopping(state, Modifier.weight(1f))
                } else if (state.libraryOpen) {
                    Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                        Text("SAVED ON THIS TABLET   /   ${state.library.size}", Modifier.padding(vertical = 16.dp))
                        if (state.library.isEmpty()) Text("Name your project and tap Save to keep it here.")
                        state.library.forEach { (name, project) ->
                            key(name) { ProjectRow(state,name,project,export) }
                        }
                    }
                } else {
                    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                        if(full) {
                            StudioCanvas(state,Modifier.fillMaxSize()) { Viewport(state,it) }
                        } else if (maxWidth >= 720.dp) {
                            val wide=maxWidth>=1000.dp
                            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                                if(wide) Assembly(state)
                                if(!compact) StudioCanvas(state,Modifier.weight(1f).fillMaxHeight()) { Viewport(state,it) }
                                Tools(state,Modifier.width(if(wide) 324.dp else 286.dp).fillMaxHeight().deck())
                            }
                        } else {
                            Column {
                                if(!compact) StudioCanvas(state,Modifier.weight(1f).fillMaxWidth()) { Viewport(state,it) }
                                Tools(state,Modifier.fillMaxWidth().weight(if(compact) 1f else .72f).deck())
                            }
                        }
                    }
                }
            }
        }
        correction?.let { input ->
            AlertDialog(onDismissRequest={ correction=null },
                title={ Text("Workshop command") },
                text={ OutlinedTextField(input,{ correction=it.take(500) },
                    label={ Text("New command or correction") },maxLines=5,
                    supportingText={ Text("Runs as a new command. Undo the last edit first if needed.") }) },
                confirmButton={ TextButton(enabled=input.isNotBlank() && !state.building && !state.saving,
                    onClick={ correction=null; state.command(input.trim()) }) { Text("Run") } },
                dismissButton={ TextButton(onClick={ correction=null }) { Text("Cancel") } })
        }
        if (state.weightDialog) WeightDialog(state)
        state.confirm?.let { pending ->
            val proposal = pending.verb=="proposal"
            val overwrite = pending.verb == "save"
            AlertDialog(onDismissRequest = { state.confirm = null },
                text = { if (proposal) Text(pending.value,Modifier.verticalScroll(rememberScrollState())) },
                title = { Text(if (proposal) "Apply these changes?" else if (overwrite) "Replace ${pending.value}?" else "Discard unsaved changes?") },
                confirmButton = { TextButton(onClick = {
                    act("confirm")
                }) { Text(if (proposal) "Apply" else if (overwrite) "Replace" else "Discard") } },
                dismissButton = { TextButton(onClick = { state.confirm = null }) { Text("Cancel") } })
        }
    }
}

@Composable
private fun Tools(state: WorkshopState, modifier: Modifier) {
    val p = state.project
    val query = state.search
    val tab = state.tool
    val focus = androidx.compose.ui.platform.LocalFocusManager.current
    val scroll = rememberScrollState()
    LaunchedEffect(tab,query) { scroll.scrollTo(0) }
    Column(modifier.padding(horizontal = 8.dp)) {
        for (line in listOf(listOf("Add","Edit","Motion","Parts"),listOf("Tools","Joints","Power"))) {
            Row(Modifier.padding(top=3.dp),horizontalArrangement=Arrangement.spacedBy(3.dp)) {
                for(label in line) StudioKey(label,tab==label,Modifier.weight(1f)) {
                    focus.clearFocus()
                    state.tool=label
                }
            }
        }
        if (tab=="Add") {
            DisposableEffect(state) { onDispose { state.searchFocused=false } }
            OutlinedTextField(query,{state.search=it},Modifier.fillMaxWidth()
                .onFocusChanged { state.searchFocused=it.hasFocus },singleLine=true,
                label={Text("Search parts",color=cyan)},placeholder={Text("motor, claw, wheel…")},
                colors=OutlinedTextFieldDefaults.colors(focusedTextColor=Color.White,unfocusedTextColor=Color.White))
        }
        if(tab=="Add") {
            if(query.isBlank()) Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(4.dp)) {
                StudioKey("Powered arm") { state.act(WorkshopAction("generate","arm")) }
                StudioKey("Rover") { state.act(WorkshopAction("generate","rover")) }
                if(p.parts.isNotEmpty()) StudioKey("Powered base") { state.act(WorkshopAction("generate","stage")) }
            }
            val results=remember(query) { searchParts(query) }
            val grid=androidx.compose.foundation.lazy.grid.rememberLazyGridState()
            LaunchedEffect(query) { grid.scrollToItem(0) }
            if(results.isEmpty()) Text("No matches • Try a shape or mechanism")
            androidx.compose.foundation.lazy.grid.LazyVerticalGrid(
                columns=androidx.compose.foundation.lazy.grid.GridCells.Adaptive(92.dp),
                state=grid,modifier=Modifier.weight(1f)) {
                items(results.size,key={results[it]}) { i ->
                    PartTile(results[i],Modifier.fillMaxWidth()) {
                        state.act(WorkshopAction("add",results[i]))
                        state.search=""
                        focus.clearFocus()
                    }
                }
            }
        } else Column(Modifier.verticalScroll(scroll)) {
        if (tab=="Power") PowerPanel(state) else if (tab=="Tools") DrawingTools(state) else if (tab=="Joints") {
            JointControls(state)
        } else if (tab=="Parts") {
            TextButton(onClick={state.act(WorkshopAction("reset"))}) { Text("Reset view",color=cyan) }
            p.parts.forEachIndexed { i, item ->
                TextButton(onClick={ state.project=p.copy(selected=i); state.tool="Edit" }) {
                    Text(item.name,color=if (i==p.selected) cyan else Color.White)
                }
            }
        } else if (tab=="Motion") {
            Text("Select an assembly, then move it",color=cyan)
            listOf(
                "Arm up" to WorkshopAction("lift",amount=20f), "Arm down" to WorkshopAction("lift",amount=-20f),
                "Left" to WorkshopAction("swing",amount=20f), "Right" to WorkshopAction("swing",amount=-20f),
                "Open claw" to WorkshopAction("grip","open"), "Close claw" to WorkshopAction("grip","close"),
                "Motor −90°" to WorkshopAction("drive",amount=-90f), "Motor +90°" to WorkshopAction("drive",amount=90f)
            ).chunked(2).forEach { row ->
                Row { row.forEach { (label,command) ->
                    TextButton(modifier=Modifier.weight(1f),onClick={state.act(command)}) {Text(label,color=cyan)}
                } }
            }
        } else if (p.current == null) {
            Text("Tap a part on the bench or choose it under Parts.")
        } else {
        val part = requireNotNull(p.current)
        Text("${part.name}   •   ${part.material}   •   ~${part.grams.fmt()} g", color=cyan)
        if (part.material=="Foam") Text("EVA foam estimate • 50 kg/m³",color=cyan)
        part.carving?.let { Text("${it.cuts.size} cuts • ${((1-it.solid.remaining)*100).fmt()}% removed",color=cyan) }
        if (part.ballast>0) Text("Includes ${part.ballast.fmt()} g virtual weight",color=cyan)
        Row {
            listOf("−" to .8f,"+" to 1.25f).forEach { (label,factor) ->
                TextButton(onClick={state.act(WorkshopAction("scale",amount=factor))}) { Text(label,color=cyan) }
            }
            TextButton(onClick={state.act(WorkshopAction("turn","x",amount=180f))}) { Text("Flip",color=cyan) }
        }
        for ((label,axis,angle) in listOf(Triple("Tilt","x",part.rx),Triple("Twist","y",part.ry),Triple("Rotate","z",part.rz))) {
            Row(verticalAlignment=Alignment.CenterVertically) {
                Text("$label ${(angle%360).toInt()}°",Modifier.weight(1f))
                for (step in listOf(-15f,15f)) {
                    TextButton(onClick={state.act(WorkshopAction("turn",axis,amount=step))}) {
                        Text(if(step>0) "+15°" else "−15°",color=cyan)
                    }
                }
            }
        }
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            density.keys.forEach { name ->
                TextButton(onClick={ state.act(WorkshopAction("material",name)) }) {
                    Text(name,color=if (part.material==name) cyan else Color.White)
                }
            }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
            colours.forEach { (name, rgb) ->
                Box(Modifier.size(38.dp).clickable { state.act(WorkshopAction("colour", name)) }
                    .semantics { contentDescription = name }.padding(6.dp).background(Color(rgb), CircleShape)
                    .border(1.dp, if (name == part.colour) Color.White else ink, CircleShape))
            }
            TextButton(onClick = { state.act(WorkshopAction("delete")) }) { Text("Remove", color = Color(0xffff8792)) }
        }
        @Composable fun axis(label: String, n: Float, range: ClosedFloatingPointRange<Float>, edit: (Part, Float) -> Part) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(label, Modifier.width(58.dp), fontSize = 13.sp)
                Slider(n, { v -> state.updatePart { edit(it, v) } },
                    Modifier.weight(1f), valueRange = range)
                Text("${(n*MM).fmt()} mm", fontSize = 12.sp)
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
    }
}

@Composable
private fun Viewport(state: WorkshopState, modifier: Modifier) {
    val motion=state.transition?.takeIf { state.project==it.to }
    val progress=remember(motion) { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(motion) {
        if (motion!=null) {
            progress.animateTo(1f,androidx.compose.animation.core.tween(if(motion.action.verb=="orbit") 240 else 300))
            if (state.transition===motion) state.transition=null
        }
    }
    val inspect=state.explode && !state.running && state.project.parts.size>1
    val separation by androidx.compose.animation.core.animateFloatAsState(
        if(inspect) state.spreadAmount else 0f,androidx.compose.animation.core.tween(410),label="Separate components")
    val separating=separation>0f && !state.running && state.project.parts.size>1
    val p = if(separating) {
        val spread=remember(state.project) { Transition(state.project,state.project.exploded(),WorkshopAction("expand")) }
        spread.frame(separation)
    } else motion?.frame(progress.value) ?: state.project
    val simulation = remember(p,state.running) { if(state.running) p.simulation() else null }
    val preview = simulation?.scene ?: p
    val editFaces=remember { EditFaces() }
    val rest=remember(preview) { editFaces.render(preview) }
    val latestFaces by rememberUpdatedState(rest)
    // Read the published frame only in draw. One in-flight projection, no queued frames.
    var rendered by remember(simulation) { mutableStateOf<PreviewFrame?>(null,referentialEqualityPolicy()) }
    LaunchedEffect(simulation) {
        if(simulation==null) return@LaunchedEffect
        val renderer=withContext(Dispatchers.Default) { PreviewRenderer(preview) }
        val start=withFrameNanos { it }
        var previous=-1f
        while(isActive) {
            val next=withFrameNanos { (it-start)/1e9f }
            if(next>=simulation.runtimeSeconds) {
                state.message="Paused • estimated battery depleted. Tap the model to exit."
                break
            }
            if(!previewDue(previous,next,state.speaking)) continue
            val frame=withContext(Dispatchers.Default) { renderer.frame(next) }
            if(frame.collision!=null) {
                state.message="Paused at ${next.fmt()} s • possible collision: ${frame.collision}. Tap the model to exit.\n"+state.message
                break
            }
            rendered=frame
            previous=next
        }
    }
    var trace by remember { mutableStateOf(emptyList<Offset>()) }
    var manipulating by remember { mutableStateOf(false) }
    var dragging by remember { mutableStateOf(false) }
    var alignment by remember { mutableStateOf<SnapResult?>(null) }
    var overBin by remember { mutableStateOf(false) }
    Box(modifier.clip(RoundedCornerShape(14.dp)).background(androidx.compose.ui.graphics.Brush.radialGradient(listOf(Color(0xff103956),ink))).border(1.dp,cyan.copy(alpha=.34f),RoundedCornerShape(14.dp))) {
        Canvas(Modifier.fillMaxSize().graphicsLayer().semantics { contentDescription = "Drag corners to resize, circle to rotate, part to move, space to orbit, pinch to zoom." }
            .pointerInput(state,inspect,separating,p.zoom.takeIf { inspect }) {
                if(separating && !inspect) return@pointerInput
                if(inspect) {
                    detectTapGestures { at ->
                        val scale=minOf(size.width,size.height)*p.zoom/5f
                        val hit=latestFaces.lastOrNull { it.contains((at.x-size.width/2f)/scale,(at.y-size.height/2f)/scale) }
                        if(hit!=null) {
                            state.project=state.project.copy(selected=hit.index)
                            state.explode=false
                            state.tool="Edit"
                        }
                    }
                    return@pointerInput
                }
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    if (state.carvingJob?.isActive==true) return@awaitEachGesture
                    state.transition=null
                    if (state.running) { state.running=false; return@awaitEachGesture }
                    val start = state.project
                    val scale = minOf(size.width, size.height)*start.zoom/5f
                    val handles=latestFaces.handles(start.selected,Offset(size.width/2f,size.height/2f),scale,density)
                    val grip=if(state.drawing) null else handles?.hit(down.position,21.dp.toPx())
                    val tapped = latestFaces.lastOrNull {
                        it.contains((down.position.x-size.width/2f)/scale,(down.position.y-size.height/2f)/scale)
                    }
                    val hit=tapped?.index ?: -1
                    val carving=state.drawing && state.brush=="Crater" && tapped!=null
                    val trail=mutableListOf<StrokeHit>()
                    var ended=false
                    if (carving) trace=listOf(down.position)
                    val targets = if (hit >= 0 && grip==null && state.snapping && scale>0f)
                        SnapTargets(start.copy(selected=hit),10.dp.toPx()/scale) else null
                    var orbit = false
                    var moved = false
                    var touch = down.position
                    val bin = 68.dp.toPx()
                    try {
                        do {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            touch = change.position
                            if (event.changes.count { it.pressed } > 1) orbit = true
                            val delta = touch-down.position
                            if (orbit || delta.getDistance() > viewConfiguration.touchSlop) moved = true
                            if(moved) manipulating=true
                            if (carving && !orbit && moved) {
                                if (!ended && (touch-trace.last()).getDistance()>=2.dp.toPx()) {
                                    val x=(touch.x-size.width/2f)/scale
                                    val y=(touch.y-size.height/2f)/scale
                                    val face=latestFaces.lastOrNull { it.contains(x,y) }
                                    if (face==null || face.index!=hit) ended=true
                                    else {
                                        if (trail.size>=64) {
                                            val reduced=trail.filterIndexed { i,_ -> i%2==1 }
                                            trail.clear()
                                            trail.addAll(reduced)
                                        }
                                        trail.add(StrokeHit(face,x,y))
                                        trace=trace+touch
                                    }
                                }
                                change.consume()
                                continue
                            }
                            if (moved && (dragging || event.changes.any { it.pressed })) {
                                if (!orbit && handles!=null && grip!=null) {
                                    state.project=start.change { handles.transform(it,grip,delta) }
                                } else if (!orbit && hit >= 0 && !state.drawing) {
                                    dragging = true
                                    overBin = touch.x in size.width-bin..size.width.toFloat() && touch.y in 0f..bin
                                    val raw = start.parts[hit].drag(delta.x/scale,delta.y/scale,start.yaw,start.pitch)
                                    alignment = if (overBin || !state.snapping) null else targets?.align(raw)
                                    state.project = start.copy(selected=hit).change { alignment?.part ?: raw }.follow(start)
                                } else {
                                    if (dragging || (grip!=null && state.project.parts!=start.parts)) state.project = start
                                    alignment = null
                                    dragging = false
                                    overBin = false
                                    val old = state.project
                                    val pan = event.calculatePan()
                                    state.project = old.copy(yaw=old.yaw+pan.x*.35f,
                                        pitch=(old.pitch-pan.y*.35f).coerceIn(-89f,89f),
                                        zoom=(old.zoom*event.calculateZoom()).coerceIn(.18f,5f))
                                }
                                event.changes.forEach { it.consume() }
                            }
                        } while (event.changes.any { it.pressed })
                        if (grip!=null && !orbit) {
                            if (state.project.parts!=start.parts) {
                                state.previous=start
                                state.message=if (grip==handles?.rotate) "Part rotated" else "Part resized"
                            }
                        } else if (!orbit && (carving || !moved) && state.drawing && tapped!=null) {
                            if (state.project==start) state.stamp(tapped,(down.position.x-size.width/2f)/scale,
                                (down.position.y-size.height/2f)/scale,trail)
                        } else if (!moved) {
                            state.project = start.copy(selected=hit)
                            if (hit>=0 && state.tool !in listOf("Motion","Tools")) state.tool="Edit"
                        }
                        if (dragging) {
                            state.previous = start
                            if (overBin && touch.x in size.width-bin..size.width.toFloat() && touch.y in 0f..bin) {
                                state.project = start.copy(selected=hit).remove()
                                state.message = "Part removed • Undo to restore"
                            } else state.message = alignment?.dock?.let { "Snapped to $it" } ?: "Part moved"
                        }
                    } finally {
                        trace=emptyList()
                        manipulating=false
                        alignment = null
                        dragging = false
                        overBin = false
                    }
                }
            }) {
            val frame=rendered
            val time=frame?.seconds
            val faces=frame?.faces ?: rest
            val scale = size.minDimension * p.zoom / 5
            val grid = 28.dp.toPx()
            if(state.wireframe) {
                val r=size.minDimension*.34f
                val origin=center+Offset(0f,size.height*.34f)
                for(f in listOf(1f,.95f,.73f)) {
                    val span=Offset(r*f,r*.16f*f)
                    drawOval(cyan.copy(.24f),origin-span,androidx.compose.ui.geometry.Size(span.x*2,span.y*2),
                        style=Stroke(1.dp.toPx()))
                }
            }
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
            // Show the selected supply as a cable pair behind the device housings.
            if(!separating) for (device in preview.parts.filter { it.shape=="LED" || it.shape in electricalDrives }) {
                val supply = preview.parts.find { it.shape=="Battery" && it.name==device.ratings.source } ?: continue
                val camera=Rotation(0f,p.yaw,0f)
                val tilt=Rotation(p.pitch,0f,0f)
                fun terminal(part: Part): Offset {
                    val point=if(time==null) Vertex(part.x,part.y,part.z) else preview.transforms(part.name,time)
                        .fold(Vertex(part.x,part.y,part.z)) { v,transform -> transform(v) }
                    val v=camera.apply(point.x,point.y,point.z)
                    return center+Offset(v.x,-tilt.apply(v.x,v.y,v.z).y)*scale
                }
                val a=terminal(supply)
                val b=terminal(device)
                for (side in listOf(-1,1)) {
                    val dy=side*2.dp.toPx()
                    val lineY=maxOf(a.y,b.y)+scale*.65f+dy
                    val cable=Path().apply {
                        moveTo(a.x+dy,a.y)
                        cubicTo(a.x+dy,lineY,b.x+dy,lineY,b.x+dy,b.y)
                    }
                    drawPath(cable,if(side<0) Color(0xffff635c) else Color(0xff649ae8),style=Stroke(2.dp.toPx()))
                }
            }
            val path=Path()
            val wireframe=state.wireframe
            val lightPass=state.speaking && (manipulating || time!=null || (separating && separation!=state.spreadAmount) || motion!=null)
            val normalStroke=Stroke(1f)
            val selectedStroke=Stroke(1.4f)
            val glowStroke=Stroke(3.dp.toPx())
            val wireStroke=Stroke(.65.dp.toPx())
            val selectedWireStroke=Stroke(1.25.dp.toPx())
            faces.forEach { face ->
                val part = p.parts[face.index]
                val rgb = Color(paintValue(face.tint ?: part.colour))
                path.reset()
                face.vertices.forEachIndexed { i, point ->
                    val x = center.x + point.x*scale
                    val y = center.y + point.y*scale
                    if (i == 0) path.moveTo(x,y) else path.lineTo(x,y)
                }
                path.close()
                val shade = if (preview.parts[face.index].shape=="LED" && preview.parts[face.index].output>0f &&
                    face.tint==part.colour) 1f else face.shade
                val selected = face.index == p.selected
                if(wireframe) {
                    if(!lightPass) drawPath(path,cyan.copy(alpha=.05f))
                    if(selected && !lightPass) drawPath(path,cyan.copy(.12f),style=glowStroke)
                    drawPath(path,if(selected) Color(0xffffbc68) else cyan.copy(alpha=.56f),
                        style=if(selected) selectedWireStroke else wireStroke)
                    return@forEach
                }
                drawPath(path, Color(rgb.red*shade, rgb.green*shade, rgb.blue*shade))
                if (part.carving==null && (selected || !lightPass)) drawPath(path, if (selected) cyan.copy(alpha = if (part.shape == "Cube") .9f else .24f)
                    else rgb.copy(alpha = .34f), style = if(selected) selectedStroke else normalStroke)
            }
            if(!state.running && p.current!=null && !dragging) {
                val pt=center+BenchView(p.yaw,p.pitch).center(requireNotNull(p.current))*scale
                val corner=Offset(minOf(size.width*.32f,135.dp.toPx()),54.dp.toPx())
                drawLine(cyan.copy(.6f),corner,pt,1.dp.toPx())
                drawCircle(cyan,3.dp.toPx(),pt)
            }
            if (trace.isNotEmpty()) {
                val width=(state.diameter/MM*scale).coerceAtLeast(2.dp.toPx())
                val path=Path().apply {
                    moveTo(trace.first().x,trace.first().y)
                    trace.drop(1).forEach { lineTo(it.x,it.y) }
                }
                drawPath(path,cyan.copy(alpha=.5f),style=Stroke(width,cap=androidx.compose.ui.graphics.StrokeCap.Round))
            }
            val view = BenchView(p.yaw,p.pitch)
            if(state.showLines && !state.running && !separating && p.measurements.isNotEmpty()) {
                drawSavedLines(p.measurements,view,scale)
            }
            if (dragging && !overBin) {
                val highlight = Color(0xff63ffad)
                val width = 1.dp.toPx()
                drawLine(cyan.copy(alpha=.4f),Offset(center.x,0f),Offset(center.x,size.height),width)
                drawLine(cyan.copy(alpha=.4f),Offset(0f,center.y),Offset(size.width,center.y),width)
                alignment?.let { snap ->
                    val point = center + view.center(snap.part)*scale
                    val vertical = if (snap.alignedX || snap.dock!=null) highlight else cyan
                    val horizontal = if (snap.alignedY || snap.dock!=null) highlight else cyan
                    drawLine(vertical, Offset(point.x,0f), Offset(point.x,size.height),width*1.5f)
                    drawLine(horizontal, Offset(0f,point.y), Offset(size.width,point.y),width*1.5f)
                }
            }
            if (p.parts.isNotEmpty()) {
                val mass = p.centre()
                val mark = center + view.project(mass.x,mass.y,mass.z)*scale
                drawCircle(ink,8.dp.toPx(),mark)
                drawCircle(Color(0xffffbf49),6.dp.toPx(),mark,style=Stroke(2.dp.toPx()))
                drawCircle(Color.White,2.dp.toPx(),mark)
            }
        }
        if (p.current != null) {
            val part = requireNotNull(p.current)
            Text("${part.name}  •  ${part.material}  •  ~${part.grams.fmt()} g",
                Modifier.align(Alignment.TopStart).padding(end=70.dp).background(ink.copy(alpha=.85f)).padding(6.dp),
                fontSize=12.sp, color=cyan)
            if(!inspect && !state.running) Box(Modifier.align(Alignment.TopEnd).size(68.dp).background(
                if (overBin) Color(0xffdf3245) else Color(0xff461e30),RoundedCornerShape(12.dp))
                .semantics { contentDescription="Drag part here to delete" },contentAlignment=Alignment.Center) {
                Text(if (overBin) "Drop" else "🗑 Bin", color=Color.White)
            }
        }
        if (!separating && !inspect && !state.drawing && !state.running && !dragging && p.current!=null) {
            Canvas(Modifier.fillMaxSize()) {
                val handles=rest.handles(p.selected,center,size.minDimension*p.zoom/5,density) ?: return@Canvas
                val corners=handles.corners
                for (i in corners.indices) {
                    drawLine(cyan.copy(alpha=.8f),corners[i],corners[(i+1)%4],1.dp.toPx())
                }
                val y=if (handles.rotate.y<handles.center.y) corners.first().y else corners.last().y
                drawLine(cyan,Offset(handles.center.x,y),handles.rotate,1.5.dp.toPx())
                for (corner in corners) {
                    val radius=8.dp.toPx()
                    val topLeft=corner-Offset(radius,radius)
                    val box=androidx.compose.ui.geometry.Size(2*radius,2*radius)
                    drawRect(ink,topLeft,box)
                    drawRect(cyan,topLeft,box,style=Stroke(2.dp.toPx()))
                }
                drawCircle(ink,12.dp.toPx(),handles.rotate)
                drawCircle(cyan,12.dp.toPx(),handles.rotate,style=Stroke(2.dp.toPx()))
                drawCircle(Color.White,3.dp.toPx(),handles.rotate)
            }
        }
        if (p.parts.isEmpty()) {
            TextButton(onClick = { state.act(WorkshopAction("generate","arm")) }, modifier = Modifier.align(Alignment.Center)) {
                Text("+  Build a robotic arm", color = cyan)
            }
        }
        Text(if(inspect) "EXPANDED   /   Tap a part to edit in place" else if (overBin) "Release to remove" else if (dragging) when {
            alignment?.dock!=null -> "Snap • ${alignment?.dock}"
            alignment?.alignedX==true || alignment?.alignedY==true -> "Centre aligned"
            else -> "Drop in bin to remove"
        } else if (state.drawing && !state.running) "Tap or carve by dragging • ${state.brush}"
        else if (p.current!=null && !state.running) "Corners resize • Circle rotates" else "${p.parts.size} parts • ${(p.zoom*100).toInt()}% • Gold dot = centre of mass", Modifier.align(Alignment.BottomStart).padding(12.dp),
            color = cyan, fontSize = 11.sp)
    }
}

@Composable
private fun Shopping(state: WorkshopState, modifier: Modifier) {
    val uri = androidx.compose.ui.platform.LocalUriHandler.current
    fun visit(link: String) {
        runCatching { uri.openUri(link) }.onFailure { state.message = "No browser available." }
    }
    Column(modifier.verticalScroll(rememberScrollState())) {
        Text("MATERIALS   /   ${state.market.unit}", color=cyan)
        Row {
            Market.entries.forEach { region ->
                TextButton(onClick={ state.market=region; state.shop(false) }) { Text(region.name, color=cyan) }
            }
            TextButton(onClick={ state.shopping=false }) { Text("Bench",color=cyan) }
        }
        Text("Estimated finished weight. Allow for waste and stock sizes. Tool links are suggestions for raw stock only. Check material compatibility and use eye protection.")
        val supplies = state.project.supplies(state.market)
        val rates = remember(state.market) { mutableStateMapOf<String,String>() }
        supplies.forEach { item ->
            HorizontalDivider(Modifier.padding(vertical=8.dp))
            Text("${item.material}   •   ${item.grams.fmt()} g${item.quantity()}",color=cyan)
            val listing = state.listings[item.material]
            if (listing != null) {
                TextButton(onClick={ visit(listing.url) }) {
                    Text("Amazon • ${item.price(listing)}   ${listing.title}",color=Color.White)
                }
            } else Text(if (state.checking) "Checking…" else "No reliable listing price")
            Row(Modifier.horizontalScroll(rememberScrollState())) {
                TextButton(onClick={ visit(item.amazon) }) { Text("Find on Amazon",color=cyan) }
                if (state.market == Market.AU) {
                    TextButton(onClick={ visit(item.localSupplier) }) { Text("Bunnings",color=cyan) }
                }
                TextButton(onClick={ visit(item.compare) }) { Text("Compare shops",color=cyan) }
            }
            val stock=state.project.parts.filter { it.material==item.material && (it.shape in carveable || it.carving!=null) }
            if (stock.isNotEmpty()) {
                Text("Tools for ${item.material}",color=cyan)
                ToolLinks(item,stock.any { it.carving!=null || it.shape=="Ring" },::visit)
            }
            OutlinedTextField(rates[item.material].orEmpty(), { value ->
                if (value.matches(Regex("[0-9]{0,6}([.][0-9]{0,2})?"))) rates[item.material]=value
            }, label={ Text("Your ${state.market.unit} per kg",color=cyan) }, singleLine=true,
                colors=OutlinedTextFieldDefaults.colors(focusedTextColor=Color.White,unfocusedTextColor=Color.White))
        }
        if (supplies.all { rates[it.material]?.toFloatOrNull()!=null }) {
            val cost = supplies.sumOf { it.grams.toDouble()*rates.getValue(it.material).toDouble()/1000 }
            Text("Material estimate   ${state.market.unit} ${"%.2f".format(cost)}",color=cyan)
        }
    }
}

@Composable
private fun JointControls(state: WorkshopState) {
    val scene=state.project
    val part=scene.current
    if (part==null) {
        Text("Select a moving part first.")
        return
    }
    val existing=scene.links.find { it.child==part.name }
    var joint by remember(part.name,existing,scene.parts.map { it.name }) {
        mutableStateOf(existing ?: Link(part.name,"","motor"))
    }
    if (part.shape in shaftLoads) {
        for (driver in scene.parts.filter { it!=part && it.shape in shaftSources }) {
            TextButton(onClick={state.act(WorkshopAction("link","fixed",part.name,driver.name))}) {
                Text("Mount on ${driver.name}",color=cyan)
            }
        }
    }
    Text("Move ${part.name} relative to",color=cyan)
    Row(Modifier.horizontalScroll(rememberScrollState())) {
        for (name in listOf("")+scene.parts.map { it.name }.filter { it!=part.name }) {
            TextButton(onClick={joint=joint.copy(parent=name)}) {
                Text(name.ifEmpty { "World" },color=if(joint.parent==name) cyan else Color.White)
            }
        }
    }
    Row(Modifier.horizontalScroll(rememberScrollState())) {
        for (kind in listOf("fixed","hinge","pivot","slider","motor")) {
            TextButton(onClick={joint=joint.copy(kind=kind)}) {
                Text(kind,color=if(kind==joint.kind) cyan else Color.White)
            }
        }
    }
    if (joint.kind!="fixed") {
        Row {
            for (axis in listOf("x","y","z")) TextButton(onClick={joint=joint.copy(axis=axis)}) {
                Text(axis.uppercase(),color=if(axis==joint.axis) cyan else Color.White)
            }
            TextButton(onClick={joint=joint.copy(speed=-joint.speed)}) { Text("Reverse",color=cyan) }
        }
        Text("Speed ${joint.speed.toInt()}%")
        Slider(kotlin.math.abs(joint.speed),{joint=joint.copy(speed=if(joint.speed<0) -it else it)},valueRange=1f..100f)
        if (joint.kind!="motor") {
            Text("Travel ±${joint.limit.fmt()} "+if(joint.kind=="slider") "mm" else "degrees")
            Slider(joint.limit,{joint=joint.copy(limit=it)},valueRange=1f..180f)
        }
    }
    Row(Modifier.horizontalScroll(rememberScrollState())) {
        TextButton(onClick={state.act(WorkshopAction("link",joint.kind,part.name,joint.parent,link=joint))}) { Text("Apply",color=cyan) }
        TextButton(onClick={state.act(WorkshopAction("unlink"))}) { Text("Detach",color=cyan) }
        TextButton(onClick={state.act(WorkshopAction(if(state.running) "stop" else "start",amount=-1f))}) {
            Text(if(state.running) "Stop" else "Test joints",color=cyan)
        }
    }
}

@Composable
private fun WeightDialog(state: WorkshopState) {
    val p=state.project
    var low by remember { mutableStateOf(p.minimumGrams?.toString().orEmpty()) }
    var high by remember { mutableStateOf(p.maximumGrams?.toString().orEmpty()) }
    val min=low.toFloatOrNull()
    val max=high.toFloatOrNull()
    val valid=min!=null && max!=null && min.isFinite() && max.isFinite() && min>=0 && max>min
    AlertDialog(
        onDismissRequest={state.weightDialog=false},
        title={Text("Target weight")},
        text={
            Column {
                Text("Estimated ${p.total.fmt()} g including virtual weight. Hardware uses approximate material volume. This checks your target range only, not motor capacity.")
                OutlinedTextField(low,{low=it},label={Text("Minimum (g)")},singleLine=true)
                OutlinedTextField(high,{high=it},label={Text("Maximum (g)")},singleLine=true)
            }
        },
        confirmButton={TextButton(enabled=valid,onClick={state.act(WorkshopAction("limits",low,high))}) { Text("Apply") }},
        dismissButton={TextButton(onClick={state.weightDialog=false}) { Text("Cancel") }}
    )
}
