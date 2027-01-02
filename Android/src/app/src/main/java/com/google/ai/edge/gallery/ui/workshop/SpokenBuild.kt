package com.google.ai.edge.gallery.ui.workshop

private val benchName = """(?:the )?(?:3d )?(?:work ?shop|work ?space|work ?bench)\b"""
private val openBench = Regex("""^open $benchName(?:,? (?:and |then )?)?""")
private val createPart = Regex("""^(?:add|create|build|design|make|generate|put|insert|place|draw|construct) (?:me )?(?:a |an |another |one )?(.+)$""")
private val paintName = Regex("^("+colours.keys.joinToString("|")+") (.+)$")
private val counts = listOf("zero","one","two","three","four","five","six","seven","eight","nine","ten")
private val quantity = Regex("^([2-9]|10|"+counts.drop(2).joinToString("|")+") (.+)s$")
private val clauseBreak = Regex("""(?:,? (?:and then|then|and|with) |, )(?=(?:a |an |another |add |put |make |move |place |paint |change |set |rotate |connect |attach |insert |resize |build |adjust |increase |reduce |decrease |[2-9] |two |three |four ))""")
private val draftRequest = Regex("""^(?:do|build|make|create|design|model|generate|put|draw|construct) (?:me )?(?:(?:this|that|the|our) (?:model|design|project|thing)|this|that|it|what we (?:just )?(?:talked about|discussed)|our design)(?: (?:we (?:just )?(?:talked about|discussed)|from (?:our |the )?(?:chat|conversation)))?(?: (?:in|on|into) $benchName)?$""")

internal fun editIntent(body: String): Boolean {
    if (wantsEdit(body)) return true
    return Regex("""^(?:can we|could we|would you mind|just|draw|construct|generate|model|design|try (?:to )?(?:make|add|build)|i want|i need|let's|bigger|smaller|wider|taller|thinner|more|less|put|give me|turn it|ad|a|an)\b""")
        .containsMatchIn(body) && !Regex("""\b(?:don't|never|not|explain|how to|do not)\b""").containsMatchIn(body)
}

// Only accept complete, executable requests. Leave questions and project names untouched.
internal fun spokenBuild(body: String, visible: Boolean): WorkshopAction? {
    val opened = openBench.containsMatchIn(body)
    if (!visible && !opened && !Regex(""" (?:in|into|on) (?:the |my |our )?(?:virtual |3 d |3d |jarvis )?(?:work ?shop|work ?space|work ?bench)\b""").containsMatchIn(body)) return null
    val raw = body.replaceFirst(openBench,"").trim()
        .replace(Regex("""\b(?:virtual |3 d |jarvis )?(?:work shop|workshop|work space|workspace)\b"""),"workshop")
        .replace(Regex("""\bwe (?:have |were )?(?:just )?(?:discussed|talking about)\b"""),"we discussed")
    if (Regex("""^(?:generate|create|build|design|make|do|put|draw|model) (?:me )?(?:(?:this|that|the|our) (?:3d )?(?:model|project|design|thing)|it|this|that|what we discussed)(?: (?:that )?we (?:just )?(?:discussed|talked about))? (?:in|into|on) (?:the |my |our )?(?:3d )?(?:workshop|workbench)(?: (?:for me|now|please|from our chat))?$""").matches(raw)) return WorkshopAction("draft")
    if (opened && raw.isEmpty()) return WorkshopAction("show")
    if (draftRequest.matches(raw) && (opened || raw.contains(Regex("""\b(?:work ?shop|work ?space|work ?bench|discussed|talked about|conversation|chat)\b""")))) return WorkshopAction("draft")
    if (visible && raw in setOf("wider","taller","thinner","shorter","thicker","narrower","deeper")) {
        return workshopCommand("make it $raw",true)
    }
    if (raw.length>500 || !editIntent(raw) && !Regex("""^(?:a|an|another) """).containsMatchIn(raw)) return null
    val text = raw.replace(Regex(""" (?:in|into|on|to) $benchName$"""),"")
        .replaceFirst(Regex("""^(?:i want|i need|give me) (?:you to )?(?=an? )"""),"add ")
        .replaceFirst(Regex("""^(?:can we|could we|would you mind|let's|i'd like to|i want to|please just|just) """),"")
        .replaceFirst(Regex("""^(?:put|add|place) (an? .+?) (?:onto|on) (?:the )?(?!top\b|bottom\b)([a-z]+(?: [0-9]+)?)$"""),"add $1 on top of the $2")
        .replaceFirst(Regex("""^try (?:to )?"""),"")
        .replace(Regex("""\bad (?=an? )"""),"add ")
        .replace(Regex("""\b(?:silinder|cylender)\b"""),"cylinder")
        .replace(Regex("""\btry angle\b"""),"triangle")
        .replace(Regex("""\b(\d+(?:\.\d+)?) (?:m m|mil|mils)\b"""),"$1 mm")
    val steps = mutableListOf<String>()
    for (piece in text.split(clauseBreak)) {
        val clause = piece.trim().replaceFirst(Regex("""^(?=an? |another |[2-9] |two |three |four )"""),"add ")
            .replace(Regex("""\b(on top|at the bottom)$"""),"$1 of it")
        val objectText = createPart.matchEntire(clause)?.groupValues?.get(1)
        val count = objectText?.let { quantity.matchEntire(it) }
        val n = count?.groupValues?.get(1)?.let { it.toIntOrNull() ?: counts.indexOf(it) } ?: 1
        val item = count?.groupValues?.get(2) ?: objectText.orEmpty()
        val paint = paintName.matchEntire(item)
        val shape = paint?.groupValues?.get(2) ?: item
        val addition = "add a $shape"
        if (objectText!=null && !clause.startsWith("place the ") && !clause.startsWith("put the ") && workshopCommand(addition,true)?.verb=="add") {
            repeat(n) {
                steps.add(addition)
                if (paint!=null) steps.add("make it "+paint.groupValues[1])
            }
        } else steps.add(clause)
        if (steps.size>10) return null
    }
    if (steps.size==1 && steps.first()==body && visible) return null
    val action = workshopCommand(steps.joinToString(" then "),true) ?: return null
    if (steps.size>1) return action.takeIf { it.verb=="sequence" }
    return action.takeIf { it.verb in setOf("add","size","move","colour","material","delta","relative","place","turn","scale","increment") }
}

// A combined open-and-build request still belongs in Workshop if the requested
// design needs the planner. Never send that request to ordinary chat.
internal fun openingBuild(body: String): String? {
    if (!openBench.containsMatchIn(body)) return null
    return body.replaceFirst(openBench,"").trim().takeIf { editIntent(it) }
}

// If inference is unavailable, preserve explicit relationships and colours from
// the most recent complete user description instead of just listing shape names.
internal fun describedAssembly(history: List<String>): Project? {
    for (line in history.asReversed()) {
        if (!line.startsWith("User: ")) continue
        val body=requestBody(line.removePrefix("User: "))
        val assembly=assemblyRequest(body) ?: assemblyRequest("build $body")
        if(assembly!=null) return Project().generate(assembly)
        val action=spokenBuild(body,true) ?: continue
        if (action.verb!="sequence") continue
        val scene=Project().edit(action).first
        if (scene.parts.size>1) return scene.fitAdditions()
    }
    return null
}

// Match exact part names without compiling the full grammar for common add requests.
private val namedParts by lazy {
    shapes.associateBy { it.lowercase() } + extraNames +
        mapOf("robotic arm" to "Arm","robot arm" to "Arm","servo motor" to "Servo","stepper motor" to "Stepper")
}
private val simpleAdd=Regex("""^add (?:a |an |another |one )?(.+)$""")
internal fun quickAddition(body:String):WorkshopAction? {
    val name=simpleAdd.matchEntire(body)?.groupValues?.get(1) ?: return null
    return namedParts[name]?.let { WorkshopAction("add",it) }
}

private val location = """(?:in|inside|into|on|within) (?:of )?(?:(?:the|my|our|this|your) )?(?:3 ?d |virtual )?work ?(?:shop|space|bench)"""
private val atStart = Regex("""^$location[, ]+""")
private val atEnd = Regex("""[, ]+$location$""")
private val assist = Regex("""^(?:(?:help (?:me|us)(?: to)?|can we|could we|i'd like to|i want to|i need to|would you mind|please|actually|just) )+""")
private val buildVerb = Regex("""^(?:build|generate|create|make|construct|design|draw|model) """)
private val editVerb = Regex("""^(?:add|put|move|rotate|resize|paint|change|connect|attach|adjust|place|insert|turn|build|generate|create|make|construct|design|draw|model) """)
private val helpRequest = Regex("""^(?:help|help me|what can you do|what can you (?:make|build|generate|design)|(?:can you |are you able to )?(?:help me|(?:generate|build|make|design|create)(?: (?:things|stuff|models|objects|something|3d models))?)(?: and help me)?)$""")
internal const val workshopHelp = "I can build and edit 3D models here. Say build a rover, add a red cylinder, or make it wider. What would you like to build?"

internal fun workshopRequest(text:String, visible:Boolean):String? {
    val raw=requestBody(text)
    if(!visible && !atStart.containsMatchIn(raw) && !atEnd.containsMatchIn(raw)) return null
    val local=requestBody(raw.replaceFirst(atStart,"").replaceFirst(atEnd,""))
    if(raw!=local && draftRequest.matches(local)) return "build what we discussed in the workshop"
    if(helpRequest.matches(local)) return "workshop help"
    val action=local.replaceFirst(assist,"")
        .replaceFirst(Regex("""^(?:generating|building|making|creating|designing) """),"build ")
        .replaceFirst(Regex("""^(?:i'd like|i want|i need) (?:a|an) """),"build a ")
    if(!editVerb.containsMatchIn(action)) return null
    if(Regex("""\b(?:don't|never|not|do not|how to|explain)\b""").containsMatchIn(action)) return null
    val normalized=action.replaceFirst(Regex("""^(build|generate|create|make|design|draw|construct) (?:me )?(?:(?:a|the) )?(?:3 ?d )?(?:model|design|version) of (?:an? |the )?"""),"build ")
        .replaceFirst(Regex("""^(?:generate|create|build|make|design) (?:me )?(?:an? )?3 ?d """),"build ")
        .replaceFirst(Regex("""^(?:generate|create|build|make|design) (?:me )?(?:an? )?(.+) for me$"""),"build $1")
    if(normalized in setOf("build it","generate it","generate this model","generate that model","generate this","generate that") &&
        (local.startsWith("generate") || raw!=local)) return "build what we discussed in the workshop"
    return normalized.takeUnless { visible && raw==it }
}

internal fun isBuildRequest(text:String):Boolean {
    val body=requestBody(text)
    return buildVerb.containsMatchIn(body) && !Regex("""^make (?:it|this|that|the|my|these|those|all)\b""").containsMatchIn(body)
}
internal fun modelRefusal(text:String)=Regex("""(?i)\b(?:i (?:can(?:not|'t|’t)|am unable|don't have|do not have)|i'm unable|as an (?:ai|language model)|no access)\b""").containsMatchIn(text)

private val separateProject="""(?:a |an |another |the )?(?:brand new|new|fresh|different|separate) project|another project"""
private val projectPrefix=Regex("""^(?:(?:open|start|create|make) (?:$separateProject)(?:,? (?:and |then )+)|(?:in|on) (?:$separateProject)[, ]+)""")
private val projectSuffix=Regex("""[, ]+(?:in|as|on|into) (?:$separateProject)$""")

internal fun projectBuild(text:String):Pair<String,String>? {
    val body=requestBody(text)
    val stripped=body.replaceFirst(projectPrefix,"").replaceFirst(projectSuffix,"")
    val request=openingBuild(stripped) ?: stripped
    val standalone=Regex("""^(?:build|generate|create|design|construct|draw|make) (?:me )?(?:(?:an?|the) )?(.+)$""")
        .matchEntire(request) ?: return null
    if(request.startsWith("make ") && !Regex("""^make (?:me )?an? """).containsMatchIn(request)) return null
    if(draftRequest.matches(request) || request.contains(Regex("""\b(?:this|that|current|existing|selected|my project|new project|the project)\b"""))) return null
    val title=standalone.groupValues[1].take(48).trim().replaceFirstChar { it.uppercase() }
    return stripped to title
}

internal fun copyBuildRequest(body:String):Boolean {
    val request=body.replaceFirst(projectPrefix,"").replaceFirst(projectSuffix,"")
    return request!=body && Regex("""(?:build|make|create|copy|generate|design) (?:it|this|that|this model|this design)""").matches(request)
}

// Decide which app owns the request before attempting to recognise a particular model.
internal fun workshopLaunch(text:String):String? {
    val raw=requestBody(text)
    val body=requestBody(raw.replaceFirst(atStart,"").replaceFirst(atEnd,""))
        .replaceFirst(assist,"")
        .replaceFirst(Regex("""^(?:go ahead and |i'd like you to |i want you to |try to )"""),"")
        .replaceFirst(Regex("""^(build|design), +"""),"$1 ")
    val action=body.replaceFirst(projectPrefix,"").replaceFirst(projectSuffix,"")
    if(!Regex("""^(?:build|design)\b""").containsMatchIn(action)) return null
    if(Regex("""\b(?:don't|never|do not|explain how|tutorial)\b""").containsMatchIn(action)) return null
    if(action in listOf("build","design")) return "workshop help"
    if(draftRequest.matches(action)) return "build what we discussed in the workshop"
    return body
}
