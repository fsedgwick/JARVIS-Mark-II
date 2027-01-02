package com.google.ai.edge.gallery.ui.workshop

import kotlin.math.*

internal fun opensLab(text:String) =
    Regex("(open|launch|start) (the )?(augmented reality|ar lab|a r lab)( app)?").matches(requestBody(text))

internal enum class Trial(val title:String) {
    Gravity("Gravity"), Structure("Structural"), Collision("Collision"), Motors("Motors"),
    Electrical("Electrical"), Temperature("Temperature"), Water("Water"), Balance("Balance"), Motion("Mechanical");
    val animated get() = this in listOf(Collision,Motors,Electrical,Motion)
}

internal fun spokenTrial(body:String): Trial? = when {
    "stress" in body || "bend" in body -> Trial.Structure
    "motor" in body -> Trial.Motors
    "buoyancy" in body -> Trial.Water
    else -> Trial.entries.firstOrNull { it.title.lowercase() in body }
}

internal data class Conditions(
    val gravity:Float=9.81f, val load:Float=0f, val wind:Float=0f, val friction:Float=.4f,
    val temperature:Float=20f, val expansion:Float=23f, val limit:Float=10f
)

internal data class LabResult(val text:String,val simulation:Simulation?=null)

internal fun Project.evaluateLab(trial:Trial,c:Conditions):LabResult {
    if(parts.isEmpty() || total<=0f) return LabResult("No solid parts.")
    val centre=centre()
    val boxes=parts.map { it.envelope() }
    val bottom=boxes.minOf { it.y-it.height/2 }
    val mass=total/1000
    val force=(mass+c.load)*c.gravity
    val header="${total.fmt()} g  •  $extents\nCentre XYZ (mm)  "+
        listOf(centre.x,centre.y,centre.z).joinToString(" / ") { (it*MM).fmt() }
    fun result(text:String,sim:Simulation?=null)=LabResult("$header\n$text",sim)
    return when(trial) {
        Trial.Gravity -> result("Gravity ${c.gravity.fmt()} m/s² • load ${c.load.fmt()} kg\nDownward force ${force.fmt()} N")
        Trial.Structure -> {
            // Compare equivalent solid cantilevers under the same tip load. No inferred joints.
            val ranked=parts.map {
                val stress=6*c.load*c.gravity*it.width/(it.depth*it.height*it.height*MM*MM)
                it.name to stress
            }.sortedByDescending { it.second }
            result("Each solid box fixed at one end along local X, ${c.load.fmt()} kg tip load at ${c.gravity.fmt()} m/s². Ignores cuts and self weight. Limit ${c.limit.fmt()} MPa.\n"+
                ranked.joinToString("\n") { (name,s) -> "$name  ${s.fmt()} MPa"+if(s>c.limit) " • over limit, increase height" else "" })
        }
        Trial.Water -> {
            val displaced=parts.sumOf { ((it.grams-it.ballast)/density.getValue(it.material)).toDouble() }.toFloat()
            val reserve=displaced-total-c.load*1000
            result("Fresh water • solid volume only, no trapped air\nLoad ${c.load.fmt()} kg • ${displaced.fmt()} cm³\n"+
                when { reserve>0 -> "Floats • ${reserve.fmt()} g margin"
                    reserve<0 -> "Sinks • ${(-reserve).fmt()} g excess"
                    else -> "Neutral buoyancy" })
        }
        Trial.Temperature -> result("Uniform expansion from 20 to ${c.temperature.fmt()} °C at ${c.expansion.fmt()} µm/m·K\n"+
            parts.joinToString("\n") {
                val change=it.width*MM*c.expansion*(c.temperature-20)/1000000
                "${it.name} Δ width ${(change*1000).fmt()} µm"
            })
        Trial.Balance -> {
            val feet=boxes.filter { it.y-it.height/2<=bottom+.0001f }
            val left=feet.minOf { it.x-it.width/2 }
            val right=feet.maxOf { it.x+it.width/2 }
            val margin=if(c.wind<0) centre.x-left else right-centre.x
            val height=boxes.maxOf { it.y+it.height/2 }-bottom
            val depth=boxes.maxOf { it.z+it.depth/2 }-boxes.minOf { it.z-it.depth/2 }
            val drag=.5f*1.225f*c.wind*c.wind*height*depth*(MM/1000).pow(2)
            result("Side view • box profile, drag coefficient 1, centred load ${c.load.fmt()} kg at centre of mass\n"+
                "Wind X ${c.wind.fmt()} m/s • friction ${c.friction.fmt()} • gravity ${c.gravity.fmt()} m/s²\n"+
                "Side force ${drag.fmt()} N • slide limit ${(force*c.friction).fmt()} N\n"+
                (if(centre.x !in left..right || drag*height/2>force*margin) "Tip risk • widen base" else "Within X support estimate")+
                if(drag>force*c.friction) " • slide risk" else "")
        }
        else -> {
            val sim=simulation()
            val report=when(trial) {
                Trial.Collision -> {
                    val hits=(0..10).flatMap { sim.scene.contacts(min(it*.2f,sim.runtimeSeconds)) }.distinct()
                    "Box overlaps • 0–2 s sampled every 0.2 s, excluding same kit\n"+
                        hits.joinToString("\n").ifEmpty { "None sampled" }
                }
                Trial.Motion -> "${sim.scene.links.size} motion links\n"+sim.scene.links.joinToString("\n") {
                    "${it.parent} → ${it.child} • ${it.speed.fmt()}%"
                }+"\n"+sim.report
                Trial.Motors -> "Drives • ${parts.count { it.shape in electricalDrives }}\n"+sim.report
                else -> "Battery and output demand\n"+sim.report
            }
            result(report,sim)
        }
    }
}
