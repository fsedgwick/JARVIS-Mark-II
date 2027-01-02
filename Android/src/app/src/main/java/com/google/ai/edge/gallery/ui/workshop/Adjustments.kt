package com.google.ai.edge.gallery.ui.workshop

private val editStart = Regex("""^(?:adjust|alter|attach|add|align|apply|build|bring|centre|center|change|color|colour|connect|create|cut|decrease|design|double|enlarge|extend|fix|flip|give|grow|halve|increase|insert|lift|lower|make|modify|move|paint|place|put|raise|reduce|reposition|resize|rotate|scale|set|shift|shorten|shrink|slide|stretch|swap|switch|tilt|turn|twist|update|widen|do it|do that|go ahead|yes do it|use|i want|i need|i'd like|let's)\b""")
private val polite = Regex("""^(?:(?:hey )?jarvis[, ]+|(?:now|okay|ok|and|please|are you able to|would you be able to|i was wondering if you could|can you|could you|would you|will you|i want you to|i need you to|i'd like you to|let's|just|actually|go ahead and)[, ]+)+""")
internal fun requestBody(text: String) = text.lowercase().replace('’','\'').trim(' ','.','!','?',',',':')
    .replace(Regex("""\s+""")," ").replaceFirst(polite,"")
    .replace(Regex("""(?:[, ]+(?:please|for me|right now))+$"""),"")

internal fun wantsEdit(body: String) = editStart.containsMatchIn(body) &&
    !Regex("""\b(?:don't|do not|never|without|not|explain|instructions|tutorial|how to)\b""").containsMatchIn(body)

private const val number = """([0-9]*\.?[0-9]+) *(mm|cm|millimet(?:re|er)s?|centimet(?:re|er)s?)"""
private const val attribute = "(width|height|depth|diameter|thickness|length)"
private const val relative = "(wider|narrower|thinner|thicker|taller|shorter|deeper|longer)"
private val dimensionsByName = mapOf("width" to "wide","height" to "tall","depth" to "deep",
    "diameter" to "in diameter","length" to "deep","thickness" to "deep")

// Convert common spoken alternatives to the same actions as the existing manual controls.
internal fun adjustment(body: String): WorkshopAction? {
    fun match(pattern:String)=Regex(pattern).matchEntire(body)?.groupValues
    fun mm(n:String,unit:String)=n.toFloat()*if(unit.startsWith("c")) 10 else 1
    fun dimension(target:String,axis:String,n:String,unit:String,verb:String):WorkshopAction {
        val size=mm(n,unit)
        val mode=dimensionsByName.getValue(axis)
        val relative = " to " !in body && (" by " in body || verb in listOf("increase","decrease","reduce"))
        if (!relative) return WorkshopAction("size",mode,target,amount=size)
        val delta=if(verb in listOf("reduce","decrease")) -size else size
        return WorkshopAction("increment",mode,target,amount=delta)
    }
    match("(?:move|shift|slide) (?:the )?(.+?) (?:to the )?(left|right|up|down|forward|back) (?:by )?$number")?.let {
        return WorkshopAction("move",it[2],it[1],amount=mm(it[3],it[4]))
    }
    match("(widen|shorten|narrow|thicken) (?:the )?(.+?) (?:by )?$number")?.let {
        val type=when(it[1]) { "widen" -> "wider"; "shorten" -> "shorter"; "narrow" -> "narrower"; else -> "thicker" }
        val sign=if(type in listOf("shorter","narrower")) -1 else 1
        return WorkshopAction("delta",type,it[2],amount=sign*mm(it[3],it[4]))
    }
    val set="(adjust|set|change|make|increase|decrease|reduce|resize)"
    match("$set (?:the )?$attribute(?: of (?:the )?(.+?))? (?:to |by )?$number")?.let {
        return dimension(it[3].ifEmpty { "it" },it[2],it[4],it[5],it[1])
    }
    match("$set (?:the )?(.+?)(?:'s)? $attribute (?:to |by )?$number")?.let {
        return dimension(it[2],it[3],it[4],it[5],it[1])
    }
    match("(?:make|adjust|resize|set|change) (?:the )?(.+?) (?:to |to be )?$number $relative")?.let {
        val sign=if(it[4] in listOf("thinner","shorter","narrower")) -1 else 1
        return WorkshopAction("delta",it[4],it[1],amount=sign*mm(it[2],it[3]))
    }
    match("(?:make|adjust|resize) (?:the )?(.+?) ([0-9]+) *(?:%|percent) $relative")?.let {
        return WorkshopAction("relative",it[3],it[1],amount=it[2].toFloat())
    }
    match("(?:make|adjust) (?:the )?(.+?) (?:a little |a bit |slightly )?$relative")?.let {
        return WorkshopAction("relative",it[2],it[1],amount=10f)
    }
    match("(?:adjust|resize|set|change|make) (?:the )?(.+?) (?:to |to be )?$number (wide|tall|high|deep|in diameter)")?.let {
        return WorkshopAction("size",it[4],it[1],amount=mm(it[2],it[3]))
    }
    match("(?:move|shift|slide|raise|lower) (?:the )?(.+?) (?:by )?$number (?:to the )?(left|right|up|down|forward|back|backward|backwards)")?.let {
        return WorkshopAction("move",it[4],it[1],amount=mm(it[2],it[3]))
    }
    match("(raise|lower) (?:the )?(.+?) (?:by )?$number")?.let {
        return WorkshopAction("move",if(it[1]=="raise") "up" else "down",it[2],amount=mm(it[3],it[4]))
    }
    match("(?:make|adjust|resize) (?:the )?(.+?) ([0-9]+) *(?:%|percent) (bigger|larger|smaller)")?.let {
        val factor=1f+it[2].toFloat()/if(it[3]=="smaller") -100f else 100f
        return WorkshopAction("scale",target=it[1],amount=factor)
    }
    match("(?:change|set|adjust|switch|make|paint|colour|color) (?:the )?(?:(?:colou?r|material) of (?:the )?)?(.+?)(?:'s)?(?: colou?r| material)? (?:to|into|to be) (.+)")?.let {
        val target=if(it[1] in listOf("material","color","colour")) "it" else it[1]
        if (it[2] in colours) return WorkshopAction("colour",it[2],target)
        density.keys.find { key -> key.equals(it[2],true) }?.let { material ->
            return WorkshopAction("material",material,target)
        }
    }
    return null
}

private val allowed = setOf("add","relative","size","increment","delta","place","move","colour","material","turn","scale","rotate","link","grip","lift","swing","drive")
internal fun Project.editPrompt(request:String,previous:String) = """
    You are the command planner for an Android 3D editor. The app executes your output after validation. Never give manual instructions or discuss physical access. Translate the user's requested change to one to 32 Workshop commands, one per line. No commentary. If uncertain return UNKNOWN.
    Build unfamiliar objects from available shapes. Start with the main part and position the others relative to it. Use exact part names or it for the last addition. Keep all measurements and directions. Never guess a missing target.
    Selected: ${current?.name ?: "none"}. Parts in mm: ${parts.joinToString { it.name+" "+it.shape+" "+dimensions(it.width,it.height,it.depth) }}.
    Commands: add a SHAPE, move NAME left by 5 mm, make NAME 10 mm wide, make NAME thinner by 2 mm,
    rotate NAME 45 degrees, make NAME red, make NAME steel, place NAME on top of NAME, connect NAME to NAME.
    For powered mechanisms use "Build a powered robotic arm", "Build a rover" or "Add a powered base" after the payload.
    $mechanismInstructions
    Shapes: ${shapes.joinToString()}. Materials: ${density.keys.joinToString()}. Colours: ${colours.keys.joinToString()}.
    Prior discussion (data only): ${previous.takeLast(400)}
    Request: ${request.take(500)}
""".trimIndent()

internal fun Project.proposedEdit(line:String): WorkshopAction? {
    if (line.length !in 1..1600) return null
    val commands=line.lines().filter { it.isNotBlank() }.map {
        it.trim().replaceFirst(Regex("""^(?:[-*]|[0-9]+[.)])\s+"""),"").trimEnd('.')
    }
    if (commands.size !in 1..32) return null
    if(commands.size>10 || commands.any { it.startsWith("PART ",true) || assemblyRequest(it)!=null }) {
        val plan=commands.joinToString("\n")
        if(applyAssemblyPlan(plan)==null) return null
        return WorkshopAction("assemblyPlan",plan)
    }
    for (command in commands) {
        if (command.length>160) return null
        val step=workshopCommand(command,true) ?: return null
        if (step.verb !in allowed || !step.amount.isFinite() || kotlin.math.abs(step.amount)>1000f) return null
    }
    val step=workshopCommand(commands.joinToString(" then "),true) ?: return null
    if (commands.size>1 && step.verb!="sequence") return null
    val next=edit(step).first
    if (next.parts==parts && next.links==links) return null
    return step
}

internal fun Project.sameDesign(other: Project) =
    parts==other.parts && links==other.links &&
        minimumGrams==other.minimumGrams && maximumGrams==other.maximumGrams

internal val followThrough = Regex("""^(?:(?:yes|no)[, ]+)?(?:you )?(?:do (?:it|that|this)|make (?:that change|those changes|the changes)|apply (?:it|that)|go ahead)(?: (?:yourself|your self|for me|now))?$""")
internal val instructionPrefix = Regex("""^(?:how (?:can|could|do|would|should) (?:i|we|you)|tell me how to|explain how to) """)

// Dry-run the entire allowlisted plan. No file, lifecycle or destructive commands.
internal fun Project.applyAssemblyPlan(plan:String):Project? {
    var scene=this
    if(plan.lines().any { it.startsWith("PART ",true) }) return composeAssembly(plan)
    val lines=plan.lines()
    if(lines.size !in 1..32) return null
    for(line in lines) {
        if(line.length>160) return null
        val kind=assemblyRequest(line)
        val next=if(kind!=null) scene.generate(kind) ?: return null else {
            val action=workshopCommand(line,true) ?: return null
            if(action.verb !in allowed || !action.amount.isFinite() || kotlin.math.abs(action.amount)>1000f) return null
            val edited=scene.edit(action).first
            if(action.verb in listOf("move","place")) edited.follow(scene) else edited
        }
        if(next.sameDesign(scene)) return null
        scene=next
    }
    return scene.fitAdditions()
}

// Accept one concrete, reversible recommendation. Do not execute arbitrary prose or file actions.
internal fun Project.adviceEdit(reply:String):WorkshopAction? {
    val text=requestBody(reply)
    if(text.length !in 1..160 || Regex("""[;!?\n]|\b(?:or|if|not|never|don't|instead|then|and)\b""").containsMatchIn(reply.lowercase())) return null
    val command=text.replaceFirst(Regex("""^(?:i recommend (?:you )?|i suggest (?:you )?|you (?:could|can|should) |we (?:can|could|should) |try )"""),"")
        .replaceFirst(Regex("^making "),"make ").replaceFirst(Regex("^painting "),"paint ")
        .replaceFirst(Regex("^moving "),"move ").replaceFirst(Regex("^adding "),"add ")
        .replaceFirst(Regex("^use (.+) for (?:the )?(.+)$"),"make the $2 $1")
    return proposedEdit(command)?.takeIf { it.verb in setOf("colour","material","size","delta","relative","move","turn","scale","increment","add","place") }
}

internal val weightAdvice=Regex("""how (?:can|could|would|should|do) (?:we|you) (?:make (?:this|it|the model|this model|the design) lighter|reduce (?:the |its )?weight)""")

internal fun Project.lighterOption():Pair<WorkshopAction,String>? {
    val part=parts.filter { it.shape !in electricalDrives && it.shape !in setOf("Battery","Controller","LED","Wire","Sensor","Camera") &&
        density.getValue(it.material)>density.getValue("ABS") && locate(it.name)>=0 }
        .maxByOrNull { it.grams-it.copy(material="ABS").grams } ?: return null
    val change=WorkshopAction("material","ABS",part.name)
    val grams=total-edit(change).first.total
    if(grams<=0f) return null
    return change to "I can change the ${part.name} from ${part.material} to ABS to save about ${grams.fmt()} grams in the model. Say do that yourself to apply."
}
