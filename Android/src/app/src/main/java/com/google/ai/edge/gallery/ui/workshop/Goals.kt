package com.google.ai.edge.gallery.ui.workshop

import kotlin.math.*

private val adviceLead = Regex("""^(?:(?:what about |what are (?:some |the )?)?ways to |how (?:can|could|do|would|should) (?:i|we|you) |tell me how to )""")

internal fun flightAdvice(body: String): WorkshopAction? {
    val prefix=adviceLead.find(body) ?: return null
    val request=body.removePrefix(prefix.value)
    return goalCommand(request)?.takeIf { it.value=="flight" }
}

internal fun goalCommand(body: String): WorkshopAction? {
    if (!wantsEdit(body) && !Regex("""^(try|optimise|optimize|keep|trim)\b""").containsMatchIn(body)) return null
    if (Regex("""\b(don't|do not|never|not|no|without changing (?:the )?(?:mass|weight))\b""").containsMatchIn(body)) return null
    if (Regex("""\b(fly|flies|flying|flight|glides?|travels?|travelling|traveling)\b""").containsMatchIn(body) &&
        Regex("""\b(level|flat|horin?zontal\w*)\b""").containsMatchIn(body)) return WorkshopAction("optimise","flight")
    val match = Regex("""cent(?:re|er) of (?:mass|gravity).*?\b(top|bottom|apex) of (?:the |my )?(.+?)(?: instead of .*|,.*)?$""")
        .find(body) ?: return null
    return WorkshopAction("optimise",match.groupValues[1],match.groupValues[2])
}

private fun Vertex.distance(v: Vertex) = sqrt((x-v.x).pow(2)+(y-v.y).pow(2)+(z-v.z).pow(2))
private fun Part.anchor(fraction: Float): Vertex {
    val d = rotation.apply(0f,height*fraction,0f)
    return Vertex(x+d.x,y+d.y,z+d.z)
}

// A short planar, rigid-body estimate. Envelope areas approximate frontal drag.
// No wind, lift, spin, ground contact, shadowing or joint motion.
internal class ThrowEstimate(parts: List<Part>) {
    private val boxes = parts.map { it.envelope() }
    private val area = boxes.sumOf { (it.height*it.depth).toDouble() }.toFloat()
    private val px = boxes.sumOf { (it.x*it.height*it.depth).toDouble() }.toFloat()/area
    private val py = boxes.sumOf { (it.y*it.height*it.depth).toDouble() }.toFloat()/area
    private val metre = MM/1000f
    private val drag = .5f*1.225f*area*metre*metre // Cd = 1

    fun pitch(scene: Project): Float {
        val c = scene.centre()
        val mass = scene.total/1000f
        val inertia = boxes.indices.sumOf { i ->
            val b = boxes[i]
            val radius2 = (b.width*b.width+b.height*b.height)/12+(b.x-c.x).pow(2)+(b.y-c.y).pow(2)
            (scene.parts[i].grams/1000f*radius2*metre*metre).toDouble()
        }.toFloat()
        var vx = 8f
        var vy = 0f
        var angle = 0f
        var omega = 0f
        var peak = 0f
        val dt = .005f
        repeat(60) {
            val k = -drag*hypot(vx,vy)
            val fx = k*vx
            val fy = k*vy
            val dx = px-c.x
            val dy = py-c.y
            val torque = metre*((dx*cos(angle)-dy*sin(angle))*fy-(dx*sin(angle)+dy*cos(angle))*fx)
            omega += dt*torque/inertia
            angle += dt*omega
            peak = max(peak,abs(angle))
            vx += dt*fx/mass
            vy += dt*(fy/mass-9.81f)
        }
        return peak*180f/PI.toFloat()
    }
}

internal fun Project.optimise(action: WorkshopAction): Pair<Project,String> {
    if (parts.isEmpty()) return this to "Add a part first."
    val flight = action.value=="flight"
    val index = locate(action.target)
    if (!flight && index<0) return this to "Name one part, for example triangle 2."
    val estimate = if (flight) ThrowEstimate(parts) else null
    val sign = if (action.value=="bottom") -1f else 1f
    val goal = if (flight) null else parts[index].anchor(sign*.35f)
    fun score(scene: Project) = estimate?.pitch(scene) ?: (scene.centre().distance(requireNotNull(goal))*MM)
    val initial = score(this)
    val metric = if (flight) "estimated peak pitch" else "distance to the target"
    val units = if (flight) "degrees" else "millimetres"
    val note = if (flight) " Level release at 8 metres per second for 0.3 seconds. Drag estimate only. Gravity still pulls it down." else ""
    if (initial<.1f) return this to "Already within 0.1 $units.$note"
    val used = parts.sumOf { it.ballast.toDouble() }.toFloat()
    val budget = minOf((total-used)*(if (flight) .25f else 5f)-used,100000f-used,
        (maximumGrams ?: Float.MAX_VALUE)-total)
    if (budget<=0f) return this to "No virtual weight available within the mass limits.$note"
    var best = this
    var bestScore = initial
    // Sample the mass fraction rather than grams so small changes get sufficient resolution.
    val steps = if (flight) 16 else 64
    for (round in 0..2) {
        val base = best
        val mass = base.total
        val remaining = (budget-(mass-total)) * if (parts.size>1 && round<2) .5f else 1f
        if (remaining<=0f || bestScore<.1f) break
        for (i in parts.indices) {
            if (!flight && round==0 && i!=index) continue
            val part = base.parts[i]
            for (position in if (flight || round>0) listOf(-.48f,0f,.48f) else listOf(sign*.48f)) {
                val oldY = part.ballastY ?: when {
                    part.carving!=null -> 0f
                    part.shape=="Triangle" -> -1f/6
                    part.shape in listOf("Pyramid","Cone") -> -.25f
                    else -> 0f
                }
                for (step in 1..steps) {
                    val fraction = remaining/(mass+remaining)*step/steps
                    val extra = min(remaining,mass*fraction/(1-fraction))
                    val load = part.ballast+extra
                    val y = (part.ballast*oldY+extra*position)/load
                    val candidate = base.copy(selected=i).change { it.copy(ballast=load,ballastY=y) }
                    if (candidate.total>(maximumGrams ?: Float.MAX_VALUE)) continue
                    val result = score(candidate)
                    if (result.isFinite() && result<bestScore) {
                        bestScore=result
                        best=candidate
                    }
                }
            }
        }
        if (best === base && round>0) break
    }
    if (initial-bestScore<.05f) return this to "No meaningful improvement in $metric within the limits. Nothing changed.$note"
    val changes = parts.indices.filter { best.parts[it].ballast>parts[it].ballast }.joinToString(", ") {
        val part = best.parts[it]
        val position = when {
            (part.ballastY ?: 0f) > .05f -> "upper"
            (part.ballastY ?: 0f) < -.05f -> "lower"
            else -> "central"
        }
        "${(part.ballast-parts[it].ballast).fmt()} g on ${part.name} ($position load)"
    }
    val status = if (flight || bestScore<=1f) "" else " Partial improvement only."
    return best to "Added virtual weight of $changes. The $metric fell from ${initial.fmt()} to ${bestScore.fmt()} $units.$status$note"
}
