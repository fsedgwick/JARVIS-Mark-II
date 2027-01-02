package com.google.ai.edge.gallery.ui.home

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

enum class Page { HOME, CHAT, WORKSHOP, MEASURE, SCALE, AR, DETAILS }
internal data class AppTile(val page:Page,val label:String,val hint:String)
internal val launcherApps=listOf(
    AppTile(Page.CHAT,"Chatbot","Voice & memory"),
    AppTile(Page.WORKSHOP,"Workshop","3D design & simulation"),
    AppTile(Page.MEASURE,"Online Measuring Tool","Workshop dimensions"),
    AppTile(Page.SCALE,"Scale","Virtual weight"),
    AppTile(Page.AR,"Augmented Reality","Project testing")
)

internal fun Page.parentPage()=when(this) {
    Page.DETAILS -> Page.CHAT
    else -> Page.HOME
}

// The launcher shares the live session so going Home does not dispose the wake service.
internal class LauncherSession(
    val page:Page,
    val open:(Page)->Unit,
    val home:@Composable ()->Unit
)
internal val LocalLauncher=staticCompositionLocalOf<LauncherSession?> { null }

@Composable
internal fun AppGrid(open:(Page)->Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns=2
        Column(verticalArrangement=Arrangement.spacedBy(16.dp)) {
            for(row in launcherApps.chunked(columns)) {
                Row(horizontalArrangement=Arrangement.spacedBy(16.dp)) {
                    for(app in row) AppIcon(app,Modifier.weight(1f)) { open(app.page) }
                    repeat(columns-row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun AppIcon(app:AppTile,modifier:Modifier,onClick:()->Unit) {
    val chat=app.page==Page.CHAT
    val tint=if(chat) Color(0xff63edff) else Color(0xff93baff)
    val shape=RoundedCornerShape(26.dp)
    Column(modifier.background(Brush.verticalGradient(listOf(tint.copy(.14f),Color(0xff081727))),shape)
        .border(1.dp,tint.copy(.4f),shape).clickable(onClick=onClick).padding(horizontal=8.dp,vertical=18.dp),
        horizontalAlignment=Alignment.CenterHorizontally) {
        Canvas(Modifier.size(96.dp)) {
            val r=size.minDimension*.39f
            val line=Stroke(2.dp.toPx())
            drawCircle(Brush.radialGradient(listOf(tint.copy(.22f),Color.Transparent)),size.minDimension*.5f)
            if(app.page==Page.AR) {
                val ring=List(6) { i ->
                    val angle=i*Math.PI/3
                    center+Offset(r*kotlin.math.sin(angle).toFloat(),-r*kotlin.math.cos(angle).toFloat())
                }
                ring.forEachIndexed { i,p ->
                    drawLine(tint,p,ring[(i+1)%6],line.width)
                    if(i%2==1) drawLine(tint,center,p,line.width)
                }
            } else if(app.page==Page.SCALE) {
                drawRoundRect(tint,center-Offset(r,r),androidx.compose.ui.geometry.Size(r*2,r*2),
                    androidx.compose.ui.geometry.CornerRadius(r*.35f),style=line)
                drawArc(tint,210f,120f,false,center-Offset(.76f*r,.76f*r),
                    androidx.compose.ui.geometry.Size(1.52f*r,1.52f*r),style=line)
                drawLine(tint,center,center+Offset(.28f*r,-.54f*r),line.width)
                drawCircle(tint,4.dp.toPx())
                drawLine(tint,center+Offset(-.4f*r,.54f*r),center+Offset(.4f*r,.54f*r),line.width)
            } else if(app.page==Page.MEASURE) {
                val start=center-Offset(r,r*.42f)
                drawRect(tint,start,androidx.compose.ui.geometry.Size(2*r,.84f*r),style=line)
                for(i in 1..9) {
                    val tick=start+Offset(i*r/5,0f)
                    drawLine(tint,tick,tick+Offset(0f,if(i%2==1) r*.26f else r*.48f),line.width)
                }
            } else if(chat) {
                drawCircle(tint.copy(.35f),r,style=line)
                drawCircle(tint,r*.78f,style=line)
                for(i in -3..3) {
                    val x=center.x+i*r*.16f
                    val dy=r*listOf(.22f,.36f,.15f,.48f,.28f,.18f,.11f)[i+3]
                    drawLine(tint,Offset(x,center.y-dy),Offset(x,center.y+dy),3.dp.toPx(),StrokeCap.Round)
                }
            } else {
                val points=List(6) {
                    val angle=Math.PI*it/3
                    center+Offset(kotlin.math.sin(angle).toFloat(),kotlin.math.cos(angle).toFloat())*r
                }
                for(i in points.indices) {
                    drawLine(tint,points[i],points[(i+1)%6],line.width)
                    drawLine(if(i%2==0) tint else tint.copy(.24f),center,points[i],line.width)
                    drawCircle(tint,3.dp.toPx(),points[i])
                }
                drawCircle(tint,4.dp.toPx())
            }
        }
        Spacer(Modifier.height(16.dp))
        Text(app.label,fontWeight=FontWeight.SemiBold,fontSize=18.sp,color=Color.White,minLines=2,maxLines=2,textAlign=androidx.compose.ui.text.style.TextAlign.Center)
        Text(app.hint,color=tint,fontSize=13.sp,minLines=2,maxLines=2,textAlign=androidx.compose.ui.text.style.TextAlign.Center)
    }
}
