package com.google.ai.edge.gallery.ui.workshop

import androidx.compose.runtime.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.conflate
import kotlin.math.*

internal data class LabPixels(val width:Int,val height:Int,val pixels:IntArray,val ids:ByteArray)

// The stage supplies either orthographic scene coordinates or projected AR pixels.
// Resolve visibility per pixel, including intersections and hollow components.
internal class RasterScratch {
    var depth=FloatArray(0)
    var colours=IntArray(0)
}

internal fun ScaleFrame.raster(model:Project,size:IntSize,picked:Int,scratch:RasterScratch=RasterScratch(),hologram:Boolean=false):LabPixels {
    val ratio=min(1f,900f/max(size.width,size.height).coerceAtLeast(1))
    val w=max(1,(size.width*ratio).roundToInt())
    val h=max(1,(size.height*ratio).roundToInt())
    if(scratch.depth.size!=w*h) {
        scratch.depth=FloatArray(w*h)
        scratch.colours=IntArray(w*h)
    }
    val depth=scratch.depth
    depth.fill(Float.NEGATIVE_INFINITY)
    scratch.colours.fill(0)
    val out=LabPixels(w,h,scratch.colours,ByteArray(w*h) { -1 })
    val s=scale*ratio
    val ox=origin.x*ratio
    val oy=origin.y*ratio
    val low=FloatArray(model.parts.size) { Float.POSITIVE_INFINITY }
    val high=FloatArray(model.parts.size) { Float.NEGATIVE_INFINITY }
    for(face in faces) if(face.index in low.indices) {
        for(v in face.vertices) {
            low[face.index]=min(low[face.index],oy+v.y*s)
            high[face.index]=max(high[face.index],oy+v.y*s)
        }
    }
    for(face in faces) {
        val part=model.parts.getOrNull(face.index) ?: continue
        val tint=face.tint ?: part.colour
        val rgb=(colours[tint] ?: 0xffbcc7d3).toInt()
        val metal=tint in listOf("silver","gold","bronze") ||
            part.material in listOf("Steel","Aluminium","Titanium","Brass","Copper")
        val vs=face.vertices
        val a=vs.first()
        val ax=ox+a.x*s
        val ay=oy+a.y*s
        for(i in 1 until vs.lastIndex) {
            val b=vs[i]; val c=vs[i+1]
            val bx=ox+b.x*s; val by=oy+b.y*s
            val cx=ox+c.x*s; val cy=oy+c.y*s
            val area=(bx-ax)*(cy-ay)-(cx-ax)*(by-ay)
            if(abs(area)<.001f || !area.isFinite()) continue
            val l=max(0,minOf(ax,bx,cx).toInt())
            val r=min(w-1,maxOf(ax,bx,cx).toInt())
            val t=max(0,minOf(ay,by,cy).toInt())
            val bottom=min(h-1,maxOf(ay,by,cy).toInt())
            if(l>r || t>bottom) continue
            val light=face.shade.coerceIn(.12f,1f)
            val gain=.26f+.85f*light
            val spec=(if(metal) 96 else 28)*light.pow(7)
            fun channel(shift:Int)=(((rgb ushr shift) and 255)*gain+spec).toInt().coerceIn(0,255)
            val red=channel(16)
            val green=channel(8)
            val blue=channel(0)
            val span=max(1f,high[face.index]-low[face.index])
            val du=(cy-ay)/area
            val dv=(ay-by)/area
            for(y in t..bottom) {
                val fraction=(y-low[face.index])/span
                val band=if(metal) (.74f+.26f*(1-fraction)+.34f*(1-abs(fraction-.26f)*7).coerceAtLeast(0f)
                    +.18f*(1-abs(fraction-.83f)*12).coerceAtLeast(0f)) else 1f
                val colour=(255 shl 24) or (min(255,(red*band).toInt()) shl 16) or
                    (min(255,(green*band).toInt()) shl 8) or min(255,(blue*band).toInt())
                var u=(l+.5f-ax)*du-(y+.5f-ay)*(cx-ax)/area
                var v=(l+.5f-ax)*dv+(y+.5f-ay)*(bx-ax)/area
                var k=y*w+l
                for(x in l..r) {
                    if(u>=-.0001f && v>=-.0001f && u+v<=1.0001f) {
                        val z=a.z+u*(b.z-a.z)+v*(c.z-a.z)
                        if(z>depth[k]) {
                            depth[k]=z
                            out.pixels[k]=colour
                            out.ids[k]=face.index.toByte()
                        }
                    }
                    k++; u+=du; v+=dv
                }
            }
        }
    }
    if(picked>=0 || hologram) for(y in 1 until h-1) for(x in 1 until w-1) {
        val k=y*w+x
        val id=out.ids[k].toInt()
        val edge=out.ids[k]!=out.ids[k-1] || out.ids[k]!=out.ids[k+1] ||
            out.ids[k]!=out.ids[k-w] || out.ids[k]!=out.ids[k+w]
        if(id>=0 && id==picked && edge) out.pixels[k]=0xffffe08a.toInt()
        else if(hologram) {
            if(id<0) {
                if(edge) out.pixels[k]=0x8225dbff.toInt()
                continue
            }
            // Keep real depth edges, even between two faces of the same component.
            val rim=edge || abs(depth[k]-depth[k-1])>.06f || abs(depth[k]-depth[k-w])>.06f
            val value=(out.pixels[k] ushr 8) and 255
            val glow=if(y%4==0) 32 else 0
            out.pixels[k]=if(rim) 0xffa5ffff.toInt() else
                (0xbe shl 24) or (value/6 shl 16) or (min(255,66+value*2/3+glow) shl 8) or min(255,145+value/2+glow)
        }
    }
    return out
}

private class SurfaceInput(val frame:ScaleFrame?,val model:Project,val size:IntSize,val picked:Int,val hologram:Boolean)
internal class SurfaceImage(val bitmap:ImageBitmap,val ids:ByteArray,val size:IntSize) {
    fun hit(p:Offset):Int? {
        val x=(p.x*bitmap.width/size.width).toInt()
        val y=(p.y*bitmap.height/size.height).toInt()
        if(x !in 0 until bitmap.width || y !in 0 until bitmap.height) return null
        return ids[y*bitmap.width+x].toInt().takeIf { it>=0 }
    }
}

@Composable
internal fun rememberSurface(frame:ScaleFrame?,model:Project,size:IntSize,picked:Int,hologram:Boolean):SurfaceImage? {
    var image by remember { mutableStateOf<SurfaceImage?>(null) }
    val input by rememberUpdatedState(remember(frame,model,size,picked,hologram) { SurfaceInput(frame,model,size,picked,hologram) })
    LaunchedEffect(Unit) {
        val scratch=RasterScratch()
        snapshotFlow { input }.conflate().collect { request ->
            val f=request.frame
            image=if(f==null || request.size.width<=0 || request.size.height<=0) null
            else withContext(Dispatchers.Default) {
                val data=f.raster(request.model,request.size,request.picked,scratch,request.hologram)
                val bitmap=android.graphics.Bitmap.createBitmap(data.pixels,data.width,data.height,
                    android.graphics.Bitmap.Config.ARGB_8888)
                SurfaceImage(bitmap.asImageBitmap(),data.ids,request.size)
            }
        }
    }
    return if(frame==null) null else image
}

internal fun DrawScope.contactShadow(at:Offset,width:Float) {
    if(width<=0 || !width.isFinite()) return
    val brush=Brush.radialGradient(listOf(Color.Black.copy(.62f),Color.Black.copy(.28f),Color.Transparent),at,width)
    scale(1f,.22f,at) { drawCircle(brush,width,at) }
}

// Front three-quarter view with the footprint at the tap. This matrix is only a
// screen-space preview, never a source of measurements or tracking state.
internal fun previewMatrix(size:IntSize,tap:Offset,span:Float):FloatArray {
    val pixels=.45f*min(size.width,size.height)/span.coerceAtLeast(.1f)*1000/MM
    val sx=2*pixels/size.width.coerceAtLeast(1)
    val sy=2*pixels/size.height.coerceAtLeast(1)
    val angle=.33f
    return FloatArray(16).apply {
        this[0]=sx
        this[5]=sy*cos(angle)
        this[9]=-sy*sin(angle)
        this[12]=2*tap.x/size.width.coerceAtLeast(1)-1
        this[13]=1-2*tap.y/size.height.coerceAtLeast(1)
        this[15]=1f
    }
}
