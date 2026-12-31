package com.google.ai.edge.gallery.ui.workshop

internal const val mechanismInstructions = """For a new complex object, use ONLY lines of form PART Shape parentRow motion face.
Use one catalogue component per row. First row has parent 0, then reference any earlier row by number starting at 1.
Faces: top bottom left right front back. Motion: fixed, spin (adds motor), tilt (adds servo), slide (rail), hinge.
Include supports and functional details. Battery and controller are automatic for electrical loads. Reserve space within 32 parts.
Example for a pan and tilt camera with lamp:
PART Frame 0 fixed top
PART Bracket 1 spin top
PART Camera 2 tilt front
PART LED 3 fixed right"""

private val faces=listOf("top","bottom","left","right","front","back")
private val motionWords=mapOf("rotating" to "spin","spinning" to "spin","tilting" to "tilt",
    "oscillating" to "tilt","sliding" to "slide","hinged" to "hinge","fixed" to "fixed")
private val aliases=mapOf("light" to "LED","lamp" to "LED","shelf" to "Panel","platform" to "Frame",
    "lid" to "Panel","box" to "Enclosure","storage box" to "Enclosure","base" to "Frame")

// Parse only complete requests. Unrecognised phrases stay with the language planner.
internal fun mechanismRequest(spec:String):String? {
    val clauses=spec.removePrefix("complex ").split(Regex(",? (?:with|and|plus) |, "))
    if(clauses.size>6) return null
    val rows=mutableListOf<String>()
    var payload=1
    for((i,clause) in clauses.withIndex()) {
        var text=clause.removePrefix("a ").removePrefix("an ")
        val word=text.substringBefore(' ')
        val motion=motionWords[word] ?: "fixed"
        if(word in motionWords) text=text.removePrefix("$word ")
        if(i==0 && motion=="fixed" && clauses.size==1) return null
        if(clauses.size==1 && motion=="spin" && shapes.any { it.equals(text,true) }) return null
        val shape=aliases[text] ?: shapes.find { it.equals(text,true) } ?: return null
        if(shape in listOf("Arm","Rocket","Tower","Bridge","Table")) return null
        if(i==0 && motion!="fixed") {
            rows+="PART Frame 0 fixed top"
            payload=2
        }
        val parent=if(i==0) rows.size else payload
        val face=if(i==0) { if(motion=="tilt") "front" else "top" }
            else listOf("top","right","left","front","back")[i-1]
        rows+="PART $shape $parent $motion $face"
    }
    return rows.joinToString("\n")
}

private fun Part.mounted(base:Part,face:String):Part {
    val a=base.envelope()
    val b=envelope()
    val dx=(a.width+b.width)/2
    val dy=(a.height+b.height)/2
    val dz=(a.depth+b.depth)/2
    return copy(x=base.x+when(face){"left"->-dx;"right"->dx;else->0f},
        y=base.y+when(face){"top"->dy;"bottom"->-dy;else->0f},
        z=base.z+when(face){"front"->dz;"back"->-dz;else->0f})
}

internal fun Project.composeAssembly(plan:String):Project? {
    val rows=plan.lines()
    if(rows.size !in 1..32) return null
    val kit=Assembly()
    val nodes=mutableListOf<Part>()
    val occupied=mutableSetOf<Pair<Int,String>>()
    val counts=mutableMapOf<String,Int>()
    fun component(shape:String):Part? {
        val p=components(shape).singleOrNull() ?: return null
        val n=counts.getOrDefault(shape,0)+1
        counts[shape]=n
        return p.copy(name=if(n==1) shape else "$shape $n")
    }
    for((i,line) in rows.withIndex()) {
        val fields=line.lowercase().split(Regex("\\s+"))
        if(fields.size!=5 || fields.first()!="part") return null
        val shape=shapes.find { it.equals(fields[1],true) } ?: return null
        val ref=fields[2].toIntOrNull() ?: return null
        val motion=fields[3]
        val face=fields[4]
        if(face !in faces || motion !in motionWords.values || !occupied.add(ref to face)) return null
        if(i==0 && (ref!=0 || motion!="fixed")) return null
        var base=if(i==0) null else nodes.getOrNull(ref-1) ?: return null
        val support=when(motion) {
            "spin" -> "Motor"
            "tilt" -> "Servo"
            "hinge" -> "Hinge"
            "slide" -> "Rail"
            else -> null
        }
        if(support!=null && base!=null) {
            val mount=component(support)!!.copy(
                rx=when(face){"front"->90f;"back"->-90f;"bottom"->180f;else->0f},
                rz=when(face){"right"->-90f;"left"->90f;else->0f},
                ratings=Ratings(stallNm=1.4f,rpm=32f),colour="navy").mounted(base,face)
            kit.put(mount,base.name,if(support in electricalDrives) 24f else 0f)
            base=mount
        }
        val raw=component(shape) ?: return null
        val p=if(base==null) raw else raw.mounted(base,face)
        nodes+=p
        val parent=base?.name.orEmpty()
        if(motion=="slide" || motion=="hinge") {
            kit.put(p)
            kit.links+=Link(p.name,parent,if(motion=="slide") "slider" else "hinge","x",25f,20f)
        } else kit.put(p,parent,if(shape in electricalDrives) 28f else 0f)
    }
    if(counts.getOrDefault("Battery",0)>1) return null
    val loads=electricalDrives+setOf("LED","Sensor","Display","Camera","Speaker","Controller")
    if(kit.parts.any { it.shape in loads }) {
        val root=nodes.first()
        val pack=kit.parts.find { it.shape=="Battery" } ?: run {
            val side=listOf("back","bottom","left","right","front","top").firstOrNull { (1 to it) !in occupied } ?: return null
            hardware("Battery").single().copy(ratings=Ratings(amps=8f),colour="navy")
                .mounted(root,side).also { kit.put(it,root.name) }
        }
        if("Controller" !in counts) kit.put(hardware("Controller").single().mounted(pack,"bottom"),pack.name)
        for((i,p) in kit.parts.withIndex()) if(p.shape in loads)
            kit.parts[i]=p.copy(ratings=p.ratings.copy(source=pack.name))
    }
    return appendBeside(kit.scene())
}
