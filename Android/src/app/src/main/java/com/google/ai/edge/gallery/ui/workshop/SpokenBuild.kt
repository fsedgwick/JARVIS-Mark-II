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
