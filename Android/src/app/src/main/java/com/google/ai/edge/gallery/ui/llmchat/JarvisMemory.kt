package com.google.ai.edge.gallery.ui.llmchat

import android.app.KeyguardManager
import android.content.Context
import android.os.PowerManager
import java.io.File
import java.io.IOException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

internal fun Context.memoryUnlocked() =
  getSystemService(PowerManager::class.java).isInteractive &&
    !getSystemService(KeyguardManager::class.java).isKeyguardLocked

internal fun Context.memoryFile() = File(noBackupFilesDir, "jarvis-memory.json")

internal const val NOTE_LIMIT = 600
private const val CAPACITY = 100
private val address = Regex("""(?i)^(?:(?:hey\s+)?jarvis[,.:! ]+)?(?:please\s+)?""")
internal const val MEMORY_SPEECH = "memory-"
private val save = Regex("""(?i)^(?:remember|save to memory|correction)\b[,: ]*(?:that\s+)?(.*)$""")
private val forget = Regex("""(?i)^forget\b[,: ]*(.*)$""")
private val recall = Regex("""(?i)^(?:what (?:do you remember|can you remember)(?: about)?|recall|show my memories|list my memories|do you remember)\b[,: ]*(.*)$""")
private val personal = Regex("""(?i)^(?:what(?:'s| is| are| was)|when(?:'s| is)|who(?:'s| is)|tell me about|remind me (?:of|about)) (?:my|our) (.+)$""")
private val property = Regex("""(?i)^(?:my|our) (.+?) (?:is|are|was) .+$""")
private fun clean(text: String) = text.trim().trimEnd('.', '!', '?').replace(Regex("""\s+"""), " ")
private fun key(text: String) = clean(text).lowercase().replace("favorite", "favourite")
  .replace(Regex("""^(my|our|the) """), "")

internal fun recap(turns: List<String>): String =
  turns.filter { it.isNotBlank() }.takeLast(4).joinToString(" • ") {
    clean(it.substringBefore("\n\n[")).take(130)
  }

internal fun replyStyle(notes: List<String>): String {
  val preference = notes.lastOrNull {
    it.startsWith("I prefer ", true) && Regex("(?i)answers|replies|responses").containsMatchIn(it)
  }.orEmpty()
  return when {
    Regex("(?i)short|brief|concise").containsMatchIn(preference) -> "Prefer brief answers unless asked for detail."
    Regex("(?i)long|detailed").containsMatchIn(preference) -> "Prefer detailed answers unless asked for brevity."
    else -> ""
  }
}

internal data class MemoryResult(val notes: List<String>, val answer: String)

internal fun memoryCommand(
  input: String, notes: List<String>, unlocked: Boolean, summary: String = "",
): MemoryResult? {
  val text = clean(input).replaceFirst(address, "")
  val add = save.matchEntire(text)?.groupValues?.get(1)?.trim()
  val remove = forget.matchEntire(text)?.groupValues?.get(1)
  val show = when {
    text.equals("what do you know about me", true) -> "me"
    text.equals("what do I prefer", true) -> "I prefer"
    else -> recall.matchEntire(text)?.groupValues?.get(1)
  }
  val question = personal.matchEntire(text)?.groupValues?.get(1)
  if (add == null && remove == null && show == null && question == null) return null
  fun answer(value: String) = MemoryResult(notes, value)
  if (!unlocked) return answer("Unlock your tablet to use personal memory.")
  if (add != null) {
    val note = when (add.lowercase()) {
      "this conversation", "this chat" -> if (summary.isBlank()) return answer("There is no conversation to save yet.")
        else "Conversation: $summary"
      "", "that", "this" -> return answer("What should I remember?")
      else -> add
    }
    if (note.length > NOTE_LIMIT) return answer("Please shorten that memory to $NOTE_LIMIT characters.")
    val field = property.matchEntire(note)?.groupValues?.get(1)?.let(::key)
    val kept = notes.filterNot {
      it.equals(note, true) || (field != null && property.matchEntire(it)?.groupValues?.get(1)?.let(::key) == field)
    }
    if (kept.size >= CAPACITY) return answer("Memory is full. Delete an entry in Memory first.")
    return MemoryResult(kept + note, "I've saved that on this tablet.")
  }
  val topic = key(remove ?: show ?: question.orEmpty())
  val all = topic in setOf("", "me", "everything", "all", "all memories", "my memories", "memories")
  if (remove != null && all) return answer("Use Memory to delete individual entries.")
  val matches = notes.filter { all || key(it) == topic ||
    Regex("""\b${Regex.escape(topic)}\b""").containsMatchIn(key(it)) }
  if (remove != null) {
    if (matches.size > 1) return answer("More than one memory matches. Choose one in Memory.")
    if (matches.isEmpty()) return answer("I couldn't find that memory.")
    return MemoryResult(notes - matches.single(), "I've forgotten that entry.")
  }
  if (matches.isEmpty()) {
    if (question != null) return null
    return answer("I have no matching memories.")
  }
  val recent = matches.takeLast(5).joinToString(". ").take(900)
  return answer("You told me: $recent." + if (matches.size > 5 || recent.length == 900) " Open Memory to see all entries." else "")
}

// Serialize edits from voice and the editor. Replace the file only after a complete write.
internal object MemoryStore {
  @Synchronized fun read(file: File): List<String> =
    if (file.exists()) Json.decodeFromString<List<String>>(file.readText()) else emptyList()

  @Synchronized fun update(file: File, action: (List<String>) -> MemoryResult?): MemoryResult? {
    val old = read(file)
    val result = action(old) ?: return null
    if (result.notes != old) {
      val tmp = File(file.parentFile, file.name + ".tmp")
      try {
        tmp.writeText(Json.encodeToString(result.notes))
        if (!tmp.renameTo(file)) throw IOException("Cannot save memory")
      } finally {
        tmp.delete()
      }
    }
    return result
  }
}
