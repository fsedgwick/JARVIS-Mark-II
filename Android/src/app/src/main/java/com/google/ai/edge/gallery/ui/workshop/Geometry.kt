package com.google.ai.edge.gallery.ui.workshop

import kotlin.math.*

@kotlinx.serialization.Serializable
internal data class Vertex(val x: Float, val y: Float, val z: Float)
internal data class Face(val index: Int, val vertices: List<Vertex>, val shade: Float, val tint: String? = null) {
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

// Unit rim samples are identical across all pieces, camera poses and simulation frames.
private fun rimSamples(n:Int)=List(n) { j ->
    val angle=(2*PI*j/n + if(n==4) PI/4 else 0.0).toFloat()
    Vertex(sin(angle),0f,cos(angle))
}
private val squareRim=rimSamples(4)
private val hardwareRim=rimSamples(12)
private val roundRim=rimSamples(20)

// Orthographic camera. Project the same polygons for drawing and touch picking.
internal fun Project.faces(seconds: Float? = null, cached: Map<Int,List<Face>> = emptyMap(), meshes: Map<Int,List<Part>> = emptyMap(), allSides:Boolean=false): List<Face> {
    val ax = Math.toRadians(pitch.toDouble()).toFloat()
    val ay = Math.toRadians(yaw.toDouble()).toFloat()
    val cy = cos(ay); val sy = sin(ay); val cx = cos(ax); val sx = sin(ax)
    val faces = mutableListOf<Face>()
    parts.forEachIndexed { index, part ->
        cached[index]?.let {
            faces.addAll(it)
            return@forEachIndexed
        }
        val rotation = part.rotation
        val transforms = if (seconds==null) emptyList() else transforms(part.name,seconds)
        val moving=if (part.carving!=null) part.movingPieces() else emptySet()
        fun render(piece: Part, cut: Boolean = true, walls: Boolean = false) {
            val localRotation = if (piece===part) rotation else piece.rotation
            fun localPoint(x: Float, y: Float, z: Float): Vertex {
                val local = localRotation.apply(x*piece.width/2,y*piece.height/2,z*piece.depth/2)
                return if (piece===part) Vertex(x/2,y/2,z/2) else Vertex(local.x+piece.x,local.y+piece.y,local.z+piece.z)
            }
            fun project(v: Vertex): Vertex {
                val rotated = rotation.apply(v.x*part.width,v.y*part.height,v.z*part.depth)
                val (px,py,pz) = transforms.fold(Vertex(rotated.x+part.x,rotated.y+part.y,rotated.z+part.z)) { v, transform -> transform(v) }
                val rz = pz * cy - px * sy
                return Vertex(px * cy + pz * sy, rz * sx - py * cx, py * sx + rz * cx)
            }
            val cutters=if (cut && !walls) part.carving?.cutters else null
            fun point(x: Float,y: Float,z: Float): Vertex {
                val v=localPoint(x,y,z)
                return if (cutters==null) project(v) else v
            }
            fun quad(va: Vertex, vb: Vertex, vc: Vertex, vd: Vertex) {
                val raw=listOf(va,vb,vc,vd)
                val original=if (cutters==null) raw else raw.map(::project)
                val (a,b,c,d)=original
                val ux = b.x-a.x; val uy = b.y-a.y; val uz = b.z-a.z
                val vx = d.x-a.x; val vy = d.y-a.y; val vz = d.z-a.z
                val nx = uy*vz-uz*vy; val ny = uz*vx-ux*vz; val nz = ux*vy-uy*vx
                if (!allSides && nz >= 0f) return
                val light = (nx*.45f + ny*.7f - nz*.55f) / sqrt(nx*nx + ny*ny + nz*nz)
                val shade=(.48f + light*.5f).coerceIn(.28f,1f)
                if (cutters==null) faces += Face(index,original,shade,piece.colour)
                else cutters.surface(raw) { faces += Face(index,it.map(::project),shade,piece.colour) }
            }
            val carving=piece.carving
            if (walls && carving!=null) {
                fun mapped(v: Vertex)=point(v.x,v.y,v.z)
                for ((a,b,c,d) in carving.solid.faces) quad(mapped(a),mapped(b),mapped(c),mapped(d))
                return
            }
            if (piece.shape == "Triangle") {
                fun rim(z: Float) = listOf(point(-1f,-1f,z), point(1f,-1f,z), point(0f,1f,z))
                val front = rim(1f)
                val back = rim(-1f)
                quad(front[0],front[1],front[2],front[2])
                quad(back[1],back[0],back[2],back[2])
                for (j in 0..2) {
                    val k = (j+1)%3
                    quad(back[j],back[k],front[k],front[j])
                }
                return
            }
            val cube = piece.shape == "Cube" || piece.shape == "Pyramid"
            val taper = piece.shape == "Cone" || piece.shape == "Pyramid"
            val hollow = piece.shape == "Ring"
            val sphere = piece.shape == "Sphere"
            val segments = if (cube) 4 else if (piece===part) 20 else 12
            val rings = if (sphere) 12 else 1
            fun ring(i: Int, ratio: Float = 1f): List<Vertex> {
                val angle = PI.toFloat() * (i.toFloat()/rings - .5f)
                val r = if (sphere) cos(angle).coerceAtLeast(.001f) else if (cube) sqrt(2f) else 1f
                val rim = when(segments) { 4 -> squareRim; 12 -> hardwareRim; else -> roundRim }
                val radius = if (taper && i == rings) 0f else r*ratio
                val y=sin(angle)
                return List(segments) { j ->
                    point(rim[j].x*radius,y,rim[j].z*radius)
                }
            }
            val baseRing = ring(0)
            var bottom = baseRing
            for (i in 1..rings) {
                val top = ring(i)
                for (j in bottom.indices) {
                    val k = (j+1)%segments
                    quad(bottom[j], bottom[k], top[k], top[j])
                }
                bottom = top
            }
            if (hollow) {
                val lower = ring(0,.6f)
                val upper = ring(1,.6f)
                val outer = baseRing
                for (j in lower.indices) {
                    val k = (j+1)%segments
                    quad(lower[k],lower[j],upper[j],upper[k])
                    quad(upper[j],bottom[j],bottom[k],upper[k])
                    quad(lower[k],outer[k],outer[j],lower[j])
                }
            } else if (!sphere) {
                for (sign in listOf(-1,1)) {
                    if (taper && sign == 1) continue
                    val rim = if (sign == 1) bottom else baseRing.asReversed()
                    val centre = point(0f,sign.toFloat(),0f)
                    if (cube) quad(rim[0], rim[1], rim[2], rim[3])
                    else for (j in rim.indices) {
                        val k = (j+1)%segments
                        quad(centre, rim[j], rim[j], rim[k])
                    }
                }
            }
        }
        if (part.shape in hardwareSizes) {
            val drive = links.firstOrNull { it.child==part.name && it.kind=="motor" }
            val phase = if (seconds!=null && drive!=null) seconds*drive.speed/100f else null
            (meshes[index] ?: part.mesh(phase)).forEachIndexed { i,piece -> render(piece,cut=i !in moving) }
        } else render(part)
        if(part.kit=="Powered#demo") part.demoTrim().forEach { render(it,cut=false) }
        if (part.carving!=null) render(part,walls=true)
    }
    return faces.sortedBy { it.depth }
}

// Camera and rest pose are immutable for the duration of each preview.
internal fun Project.stationaryFaces(): Map<Int,List<Face>> {
    val armRoles=arm().map { it.name }.toSet()
    val fixed=parts.indices.filter { i ->
        parts[i].role() !in armRoles &&
            chain(parts[i].name).none { it.kind!="fixed" }
    }.toSet()
    if (fixed.isEmpty()) return emptyMap()
    return faces().filter { it.index in fixed }.groupBy { it.index }
}

// Keep only the last frame. Selection and zoom are applied after projection.
internal class EditFaces {
    private var meshes = emptyMap<Int,List<Part>>()
    private var previous: Project? = null
    private var groups = emptyMap<Int,List<Face>>()
    private var result = emptyList<Face>()

    fun render(scene:Project): List<Face> {
        val old=previous
        val reuse=if(old!=null && old.pitch==scene.pitch && old.yaw==scene.yaw) {
            if(old.parts==scene.parts) return result
            groups.filterKeys { old.parts[it]==scene.parts.getOrNull(it) }
        } else emptyMap()
        // Hardware geometry is local to the part and survives camera-only changes.
        if(old?.parts!=scene.parts) {
            val last=meshes
            meshes=buildMap {
                scene.parts.forEachIndexed { i,part ->
                    if(part.shape in hardwareSizes) {
                        val existing=last[i]?.takeIf { old?.parts?.getOrNull(i)==part }
                        put(i,existing ?: part.mesh(null))
                    }
                }
            }
        }
        result=scene.faces(cached=reuse,meshes=meshes)
        groups=result.groupBy { it.index }
        previous=scene
        return result
    }
}

// Inspection coordinates never go into the project, undo history or simulation.
internal fun Project.exploded(): Project {
    if(parts.size<2) return this
    // Lay out the components in camera space so even coaxial parts separate.
    val columns=ceil(sqrt(parts.size.toFloat())).toInt()
    val rows=(parts.size+columns-1)/columns
    val cell=parts.maxOf { sqrt(it.width*it.width+it.height*it.height+it.depth*it.depth) }*1.14f
    val a=yaw*PI.toFloat()/180
    val b=pitch*PI.toFloat()/180
    val ordered=parts.mapIndexed { i,p -> i to BenchView(yaw,pitch).center(p) }
        .sortedBy { it.second.y }.chunked(columns).flatMap { row -> row.sortedBy { it.second.x } }
    val positions=ordered.mapIndexed { i,item -> item.first to i }.toMap()
    return copy(parts=parts.mapIndexed { i,part ->
        val slot=positions.getValue(i)
        val dx=(slot%columns-(columns-1)/2f)*cell
        val dy=(slot/columns-(rows-1)/2f)*cell
        part.copy(x=dx*cos(a)-dy*sin(b)*sin(a),y=-dy*cos(b),z=dx*sin(a)+dy*sin(b)*cos(a))
    },zoom=4.6f/(columns*cell))
}

internal fun Project.cameraView(label:String): Project {
    val (yaw,pitch)=when(label) {
        "front" -> 0f to 0f
        "top" -> 0f to 90f
        "side" -> 90f to 0f
        else -> -30f to 22f
    }
    return copy(yaw=yaw,pitch=pitch,zoom=1f).fitAdditions()
}

// Used by a single worker coroutine per preview. Keep simulation time independent of draw rate.
internal class PreviewFrame(val seconds:Float,val faces:List<Face>,val collision:String?)

internal fun previewDue(previous:Float,next:Float,speaking:Boolean):Boolean =
    !speaking || previous<0f || next-previous>=.032f

internal class PreviewRenderer(private val scene:Project) {
    private val fixed=scene.stationaryFaces()
    private val freeArm=scene.hasFreeArm()
    private var contacts=scene.contacts(0f)
    private var checked=0f

    fun frame(seconds:Float):PreviewFrame {
        if(seconds-checked>=.05f) {
            val current=scene.contacts(seconds)
            val collision=(current-contacts).firstOrNull()
            contacts=current
            checked=seconds
            if(collision!=null) return PreviewFrame(seconds,emptyList(),collision)
        }
        val pose=if(freeArm) scene.previewArms(seconds) else scene
        return PreviewFrame(seconds,pose.faces(seconds,fixed),null)
    }
}
