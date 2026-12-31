package com.google.ai.edge.gallery.ui.workshop

import kotlinx.serialization.Serializable
import kotlin.math.*

// Example ratings only. Torque is Nm, distances in calculations are metres.
@Serializable
internal data class Ratings(
    val voltage: Float=6f, val amps: Float=3f, val capacityAh: Float=2f,
    val stallNm: Float=.15f, val idleAmps: Float=.1f, val rpm: Float=60f,
    val enabled: Boolean=true, val source: String="", val configured: Boolean=false
)

private fun Vertex.dot(b: Vertex)=x*b.x+y*b.y+z*b.z
private operator fun Vertex.minus(b: Vertex)=Vertex(x-b.x,y-b.y,z-b.z)
private operator fun Vertex.plus(b: Vertex)=Vertex(x+b.x,y+b.y,z+b.z)
private fun Vertex.cross(b: Vertex)=Vertex(y*b.z-z*b.y,z*b.x-x*b.z,x*b.y-y*b.x)
private fun Vertex.length()=sqrt(dot(this))
private val basis=listOf(Vertex(1f,0f,0f),Vertex(0f,1f,0f),Vertex(0f,0f,1f))
private fun Part.position()=Vertex(x,y,z)

// Oriented bounding boxes, including the nine cross-product separating axes.
private class Bounds(scene: Project,val p: Part,seconds: Float) {
    private val transforms=scene.transforms(p.name,seconds)
    private fun world(v: Vertex)=transforms.fold(v) { point,apply -> apply(point) }
    val center=world(p.position())
    val axes=basis.map { world(p.position()+p.rotation.apply(it.x,it.y,it.z))-center }
    fun radius(a: Vertex)=(abs(a.dot(axes[0]))*p.width+abs(a.dot(axes[1]))*p.height+
        abs(a.dot(axes[2]))*p.depth)/2
    fun overlaps(other: Bounds): Boolean {
        val gap=other.center-center
        fun separated(a: Vertex): Boolean {
            val length=a.length()
            return length>.0001f && abs(gap.dot(a))>=radius(a)+other.radius(a)-length*.0001f
        }
        if (axes.any(::separated) || other.axes.any(::separated)) return false
        return axes.none { a -> other.axes.any { b -> separated(a.cross(b)) } }
    }
}

internal fun Project.contacts(seconds: Float): Set<String> {
    val frame=if(hasFreeArm()) previewArms(seconds) else this
    val boxes=frame.parts.map { Bounds(frame,it,seconds) }
    return buildSet {
        for (i in boxes.indices) for (j in 0 until i) {
            val a=boxes[i]
            val b=boxes[j]
            if (a.p.kit.isNotEmpty() && a.p.kit==b.p.kit) continue
            if (a.overlaps(b)) add("${b.p.name} / ${a.p.name}")
        }
    }
}

internal val electricalDrives=setOf("Motor","Fan","Servo","Stepper")
internal data class Simulation(val scene: Project,val report: String,val runtimeSeconds: Float)

// Peak opposing gravity moment plus a half-second spin-up of attached box loads.
internal fun Project.requiredTorque(driver: Part,speed: Float): Float {
    val axis=driver.rotation.apply(0f,1f,0f)
    val acceleration=driver.ratings.rpm*abs(speed)/100*2*PI.toFloat()/60/.5f
    var moment=Vertex(0f,0f,0f)
    var inertia=0f
    for (load in parts) {
        if (chain(load.name).none { it.parent==driver.name }) continue
        val mass=load.grams/1000f
        val c=Project(listOf(load)).centre()
        val offset=c-driver.position()
        val radial=offset.cross(axis).length()*MM/1000
        val m=mass*MM/1000
        moment+=Vertex(offset.x*m,offset.y*m,offset.z*m)
        val dims=listOf(load.width,load.height,load.depth)
        val rotation=load.rotation
        var local=0f
        for ((i,b) in basis.withIndex()) {
            val dot=axis.dot(rotation.apply(b.x,b.y,b.z))
            local+=(dims[i]*MM/1000).pow(2)*(1-dot*dot).coerceAtLeast(0f)/12
        }
        inertia+=mass*(radial*radial+local)
    }
    return moment.cross(axis).length()*sqrt((1-axis.y*axis.y).coerceAtLeast(0f))*9.80665f+inertia*acceleration
}

internal fun Project.simulation(): Simulation {
    val scene=withDrives()
    val notes=mutableListOf(weightCheck())
    val packs=parts.filter { it.shape=="Battery" }
    val currents=mutableMapOf<String,Float>()
    val sources=mutableMapOf<String,String>()
    val factors=mutableMapOf<String,Float>()
    val motors=parts.filter { it.shape in electricalDrives }
    if ((packs+motors).any { !it.ratings.configured }) notes+="Example ratings in use. Check Power."
    for (motor in motors) {
        val drive=scene.links.firstOrNull { it.child==motor.name && it.kind=="motor" } ?: continue
        val r=motor.ratings
        val pack=if (r.source.isEmpty()) packs.singleOrNull() else packs.find { it.name==r.source }
        val torque=scene.requiredTorque(motor,drive.speed)
        val voltage=pack?.ratings?.voltage ?: r.voltage
        val ratio=voltage/r.voltage
        val load=torque/(r.stallNm*ratio)
        val current=r.idleAmps+(r.amps-r.idleAmps)*load.coerceIn(0f,1f)
        val issue=when {
            !r.enabled -> "Switched off"
            pack==null && (packs.isNotEmpty() || r.source.isNotEmpty()) -> "Select a battery"
            pack?.ratings?.enabled==false -> "Battery off"
            ratio>1.001f -> "Overvoltage"
            load>=1f -> "Stalled"
            else -> null
        }
        factors[motor.name]=if(issue==null) ratio*(1-load)*r.rpm/60 else 0f
        val drawn=if(issue==null || issue=="Stalled") current else 0f
        if (pack!=null) {
            sources[motor.name]=pack.name
            currents[pack.name]=(currents[pack.name] ?: 0f)+drawn
        }
        val supply=pack?.name ?: "no battery, rated supply assumed"
        notes+="${motor.name} • ${(torque*1000).fmt()} mNm required / ${(r.stallNm*ratio*1000).fmt()} peak • ${drawn.fmt()} A • ${issue ?: supply}"
    }
    val lamps=parts.filter { it.shape=="LED" }
    for (lamp in lamps) {
        val r=lamp.ratings
        val pack=if (r.source.isEmpty()) packs.singleOrNull() else packs.find { it.name==r.source }
        val issue=when {
            !r.enabled -> "off"
            pack==null -> "select a battery"
            !pack.ratings.enabled -> "battery off"
            abs(pack.ratings.voltage-r.voltage)>.05f -> "voltage mismatch"
            else -> null
        }
        if (issue==null && pack!=null) {
            sources[lamp.name]=pack.name
            currents[pack.name]=(currents[pack.name] ?: 0f)+r.amps
            factors[lamp.name]=1f
        } else notes+="${lamp.name} • $issue"
    }
    var runtime=Float.POSITIVE_INFINITY
    for (pack in packs) {
        val amps=currents[pack.name] ?: 0f
        val r=pack.ratings
        val status=when {
            !r.enabled -> "off"
            amps>r.amps -> {
                sources.filterValues { it==pack.name }.keys.forEach { factors[it]=0f }
                "over current limit, outputs stopped"
            }
            amps==0f -> "no active load"
            else -> {
                runtime=min(runtime,3600*r.capacityAh/amps)
                "about ${(60*r.capacityAh/amps).fmt()} min at this current"
            }
        }
        notes+="${pack.name} • ${r.voltage.fmt()} V • demand ${amps.fmt()} A / ${r.amps.fmt()} A • $status"
    }
    val lit=lamps.filter { factors[it.name]==1f }.map { it.name }.toSet()
    for (lamp in lit) notes+="$lamp • lit by ${sources[lamp]}"
    val preview=scene.copy(parts=scene.parts.map { if (it.name in lit) it.copy(output=1f) else it },links=scene.links.map { it.copy(speed=it.speed*(factors[scene.liftDrive(it)?.name ?: it.child] ?: 1f)) })
    val overlaps=preview.contacts(0f)
    if (overlaps.isNotEmpty()) notes+="Possible initial overlaps: "+overlaps.joinToString()
    return Simulation(preview,notes.joinToString("\n"),runtime)
}
