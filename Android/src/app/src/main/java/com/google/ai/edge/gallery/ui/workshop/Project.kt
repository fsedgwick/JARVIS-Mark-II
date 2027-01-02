package com.google.ai.edge.gallery.ui.workshop

import java.io.File
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
internal data class Part(
    val name: String,
    val shape: String = "Cube",
    val x: Float = 0f, val y: Float = 0f, val z: Float = 0f,
    val width: Float = 1f, val height: Float = 1f, val depth: Float = 1f,
    val colour: String = "cyan",
    val material: String = "PLA",
    val rx: Float = 0f, val ry: Float = 0f, val rz: Float = 0f,
    val kit: String = "",
    val ratings: Ratings = Ratings(),
    val carving: Carving? = null,
    val output: Float = 0f,
    val ballast: Float = 0f,
    val ballastY: Float? = null, // Fraction of local height, relative to the part origin.
)

internal val colours = linkedMapOf(
    "black" to 0xff191b20, "white" to 0xfffafafa, "grey" to 0xff898e96,
    "brown" to 0xff88492b, "purple" to 0xff9749ef, "orange" to 0xffff831f,
    "pink" to 0xffff79b5, "yellow" to 0xffffdf23, "teal" to 0xff008b87,
    "navy" to 0xff213675, "maroon" to 0xff821338, "lime" to 0xffb7f438,
    "beige" to 0xffead9b6, "bronze" to 0xffcd7f32, "violet" to 0xffb677ff,
    "turquoise" to 0xff39dfbf, "magenta" to 0xffe63bc7, "olive" to 0xff828635,
    "coral" to 0xffff7865, "lavender" to 0xffc2b5f4, "indigo" to 0xff5839a6,
    "cyan" to 0xff29dfff, "silver" to 0xffbdd3ec, "gold" to 0xffffb447,
    "red" to 0xffff5266, "green" to 0xff43e8a8, "blue" to 0xff507cff,
)

internal fun arm() = listOf(
    Part("Base", "Cylinder", y = -1.25f, width = 1.6f, height = .32f, depth = 1.6f),
    Part("Shoulder", "Sphere", y = -.93f, width = .68f, height = .68f, depth = .68f, colour = "gold"),
    Part("Upper arm", y = -.28f, width = .42f, height = 1.2f, depth = .44f, colour = "silver"),
    Part("Elbow", "Sphere", y = .38f, width = .62f, height = .62f, depth = .62f),
    Part("Forearm", x = .64f, y = .38f, width = 1.24f, height = .32f, depth = .38f, colour = "silver"),
    Part("Wrist", x = 1.33f, y = .38f, width = .26f, height = .62f, depth = .38f, colour = "gold"),
    Part("Top claw", x = 1.65f, y = .63f, width = .5f, height = .12f, depth = .25f),
    Part("Bottom claw", x = 1.65f, y = .13f, width = .5f, height = .12f, depth = .25f),
)

@Serializable
internal data class Project(
    val parts: List<Part> = emptyList(), val selected: Int = -1,
    val yaw: Float = -30f, val pitch: Float = 22f, val zoom: Float = 1f,
    val links: List<Link> = emptyList(),
    val minimumGrams: Float? = null, val maximumGrams: Float? = null,
    val measurements: List<LineGroup> = emptyList(),
    val weights: List<WeightRecord> = emptyList(),
    val bodyPlacement: String = "",
) {
    val current get() = parts.getOrNull(selected)
    fun change(edit: (Part) -> Part) = copy(parts = parts.mapIndexed { i, p ->
        if (i == selected) edit(p) else p
    })
    fun add(shape: String): Project {
        val items = components(shape)
        if (items.size + parts.size > 32) return this
        val offset = if (parts.isEmpty()) 0f else (parts.maxOf { it.x + it.width / 2 } + .65f).coerceAtMost(5f)
        val id = if (items.size == 1) "" else generateSequence(1) { it+1 }
            .map { "$shape#$it" }.first { id -> parts.none { it.kit==id } }
        val extra = items.map { part ->
            val name = generateSequence(1) { it + 1 }.map { if (it == 1) part.name else "${part.name} $it" }
                .first { candidate -> parts.none { it.name == candidate } }
            part.copy(name = name, x = part.x + offset, kit = id)
        }
        return copy(parts = parts + extra, selected = parts.size)
    }
    fun remove() = if (current == null) this else copy(
        links = links.filterNot { it.child == current?.name || it.parent == current?.name },
        parts = parts.filterIndexed { i, _ -> i != selected }.map { part ->
            if (current?.shape=="Battery" && part.ratings.source==current?.name)
                part.copy(ratings=part.ratings.copy(source="Disconnected"))
            else part
        }, selected = parts.size - 2
    )
}

internal class ProjectLibrary(private val file: File) {
    fun read(): Map<String, Project> =
        if (file.exists()) Json.decodeFromString<Map<String, Project>>(file.readText()) else emptyMap()

    fun save(name: String, project: Project, replace: Boolean = false): Map<String, Project> {
        require(name.isNotBlank() && name.length <= 48)
        val library = read().toMutableMap()
        val key = library.keys.firstOrNull { it.equals(name, true) } ?: name
        check(replace || key !in library || library[key] == project)
        library[key] = project
        return write(library)
    }

    // Commit the old draft and new build together, never replacing a saved version.
    fun saveBuild(title:String,scene:Project,draft:Pair<String,Project>?):Pair<String,Map<String,Project>> {
        val entries=read().toMutableMap()
        fun insert(label:String,model:Project):String {
            val base=label.trim().ifBlank { "Untitled" }
            var n=1
            while(true) {
                val suffix=if(n==1) "" else " $n"
                val key=base.take(48-suffix.length).trimEnd()+suffix
                if(entries.keys.none { it.equals(key,true) }) {
                    entries[key]=model
                    return key
                }
                n++
            }
        }
        draft?.let { insert(it.first,it.second) }
        val key=insert(title,scene)
        return key to write(entries)
    }

    fun manage(name: String, replacement: String?): Map<String, Project> {
        val library = read().toMutableMap()
        val scene = requireNotNull(library.remove(name))
        if (replacement != null) {
            require(replacement.isNotBlank() && replacement.length <= 48)
            require(library.keys.none { it.equals(replacement,true) })
            library[replacement] = scene
        }
        return write(library)
    }

    private fun write(library: Map<String,Project>): Map<String,Project> {
        val temp = File(file.parentFile, file.name + ".new")
        try {
            temp.writeText(Json.encodeToString(library))
            check(temp.renameTo(file))
        } finally {
            temp.delete()
        }
        return library
    }
}

internal data class WorkshopAction(
    val verb: String, val value: String = "", val target: String = "it",
    val direction: String = "", val amount: Float = 0f, val material: String = "", val link: Link? = null, val projectTitle:String = ""
)

internal fun workshopCommand(input: String, open: Boolean): WorkshopAction? {
    val text = input.trim().trimStart(',', '.', ':', '!', '?', '–', '-', ' ').trimEnd('.', '!', '?').replace(Regex("\\s+"), " ")
        .replaceFirst(Regex("(?i)^(?:(?:hey |okay )?jarvis[, ]+)?(?:(?:okay|ok|please|now|then|can you|could you|would you|i want you to|go ahead and|and)[, ]+)*"), "")
        .replaceFirst(Regex("(?i)[,. ]+(?:make sure .*evenly|evenly|centred|centered|please|for me|right now)$"), "")
    if (open) {
        val lamp=Regex("""(?:turn|switch) (?:the )?(led|light|lamp)( [0-9]+)? (on|off)""").matchEntire(text.lowercase())
        if (lamp!=null) return WorkshopAction("light",lamp.groupValues[3],"LED"+lamp.groupValues[2])
        val wire=Regex("""(?:wire|connect) (?:the )?(?:led|light|lamp)( [0-9]+)? to (?:the )?battery( [0-9]+)?(?: with a wire)?""").matchEntire(text.lowercase())
        if (wire!=null) return WorkshopAction("wire","Battery"+wire.groupValues[2],"LED"+wire.groupValues[1])
    }
    if (open && text.endsWith(" gray",true)) return workshopCommand(text.dropLast(4)+"grey",true)
    if (open && !text.contains(" then ",true)) {
        val body=requestBody(text)
        goalCommand(body)?.let { return it }
        if (wantsEdit(body)) adjustment(body)?.let { return it }
    }
    guidedCommand(text.lowercase(), open)?.let { return it }
    fun groups(pattern: String) = Regex(pattern, RegexOption.IGNORE_CASE).matchEntire(text)?.groupValues
    fun match(pattern: String) = groups(pattern)?.last()
    if (match("open (?:the |jarvis )?(?:3d )?(?:workshop|workbench|workspace)") != null) return WorkshopAction("show")
    match("open project (.+)")?.let { return WorkshopAction("open", it) }
    // A compound build is atomic. Each clause must be a known local edit.
    if (text.contains(Regex("(?i) (?:and )?then "))) {
        val clauses = text.split(Regex("(?i)[,;]? (?:and )?then "))
        if (clauses.size in 2..10 && clauses.all {
            workshopCommand(it,true)?.verb in setOf("add","size","place","move","colour","material","select","turn","scale","grip","lift","swing","drive","rotate","delta","increment","relative","link","wire","light")
        } && (open || workshopCommand(clauses.first(),false)?.verb == "add")) {
            return WorkshopAction("sequence",text)
        }
        return null
    }
    val materials = density.keys.joinToString("|") + "|aluminum|eva foam"
    fun material(word: String) = density.keys.firstOrNull { it.equals(word,true) }
        ?: when (word.lowercase()) {
            "aluminum" -> "Aluminium"
            "eva foam" -> "Foam"
            else -> ""
        }
    val objects = (shapes + extraNames.keys).joinToString("|") + "|l e d|led light|light|lamp|cable|servo motor|electric motor|dc motor|stepper motor|gripper|robotic arm|robot arm|triangular prism|box|ball|washer"
    val relation = "(?:on |to |at )?(?:the )?(top|bottom|above|below|under|left|right)(?: of)? (?:the )?(.+)"
    fun axis(word: String) = when(word.lowercase()) {
        "above" -> "top"
        "under","below" -> "bottom"
        else -> word.lowercase()
    }
    groups("(?:create|make|add|insert|build|put|place|generate) (?:me )?(?:a |an |the |another |one )?(?:3d )?(?:model of (?:a |an )?)?(?:($materials) )?($objects)(?: $relation)?")?.let {
        return WorkshopAction("add",catalogueName(it[2]),it[4].ifBlank { "it" },axis(it[3]),material=material(it[1]))
    }
    if (!open) return null
    match("rotate (?:the )?(?:camera|view) (?:by )?(-?[0-9]{1,3})(?: degrees|°)?")?.let {
        return WorkshopAction("orbit",it)
    }
    match("save (?:this |it |the project )?as (?:project )?(.+)")?.let { return WorkshopAction("save", it) }
    if (match("save(?: it| project)?") != null) return WorkshopAction("save")
    match("select (?:the )?(.+)")?.let { return WorkshopAction("select", it) }
    match("rotate(?: it)? (?:by )?(-?[0-9]{1,3})(?: degrees|°)?")?.let { return WorkshopAction("rotate", it) }
    motionCommand(text)?.let { return it }
    match("make (?:it |this |the selected part )?(${colours.keys.joinToString("|")})")?.let {
        return WorkshopAction("colour", it.lowercase())
    }
    groups("(?:paint|make|colour|color) (?:the )?(.+?) (${colours.keys.joinToString("|")})")?.let {
        return WorkshopAction("colour",it[2].lowercase(),it[1])
    }
    match("make (?:the )?(.+) twice as wide")?.let { return WorkshopAction("widen", it) }
    groups("(?:make|change|set) (?:the )?(.+?) (?:out of |to |from |of )?($materials)")?.let {
        return WorkshopAction("material",material(it[2]),if (it[1].equals("material",true)) "it" else it[1])
    }
    val number = "([0-9]+[.]?[0-9]*) *(mm|cm|millimetres?|millimeters?|centimetres?|centimeters?)"
    fun mm(value: String, unit: String) = value.toFloat() * if (unit.startsWith("c",true)) 10 else 1
    groups("(?:make|set) (?:the )?(.+?) $number (wide|tall|high|deep|in diameter)")?.let {
        return WorkshopAction("size",it[4].lowercase(),it[1],amount=mm(it[2],it[3]))
    }
    groups("move (?:the )?(.+?) (up|down|left|right|forward|back) (?:by )?$number")?.let {
        return WorkshopAction("move",it[2].lowercase(),it[1],amount=mm(it[3],it[4]))
    }
    groups("(?:move|put|place) (?:the )?(.+?) $relation")?.let {
        return WorkshopAction("place",it[1],it[3],axis(it[2]))
    }
    match("(?:delete|remove) (?:the )?(.+)")?.let { return WorkshopAction("delete",target=it) }
    if (match("undo(?: that| last change)?") != null) return WorkshopAction("undo")
    if (match("show (?:my |saved )?projects") != null) return WorkshopAction("projects")
    if (match("(?:back to|show) (?:the )?(?:bench|workshop|design)") != null) return WorkshopAction("show")
    if (match("reset (?:the )?view") != null) return WorkshopAction("reset")
    if (match("close (?:the )?(?:workshop|workspace|workbench)") != null) return WorkshopAction("close")
    if (match("new project") != null) return WorkshopAction("new")
    if (match("confirm(?: replace| overwrite| discard)?") != null) return WorkshopAction("confirm")
    if (match("cancel") != null) return WorkshopAction("cancel")
    if (match(".*\\b(?:buy|prices?|costs?|amazon|find these materials|shopping list)\\b.*") != null) return WorkshopAction("shop")
    if (match(".*\\b(?:balance|gravity|centre of mass|center of mass)\\b.*") != null)
        return WorkshopAction(if (match(".*\\b(?:balance|centre it|center it)\\b.*") != null) "balance" else "measure")
    if (match(".*\\b(?:weight|weigh|heavy|dimensions|measurements|size)\\b.*") != null)
        return WorkshopAction("measure")
    return null
}

internal fun catalogueName(word: String) = when(word.lowercase()) {
        "led","l e d","led light","light","lamp" -> "LED"
        "cable" -> "Wire"
        "robot arm","robotic arm" -> "Arm"
        "electric motor","dc motor" -> "Motor"
        "servo motor" -> "Servo"
        "stepper motor" -> "Stepper"
        "gripper" -> "Claw"
        "box" -> "Cube"
        "ball" -> "Sphere"
        "triangular prism" -> "Triangle"
        "washer" -> "Ring"
        else -> extraNames[word.lowercase()] ?: word.lowercase().replaceFirstChar(Char::uppercase)
    }
