package com.google.ai.edge.gallery.ui.tablet

internal enum class Operation { OPEN, HOME, BACK, RECENTS, UP, DOWN, TAP, TYPE, VOLUME }
internal class TabletCommand(val op:Operation,val argument:String="")

private val prefix=Regex("""^(?:(?:hey )?jarvis[, ]+|please |can you |could you |on my tablet[, ]+)+""",RegexOption.IGNORE_CASE)
private val open=Regex("""(?:open|launch|start) (?:the app )?(.+)""",RegexOption.IGNORE_CASE)
private val tap=Regex("""(?:tap|press|click)(?: on)? (.+)""",RegexOption.IGNORE_CASE)
private val volume=Regex("""(?:set |turn )?(?:the )?(?:media )?volume (?:to )?(up|down|\d{1,3}(?: ?%| percent)?)""")
private val reserved=Regex("""(?:the |my |our )?(?:(?:3 ?d )?work ?(?:shop|bench|space)|project|projects|claw|gripper|simulation|chatbot|chat|memory|memories|expand mode|jarvis settings)\b.*""")

internal fun tabletCommand(input:String):TabletCommand? {
    val raw=input.trim().replaceFirst(prefix,"")
    if(raw.startsWith("type ",true) || raw.startsWith("dictate ",true))
        return TabletCommand(Operation.TYPE,raw.substringAfter(' ').trim())
    val text=raw.lowercase().trimEnd('.','?','!',',').removeSuffix(" please")
    when(text) {
        "go home","go to my home screen","go to home screen","go to the home screen","press home" -> return TabletCommand(Operation.HOME)
        "go back","press back" -> return TabletCommand(Operation.BACK)
        "recent apps","show recent apps","open recent apps","show recents" -> return TabletCommand(Operation.RECENTS)
        "scroll down" -> return TabletCommand(Operation.DOWN)
        "scroll up" -> return TabletCommand(Operation.UP)
    }
    volume.matchEntire(text)?.let { return TabletCommand(Operation.VOLUME,it.groupValues[1].takeWhile { c -> c!=' ' && c!='%' }) }
    tap.matchEntire(text)?.let { return TabletCommand(Operation.TAP,it.groupValues[1].removePrefix("the ").removeSuffix(" button")) }
    open.matchEntire(text)?.let {
        val label=it.groupValues[1].removeSuffix(" app")
        if(!reserved.matches(label) && !label.contains(" and ") && !label.contains(" then "))
            return TabletCommand(Operation.OPEN,label)
    }
    return null
}

// Navigation only. A web page or model reply cannot introduce new command verbs.
private val buttons=setOf("search","home","library","photos","albums","videos","history","play","pause",
    "next track","previous track","shuffle","full screen","exit full screen","subscriptions","shorts",
    "explore","back","forward","new tab","tabs","new note","create note","notes","folders","files",
    "pictures","downloads","favourites","favorites","maps","directions","layers","calendar","today",
    "day","week","month","timer","stopwatch","calculator","plus","minus","equals","multiply","divide")
internal fun supportedTap(label:String)=label in buttons || (label.length==1 && label[0] in '0'..'9')

internal fun appKey(label:String):String = when(val key=label.lowercase().filter { it.isLetterOrDigit() }) {
    "googlechrome" -> "chrome"
    "googlemaps" -> "maps"
    "samsungcalculator" -> "calculator"
    "youtubemusic" -> "ytmusic"
    else -> key
}

internal fun insertDictation(old:String,start:Int,end:Int,words:String):String? {
    if(words.isBlank() || words.length>500 || words.any { it.isISOControl() } || old.length>10000) return null
    // Preserve selected text and existing notes. Never replace a selection.
    if(old.isEmpty()) return words
    if(start!=end || start !in 0..old.length) return null
    val space=if(start>0 && !old[start-1].isWhitespace() && words.first().isLetterOrDigit()) " " else ""
    return old.substring(0,start)+space+words+old.substring(start)
}
