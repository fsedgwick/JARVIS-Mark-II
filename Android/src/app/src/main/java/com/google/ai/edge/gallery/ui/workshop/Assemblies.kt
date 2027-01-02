package com.google.ai.edge.gallery.ui.workshop

import kotlin.math.abs

// A build is assembled off-scene and appended in one undoable operation.
internal class Assembly {
    val parts=mutableListOf<Part>()
    val links=mutableListOf<Link>()
    fun put(p:Part,parent:String="",speed:Float=0f) {
        parts+=p
        if(parent.isNotEmpty() || speed!=0f)
            links+=Link(p.name,parent,if(speed==0f) "fixed" else "motor",axis="y",speed=speed)
    }
    fun power(base:String,x:Float,y:Float,z:Float) {
        put(hardware("Battery").single().copy(x=x,y=y,z=z,width=1.14f,height=.46f,depth=.66f,
            colour="navy",ratings=Ratings(amps=8f)),base)
        put(hardware("Controller").single().copy(x=x,y=y+.35f,z=z,width=.95f,height=.22f,depth=.58f,
            colour="teal"),"Battery")
        put(hardware("LED").single().copy(x=x+.32f,y=y+.57f,z=z,width=.12f,height=.22f,depth=.12f,
            ratings=Ratings(amps=.02f,idleAmps=.02f,source="Battery")),"Controller")
    }
    fun drive(name:String,kind:String,parent:String,x:Float,y:Float,z:Float,rx:Float,speed:Float) {
        put(hardware(kind).single().copy(name=name,x=x,y=y,z=z,rx=rx,width=.53f,height=.54f,depth=.53f,
            colour="navy",ratings=Ratings(source="Battery",stallNm=1.4f,rpm=32f)),parent,speed)
    }
    fun scene()=Project(parts.toList(),0,links=links.toList())
}

private fun poweredArm()=Assembly().apply {
    val core=arm().associateBy { it.name }
    put(core.getValue("Base").copy(width=2.1f,depth=2.1f,colour="navy"))
    power("Base",0f,-1.36f,-1.33f)
    put(Part("Power tray",x=0f,y=-1.65f,z=-.85f,width=1.55f,height=.12f,depth=1.84f,colour="silver"),"Base")
    drive("Stepper","Stepper","Base",0f,-1.02f,0f,0f,12f)
    put(core.getValue("Shoulder").copy(shape="Bearing",rx=90f,colour="silver"),"Stepper")
    drive("Servo","Servo","Shoulder",0f,-.93f,-.46f,90f,13f)
    put(core.getValue("Upper arm").copy(shape="Beam",colour="white",material="PLA"),"Servo")
    put(core.getValue("Elbow").copy(shape="Bearing",rx=90f,colour="silver"),"Upper arm")
    drive("Servo 2","Servo","Elbow",0f,.38f,-.45f,90f,-19f)
    put(core.getValue("Forearm").copy(shape="Truss",colour="white",material="PLA"),"Servo 2")
    drive("Servo 3","Servo","Forearm",1.33f,.38f,-.36f,90f,24f)
    put(core.getValue("Wrist").copy(shape="Bracket",colour="silver"),"Servo 3")
    for(finger in listOf("Top claw","Bottom claw")) put(core.getValue(finger).copy(colour="gold"),"Wrist")
    for((i,y) in listOf(-.93f,.38f).withIndex()) {
        val anchor=if(i==0) "Shoulder" else "Elbow"
        put(Part("$anchor collar","Ring",0f,y,.34f,.48f,.09f,.48f,"cyan",rx=90f),anchor)
        put(Part("$anchor cap","Bolt",0f,y,.4f,.18f,.13f,.18f,"gold",rx=90f),anchor)
    }
}.scene()

private fun rover()=Assembly().apply {
    put(Part("Chassis","Frame",width=3f,height=.32f,depth=1.55f,colour="silver"))
    power("Chassis",0f,.39f,0f)
    var n=0
    for(x in listOf(-.99f,.99f)) for(side in listOf(-1f,1f)) {
        val suffix=if(++n==1) "" else " $n"
        val motor="Motor$suffix"
        drive(motor,"Motor","Chassis",x,-.08f,.62f*side,90f*side,48f*side)
        put(hardware("Wheel").single().copy(name="Wheel$suffix",x=x,y=-.08f,z=1.09f*side,
            rx=90f*side,material="Rubber",colour="black"),motor)
    }
    put(hardware("Sensor").single().copy(x=1.25f,y=.42f,rz=-90f,colour="teal"),"Chassis")
}.scene()

// Fit a powered rotary stage beneath any model. Keep existing joint chains intact.
internal fun Project.onStage():Project? {
    if(parts.isEmpty() || parts.size+6>32) return null
    val bounds=parts.map { it.envelope() }
    val x=(bounds.minOf { it.x-it.width/2 }+bounds.maxOf { it.x+it.width/2 })/2
    val z=(bounds.minOf { it.z-it.depth/2 }+bounds.maxOf { it.z+it.depth/2 })/2
    val y=bounds.minOf { it.y-it.height/2 }
    val diameter=maxOf(1.5f,bounds.maxOf { 2*abs(it.x-x)+it.width },
        bounds.maxOf { 2*abs(it.z-z)+it.depth }).coerceAtMost(6f)
    val stage=Assembly().apply {
        put(Part("Stand","Cylinder",x,y-.8f,z,diameter,.18f,diameter,"navy"))
        power("Stand",x,y-.59f,z-diameter/2-.38f)
        drive("Motor","Motor","Stand",x,y-.44f,z,0f,35f)
        put(Part("Platform","Cylinder",x,y-.085f,z,diameter,.17f,diameter,"silver"),"Motor")
    }.scene()
    val joined=appendAssembly(stage,0f) ?: return null
    val platform=joined.parts.last().name
    val parents=links.associateBy { it.child }
    val roots=parts.filter { parents[it.name]==null }.map { Link(it.name,platform,"fixed") }
    return joined.copy(selected=selected,links=joined.links.map {
        if(it.parent.isEmpty() && it.child in parents) it.copy(parent=platform) else it
    }+roots)
}

internal fun Project.appendAssembly(scene:Project,offset:Float):Project? {
    if(parts.size+scene.parts.size>32) return null
    val used=parts.map { it.name }.toMutableSet()
    val names=scene.parts.associate { p ->
        val name=generateSequence(1){it+1}.map { if(it==1) p.name else p.role()+" $it" }.first { used.add(it) }
        p.name to name
    }
    val kit=generateSequence(1){it+1}.map { "Powered#$it" }.first { id -> parts.none { it.kit==id } }
    val additions=scene.parts.map { p ->
        p.copy(name=names.getValue(p.name),x=p.x+offset,kit=kit,
            ratings=p.ratings.copy(source=names[p.ratings.source] ?: p.ratings.source))
    }
    if(additions.any { maxOf(abs(it.x),abs(it.y),abs(it.z))>7f }) return null
    val joints=scene.links.map { it.copy(child=names.getValue(it.child),parent=names[it.parent].orEmpty()) }
    return copy(parts=parts+additions,selected=parts.size,links=links+joints)
}

internal fun Project.generate(kind:String):Project? {
    if(kind.startsWith("PART ",true)) return composeAssembly(kind)
    if(kind=="stage") return onStage()?.fitAdditions()
    val scene=when(kind) {
        "arm" -> poweredArm()
        "garage" -> garageDoor()
        "rover" -> rover()
        else -> {
            if(kind !in shapes) return null
            val objectScene=Project().add(kind)
            val platform=objectScene.onStage() ?: return null
            return if(parts.isEmpty()) platform.fitAdditions() else appendBeside(platform)
        }
    }
    return appendBeside(scene)
}

internal fun Project.appendBeside(scene:Project):Project? {
    val offset=if(parts.isEmpty()) 0f else parts.maxOf { it.x+it.envelope().width/2 }+.22f-
        scene.parts.minOf { it.x-it.envelope().width/2 }
    return appendAssembly(scene,offset)?.fitAdditions()
}

private val buildRequest=Regex("""^(?:(?:open|go to) (?:the )?(?:workshop|workspace)(?:,? (?:and |then )?)?)?(?:build|create|make|design|generate|add|construct) (?:me )?(?:a |an |the )?(.+)$""")
private val powerWord=Regex("""\b(?:electric|powered|motorised|motorized|rotating|automatic|spinning|battery[- ]powered|motors?|servos?|power|batter(?:y|ies))\b""")
internal fun assemblyRequest(text:String):String? {
    val body=requestBody(text)
    if(body in setOf("power this model","motorise this model","motorize this model","add a powered base",
        "add a rotating base","put this on a turntable","add a powered turntable")) return "stage"
    val spec=buildRequest.matchEntire(body)?.groupValues?.get(1) ?: return null
    if(Regex("""\b(?:no|not|without|remove|delete|simple|basic|instead|don't)\b""").containsMatchIn(spec)) return null
    if(garageSpec(spec)) return "garage"
    mechanismRequest(spec)?.let { return it }
    // Send custom accessories, measurements and multi-step instructions to the planner.
    val base=spec.substringBefore(" with ").substringBefore(" including ").substringBefore(" that has ")
    val extras=spec.removePrefix(base)
    if(extras.isNotEmpty() && extras.split(Regex("[^a-z0-9]+")).any {
        it !in setOf("","with","including","that","has","and","the","a","an","its","all","of","it",
            "electric","motor","motors","servo","servos","stepper","battery","batteries","pack","power",
            "powered","supply","stuff","controller","control","board","electronics","led","light","wiring",
            "wires","cables","claw","gripper","system","components","joints","parts","moving","working")
    }) return null
    val main=base
        .replace(Regex("""\b(?:advanced|detailed|complex|fully|working|functional|industrial|3d|model of a) +"""),"")
        .replace(powerWord,"").trim().replace(Regex(" +")," ")
    if(main in setOf("robotic arm","robot arm","robotic manipulator") &&
        (!body.startsWith("add ") || powerWord.containsMatchIn(spec))) return "arm"
    if(main in setOf("rover","robot car","robotic car","four wheel rover","four wheeled rover")) return "rover"
    if(!powerWord.containsMatchIn(spec) || main in setOf("motor","servo","stepper")) return null
    return shapes.firstOrNull { it.equals(main,true) }
}

// A vertical lift model. The front panel slides past the header on two upright rails.
private fun garageDoor()=Assembly().apply {
    put(Part("Frame","Beam",y=.1f,z=-.23f,width=3.6f,height=.24f,depth=.34f,colour="navy"))
    for((side,x) in listOf("Left" to -1.56f,"Right" to 1.56f)) {
        put(Part("$side rail","Rail",x,0f,0f,4.2f,.22f,.32f,"silver","Aluminium",rz=90f),"Frame")
        put(Part("$side foot","Cube",x,-2.16f,0f,.54f,.12f,1.1f,"navy"),"$side rail")
    }
    power("Frame",0f,.2f,-.77f)
    drive("Motor","Motor","Frame",0f,.1f,-.24f,0f,36f)
    put(Part("Drum","Spool",0f,.52f,-.24f,.38f,.3f,.38f,"gold"),"Motor")
    put(Part("Garage door","Cube",0f,-1.06f,.1f,2.88f,2f,.08f,"silver","ABS"))
    links+=Link("Garage door","Motor","slider","y",100f,36f)
    for(i in 1..4) put(Part("Slat $i","Cube",0f,-2.06f+i*.4f,.15f,2.86f,.03f,.02f,"navy"),"Garage door")
    put(Part("Handle","Handle",0f,-1.84f,.21f,.54f,.12f,.14f,"gold"),"Garage door")
    put(hardware("Sensor").single().copy(x=-1.56f,y=-1.82f,z=.3f,width=.4f,height=.19f,depth=.26f,
        ratings=Ratings(source="Battery")),"Left rail")
}.scene()

private val garageRequest=Regex("""^(?:(?:miniature|mini|small|automatic|powered|motorised|motorized|electric|working|vertical|sliding|model) )*garage door(?: (?:with|including|that has) (.+))?$""")

private fun garageSpec(spec:String):Boolean {
    val details=garageRequest.matchEntire(spec)?.groupValues?.get(1) ?: return false
    if(details.isEmpty()) return true
    return details.split(Regex(""",? and |, """)).all {
        it.trim().removePrefix("a ").removePrefix("an ") in setOf("motor","electric motor","supporting frame",
            "frame","sensor","distance sensor","battery","controller","power supply","rails","guide rails")
    }
}

internal fun Project.liftDrive(joint:Link):Part? {
    if(joint.kind!="slider" || joint.axis!="y") return null
    val panel=parts.firstOrNull { it.name==joint.child } ?: return null
    if(panel.role()!="Garage door" || panel.kit.isEmpty()) return null
    return parts.firstOrNull { it.name==joint.parent && it.shape=="Motor" && it.kit==panel.kit }
}
