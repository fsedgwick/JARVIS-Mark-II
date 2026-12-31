package com.google.ai.edge.gallery.ui.workshop

import kotlin.math.*

internal val catalogue = linkedMapOf(
    "LED" to "light lamp diode bulb led module",
    "Wire" to "cable electrical lead conductor",
    "Gear" to "cog toothed wheel transmission",
    "Sprocket" to "chain gear drive",
    "Pulley" to "belt drive wheel",
    "Flywheel" to "rotating disc inertia",
    "Piston" to "linear actuator pump ram",
    "Spool" to "reel cable drum",
    "Nut" to "hex fastener bolt",
    "Pipe" to "tube plumbing hollow",
    "Flange" to "pipe fitting mount",
    "Battery" to "power cell pack",
    "Motor" to "electric dc motor rotary shaft actuator",
    "Servo" to "servo motor robotic arm joint actuator",
    "Stepper" to "stepper motor electric shaft drive",
    "Claw" to "robot gripper jaw hand claw",
    "Wheel" to "tyre tire axle hub drive",
    "Fan" to "propeller rotor blades motor",
    "Bearing" to "ball bearing wheel hub shaft",
    "Axle" to "shaft rod cylinder spindle",
    "Bracket" to "mount l angle support frame",
    "Bolt" to "screw fastener hardware",
    "Arm" to "robot robotic arm claw gripper joint elbow",
    "Cube" to "box block rectangle cuboid",
    "Cylinder" to "rod tube drum", "Triangle" to "triangular prism wedge",
    "Ring" to "washer hollow cylinder", "Cone" to "point nose",
    "Pyramid" to "roof", "Sphere" to "ball round",
    "Tower" to "building", "Rocket" to "spacecraft", "Bridge" to "structure", "Table" to "desk"
) + extras.mapValues { it.value.keywords }

internal fun searchParts(query: String): List<String> {
    val terms = query.lowercase().trim().split(Regex("\\s+"))
    return catalogue.keys.filter { name ->
        val words = ("${name.lowercase()} ${catalogue[name]}").split(" ")
        terms.all { term -> words.any { it.contains(term) || (term.length>3 && typo(term,it)) } }
    }.sortedByDescending { it.startsWith(query.trim(), true) }
}

private fun typo(a: String,b: String): Boolean {
    if (abs(a.length-b.length)>1) return false
    val i = a.commonPrefixWith(b).length
    return when {
        i == min(a.length,b.length) -> true
        a.length>b.length -> a.drop(i+1)==b.drop(i)
        b.length>a.length -> b.drop(i+1)==a.drop(i)
        else -> a.drop(i+1)==b.drop(i+1) ||
            (i+1<a.length && a[i]==b[i+1] && a[i+1]==b[i] && a.drop(i+2)==b.drop(i+2))
    }
}

// Apply pitch, roll then yaw in the same order for mesh vertices and joint offsets.
internal class Rotation(x: Float,y: Float,z: Float) {
    private val cx=cos(x*PI/180).toFloat()
    private val sx=sin(x*PI/180).toFloat()
    private val cy=cos(y*PI/180).toFloat()
    private val sy=sin(y*PI/180).toFloat()
    private val cz=cos(z*PI/180).toFloat()
    private val sz=sin(z*PI/180).toFloat()
    fun apply(x: Float,y: Float,z: Float): Vertex {
        val py=y*cx-z*sx
        val pz=y*sx+z*cx
        val px=x*cz-py*sz
        return Vertex(px*cy+pz*sy,x*sz+py*cz,pz*cy-px*sy)
    }
}
internal val Part.rotation get() = Rotation(rx,ry,rz)
internal fun Part.around(pivot: Part, r: Rotation): Part {
    val v=r.apply(x-pivot.x,y-pivot.y,z-pivot.z)
    return copy(x=pivot.x+v.x,y=pivot.y+v.y,z=pivot.z+v.z)
}

private val armNames = arm().map { it.name }
internal fun Part.role() = name.replace(Regex(" [0-9]+$"),"")
internal fun Part.group() = kit.ifEmpty {
    if (role() in armNames) "Arm"+name.removePrefix(role()) else name
}
internal val drives = listOf("Motor","Stepper","Servo","Fan","Piston","Claw")

internal fun Project.joint(action: WorkshopAction): Pair<Project,String> {
    val verb=action.verb
    val root = when(verb) {
        "grip" -> listOf("Wrist","Claw")
        "drive" -> drives - listOf("Claw","Piston")
        else -> listOf("Elbow")
    }
    val candidates=parts.filter { it.role() in root }
    val pivot=candidates.firstOrNull { it==current } ?: candidates.firstOrNull { it.group()==current?.group() } ?: candidates.singleOrNull()
        ?: return this to if (candidates.isEmpty()) "Add the assembly first." else "Select the assembly first."
    val group=parts.filter { it.group()==pivot.group() }
    val angle=action.amount
    if (pivot.shape in drives) {
        val position=when {
            verb=="grip" -> if(action.value=="close") 1f else 0f
            pivot.shape=="Servo" -> (pivot.output+angle).coerceIn(-90f,90f)
            else -> (pivot.output+angle)%360
        }
        return copy(parts=parts.map { if(it==pivot) it.copy(output=position) else it }) to "Updated ${pivot.name}."
    }
    val yaw=pivot.ry
    val result = when(verb) {
        "grip" -> {
            val jaws=group.filter { it.role() in listOf("Top claw","Bottom claw") }
            if (jaws.size!=2) return this to "Both claw fingers are required."
            val gap=if (action.value=="open") .38f else 0f
            copy(parts=parts.map { part ->
                if (part !in jaws) part else {
                    val side=if (part.role()=="Top claw") 1 else -1
                    val delta=pivot.rotation.apply((pivot.width+part.width)/2,side*(gap+part.height)/2,0f)
                    part.copy(x=pivot.x+delta.x,y=pivot.y+delta.y,z=pivot.z+delta.z)
                }
            })
        }
        "lift" -> {
            val delta=(pivot.rz+angle).coerceIn(-70f,85f)-pivot.rz
            val local=Rotation(0f,-yaw,0f)
            val tilt=Rotation(0f,yaw,delta)
            copy(parts=parts.map { p ->
                if (p !in group || (p.role() !in armNames.drop(3) &&
                    chain(p.name).none { it.parent==pivot.name } && p!=pivot)) p
                else p.around(pivot,local).around(pivot,tilt).copy(rz=p.rz+delta)
            })
        }
        else -> {
            val base=if (verb=="drive") pivot else group.find { it.role()=="Base" }
                ?: return this to "The base is missing."
            val rotation=Rotation(0f,angle,0f)
            copy(parts=parts.map { p ->
                if (p !in group || (verb=="drive" && p==base) ||
                    (pivot.kit.startsWith("Powered#") && chain(p.name).none { link ->
                        group.any { it.shape=="Stepper" && it.name==link.parent }
                    })) p
                else p.around(base,rotation).copy(ry=p.ry+angle)
            })
        }
    }
    return result to if (result==this) "Already at that position." else "All done, sir."
}

internal fun motionCommand(text: String): WorkshopAction? {
    val phrase=text.lowercase().replace("the ","").replace("robotic arm","arm")
        .replace("robot arm","arm").replace("gripper","claw")
    fun match(pattern: String)=Regex(pattern).matchEntire(phrase)?.groupValues
    match("(open|close) (?:arm )?claw")?.let { return WorkshopAction("grip",it[1]) }
    match("(raise|lift|lower) (?:arm|claw)(?: up)?")?.let { return WorkshopAction("lift",amount=if(it[1]=="lower") -20f else 20f) }
    match("(?:move|turn|swing|rotate) (?:arm|claw|elbow) (up|down|left|right)(?: (?:by )?([0-9]{1,3})(?: degrees|°)?)?")?.let {
        val amount=(it[2].toFloatOrNull() ?: 20f)*if (it[1] in listOf("down","right")) -1 else 1
        return WorkshopAction(if(it[1] in listOf("up","down")) "lift" else "swing",amount=amount)
    }
    match("(?:spin|run|rotate|turn) (?:motor|stepper|servo|shaft|fan)(?: (?:by )?(-?[0-9]{1,3})(?: degrees|°)?)?")?.let {
        return WorkshopAction("drive",amount=it[1].toFloatOrNull() ?: 90f)
    }
    match("(rotate|twist|flip|tilt) (.+?)(?: (?:by )?(-?[0-9]{1,3})(?: degrees|°)?)?(?: (?:around |on )?([xyz])(?: axis)?)?")?.let {
        val axis=it[4].ifEmpty { when(it[1]) { "twist" -> "y"; "rotate" -> "z"; else -> "x" } }
        return WorkshopAction("turn",axis,it[2],amount=it[3].toFloatOrNull() ?: if(it[1]=="flip") 180f else 45f)
    }
    match("resize (.+?) (?:to )?([0-9]{1,3}) ?(?:%|percent)")?.let {
        return WorkshopAction("scale",target=it[1],amount=it[2].toFloat()/100f)
    }
    match("make (.+?) (bigger|larger|smaller|twice as big|half as big)")?.let {
        return WorkshopAction("scale",target=it[1],amount=when(it[2]){
            "smaller"->.8f; "twice as big"->2f; "half as big"->.5f; else->1.25f
        })
    }
    return null
}

// Animate from an immutable edit snapshot. Joint motion follows the pivot arc;
// dragging and sliders instead use the pointer position on each frame.
internal data class Transition(val from: Project, val to: Project, val action: WorkshopAction) {
    fun frame(fraction: Float): Project {
        if (fraction>=1f) return to
        if (fraction<=0f) return from
        if (action.verb in listOf("drive","swing","lift")) {
            return from.joint(action.copy(amount=action.amount*fraction)).first
        }
        fun mix(a: Float,b: Float)=a+(b-a)*fraction
        return to.copy(yaw=mix(from.yaw,to.yaw),pitch=mix(from.pitch,to.pitch),zoom=mix(from.zoom,to.zoom),
            parts=from.parts.zip(to.parts) { a,b ->
                if (a==b) a else b.copy(x=mix(a.x,b.x),y=mix(a.y,b.y),z=mix(a.z,b.z),
                    output=mix(a.output,b.output),rx=mix(a.rx,b.rx),ry=mix(a.ry,b.ry),rz=mix(a.rz,b.rz),
                    width=mix(a.width,b.width),height=mix(a.height,b.height),depth=mix(a.depth,b.depth))
            })
    }
}

// Axis-aligned envelope of the rotated local box, used for spacing and overall dimensions.
internal fun Part.envelope(): Part {
    if (rx==0f && ry==0f && rz==0f) return this
    val r=rotation
    val a=r.apply(width,0f,0f)
    val b=r.apply(0f,height,0f)
    val c=r.apply(0f,0f,depth)
    return copy(width=abs(a.x)+abs(b.x)+abs(c.x),height=abs(a.y)+abs(b.y)+abs(c.y),
        depth=abs(a.z)+abs(b.z)+abs(c.z),rx=0f,ry=0f,rz=0f)
}

// Keep newly added components in view even when an assembly is off-centre.
internal fun Project.fitAdditions(): Project {
    val radius=parts.maxOfOrNull {
        sqrt(it.x*it.x+it.y*it.y+it.z*it.z) +
            sqrt(it.width*it.width+it.height*it.height+it.depth*it.depth)/2f
    } ?: return this
    return copy(zoom=minOf(zoom,2.25f/radius).coerceAtLeast(.18f))
}
