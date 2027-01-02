package com.google.ai.edge.gallery.ui.workshop

// Each model uses local coordinates in a unit box. Dimensions below are millimetres.
internal class Extra(val keywords:String, w:Int,h:Int,d:Int,fill:Double,
    val material:String, val draw: Detail.()->Unit) {
    val housing=Housing(w/MM,h/MM,d/MM,fill)
}

internal class Detail(private val colour:String, private val pieces:MutableList<Part>,val pressed:Boolean=false) {
    fun box(w:Float,h:Float,d:Float,x:Float=0f,y:Float=0f,z:Float=0f,c:String=colour, angle:Float=0f) {
        pieces.add(Part("","Cube",x,y,z,w,h,d,c,rz=angle))
    }
    fun round(w:Float,h:Float,y:Float=0f,c:String=colour,x:Float=0f,z:Float=0f,kind:String="Cylinder") {
        pieces.add(Part("",kind,x,y,z,w,h,w,c))
    }
    fun pins(count:Int) {
        repeat(count) { box(.04f,.38f,.06f,(it-(count-1)/2f)*.85f/count,-.31f,c="gold") }
    }
    fun barrel(index:Int) {
        pieces.add(Part("","Cylinder",z=(index-1)*.33f,width=.24f,height=.32f,depth=.9f,
            colour=if(index==1) colour else "silver",rx=90f))
    }
    fun board() {
        box(1f,.12f,1f,y=-.44f)
        for(x in listOf(-.4f,.4f)) for(z in listOf(-.4f,.4f))
            round(.11f,.05f,-.36f,"gold",x,z,"Ring")
    }
}

internal val extras=linkedMapOf(
    "Camera" to Extra("vision video lens webcam robotics module",32,24,32,.31,"ABS") {
        board(); box(.7f,.35f,.7f,y=-.2f,c="black")
        round(.58f,.42f,.18f,"grey"); round(.45f,.11f,.445f,"blue")
    },
    "Sensor" to Extra("ultrasonic distance range finder sonar proximity",45,16,20,.30,"ABS") {
        board()
        for(x in listOf(-.24f,.24f)) {
            round(.39f,.83f,.035f,"silver",x); round(.32f,.05f,.475f,"black",x)
        }
    },
    "Controller" to Extra("microcontroller computer processor arduino circuit board",68,16,53,.32,"ABS") {
        board(); box(.45f,.28f,.42f,y=-.24f,c="black")
        for(z in listOf(-.32f,.32f)) repeat(7) { box(.06f,.5f,.08f,(it-3)*.1f,-.13f,z,"gold") }
        box(.22f,.88f,.27f,-.39f,.06f,c="silver")
    },
    "Display" to Extra("screen lcd monitor oled panel",70,8,42,.73,"Glass") {
        box(1f,.8f,1f,y=-.1f); box(.9f,.16f,.84f,y=.38f,c="black")
        box(.77f,.04f,.69f,y=.48f,c="blue")
    },
    "Switch" to Extra("toggle rocker power electronics",18,22,12,.47,"ABS") {
        pins(3); box(1f,.4f,1f,y=.02f); box(.34f,.46f,.38f,y=.24f,c="silver",angle=if(pressed) -18f else 18f)
    },
    "Button" to Extra("pushbutton push tactile input",16,18,16,.48,"ABS") {
        pins(2); box(1f,.38f,1f,y=.06f); round(.7f,.25f,if(pressed) .23f else .375f,if(pressed) "green" else "red")
    },
    "Resistor" to Extra("resistance ohm electronics axial",5,34,5,.17,"Copper") {
        round(.14f,1f,0f,"silver"); round(.96f,.44f)
        listOf("brown","black","red","gold").forEachIndexed { i,c -> round(1f,.028f,i*.09f-.14f,c) }
    },
    "Capacitor" to Extra("electrolytic power filter electronics",10,24,10,.46,"Aluminium") {
        pins(2); round(1f,.61f,.155f); round(.95f,.04f,.48f,"silver")
    },
    "Transistor" to Extra("mosfet semiconductor regulator",10,20,5,.37,"ABS") {
        pins(3); box(1f,.43f,1f,y=.04f); box(.87f,.25f,.23f,y=.375f,c="silver")
    },
    "Relay" to Extra("electromagnetic control module",26,22,20,.5,"ABS") {
        pins(5); box(1f,.62f,1f,y=.19f); box(.7f,.12f,.1f,y=.28f,z=.46f,c="white")
    },
    "Speaker" to Extra("sound audio buzzer loudspeaker",40,18,40,.36,"ABS") {
        round(.6f,.52f,-.24f); round(1f,.36f,.2f,"black",kind="Ring")
        round(.34f,.4f,.29f,"silver",kind="Sphere")
    },
    "Antenna" to Extra("aerial wireless radio receiver",16,110,16,.16,"ABS") {
        round(1f,.14f,-.43f); round(.32f,.85f,.065f,"black"); round(.43f,.05f,.475f)
    },
    "Connector" to Extra("plug socket header cable terminal",24,15,10,.45,"ABS") {
        pins(4); box(1f,.6f,1f,y=.19f); repeat(4) { box(.14f,.04f,.56f,(it-1.5f)*.21f,.48f,c="black") }
    },
    "Panel" to Extra("solar photovoltaic array power",120,7,75,.62,"Glass") {
        box(1f,.56f,1f,y=-.22f)
        repeat(4) { i -> repeat(3) { j -> box(.21f,.44f,.28f,(i-1.5f)*.235f,.28f,(j-1)*.31f,"blue") } }
    },
    "Radiator" to Extra("heat sink heatsink cooling fins",40,25,40,.32,"Aluminium") {
        box(1f,.16f,1f,y=-.42f); repeat(8) { box(.07f,.84f,1f,(it-3.5f)*.13f,.08f) }
    },
    "Hinge" to Extra("door pivot rotating joint",60,12,40,.28,"Steel") {
        for(x in listOf(-.3f,.3f)) box(.4f,.2f,1f,x,-.3f)
        repeat(3) { barrel(it) }
    },
    "Coupler" to Extra("shaft coupler coupling sleeve joint",20,35,20,.45,"Aluminium") {
        round(.82f,1f,kind="Ring"); for(y in listOf(-.3f,.3f)) round(1f,.2f,y,"silver",kind="Ring")
    },
    "Spacer" to Extra("standoff bushing sleeve hollow",10,24,10,.38,"Nylon") {
        round(.72f,.9f,kind="Ring"); for(y in listOf(-.45f,.45f)) round(1f,.1f,y,kind="Ring")
    },
    "Rivet" to Extra("pin fastener pop",10,26,10,.24,"Steel") {
        round(.46f,.82f,-.09f); round(1f,.18f,.41f,kind="Sphere")
    },
    "Clamp" to Extra("vice vise grip support",60,70,25,.34,"Steel") {
        box(.18f,1f,1f,-.41f); for(y in listOf(-.42f,.42f)) box(1f,.16f,1f,y=y)
        round(.12f,.47f,.13f,"silver",.28f); round(.35f,.09f,-.12f,"black",.28f)
    },
    "Rail" to Extra("linear guide extrusion track",150,18,25,.48,"Aluminium") {
        box(1f,.23f,1f,y=-.385f); box(1f,.54f,.36f); box(1f,.23f,.78f,y=.385f)
    },
    "Beam" to Extra("girder structural i support steel",200,35,24,.29,"Steel") {
        for(y in listOf(-.43f,.43f)) box(1f,.14f,1f,y=y)
        box(1f,.72f,.12f)
    },
    "Frame" to Extra("chassis rectangular base drone robot",180,12,120,.3,"Aluminium") {
        for(x in listOf(-.45f,.45f)) box(.1f,1f,1f,x)
        for(z in listOf(-.43f,.43f)) box(.8f,1f,.14f,z=z)
    },
    "Truss" to Extra("bridge lattice structure support",180,45,16,.24,"Aluminium") {
        for(y in listOf(-.45f,.45f)) box(1f,.1f,1f,y=y)
        repeat(4) { box(.05f,.93f,.7f,(it-1.5f)*.23f,angle=if(it%2==0) 14f else -14f) }
    },
    "Enclosure" to Extra("housing open case container tray box",110,55,75,.19,"ABS") {
        box(1f,.08f,1f,y=-.46f)
        for(a in listOf(-.47f,.47f)) { box(.06f,.92f,1f,a,.04f); box(.88f,.92f,.06f,y=.04f,z=a) }
    },
    "Tripod" to Extra("stand mount camera base",80,95,60,.12,"Aluminium") {
        round(.43f,.14f,.43f)
        for(a in listOf(-1f,1f)) box(.09f,.91f,.12f,.19f*a,-.05f,.25f,angle=22f*a)
        box(.1f,.86f,.12f,y=-.07f,z=-.13f)
    },
    "Tank" to Extra("reservoir fluid vessel storage",60,110,60,.16,"Steel") {
        round(1f,.75f,-.025f); round(1f,.24f,.35f,kind="Sphere"); round(.24f,.1f,.45f,"silver")
        round(.85f,.1f,-.45f,kind="Ring")
    },
    "Valve" to Extra("plumbing tap flow pipe fitting",40,65,40,.28,"Brass") {
        round(.8f,.32f,-.34f); round(.23f,.62f,.11f,"silver"); round(1f,.12f,.44f,"red",kind="Ring")
        box(.85f,.1f,.12f,y=.44f,c="red")
    },
    "Joystick" to Extra("game input control stick",45,60,45,.28,"ABS") {
        box(1f,.24f,1f,y=-.38f); round(.15f,.55f,.01f,"silver"); round(.52f,.4f,.3f,kind="Sphere")
    },
    "Knob" to Extra("dial potentiometer volume control",24,24,24,.46,"ABS") {
        round(.55f,.35f,-.325f,"silver"); round(1f,.61f,.155f); box(.1f,.04f,.35f,y=.48f,z=.25f,c="white")
    },
    "Magnet" to Extra("horseshoe magnetic",40,42,15,.46,"Steel") {
        box(1f,.25f,1f,y=-.375f)
        for(x in listOf(-.37f,.37f)) { box(.26f,.55f,1f,x,.025f); box(.26f,.2f,1f,x,.4f,c=if(x<0) "red" else "blue") }
    },
    "Handle" to Extra("grip bar door pull",110,35,18,.3,"Rubber") {
        for(x in listOf(-.43f,.43f)) box(.14f,.79f,.7f,x,-.105f,c="silver")
        box(1f,.26f,1f,y=.37f)
    }
)

internal val extraNames=mapOf(
    "solar panel" to "Panel", "ultrasonic sensor" to "Sensor", "distance sensor" to "Sensor",
    "microcontroller" to "Controller", "circuit board" to "Controller", "screen" to "Display",
    "heat sink" to "Radiator", "heatsink" to "Radiator", "toggle switch" to "Switch",
    "push button" to "Button", "linear rail" to "Rail", "camera module" to "Camera",
    "chassis" to "Frame", "door hinge" to "Hinge", "shaft coupler" to "Coupler"
)
