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
)

internal val colours = linkedMapOf(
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
) {
    val current get() = parts.getOrNull(selected)
    fun change(edit: (Part) -> Part) = copy(parts = parts.mapIndexed { i, p ->
        if (i == selected) edit(p) else p
    })
    fun add(shape: String): Project {
        val items = if (shape == "Arm") arm() else listOf(Part(shape, shape))
        if (items.size + parts.size > 32) return this
        val offset = if (parts.isEmpty()) 0f else (parts.maxOf { it.x + it.width / 2 } + .65f).coerceAtMost(5f)
        val extra = items.map { part ->
            val name = generateSequence(1) { it + 1 }.map { if (it == 1) part.name else "${part.name} $it" }
                .first { candidate -> parts.none { it.name == candidate } }
            part.copy(name = name, x = part.x + offset)
        }
        return copy(parts = parts + extra, selected = parts.size)
    }
    fun remove() = if (current == null) this else copy(
        parts = parts.filterIndexed { i, _ -> i != selected }, selected = parts.size - 2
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

internal data class WorkshopAction(val verb: String, val value: String = "")

internal fun workshopCommand(input: String, open: Boolean): WorkshopAction? {
    val text = input.trim().trimEnd('.', '!', '?').replace(Regex("\\s+"), " ")
        .replaceFirst(Regex("(?i)^(?:hey )?jarvis[, ]+"), "")
    fun match(pattern: String) = Regex(pattern, RegexOption.IGNORE_CASE).matchEntire(text)?.groupValues?.last()
    if (match("open (?:the |jarvis )?(?:3d )?(?:workshop|workbench|workspace)") != null) return WorkshopAction("show")
    match("open project (.+)")?.let { return WorkshopAction("open", it) }
    match("(?:create|make|add) (?:a |an )?(?:3d )?(?:model of (?:a |an )?)?(cube|sphere|cylinder|robotic arm|robot arm)")?.let {
        return WorkshopAction("add", if (it.endsWith("arm", true)) "Arm" else it.lowercase().replaceFirstChar(Char::uppercase))
    }
    if (!open) return null
    match("save (?:this |it )?as (?:project )?(.+)")?.let { return WorkshopAction("save", it) }
    match("select (?:the )?(.+)")?.let { return WorkshopAction("select", it) }
    match("rotate(?: it)? (-?[0-9]{1,3})(?: degrees|°)?")?.let { return WorkshopAction("rotate", it) }
    match("make (?:it |this |the selected part )?(${colours.keys.joinToString("|")})")?.let {
        return WorkshopAction("colour", it.lowercase())
    }
    match("make (?:the )?(.+) twice as wide")?.let { return WorkshopAction("widen", it) }
    return null
}
