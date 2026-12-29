package com.google.ai.edge.gallery.ui.workshop

// Original faces stay planar and keep their original shading. Subdivide only where
// the cutter crosses a polygon, in part-local coordinates (bounds -0.5 .. 0.5).
internal class Cutter(private val cut: Cut) {
    private val points = listOf(Vertex(cut.x,cut.y,cut.z))+cut.path
    private val low = Vertex(points.minOf { it.x }-cut.rx,points.minOf { it.y }-cut.ry,points.minOf { it.z }-cut.rz)
    private val high = Vertex(points.maxOf { it.x }+cut.rx,points.maxOf { it.y }+cut.ry,points.maxOf { it.z }+cut.rz)

    fun outside(v: List<Vertex>) =
        (cut.through!=0 && (v.all { it.x<low.x } || v.all { it.x>high.x })) ||
        (cut.through!=1 && (v.all { it.y<low.y } || v.all { it.y>high.y })) ||
        (cut.through!=2 && (v.all { it.z<low.z } || v.all { it.z>high.z }))

    fun removes(v: Vertex) = cut.removes(v.x,v.y,v.z)
}

private fun mid(a: Vertex,b: Vertex) = Vertex((a.x+b.x)/2,(a.y+b.y)/2,(a.z+b.z)/2)
private fun length2(a: Vertex,b: Vertex): Float {
    val x=a.x-b.x
    val y=a.y-b.y
    val z=a.z-b.z
    return x*x+y*y+z*z
}

internal fun List<Cutter>.surface(vertices: List<Vertex>, draw: (List<Vertex>)->Unit) {
    if (all { it.outside(vertices) }) return draw(vertices)
    fun triangle(a: Vertex,b: Vertex,c: Vertex) {
        val v=listOf(a,b,c)
        val outside=all { it.outside(v) }
        if (!outside) {
            val ab=length2(a,b)
            val bc=length2(b,c)
            val ca=length2(c,a)
            val size=maxOf(ab,bc,ca)
            val centre=Vertex((a.x+b.x+c.x)/3,(a.y+b.y+c.y)/3,(a.z+b.z+c.z)/3)
            if (size<=.0005f) {
                if (any { it.removes(centre) }) return
            } else {
                if (any { it.removes(centre) && v.all(it::removes) }) return
                fun split(x: Vertex,y: Vertex,z: Vertex) {
                    val m=mid(x,y)
                    triangle(x,m,z)
                    triangle(m,y,z)
                }
                when (size) {
                    ab -> split(a,b,c)
                    bc -> split(b,c,a)
                    else -> split(c,a,b)
                }
                return
            }
        }
        draw(listOf(a,b,c,c))
    }
    val (a,b,c,d)=vertices
    if (a!=b && b!=c && a!=c) triangle(a,b,c)
    if (a!=c && c!=d && a!=d) triangle(a,c,d)
}
