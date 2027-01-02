package com.google.ai.edge.gallery.ui.workshop

import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.unit.dp
import kotlin.math.*

internal fun DrawScope.labFloor(camera:Boolean) {
    if(camera) {
        drawRect(Color(0xff001125).copy(.23f))
        return
    }
    drawRect(Brush.radialGradient(listOf(Color(0xff0b3e59),Color(0xff03172a),Color(0xff010711)),
        center,size.maxDimension*.64f))
    val horizon=size.height*.59f
    val grid=accent.copy(.14f)
    for(i in -24..24) {
        val dx=size.width*i/14
        drawLine(grid,Offset(center.x+dx*.14f,horizon),Offset(center.x+dx,size.height))
    }
    for(i in 0..16) {
        val y=horizon+(size.height-horizon)*(i/16f).pow(2)
        drawLine(grid,Offset(0f,y),Offset(size.width,y))
    }
    drawRect(Brush.verticalGradient(listOf(Color.Transparent,Color(0xff062338),Color.Transparent),
        horizon-30.dp.toPx(),horizon+32.dp.toPx()))
}

internal fun DrawScope.emitter(at:Offset,r:Float) {
    val glow=Brush.radialGradient(listOf(accent.copy(.42f),accent.copy(.12f),Color.Transparent),at,r*1.45f)
    scale(1f,.24f,at) { drawCircle(glow,r*1.45f,at) }
    fun point(a:Float,s:Float)=at+Offset(cos(a)*r*s,sin(a)*r*.21f*s)
    for(i in 0 until 96) {
        val a=i*PI.toFloat()/48
        drawLine(accent.copy(if(i%4==0) .9f else .4f),point(a,.94f),point(a,if(i%4==0) 1.01f else .97f),1.dp.toPx())
    }
    for(k in listOf(.52f,.62f,.9f,1.05f)) {
        val half=Offset(r*k,r*.21f*k)
        drawOval(accent.copy(if(k==.9f) .86f else .36f),at-half,Size(half.x*2,half.y*2),style=Stroke(1.dp.toPx()))
        if(k==.62f) for(i in 0..3)
            drawArc(accent,i*90f+10,48f,false,at-half,Size(half.x*2,half.y*2),style=Stroke(2.dp.toPx()))
    }
}

internal fun Project.spread(fraction:Float):Project {
    if(fraction<=0f) return this
    val end=exploded()
    if(fraction>=1f) return end
    return copy(parts=parts.mapIndexed { i,p ->
        val q=end.parts[i]
        p.copy(x=p.x+(q.x-p.x)*fraction,y=p.y+(q.y-p.y)*fraction,z=p.z+(q.z-p.z)*fraction)
    })
}
