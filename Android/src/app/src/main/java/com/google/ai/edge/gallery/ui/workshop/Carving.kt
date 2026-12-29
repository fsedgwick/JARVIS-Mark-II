package com.google.ai.edge.gallery.ui.workshop

import kotlinx.serialization.Serializable
import kotlin.math.*

// Positions and radii are relative to the original part bounds, so edits resize with it.
@Serializable
internal data class Cut(val x: Float,val y: Float,val z: Float,val rx: Float,val ry: Float,val rz: Float,val through: Int,
    val path: List<Vertex> = emptyList()) {
    fun removes(a: Float,b: Float,c: Float): Boolean {
        val dx=if (through==0) 0f else (a-x)/rx
        val dy=if (through==1) 0f else (b-y)/ry
        val dz=if (through==2) 0f else (c-z)/rz
        if (dx*dx+dy*dy+dz*dz<=1f) return true
        var ax=dx
        var ay=dy
        var az=dz
        for (point in path) {
            val bx=if (through==0) 0f else (a-point.x)/rx
            val by=if (through==1) 0f else (b-point.y)/ry
            val bz=if (through==2) 0f else (c-point.z)/rz
            val ux=ax-bx
            val uy=ay-by
            val uz=az-bz
            val t=((ux*ax+uy*ay+uz*az)/(ux*ux+uy*uy+uz*uz).coerceAtLeast(1e-12f)).coerceIn(0f,1f)
            val ex=ax-t*ux
            val ey=ay-t*uy
            val ez=az-t*uz
            if (ex*ex+ey*ey+ez*ez<=1f) return true
            ax=bx
            ay=by
            az=bz
        }
        return false
    }
}

internal val carveable = setOf("Cube","Cylinder","Ring","Sphere","Cone","Pyramid","Triangle")
private const val N=32
private fun coord(i: Int) = i.toFloat()/N-.5f

@Serializable
internal data class Carving(val shape: String,val cuts: List<Cut>) {
    val cutters by lazy { cuts.map(::Cutter) }
    val solid by lazy { Solid(shape,cuts) }
}

// Count each cell only once, including when two holes overlap. Merge adjacent exposed
// cells into rectangular faces so orbiting doesn't redraw the entire volume.
private class Volume(val piece: Part) {
    private val r=piece.rotation
    private val axes=listOf(r.apply(1f,0f,0f),r.apply(0f,1f,0f),r.apply(0f,0f,1f))
    fun contains(x: Float,y: Float,z: Float): Boolean {
        fun project(v: Vertex)=(x-piece.x)*v.x+(y-piece.y)*v.y+(z-piece.z)*v.z
        if (abs(project(axes[1]))>piece.height/2) return false
        val a=project(axes[0])/piece.width
        val b=project(axes[2])/piece.depth
        return when(piece.shape) {
            "Ring" -> a*a+b*b in .09f.. .25f
            "Cylinder" -> a*a+b*b<=.25f
            else -> abs(a)<=.5f && abs(b)<=.5f
        }
    }
}

internal fun Part.movingPieces(): Set<Int> {
    if (shape !in drives) return emptySet()
    val rest=mesh(0f)
    val moved=mesh(.21f)
    return rest.indices.filter { rest[it]!=moved[it] }.toSet()
}

internal class Solid(shape: String,cuts: List<Cut>) {
    val faces=mutableListOf<List<Vertex>>()
    val remaining: Float
    val centroid: Vertex

    init {
        val base=Part("",shape)
        val moving=base.movingPieces()
        val volumes=if(shape in hardwareSizes) base.mesh(null).filterIndexed { i,_ -> i !in moving }.map(::Volume) else emptyList()
        val cells=BooleanArray(N*N*N)
        val removed=BooleanArray(cells.size)
        var original=0
        var kept=0
        var sx=0f
        var sy=0f
        var sz=0f
        for (i in cells.indices) {
            val x=coord(i%N)+.5f/N
            val y=coord(i/N%N)+.5f/N
            val z=coord(i/N/N)+.5f/N
            val r=x*x+z*z
            val inside=when(shape) {
                "Cube" -> true
                "Sphere" -> r+y*y<=.25f
                "Cylinder" -> r<=.25f
                "Ring" -> r in .09f.. .25f
                "Cone" -> r<=(.5f-y)*(.5f-y)/4
                "Triangle" -> abs(x)<=(.5f-y)/2
                "Pyramid" -> max(abs(x),abs(z))<=(.5f-y)/2
                else -> volumes.any { it.contains(x,y,z) }
            }
            if (!inside) continue
            original++
            if (cuts.any { it.removes(x,y,z) }) { removed[i]=true; continue }
            cells[i]=true
            kept++
            sx+=x
            sy+=y
            sz+=z
        }
        remaining=kept.toFloat()/original.coerceAtLeast(1)
        val count=kept.coerceAtLeast(1)
        centroid=Vertex(sx/count,sy/count,sz/count)
        val stride=intArrayOf(1,N,N*N)
        val mask=IntArray(N*N)
        for (axis in 0..2) for (plane in 0..N) {
            val step=stride[axis]
            for (i in mask.indices) {
                val pos=plane*step+i%N*stride[(axis+1)%3]+i/N*stride[(axis+2)%3]
                val low=plane>0 && cells[pos-step]
                val high=plane<N && cells[pos]
                // Keep only cavity walls. Geometry renders the original exterior.
                mask[i]=when {
                    low && plane<N && removed[pos] -> 1
                    high && plane>0 && removed[pos-step] -> -1
                    else -> 0
                }
            }
            fun vertex(u: Int,v: Int): Vertex {
                val a=coord(plane)*2
                val b=coord(u)*2
                val c=coord(v)*2
                return when(axis) { 0 -> Vertex(a,b,c); 1 -> Vertex(c,a,b); else -> Vertex(b,c,a) }
            }
            for (i in mask.indices) {
                val sign=mask[i]
                if (sign==0) continue
                val x=i%N
                val y=i/N
                var end=x+1
                while (end<N && mask[y*N+end]==sign) end++
                var top=y+1
                while (top<N && (x until end).all { mask[top*N+it]==sign }) top++
                for (row in y until top) mask.fill(0,row*N+x,row*N+end)
                val quad=listOf(vertex(x,y),vertex(end,y),vertex(end,top),vertex(x,top))
                faces.add(if(sign>0) quad else quad.reversed())
            }
        }
    }
}

internal data class StrokeHit(val face: Face,val x: Float,val y: Float)

private fun Project.localHit(hit: StrokeHit): Vertex? {
    val (face,px,py)=hit
    val part=parts[face.index]
    // Recover the tapped point on the visible polygon and invert the orthographic camera.
    val (a,b,_,d)=face.vertices
    val det=(b.x-a.x)*(d.y-a.y)-(b.y-a.y)*(d.x-a.x)
    if (abs(det)<1e-8f) return null
    val u=((px-a.x)*(d.y-a.y)-(py-a.y)*(d.x-a.x))/det
    val v=((py-a.y)*(b.x-a.x)-(px-a.x)*(b.y-a.y))/det
    val pz=a.z+u*(b.z-a.z)+v*(d.z-a.z)
    val view=Rotation(-pitch,-yaw,0f)
    val world=view.apply(px,-py,pz)
    val r=part.rotation
    fun local(axis: Vertex)=(world.x-part.x)*axis.x+(world.y-part.y)*axis.y+(world.z-part.z)*axis.z
    val axes=listOf(r.apply(1f,0f,0f),r.apply(0f,1f,0f),r.apply(0f,0f,1f))
    return Vertex(local(axes[0])/part.width,local(axes[1])/part.height,local(axes[2])/part.depth)
}

internal fun Project.carve(face: Face, px: Float, py: Float, diameter: Float, through: Boolean,
                           trail: List<StrokeHit> = emptyList()): Pair<Project,String> {
    val part=parts[face.index]
    val previous=part.carving
    if ((previous?.cuts?.size ?: 0)>=32) return this to "32 cuts per part. Undo or clear cuts."
    val start=localHit(StrokeHit(face,px,py)) ?: return this to "Turn the part to face you."
    val path=trail.filter { it.face.index==face.index }.mapNotNull { localHit(it) }
    val view=Rotation(-pitch,-yaw,0f)
    val r=part.rotation
    val axes=listOf(r.apply(1f,0f,0f),r.apply(0f,1f,0f),r.apply(0f,0f,1f))
    val normal=view.apply(0f,0f,1f)
    val direction=axes.indices.maxBy { i ->
        val e=axes[i]
        abs(normal.x*e.x+normal.y*e.y+normal.z*e.z)
    }
    val radius=diameter/(2*MM)
    val cut=Cut(start.x,start.y,start.z,
        radius/part.width,radius/part.height,radius/part.depth,if(through) direction else -1,path)
    val next=Carving(part.shape,previous?.cuts.orEmpty()+cut)
    if (next.solid.remaining<=0f) return this to "That would remove the entire part."
    if (next.solid.remaining >= (previous?.solid?.remaining ?: 1f)) return this to "Try a larger diameter or another spot."
    val result=copy(selected=face.index).change { it.copy(carving=next) }
    return result to "Removed about ${(part.grams-result.current!!.grams).fmt()} g. Undo to restore."
}
