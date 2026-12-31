package com.google.ai.edge.gallery.ui.workshop

import kotlin.math.*
import java.util.Locale

// One pre-existing scene unit represents 50 mm. Densities in grams per cubic cm.
internal const val MM = 50f
internal val density = linkedMapOf("PLA" to 1.24f, "Aluminium" to 2.70f, "Steel" to 7.85f,
    "Oak" to .75f, "Copper" to 8.96f, "ABS" to 1.04f, "Acrylic" to 1.18f, "Foam" to .05f,
    "Rubber" to 1.1f, "Silicone" to 1.15f, "Nylon" to 1.14f, "PETG" to 1.27f,
    "TPU" to 1.21f, "PVC" to 1.4f, "Plywood" to .6f, "Pine" to .5f,
    "Balsa" to .16f, "Cork" to .24f, "Cardboard" to .25f, "Brass" to 8.5f,
    "Titanium" to 4.5f, "Glass" to 2.5f, "Leather" to .86f, "Felt" to .25f)
internal val shapes = catalogue.keys.toList()

internal fun components(shape: String): List<Part> = when (shape) {
    "Arm" -> arm()
    "Table" -> buildList {
        add(Part("Top", width=3f, height=.16f, depth=2f, material="Oak"))
        for (x in listOf(-1.25f,1.25f)) for (z in listOf(-.75f,.75f))
            add(Part("Leg ${size}", "Cylinder", x,-.98f,z,.2f,1.8f,.2f,"silver","Steel"))
    }
    "Bridge" -> buildList {
        add(Part("Deck", width=4f, height=.2f, depth=1.4f, material="Oak"))
        for (i in -1..1) add(Part("Pier ${i+2}", x=i*1.5f,y=-.7f,width=.38f,height=1.2f,depth=1.3f,colour="silver"))
        for (z in listOf(-.65f,.65f)) add(Part("Rail ${size-3}", z=z,y=.3f,width=4f,height=.4f,depth=.08f))
    }
    "Rocket" -> buildList {
        add(Part("Body","Cylinder",height=2.4f,colour="silver"))
        add(Part("Nose","Cone",y=1.7f,colour="red"))
        for (x in listOf(-.65f,.65f)) {
            val side = if (x<0) "Left" else "Right"
            add(Part("$side booster","Cylinder",x,-.7f,0f,.4f,1.3f,.4f))
            add(Part("$side cap","Cone",x,.15f,0f,.4f,.4f,.4f,"gold"))
        }
    }
    "Tower" -> buildList {
        add(Part("Foundation","Cylinder",y=-1.4f,width=1.8f,height=.3f,depth=1.8f))
        add(Part("Column","Cylinder",height=2.5f,colour="silver"))
        add(Part("Roof","Pyramid",y=1.65f,width=1.6f,height=.8f,depth=1.6f,colour="gold"))
        for (i in 0..3) add(Part("Band ${i+1}","Ring",y=-1.05f+.7f*i,width=1.666667f,height=.1f,depth=1.666667f))
    }
    "Ring" -> listOf(Part(shape,shape,height=.22f))
    else -> hardware(shape)
}

internal val Part.grams: Float get() {
    val fraction = when(shape) {
        "Cylinder" -> PI/4
        "Sphere" -> PI/6
        "Triangle" -> .5
        "Ring" -> PI/4*(1-.6*.6)
        "Cone" -> PI/12
        "Pyramid" -> 1.0/3
        else -> hardwareSizes[shape]?.fill ?: 1.0
    }
    return (width*height*depth*(MM/10).pow(3)*fraction*density.getValue(material)*(carving?.solid?.remaining ?: 1f)).toFloat() + ballast
}
internal fun Float.fmt() = String.format(Locale.UK,"%.1f",this)
internal fun dimensions(x: Float,y: Float,z: Float) =
    "${(x*MM).fmt()} × ${(y*MM).fmt()} × ${(z*MM).fmt()} mm"

internal val Project.total get() = parts.sumOf { it.grams.toDouble() }.toFloat()
internal val Project.extents: String get() {
    val parts=this.parts.map { it.envelope() }
    return if (parts.isEmpty()) "Empty" else dimensions(
    parts.maxOf { it.x+it.width/2 } - parts.minOf { it.x-it.width/2 },
    parts.maxOf { it.y+it.height/2 } - parts.minOf { it.y-it.height/2 },
    parts.maxOf { it.z+it.depth/2 } - parts.minOf { it.z-it.depth/2 })
}

internal fun Project.centre(): Vertex {
    val m = total
    require(m > 0)
    fun mean(axis: (Part)->Float) = parts.sumOf { (axis(it)*it.grams).toDouble() }.toFloat()/m
    fun Part.offset(): Vertex {
        val solid = carving?.solid?.centroid
        val fraction = ballast / grams
        val yOffset = solid?.y ?: when(shape) {
            "Triangle" -> -1f/6
            "Cone","Pyramid" -> -.25f
            else -> 0f
        }
        // Legacy ballast followed the centroid on uncarved primitives.
        val load = ballastY ?: if (solid == null) yOffset else 0f
        return rotation.apply((solid?.x ?: 0f)*width*(1-fraction),
            height*(yOffset*(1-fraction)+load*fraction), (solid?.z ?: 0f)*depth*(1-fraction))
    }
    return Vertex(mean { it.x+it.offset().x },mean { it.y+it.offset().y },mean { it.z+it.offset().z })
}

// Move the lowest support(s) as one rigid group to sit under the upper mass.
internal fun Project.balance(): Pair<Project,String> {
    val bottom = parts.minOf { it.y-it.height/2 }
    val feet = parts.filter { abs(it.y-it.height/2-bottom)<.001f }
    val top = parts - feet.toSet()
    if (top.isEmpty()) return this to "There is no separate upper assembly to balance."
    val c = copy(parts=top).centre()
    val dx = c.x - (feet.minOf { it.x-it.width/2 } + feet.maxOf { it.x+it.width/2 })/2
    val dz = c.z - (feet.minOf { it.z-it.depth/2 } + feet.maxOf { it.z+it.depth/2 })/2
    val distance = hypot(dx,dz)
    if (distance < .001f) return this to "The upper mass is already centred over the base."
    if (feet.any { abs(it.x+dx)>7 || abs(it.z+dz)>7 }) return this to "That move exceeds the bench limits."
    val moved = feet.map { it.copy(x=it.x+dx,z=it.z+dz) }
    if (moved.any { foot -> top.none {
        abs(it.y-it.height/2-foot.y-foot.height/2)<.01f &&
        abs(it.x-foot.x)<(it.width+foot.width)/2 && abs(it.z-foot.z)<(it.depth+foot.depth)/2
    } }) return this to "The base might lose contact. Move the upper parts nearer the centre first."
    return copy(parts=parts.map { if (it in feet) it.copy(x=it.x+dx,z=it.z+dz) else it }) to
        "I moved the base ${(distance*MM).fmt()} millimetres under the upper centre of mass. Check the joints."
}

internal fun Project.locate(label: String): Int {
    if (label.lowercase() in listOf("it","its","this","this one","that","that one","this part","that part","object","part","item","selected item","selected part","selected object")) return selected
    return matchesFor(label).singleOrNull() ?: -1
}

private val partNumbers="one two three four five six seven eight nine ten eleven twelve thirteen fourteen fifteen sixteen seventeen eighteen nineteen twenty".split(" ")
private val ordinalNames="first second third fourth fifth sixth seventh eighth ninth tenth".split(" ")
private val suffixNumber=Regex("""(.+?) (?:number |#)?([0-9]+|${partNumbers.joinToString("|")})""")

private fun Project.matchesFor(label:String):List<Int> {
    val text=label.lowercase().trim().replace(Regex("""[-\s]+""")," ").removePrefix("the ").removePrefix("my ")
    fun named(name:String)=parts.indices.filter { parts[it].name.equals(name,true) }
    named(text).takeIf { it.isNotEmpty() }?.let { return it }
    val suffix=suffixNumber.matchEntire(text)
    val ordinal=ordinalNames.indexOf(text.substringBefore(' '))
    val number=suffix?.groupValues?.get(2)?.let { it.toIntOrNull() ?: (partNumbers.indexOf(it)+1) }
    val base=when {
        suffix!=null -> suffix.groupValues[1]
        ordinal>=0 -> text.substringAfter(' ')
        else -> text
    }
    val descriptors=base.split(" ").takeWhile { token -> token in colours || density.keys.any { it.equals(token,true) } }
    val noun=base.split(" ").drop(descriptors.size).joinToString(" ")
    val kind=catalogueName(when(noun) {
        "silinder","cylender" -> "Cylinder"
        "try angle" -> "Triangle"
        "fore arm" -> "Forearm"
        "battery pack" -> "Battery"
        else -> noun
    })
    val candidates=parts.indices.filter { i ->
        val p=parts[i]
        (p.role().equals(kind,true) || p.shape.equals(kind,true)) &&
            descriptors.all { it.equals(p.colour,true) || it.equals(p.material,true) }
    }
    if(ordinal>=0) return listOfNotNull(candidates.getOrNull(ordinal))
    if(number!=null) return candidates.filter { (parts[it].name.substringAfterLast(' ').toIntOrNull() ?: 1)==number }
    return candidates
}

internal fun Project.partHint(label:String):String {
    val options=matchesFor(label).ifEmpty { parts.indices.toList() }.take(5).map { parts[it].name }
    if(options.isEmpty()) return "Add a part first."
    return "Which part did you mean by $label? Try ${options.joinToString()}."
}

internal fun Project.place(index: Int, direction: String): Project? {
    val anchor = parts.getOrNull(index)?.envelope() ?: return null
    val part = current?.envelope() ?: return null
    if (selected == index) return null
    val x = anchor.x + (anchor.width+part.width)/2 * when(direction) {"left" -> -1; "right" -> 1; else -> 0}
    val y = anchor.y + (anchor.height+part.height)/2 * when(direction) {"top" -> 1; "bottom" -> -1; else -> 0}
    if (abs(x)>7 || abs(y)>7) return null
    return change { it.copy(x=x,y=y,z=anchor.z) }
}

internal fun Project.measurement(): String {
    if (parts.isEmpty()) return "Add a part first."
    val c = centre()
    return "Estimated model weight ${total.fmt()} grams. Size $extents. Centre of mass at " +
        "${(c.x*MM).fmt()}, ${(c.y*MM).fmt()}, ${(c.z*MM).fmt()} millimetres."
}

internal fun Project.edit(a: WorkshopAction): Pair<Project,String> {
    fun error(text: String) = this to text
    val unknown by lazy { partHint(if(a.verb in setOf("select","widen")) a.value else a.target) }
    if (a.verb in setOf("colour","material","scale","increment","size","delta","relative","turn")) {
        val plural=a.target.lowercase().removePrefix("all ").removePrefix("the ")
        val shape=shapes.firstOrNull { plural==it.lowercase()+"s" }
        if (shape!=null) {
            val targets=parts.filter { it.shape==shape }
            if (targets.isEmpty()) return error(unknown)
            var scene=this
            for (part in targets) {
                val (updated,notice)=scene.edit(a.copy(target=part.name))
                if (updated==scene && !notice.startsWith("All done") && !notice.contains(" is now "))
                    return error("No changes made. $notice")
                scene=updated
            }
            return scene.copy(selected=selected) to "All done. Updated ${targets.size} parts."
        }
    }
    if (a.verb=="optimise") return optimise(a)
    val i = locate(a.target)
    if (a.verb in setOf("bias","link","unlink","delta","reverse")) return adjust(a,i)
    val v = a.value
    if (a.verb == "sequence") {
        var draft = this
        for (clause in v.split(Regex("(?i)[,;]? (?:and )?then "))) {
            val step = workshopCommand(clause,true) ?: return error("I could not interpret that sequence.")
            val (next, result) = draft.edit(step)
            if (next == draft && step.verb != "select" && !result.startsWith("All done"))
                return error("No changes made. $result")
            if (step.verb == "select" && draft.locate(step.value)<0) return error(unknown)
            draft = if(step.verb in listOf("move","place")) next.follow(draft) else next
        }
        return draft to "All done, sir. The design has ${draft.parts.size} parts."
    }
    if (a.verb == "add") {
        if (a.direction.isNotEmpty() && i < 0) return error(unknown)
        var result = add(v)
        if (result == this) return error("The project limit is 32 parts.")
        if (a.material.isNotEmpty()) result = result.copy(parts=result.parts.mapIndexed { j,p ->
            if (j < parts.size) p else p.copy(material=a.material)
        })
        if (a.direction.isNotEmpty()) {
            val first = result.parts[parts.size]
            val placed = result.place(i,a.direction)?.current ?: return error("That placement exceeds the bench limits.")
            result = result.copy(parts=result.parts.mapIndexed { index, part ->
                if (index<parts.size) part else part.copy(
                    x=part.x+(placed.x-first.x),y=part.y+(placed.y-first.y),z=part.z+(placed.z-first.z))
            })
        }
        return result to "All done, sir. Added the $v."
    }
    if (parts.isEmpty()) return error("Add a part first.")
    when (a.verb) {
        "light","wire" -> {
            val led=parts.getOrNull(i)?.takeIf { it.shape=="LED" } ?: return error("Name an LED first.")
            val r=led.ratings
            if (a.verb=="light") return copy(selected=i).change { it.copy(ratings=r.copy(enabled=v=="on")) } to
                "LED switched $v. Run simulation to check power."
            val battery=parts.getOrNull(locate(v))?.takeIf { it.shape=="Battery" } ?: return error("Add a battery first.")
            val connected=copy(selected=i).change { it.copy(ratings=r.copy(source=battery.name)) }
            return connected to "Connected ${led.name} to ${battery.name}. Run simulation to check power."
        }
        "grip","lift","swing","drive" -> return joint(a)
        "orbit" -> return copy(yaw=yaw+v.toFloat()) to "Rotated the view $v degrees."
        "measure" -> return this to measurement()
        "balance" -> {
            val (next, report) = balance()
            return next to "Estimated weight ${total.fmt()} grams. $report"
        }
        "place" -> {
            val next = copy(selected=locate(v)).place(i,a.direction) ?: return error(unknown)
            return next to "Aligned the $v with the ${a.target}."
        }
        "select","widen" -> {
            val n = locate(v)
            if (n<0) return error(unknown)
            val next = copy(selected=n)
            if (a.verb == "select") return next to "Selected ${parts[n].name}."
            if (parts[n].width>3) return error("That exceeds the maximum width.")
            return next.change { it.copy(width=it.width*2) } to "Doubled the width."
        }
    }
    if (i<0) return error(unknown)
    val next = copy(selected=i)
    val part = parts[i]
    if (a.verb=="relative") {
        val length=when(v) {
            "shorter","taller" -> part.height
            "longer","deeper" -> part.depth
            "thinner","thicker" -> if(part.shape in listOf("Cylinder","Ring","Cone","Sphere")) part.width else part.depth
            else -> part.width
        }
        val sign=if(v in listOf("shorter","thinner","narrower")) -1 else 1
        return adjust(a.copy(verb="delta",amount=length*MM*a.amount/100f*sign),i)
    }
    if (a.verb=="increment") {
        val length=when(v) { "tall" -> part.height; "deep" -> part.depth; else -> part.width }
        return edit(a.copy(verb="size",amount=length*MM+a.amount))
    }
    val n = a.amount/MM
    val changed = when (a.verb) {
        "rotate" -> part.copy(rz=part.rz+v.toFloat())
        "turn" -> when(v) {
            "x" -> part.copy(rx=part.rx+a.amount)
            "y" -> part.copy(ry=part.ry+a.amount)
            else -> part.copy(rz=part.rz+a.amount)
        }
        "scale" -> {
            val f=a.amount
            if (minOf(part.width,part.height,part.depth)*f<.1f || maxOf(part.width,part.height,part.depth)*f>6f)
                return error("Keep each dimension between 5 and 300 millimetres.")
            part.copy(width=part.width*f,height=part.height*f,depth=part.depth*f)
        }
        "delete" -> return next.remove() to "Removed ${part.name}. Say undo to restore it."
        "colour" -> part.copy(colour=v)
        "material" -> part.copy(material=v)
        "size" -> {
            if (n !in .1f..6f) return error("Choose a size between 5 and 300 millimetres.")
            when(v) {
                "in diameter" -> part.copy(width=n,depth=n)
                "wide" -> part.copy(width=n)
                "deep" -> part.copy(depth=n)
                else -> part.copy(height=n)
            }
        }
        "move" -> when(v) {
            "up" -> part.copy(y=part.y+n)
            "down" -> part.copy(y=part.y-n)
            "right" -> part.copy(x=part.x+n)
            "left" -> part.copy(x=part.x-n)
            "forward" -> part.copy(z=part.z+n)
            else -> part.copy(z=part.z-n)
        }
        else -> return error(unknown)
    }
    if (maxOf(abs(changed.x),abs(changed.y),abs(changed.z))>7f) return error("That exceeds the bench limits.")
    return next.change { changed } to "All done, sir. Updated ${part.name}."
}

internal fun Part.drag(dx: Float, dy: Float, yaw: Float, pitch: Float): Part {
    val a = Math.toRadians(yaw.toDouble()).toFloat()
    val b = Math.toRadians(pitch.toDouble()).toFloat()
    return copy(x=(x+dx*cos(a)-dy*sin(b)*sin(a)).coerceIn(-7f,7f),
        y=(y-dy*cos(b)).coerceIn(-7f,7f),
        z=(z+dx*sin(a)+dy*sin(b)*cos(a)).coerceIn(-7f,7f))
}

// Resolve common questions directly from the scene instead of estimating individual parts from totals.
internal fun Project.partAnswer(question: String): String? {
    val text=question.lowercase().trim(' ',',','.','?','!')
    val label=Regex("""(?:how much does (?:the )?(.+) weigh|how (?:heavy|wide|tall|deep) is (?:the )?(.+)|what (?:is|are) the (?:weight|size|dimensions|measurements|material) of (?:the )?(.+))""")
        .matchEntire(text)?.groupValues?.drop(1)?.firstOrNull { it.isNotBlank() } ?: return null
    val part=parts.getOrNull(locate(label)) ?: return null
    return "${part.name} is ${part.material}, ${dimensions(part.width,part.height,part.depth)}, about ${part.grams.fmt()} grams."
}
