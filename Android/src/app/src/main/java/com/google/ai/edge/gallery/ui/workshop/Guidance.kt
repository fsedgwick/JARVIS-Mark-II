package com.google.ai.edge.gallery.ui.workshop

import kotlinx.serialization.Serializable
import kotlin.math.*

@Serializable
internal data class Link(
    val child: String, val parent: String, val kind: String,
    val axis: String = "z", val limit: Float = 45f, val speed: Float = 50f
)

internal fun guidedCommand(text: String, open: Boolean): WorkshopAction? {
    fun parse(pattern: String) = Regex(pattern).matchEntire(text)?.groupValues
    if (parse("open (?:the )?(?:3d )?(?:workshop|workspace|workbench),? and (?:design|build|make|create) (?:that model|this model|it|that|this|what we discussed)") != null)
        return WorkshopAction("draft")
    if (parse("(?:build|make|create|model|put) (?:this|that|it|what we discussed|our design) (?:in|into) (?:the )?(?:3d )?(?:workspace|workshop|workbench)(?: .*)?") != null)
        return WorkshopAction("draft")
    if (!open) return null
    parse("(?:(?:use|select|switch to|open) )?(?:the )?(cursor|paint|crater) tool")?.let {
        return WorkshopAction("brush",it[1].replaceFirstChar(Char::uppercase))
    }
    if (text in listOf("open tools","show tools","open the tools tab")) return WorkshopAction("brush","Cursor")
    parse("(?:turn |switch )?snap(?:ping)? (on|off)")?.let { return WorkshopAction("snap",it[1]) }
    parse("(?:turn|switch) (on|off) snap(?:ping)?")?.let { return WorkshopAction("snap",it[1]) }
    if (text in listOf("start guided editing","guided edit","keep asking for adjustments"))
        return WorkshopAction("guide")
    if (parse("(?:that['’]?s |we['’]?re |we are |i['’]?m |it is |that is )?(?:finished|done|finish|stop|stop asking|stop asking for adjustments|stop editing|end session|no more adjustments|no more changes)") != null)
        return WorkshopAction("finish")
    parse("make (?:the )?(.+?) (thinner|thicker|wider|narrower|shorter|taller|deeper|longer) by ([0-9]*[.]?[0-9]+) *(mm|millimet(?:er|re)s?|cm)")?.let {
        val sign = if (it[2] in listOf("thinner","narrower","shorter")) -1 else 1
        return WorkshopAction("delta",it[2],it[1],amount=sign*it[3].toFloat()*(if(it[4]=="cm") 10 else 1))
    }
    if (text.contains(Regex("""cent(?:er|re) of (?:mass|gravity)""")) && !wantsEdit(text)) return WorkshopAction("measure")
    parse(".*cent(?:er|re) of (?:mass|gravity).*? (?:at|to|towards?|near) (?:the )?(.+?)(?: instead of .*)?")?.let {
        return WorkshopAction("bias",target=it[1].substringBefore(" of the "))
    }
    parse("(?:connect|attach|group|join) (?:the )?(.+?) (?:to|with) (?:the )?(.+?)(?: (?:with|using) (?:a )?(hinge|pivot|slider|motor|fixed)(?: joint)?)?")?.let {
        if (it[1] in listOf("motor","a motor")) return WorkshopAction("link","motor",it[2])
        return WorkshopAction("link",it[3].ifEmpty { "fixed" },it[1],it[2])
    }
    parse("(?:disconnect|detach|ungroup) (?:the )?(.+)")?.let { return WorkshopAction("unlink",target=it[1]) }
    if (parse("(?:run|play) (?:the |a )?simulation")!=null) return WorkshopAction("start",amount=-1f)
    parse("set (?:the )?(?:target )?weight (?:range )?(?:to |between )?([0-9]+) *(?:g|grams?)? (?:and|to) ([0-9]+) *(?:g|grams?)")?.let {
        return WorkshopAction("limits",it[1],it[2])
    }
    parse("(start|stop|reverse|test) (?:the |all )?(?:motors?|simulation|joints)(?: at ([0-9]+) *(?:%|percent)(?: speed)?)?")?.let {
        return WorkshopAction(if(it[1]=="test") "start" else it[1],amount=it[2].toFloatOrNull() ?: -1f)
    }
    return null
}

internal fun Project.adjust(a: WorkshopAction, index: Int): Pair<Project,String> {
    if (a.verb=="reverse") {
        val powered=withDrives()
        if (powered.links.none { it.kind!="fixed" }) return this to "Add a moving joint first."
        return powered.copy(links=powered.links.map { it.copy(speed=-it.speed) }) to "Joint directions reversed."
    }
    val i = if (a.verb=="bias" && a.target in listOf("tip","front","point") && index<0)
        parts.indices.singleOrNull { parts[it].shape in listOf("Triangle","Cone","Pyramid") } ?: -1
    else index
    val p = parts.getOrNull(i) ?: return this to partHint(a.target)
    val rest = links.filterNot { it.child==p.name }
    when (a.verb) {
        "unlink" -> return copy(links=rest) to "Detached ${p.name}."
        "link" -> {
            // "Attach a motor" also works as a virtual drive when there is no physical motor.
            if (a.value=="motor" && a.direction.isEmpty() && a.link==null && p.shape in shaftLoads) {
                val motors=parts.filter { it.shape=="Motor" }
                if (motors.size>1) return this to "Name the motor, for example connect the wheel to motor 2."
                if (motors.size==1) return adjust(WorkshopAction("link","fixed",p.name,motors.single().name),i)
            }
            val parent = if (a.direction.isEmpty()) "" else parts.getOrNull(locate(a.direction))?.name
                ?: return this to "Choose a parent part."
            if (parent==p.name || chain(parent).any { it.parent==p.name })
                return this to "That would create a loop."
            val link = a.link ?: Link(p.name,parent,a.value)
            val attached=copy(links=rest+link,selected=i)
            val driver=parts.find { it.name==parent }
            if (driver!=null && driver.shape in shaftSources && p.shape in shaftLoads && link.kind=="fixed") {
                val mounted=attached.mount(driver,p) ?: return this to "That exceeds the bench limits."
                return mounted to "Mounted ${p.name} on the ${driver.name} shaft."
            }
            return attached to "Connected ${p.name} with a ${link.kind} joint."
        }
        "bias" -> {
            val before = centre()
            val extra = total*.25f
            if (extra>100000f) return this to "Simulation mass limit reached."
            val next = copy(selected=i).change { it.copy(ballast=it.ballast+extra) }
            val after = next.centre()
            val shift = MM*sqrt((before.x-after.x).pow(2)+(before.y-after.y).pow(2)+(before.z-after.z).pow(2))
            if (shift<.05f) return this to "The centre is already at that part."
            return next to "Added ${extra.fmt()} virtual grams to ${p.name}. Centre shifted ${shift.fmt()} millimetres towards it."
        }
    }
    val n = a.amount/MM
    val updated = when(a.value) {
        "shorter","taller" -> p.copy(height=p.height+n)
        "deeper","longer" -> p.copy(depth=p.depth+n)
        "thinner","thicker" -> if (p.shape in listOf("Cylinder","Ring","Cone","Sphere"))
            p.copy(width=p.width+n,depth=p.depth+n) else p.copy(depth=p.depth+n)
        else -> p.copy(width=p.width+n)
    }
    if (listOf(updated.width,updated.height,updated.depth).any { it !in .1f..6f })
        return this to "Keep dimensions between 5 and 300 millimetres."
    return copy(selected=i).change { updated } to "${p.name} is now ${dimensions(updated.width,updated.height,updated.depth)}."
}

internal fun Project.chain(name: String): List<Link> {
    val result = mutableListOf<Link>()
    var key = name
    while (result.size < links.size) {
        val link = links.find { it.child==key } ?: break
        result.add(link)
        key = link.parent
    }
    return result
}

internal fun Project.follow(old: Project): Project {
    val root = current ?: return this
    val start = old.parts.getOrNull(selected) ?: return this
    return copy(parts=parts.map { p ->
        if (chain(p.name).none { it.parent==root.name }) p
        else p.copy(x=p.x+root.x-start.x,y=p.y+root.y-start.y,z=p.z+root.z-start.z)
    })
}

// Apply local motion before ancestor motion. Preview never changes the stored rest pose.
internal fun Project.transforms(name: String, seconds: Float): List<(Vertex)->Vertex> =
    chain(name).let { joints ->
        val lift=joints.firstNotNullOfOrNull { liftDrive(it) }
        joints.mapNotNull { joint ->
            if (joint.kind=="fixed") return@mapNotNull null
            val child = parts.first { it.name==joint.child }
            val pivot = parts.find { it.name==joint.parent } ?: child
            val phase = seconds*joint.speed/100f
            if (joint.kind=="motor" && child.shape in drives) {
                if (child.name==name || child==lift) return@mapNotNull null
                return@mapNotNull child.outputTransform(phase)
            }
            val value = when {
                joint.kind=="motor" -> phase*360
                lift!=null && joint.parent==lift.name -> (1-cos(phase*2*PI.toFloat()))*joint.limit/2
                else -> sin(phase*2*PI.toFloat())*joint.limit
            }
            val x = if(joint.axis=="x") value else 0f
            val y = if(joint.axis=="y") value else 0f
            val z = if(joint.axis=="z") value else 0f
            val r = Rotation(x,y,z)
            val transform: (Vertex)->Vertex = { v ->
                if (joint.kind=="slider") Vertex(v.x+x/MM,v.y+y/MM,v.z+z/MM)
                else {
                    val origin = if(joint.kind=="hinge") pivot else child
                    val point = r.apply(v.x-origin.x,v.y-origin.y,v.z-origin.z)
                    Vertex(point.x+origin.x,point.y+origin.y,point.z+origin.z)
                }
            }
            transform
        }
    }

// Supply a drive for existing kits too, without overriding user-defined joints.
internal fun Project.withDrives(): Project {
    var scene=this
    for (part in parts.filter { it.shape in drives }) {
        if (scene.links.none { it.child==part.name })
            scene=scene.copy(links=scene.links+Link(part.name,"","motor","y"))
    }
    for (base in parts.filter { it.role() in drives && it.kit.isNotEmpty() }) {
        val group=parts.filter { it.kit==base.kit }
        val axle=group.firstOrNull { it.role() in listOf("Rotor","Shaft") } ?: continue
        for (part in group) {
            if (part==base || scene.links.any { it.child==part.name }) continue
            val parent=if(part==axle) base else axle
            val kind=if(part==axle) "motor" else "fixed"
            val link=Link(part.name,parent.name,kind,"y")
            scene=scene.adjust(WorkshopAction("link",kind,part.name,parent.name,link=link),parts.indexOf(part)).first
        }
    }
    return scene.copy(selected=selected)
}
