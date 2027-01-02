package com.google.ai.edge.gallery.ui.workshop

import kotlin.math.*

// Nominal dimensions in scene units. Fill is a rough solid fraction, not a vendor mass.
internal data class Housing(val width: Float, val height: Float, val depth: Float, val fill: Double)
internal val hardwareSizes = mapOf(
    "LED" to Housing(.25f,.48f,.25f,.32),
    "Wire" to Housing(.1f,1.5f,.1f,.74),
    "Motor" to Housing(.7f,1.2f,.7f,.46),
    "Servo" to Housing(1f,.9f,.55f,.42),
    "Stepper" to Housing(.84f,1.2f,.84f,.56),
    "Claw" to Housing(1.2f,1f,.45f,.24),
    "Wheel" to Housing(1.3f,.4f,1.3f,.53),
    "Fan" to Housing(2f,.48f,2f,.12),
    "Bearing" to Housing(.6f,.22f,.6f,.46),
    "Axle" to Housing(.32f,2f,.32f,.34),
    "Bolt" to Housing(.48f,1f,.48f,.27),
    "Bracket" to Housing(1f,1f,.6f,.26),
    "Gear" to Housing(1f,.24f,1f,.45),
    "Pulley" to Housing(.9f,.38f,.9f,.42),
    "Flywheel" to Housing(1.5f,.3f,1.5f,.60),
    "Sprocket" to Housing(1.2f,.2f,1.2f,.38),
    "Piston" to Housing(.6f,1.8f,.6f,.38),
    "Nut" to Housing(.46f,.22f,.46f,.49),
    "Pipe" to Housing(.6f,1.6f,.6f,.36),
    "Flange" to Housing(1f,.44f,1f,.29),
    "Battery" to Housing(1.2f,.8f,.7f,.86),
    "Spool" to Housing(1f,1.1f,1f,.31)
) + extras.mapValues { it.value.housing }

internal fun hardware(shape: String): List<Part> {
    val h=hardwareSizes[shape] ?: return listOf(Part(shape,shape))
    if (shape=="LED") return listOf(Part("LED","LED",width=h.width,height=h.height,depth=h.depth,
        colour="yellow",material="Acrylic",ratings=Ratings(amps=.02f,idleAmps=.02f)))
    if (shape=="Wire") return listOf(Part("Wire","Wire",width=h.width,height=h.height,depth=h.depth,
        colour="red",material="Copper"))
    val metal=shape in listOf("Bolt","Axle","Bearing","Nut","Flywheel","Sprocket","Flange")
    return listOf(Part(shape,shape,width=h.width,height=h.height,depth=h.depth,
        material=extras[shape]?.material ?: if (metal) "Steel" else "PLA",colour=if (metal) "silver" else "cyan"))
}

internal fun Part.outputAngle(phase: Float): Float = output + when(shape) {
    "Stepper" -> floor(phase*24)*15f
    "Servo" -> 75f*sin(phase*2*PI.toFloat())
    else -> phase*360
}

// Local geometry shares a single hit target, material and saved transform.
internal fun Part.mesh(phase: Float?): List<Part> = buildList {
    val angle=outputAngle(phase ?: 0f)
    val stroke=if (phase==null) output.coerceIn(0f,1f) else (1-cos(phase*2*PI.toFloat()))/2
    fun piece(kind: String,w: Float,h: Float,d: Float,y: Float=0f,c: String=colour,
              x: Float=0f,z: Float=0f,turn: Float=0f,tilt: Float=0f) {
        val v=Rotation(0f,turn,0f).apply(x,y,z)
        add(Part("",kind,v.x,v.y,v.z,w,h,d,c,ry=turn,rz=tilt))
    }
    fun disc(w: Float,h: Float,y: Float,c: String=colour,kind: String="Cylinder") =
        piece(kind,w,h,w,y,c)
    fun radial(n: Int,r: Float,w: Float,h: Float,d: Float,c: String,spin: Float=0f,y: Float=0f) {
        repeat(n) { piece("Cube",w,h,d,y,c,x=r,turn=spin+360f*it/n) }
    }
    when(shape) {
        in extras -> extras.getValue(shape).draw(Detail(colour,this,output>0f))
        "LED" -> {
            val lens=if (output>0f) colour else "grey"
            piece("Sphere",.94f,.48f,.94f,.25f,lens)
            disc(.94f,.28f,.13f,lens)
            disc(1f,.08f,-.05f,colour)
            for (side in listOf(-.21f,.21f)) piece("Cylinder",.12f,.4f,.12f,-.29f,"silver",x=side)
        }
        "Wire" -> {
            disc(1f,.8f,0f)
            for (side in listOf(-.45f,.45f)) disc(.56f,.1f,side,"bronze")
        }
        "Motor","Servo","Stepper" -> {
            val body=if (shape=="Motor") "Cylinder" else "Cube"
            piece(body,.96f,.56f,.96f,-.09f)
            piece(body,1f,.1f,1f,-.42f,"silver")
            piece(body,1f,.1f,1f,.24f,"silver")
            if (shape=="Stepper") {
                for (y in listOf(-.25f,-.1f,.05f)) piece("Cube",1f,.035f,1f,y,"silver")
                for (x in listOf(-.39f,.39f)) for (z in listOf(-.39f,.39f))
                    piece("Cylinder",.08f,.06f,.08f,.3f,"gold",x,z)
            }
            if (shape=="Motor") radial(10,.47f,.045f,.32f,.08f,"blue")
            if (shape=="Servo") piece("Cube",1f,.07f,1f,.09f,"blue")
            disc(.48f,.07f,.32f,"blue")
            disc(.2f,.15f,.42f,"silver")
            piece("Cube",if(shape=="Servo") .9f else .34f,.06f,.12f,.46f,"gold",
                x=if(shape=="Servo") 0f else .08f,turn=angle)
        }
        "Claw" -> {
            piece("Cube",.36f,.92f,1f,x=-.32f)
            for (side in listOf(-1f,1f)) {
                val y=side*(.4f-.24f*stroke)
                piece("Cube",.61f,.15f,.6f,y,"silver",x=.16f)
                piece("Cube",.13f,.22f,.8f,y-.04f*side,"gold",x=.43f)
            }
        }
        "Fan" -> {
            disc(.27f,1f,0f,"silver")
            repeat(5) { piece("Cube",.39f,.16f,.13f,.2f,x=.29f,turn=angle+72f*it,tilt=9f) }
        }
        "Wheel","Gear","Sprocket","Flywheel" -> {
            val teeth=when(shape) { "Gear" -> 16; "Sprocket" -> 10; "Wheel" -> 20; else -> 0 }
            disc(if(teeth==0) 1f else .84f,.85f,0f,colour,"Ring")
            disc(.28f,1f,0f,"silver","Ring")
            radial(if(shape=="Flywheel") 3 else 6,.19f,.24f,.38f,.065f,"silver")
            radial(teeth,.45f,.1f,.8f,if(shape=="Sprocket") .07f else .105f,colour)
            radial(1,.34f,.08f,.04f,.06f,"gold",y=.44f)
        }
        "Bearing" -> {
            disc(1f,1f,0f,colour,"Ring")
            disc(.42f,1f,0f,"blue","Ring")
            repeat(9) { piece("Cylinder",.085f,.8f,.085f,x=.255f,c="gold",turn=it*40f) }
        }
        "Spool","Pulley" -> {
            disc(if(shape=="Spool") .44f else .68f,.8f,0f,"silver","Ring")
            for (y in listOf(-.44f,.44f)) disc(1f,.12f,y,colour,"Ring")
            radial(1,.4f,.1f,.03f,.06f,"gold",y=.48f)
        }
        "Piston" -> {
            disc(1f,.5f,-.25f)
            disc(.82f,.07f,.02f,"blue")
            disc(.34f,.46f,-.02f+.25f*stroke,"silver")
            disc(.7f,.07f,.21f+.25f*stroke,"gold")
        }
        "Bracket" -> {
            piece("Cube",1f,.14f,1f,-.43f)
            piece("Cube",.14f,.87f,1f,.065f,x=-.43f)
            piece("Cube",.48f,.1f,.12f,-.22f,"silver",x=-.22f,tilt=-45f)
        }
        "Axle","Bolt" -> {
            disc(.48f,1f,0f)
            if (shape=="Bolt") {
                repeat(7) { disc(.56f,.032f,-.44f+it*.09f,"gold") }
                repeat(3) { piece("Cube",.86f,.2f,.49f,.4f,turn=60f*it) }
            } else for (y in listOf(-.38f,.38f)) disc(1f,.08f,y,"gold")
        }
        "Nut" -> {
            disc(.85f,1f,0f,colour,"Ring")
            radial(6,.39f,.095f,1f,.47f,colour)
        }
        "Pipe","Flange" -> {
            disc(if(shape=="Pipe") .85f else .53f,1f,0f,colour,"Ring")
            disc(1f,.17f,-.415f,"silver","Ring")
            if (shape=="Pipe") disc(1f,.1f,.45f,"silver","Ring")
            else radial(6,.4f,.07f,.08f,.07f,"gold",y=-.3f)
        }
        "Battery" -> {
            piece("Cube",1f,.84f,1f,-.08f)
            piece("Cube",1f,.09f,1f,.38f,"silver")
            for (x in listOf(-.32f,.32f)) piece("Cylinder",.14f,.09f,.22f,.45f,if(x<0) "red" else "blue",x)
        }
    }
}

// Drive linked parts around the shaft's local Y axis even after tilting the housing.
internal fun Part.outputTransform(phase: Float): (Vertex)->Vertex {
    val axis=rotation.apply(0f,1f,0f)
    if (shape=="Claw") return { it }
    if (shape=="Piston") {
        val distance=(1-cos(phase*2*PI.toFloat()))*.125f*height
        return { v -> Vertex(v.x+axis.x*distance,v.y+axis.y*distance,v.z+axis.z*distance) }
    }
    val radians=Math.toRadians((outputAngle(phase)-output).toDouble())
    val c=cos(radians).toFloat()
    val s=sin(radians).toFloat()
    return { v ->
        val a=v.x-x
        val b=v.y-y
        val d=v.z-z
        val k=(axis.x*a+axis.y*b+axis.z*d)*(1-c)
        Vertex(x+a*c+(axis.y*d-axis.z*b)*s+axis.x*k,
            y+b*c+(axis.z*a-axis.x*d)*s+axis.y*k,
            z+d*c+(axis.x*b-axis.y*a)*s+axis.z*k)
    }
}

internal fun Project.weightCheck(): String {
    val mass=total
    val status=when {
        minimumGrams==null || maximumGrams==null -> "Set a target range under Weight."
        mass<minimumGrams -> "Too light by ${(minimumGrams-mass).fmt()} g."
        mass>maximumGrams -> "Too heavy by ${(mass-maximumGrams).fmt()} g."
        else -> "Within target weight."
    }
    return "Estimated ${mass.fmt()} g. $status"
}

internal val shaftLoads = setOf("Wheel","Gear","Sprocket","Pulley","Flywheel","Axle","Spool","Fan","Bearing")
internal val shaftSources = setOf("Motor","Servo","Stepper","Axle")

internal fun Project.mount(parent: Part, load: Part): Project? {
    val delta=parent.rotation.apply(0f,(parent.height+load.height)/2,0f)
    val attached=load.copy(x=parent.x+delta.x,y=parent.y+delta.y,z=parent.z+delta.z,
        rx=parent.rx,ry=parent.ry,rz=parent.rz)
    val next=change { attached }.follow(this)
    return next.takeIf { it.parts.all { p -> maxOf(abs(p.x),abs(p.y),abs(p.z))<=7f } }
}

internal fun Project.hasFreeArm() = parts.any { p ->
    p.role()=="Elbow" && links.none { it.child==p.name }
}

internal fun Project.previewArms(seconds: Float): Project {
    var scene=this
    for ((index,part) in parts.withIndex()) {
        if (part.role()!="Elbow" || links.any { it.child==part.name }) continue
        val lift=WorkshopAction("lift",amount=25f*sin(seconds*2f))
        scene=scene.copy(selected=index).joint(lift).first
    }
    return scene.copy(selected=selected)
}
