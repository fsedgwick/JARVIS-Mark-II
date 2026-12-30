package com.google.ai.edge.gallery.ui.workshop

private val driveTypes=listOf("Motor","Stepper","Servo")
private val swap=Regex("""(?:replace|swap|change) (?:the |that |this |selected )?(motor|servo|stepper|it)(?: ([0-9]+))? (?:with|for|to) (?:a |an )?(servo|stepper|motor)(?: motor)?""")
private val inspectPart=Regex("""(?:show me|inspect|highlight|focus on) (?:the |my )?(.+?)(?: mechanism)?""")
private val recall=Regex("""bring up (?:my |the )?(?:project )?(.+)""")

internal fun WorkshopState.presentationCommand(body:String): WorkshopAction? {
    recall.matchEntire(body)?.let {
        val requested=it.groupValues[1]
        val name=library.keys.find { it.equals(requested,true) } ?:
            if(requested=="robotic arm") library.keys.find { it.equals("arm",true) } else null
        if(name!=null) return WorkshopAction("open",name)
        if(requested=="robotic arm") {
            if(visible && project.parts.any { it.role()=="Elbow" }) return WorkshopAction("inspect","Elbow")
            return WorkshopAction("add","Arm")
        }
        if(visible) return WorkshopAction("open",requested)
    }
    if(!visible) return null
    if(body in setOf("reassemble everything and run a simulation","reassemble and run a simulation",
        "reassemble and run the simulation","reassemble everything and run the simulation"))
        return WorkshopAction("start",amount=-1f)
    swap.matchEntire(body)?.let {
        val (source,num,target)=it.destructured
        return WorkshopAction("swapDrive",target,source+if(num.isBlank()) "" else " $num")
    }
    inspectPart.matchEntire(body)?.let {
        val label=it.groupValues[1]
        if(project.locate(label)>=0 || body.startsWith("inspect ") || body.endsWith(" mechanism"))
            return WorkshopAction("inspect",label)
    }
    return null
}

// Links use names as keys. Rename both endpoints atomically and retain the mounting pose.
internal fun Project.replaceDrive(action:WorkshopAction):Pair<Project,String> {
    val source=action.target
    val i=when {
        source=="it" -> selected
        current?.shape.equals(source,true) -> selected
        source in listOf("motor","stepper","servo") ->
            parts.indices.singleOrNull { parts[it].shape.equals(source,true) } ?: -1
        else -> locate(source)
    }
    val old=parts.getOrNull(i)
    val kind=driveTypes.find { it.equals(action.value,true) }
    if(old==null || old.shape !in driveTypes || kind==null)
        return this to "Select one motor, servo or stepper first."
    if(old.carving!=null || old.ballast!=0f) return this to "Remove cuts and ballast before swapping this drive."
    if(old.shape==kind) return this to "Already a $kind."
    val name=generateSequence(1){it+1}.map { if(it==1) kind else "$kind $it" }
        .first { candidate -> parts.none { it.name.equals(candidate,true) } }
    val replacement=hardware(kind).single().copy(name=name,x=old.x,y=old.y,z=old.z,
        rx=old.rx,ry=old.ry,rz=old.rz,kit=old.kit,ratings=Ratings(source=old.ratings.source))
    fun rename(key:String)=if(key==old.name) name else key
    return copy(selected=i,parts=parts.mapIndexed { j,p -> if(i==j) replacement else p },
        links=links.map { it.copy(parent=rename(it.parent),child=rename(it.child)) }) to
        "Replaced ${old.name} with $name. Check the new dimensions and power ratings."
}
