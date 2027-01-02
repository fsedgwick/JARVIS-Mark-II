package com.google.ai.edge.gallery.ui.workshop

// Separate from Workshop's generator so the lab cannot change saved assemblies.
internal fun labDemo():Project=Assembly().apply {
    fun body(name:String,parent:String,x:Float,y:Float,z:Float,w:Float,h:Float,d:Float,
        colour:String="silver",angle:Float=0f,shape:String="Cube",tilt:Float=0f) {
        put(Part(name,shape,x,y,z,w,h,d,colour,"Aluminium",rx=tilt,rz=angle),parent)
    }
    body("Base","",0f,.14f,0f,3.5f,.28f,3.5f,"navy",shape="Cylinder")
    body("Turntable","Base",0f,.39f,0f,3.12f,.23f,3.12f,shape="Cylinder")
    power("Base",0f,.54f,-1.08f)
    drive("Stepper","Stepper","Turntable",0f,.72f,0f,0f,6f)
    body("Pedestal","Stepper",0f,.94f,0f,1.96f,.86f,1.96f,"black",shape="Cylinder")
    fun bearing(name:String,parent:String,x:Float,y:Float,r:Float) {
        body(name,parent,x,y,0f,r,.92f,r,shape="Cylinder",tilt=90f)
        body("$name flange",name,x,y,.5f,r*.84f,.16f,r*.84f,"navy",shape="Cylinder",tilt=90f)
        body("$name hub",name,x,y,.62f,r*.58f,.13f,r*.58f,"silver",shape="Cylinder",tilt=90f)
        body("$name bolt",name,x,y,.72f,r*.23f,.12f,r*.23f,"black",shape="Bolt",tilt=90f)
    }
    bearing("Shoulder","Pedestal",0f,1.75f,1.72f)
    drive("Servo","Servo","Shoulder",0f,1.75f,-.7f,90f,8f)
    body("Upper arm","Servo",.88f,3.4f,0f,1.08f,3.75f,.84f,angle=-28f)
    body("Shoulder inset","Upper arm",.88f,3.4f,.43f,.59f,2.56f,.08f,"navy",-28f)
    body("Shoulder conduit","Upper arm",.68f,3.5f,.5f,.11f,2.51f,.11f,"orange",-28f,"Cylinder")
    bearing("Elbow","Upper arm",1.76f,5.05f,1.5f)
    drive("Servo 2","Servo","Elbow",1.76f,5.05f,-.7f,90f,-10f)
    body("Forearm","Servo 2",3.59f,5.54f,0f,3.8f,.85f,.75f,angle=15f)
    body("Forearm inset","Forearm",3.59f,5.54f,.39f,2.72f,.44f,.08f,"navy",15f)
    body("Signal line","Forearm",3.55f,5.69f,.46f,.1f,2.73f,.1f,"orange",-75f,"Cylinder")
    bearing("Wrist","Forearm",5.42f,6.03f,1.08f)
    drive("Servo 3","Servo","Wrist",5.42f,6.03f,-.7f,90f,9f)
    for(sign in listOf(1,-1)) {
        val name=if(sign==1) "Top claw" else "Bottom claw"
        body(name,"Wrist",6.52f,6.03f+sign*.33f,0f,1.12f,.24f,.45f,"navy")
    }
}.scene().let { scene -> scene.copy(parts=scene.parts.map { it.copy(kit="Powered#demo") }) }

// Local cosmetic pieces share the parent's selection, pose and nominal mass.
internal fun Part.demoTrim():List<Part> = buildList {
    fun disc(x:Float,y:Float,z:Float,w:Float,h:Float,tint:String,front:Boolean=false) {
        add(Part("", "Cylinder",x,y,z,w,h,w,tint,rx=if(front) 90f else 0f))
    }
    fun circle(n:Int,r:Float,action:(Float,Float)->Unit) {
        repeat(n) {
            val angle=2*Math.PI*it/n
            action(kotlin.math.cos(angle).toFloat()*r,kotlin.math.sin(angle).toFloat()*r)
        }
    }
    when {
        name.endsWith("flange") -> circle(8,.41f) { x,z -> disc(x,.53f,z,.064f,.25f,"silver") }
        name=="Turntable" -> circle(10,.43f) { x,z -> disc(x,.52f,z,.048f,.22f,"black") }
        name=="Pedestal" -> {
            for(i in 0..2) disc(0f,-.38f+i*.145f,0f,1.02f,.06f,if(i==1) "orange" else "silver")
        }
        name.endsWith("inset") -> {
            for(i in -3..3) {
                val along=name.startsWith("Fore")
                val dx=if(along) i*.094f else .10f
                val dy=if(along) -.11f else i*.088f
                add(Part("","Cube",dx,dy,.52f,if(along) .033f else .39f,if(along) .38f else .031f,.09f,"black"))
            }
        }
        name.endsWith("claw") -> {
            val side=if(name.startsWith("Top")) -1 else 1
            add(Part("","Cube",-.14f,0f,.51f,.64f,.57f,.05f,"silver"))
            disc(-.36f,0f,.56f,.096f,.12f,"black",true)
            for(i in 0..3) add(Part("","Cube",.18f+.088f*i,.46f*side,0f,.05f,.12f,.92f,"silver"))
        }
    }
}
