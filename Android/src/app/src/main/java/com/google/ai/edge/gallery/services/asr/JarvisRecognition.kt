package com.google.ai.edge.gallery.services.asr

// Public vocabulary only. No project names or personal data are sent to the recognizer.
internal val jarvisHints = listOf(
    "Hey Jarvis", "Workshop", "robotic arm", "garage door", "tilting camera",
    "servo motor", "stepper motor", "cylinder", "triangle", "sensor", "LED",
    "millimetres", "centre of mass", "run simulation", "expand mode"
)

private val designCommand = Regex(
    """^(?:hey jarvis[, ]+)?(?:(?:can you|could you|please|jarvis|now|help me)[, ]+)*(?:build|design|generate|add|move|rotate|resize|paint|select|make|attach|connect) """
)
private val confusion = mapOf(
    "sill inder" to "cylinder", "silinder" to "cylinder", "cylender" to "cylinder",
    "try angle" to "triangle", "server motor" to "servo motor", "survey motor" to "servo motor",
    "censor" to "sensor", "senser" to "sensor", "robotic harm" to "robotic arm",
    "tilting camera with a centre" to "tilting camera with a sensor",
    "work shop" to "workshop", "step a motor" to "stepper motor"
).map { (heard,part) -> Regex("""\b$heard\b""") to part }

internal fun chooseJarvisTranscript(matches:List<String>, confidence:FloatArray?):String {
    val first=matches.firstOrNull().orEmpty()
    if(matches.size<2 || first.length !in 1..500) return first
    val text=first.lowercase().trim()
    if(!designCommand.containsMatchIn(text) || "project" in text) return first
    // Only one known substitution in an otherwise identical hypothesis. Never invent a word.
    val expected=confusion.firstNotNullOfOrNull { (pattern,term) ->
        if(pattern.containsMatchIn(text)) pattern.replaceFirst(text,term) else null
    } ?: return first
    for(i in 1 until minOf(4,matches.size)) {
        if(matches[i].trim().lowercase()!=expected) continue
        val best=confidence?.getOrNull(0) ?: -1f
        val other=confidence?.getOrNull(i) ?: -1f
        if(best>=0 && other>=0 && best-other>.15f) continue
        return matches[i]
    }
    return first
}
