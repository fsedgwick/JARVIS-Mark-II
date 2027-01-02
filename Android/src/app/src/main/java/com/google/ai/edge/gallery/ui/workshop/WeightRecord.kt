package com.google.ai.edge.gallery.ui.workshop

import kotlinx.serialization.Serializable
import java.math.BigDecimal
import java.math.RoundingMode

internal enum class ScaleUnit(val title: String, val symbol: String, val shift: Int) {
    G("Grams","g",0), KG("Kilograms","kg",3), T("Tonnes","t",6);

    fun format(grams: Float): String {
        val amount=BigDecimal(grams.toString()).movePointLeft(shift)
        val rounded=amount.setScale(shift+3,RoundingMode.HALF_UP)
        val text=if(grams>0 && rounded.signum()==0) "<"+BigDecimal.ONE.movePointLeft(shift+3).toPlainString()
            else rounded.stripTrailingZeros().toPlainString()
        return "$text $symbol"
    }
}

@Serializable
internal data class WeightRecord(
    val name: String, val unit: ScaleUnit, val grams: Float,
    val parts: List<String> = emptyList()
) {
    val summary get() = "$name • ${unit.format(grams)} • "+parts.ifEmpty { listOf("Whole project") }.joinToString()
}

internal fun Project.weigh(name: String, unit: ScaleUnit, indices: Set<Int>): WeightRecord {
    require(parts.isNotEmpty())
    val chosen=indices.sorted().map { parts[it] }
    val grams=if(chosen.isEmpty()) total else chosen.sumOf { it.grams.toDouble() }.toFloat()
    return WeightRecord(name.trim(),unit,grams,chosen.map { it.name })
}

internal fun ProjectLibrary.changeWeight(key: String, expected: Project, old: WeightRecord?, next: WeightRecord?): Project {
    check(read().getValue(key)==expected)
    val records=expected.weights.toMutableList()
    if(next!=null) {
        require(next.name.isNotBlank() && next.name.length<=40)
        require(records.none { it!=old && it.name.equals(next.name,true) })
    }
    if(old==null) records.add(requireNotNull(next))
    else {
        val index=records.indexOf(old)
        require(index>=0)
        if(next==null) records.removeAt(index) else records[index]=next
    }
    return save(key,expected.copy(weights=records),replace=true).getValue(key)
}

internal sealed interface ScaleVoice {
    data object Open: ScaleVoice
    data object Close: ScaleVoice
    data class Save(val name: String): ScaleVoice
}

internal fun scaleVoice(input: String, open: Boolean): ScaleVoice? {
    val text=input.trim().trimEnd('.', '!', '?').replace(Regex("""\s+""")," ")
        .replaceFirst(Regex("""(?i)^(?:(?:hey )?jarvis[, ]+)?(?:please )?"""),"")
    Regex("""(?i)(open|launch|close|exit) (?:the )?(?:virtual weight|(?:virtual )?scale)(?: app)?""").matchEntire(text)?.let {
        return if(it.groupValues[1].lowercase() in listOf("open","launch")) ScaleVoice.Open else ScaleVoice.Close
    }
    if(!open) return null
    return Regex("""(?i)save (?:this |the )?weight (?:as|a|called) (.+)""").matchEntire(text)?.let {
        ScaleVoice.Save(it.groupValues[1].trim())
    }
}
