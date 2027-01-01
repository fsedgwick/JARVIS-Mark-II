package com.google.ai.edge.gallery.ui.workshop

internal sealed interface MeasurementVoice {
    data object Open : MeasurementVoice
    data object Close : MeasurementVoice
    data class Save(val name: String) : MeasurementVoice
}

private val boardAction = Regex(
    """(?i)(open|launch|close|exit) (?:the )?(?:online )?(?:measurements?|measuring tool|measurement tool)(?: app)?"""
)
private val saveLines = Regex(
    """(?i)save (?:this|these|it|(?:these |the )?(?:measurements?|lines?)) (?:as|a|under|called) (.+)"""
)

internal fun measurementVoice(input: String, open: Boolean): MeasurementVoice? {
    val text=input.trim().trimEnd('.', '!', '?').replace(Regex("""\s+""")," ")
        .replaceFirst(Regex("""(?i)^(?:(?:hey )?jarvis[, ]+)?(?:please )?"""),"")
    boardAction.matchEntire(text)?.let {
        return when(it.groupValues[1].lowercase()) {
            "open","launch" -> MeasurementVoice.Open
            else -> MeasurementVoice.Close
        }
    }
    if(!open) return null
    return saveLines.matchEntire(text)?.let { MeasurementVoice.Save(it.groupValues[1].trim()) }
}
