package com.google.ai.edge.gallery.ui.workshop

import kotlin.math.*

internal data class Vertex(val x: Float, val y: Float, val z: Float)
internal data class Face(val index: Int, val vertices: List<Vertex>, val shade: Float) {
    val depth = vertices.sumOf { it.z.toDouble() }
    fun contains(x: Float, y: Float): Boolean {
        var hit = false
        var a = vertices.last()
        for (b in vertices) {
            if ((a.y > y) != (b.y > y) && x < (b.x - a.x) * (y - a.y) / (b.y - a.y) + a.x) hit = !hit
            a = b
        }
        return hit
    }
}

// Orthographic camera. Project the same polygons for drawing and touch picking.
internal fun Project.faces(): List<Face> {
    val ax = Math.toRadians(pitch.toDouble()).toFloat()
    val ay = Math.toRadians(yaw.toDouble()).toFloat()
    val cy = cos(ay); val sy = sin(ay); val cx = cos(ax); val sx = sin(ax)
    val faces = mutableListOf<Face>()
    parts.forEachIndexed { index, part ->
        fun point(x: Float, y: Float, z: Float): Vertex {
            val px = x * part.width / 2 + part.x
            val py = y * part.height / 2 + part.y
            val pz = z * part.depth / 2 + part.z
            val rz = pz * cy - px * sy
            return Vertex(px * cy + pz * sy, rz * sx - py * cx, py * sx + rz * cx)
        }
        fun quad(a: Vertex, b: Vertex, c: Vertex, d: Vertex) {
            val ux = b.x-a.x; val uy = b.y-a.y; val uz = b.z-a.z
            val vx = d.x-a.x; val vy = d.y-a.y; val vz = d.z-a.z
            val nx = uy*vz-uz*vy; val ny = uz*vx-ux*vz; val nz = ux*vy-uy*vx
            if (nz >= 0f) return
            val light = (nx*.45f + ny*.7f - nz*.55f) / sqrt(nx*nx + ny*ny + nz*nz)
            faces += Face(index, listOf(a,b,c,d), (.48f + light*.5f).coerceIn(.28f,1f))
        }
        val cube = part.shape == "Cube"
        val sphere = part.shape == "Sphere"
        val segments = if (cube) 4 else 20
        val rings = if (sphere) 12 else 1
        fun ring(i: Int): List<Vertex> {
            val angle = PI.toFloat() * (i.toFloat()/rings - .5f)
            val r = if (sphere) cos(angle).coerceAtLeast(.001f) else if (cube) sqrt(2f) else 1f
            return List(segments) { j ->
                val theta = (2*PI*j / segments + if (cube) PI/4 else 0.0).toFloat()
                point(sin(theta)*r, sin(angle), cos(theta)*r)
            }
        }
        var bottom = ring(0)
        for (i in 1..rings) {
            val top = ring(i)
            for (j in bottom.indices) {
                val k = (j+1)%segments
                quad(bottom[j], bottom[k], top[k], top[j])
            }
            bottom = top
        }
        if (!sphere) {
            for (sign in listOf(-1,1)) {
                val rim = if (sign == 1) bottom else ring(0).reversed()
                val centre = point(0f,sign.toFloat(),0f)
                if (cube) quad(rim[0], rim[1], rim[2], rim[3])
                else for (j in rim.indices) {
                    val k = (j+1)%segments
                    quad(centre, rim[j], rim[j], rim[k])
                }
            }
        }
    }
    return faces.sortedBy { it.depth }
}
