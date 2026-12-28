package com.google.ai.edge.gallery.ui.workshop

import androidx.compose.ui.geometry.Offset
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

internal class BenchView(private val yaw: Float, private val pitch: Float) {
    private val a = Math.toRadians(yaw.toDouble()).toFloat()
    private val b = Math.toRadians(pitch.toDouble()).toFloat()

    fun project(x: Float, y: Float, z: Float) = Offset(
        x*cos(a) + z*sin(a),
        (z*cos(a) - x*sin(a))*sin(b) - y*cos(b)
    )

    fun center(part: Part) = project(part.x,part.y,part.z)

    fun move(part: Part, delta: Offset) = part.drag(delta.x,delta.y,yaw,pitch)
}

internal data class SnapResult(
    val part: Part,
    val alignedX: Boolean = false,
    val alignedY: Boolean = false,
    val dock: String? = null
)

// Capture stationary targets once per gesture. Distances are in projected scene units.
internal class SnapTargets(scene: Project, private val tolerance: Float) {
    private val view = BenchView(scene.yaw,scene.pitch)
    private val centers = mutableListOf(Offset.Zero)
    private val placements = mutableListOf<Triple<Offset,Part,String>>()

    init {
        val moving = requireNotNull(scene.current)
        scene.parts.forEachIndexed { index, other ->
            if (index == scene.selected || scene.chain(other.name).any { it.parent == moving.name })
                return@forEachIndexed
            val origin = view.center(other)
            centers.add(origin)
            for (side in listOf("left","right","top","bottom")) {
                val target = scene.place(index,side)?.current ?: continue
                val point = view.center(target)
                // Avoid ambiguous drops when an axis points almost straight at the camera.
                if ((origin-point).getDistance() > tolerance*1.5f)
                    placements.add(Triple(point,target,"$side of ${other.name}"))
            }
        }
    }

    fun align(raw: Part): SnapResult {
        val point = view.center(raw)
        val dock = placements.minByOrNull { (it.first-point).getDistanceSquared() }
        if (dock != null && (dock.first-point).getDistance() <= tolerance) {
            return SnapResult(dock.second, dock=dock.third)
        }
        val dx = centers.minBy { abs(it.x-point.x) }.x - point.x
        val dy = centers.minBy { abs(it.y-point.y) }.y - point.y
        val x = abs(dx) <= tolerance
        val y = abs(dy) <= tolerance
        if (!x && !y) return SnapResult(raw)
        val moved = view.move(raw, Offset(if (x) dx else 0f, if (y) dy else 0f))
        val actual = view.center(moved)
        return SnapResult(moved, x && abs(actual.x-point.x-dx)<.0001f,
            y && abs(actual.y-point.y-dy)<.0001f)
    }
}
