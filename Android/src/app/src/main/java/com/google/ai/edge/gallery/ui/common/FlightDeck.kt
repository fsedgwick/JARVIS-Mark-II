package com.google.ai.edge.gallery.ui.common

import android.app.ActivityManager
import android.os.BatteryManager
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.math.*

private val ice=Color(0xff66efff)

@Composable
internal fun SystemStrip() {
    val context=LocalContext.current.applicationContext
    val readings by produceState("",context) {
        val battery=context.getSystemService(BatteryManager::class.java)
        val memory=context.getSystemService(ActivityManager::class.java)
        val info=ActivityManager.MemoryInfo()
        val clock=android.text.format.DateFormat.getTimeFormat(context)
        while(true) {
            memory?.getMemoryInfo(info)
            val charge=battery?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
            value=buildString {
                append(clock.format(java.util.Date()))
                if(charge!=null && charge in 0..100) append("   BAT $charge%")
                if(info.totalMem>0) append("   RAM ${info.availMem/1048576} MB FREE")
                append("   ANDROID ${android.os.Build.VERSION.RELEASE}")
            }
            delay(10000)
        }
    }
    Text(readings,color=ice,fontFamily=FontFamily.Monospace,fontSize=11.sp,
        modifier=Modifier.horizontalScroll(rememberScrollState()).padding(6.dp))
}

@Composable
internal fun Reactor(modifier:Modifier, level:Float=0f, speaking:Boolean=false, animate:Boolean=true, large:Boolean=false, blank:Boolean=false) {
    val rotation=if(animate) rememberInfiniteTransition(label="reactor").animateFloat(0f,360f,
        infiniteRepeatable(tween(if(speaking) 3600 else 16000,easing=LinearEasing)),label="orbit") else null
    val amplitude=animateFloatAsState(level.coerceIn(0f,1f),tween(90),label="signal")
    Box(modifier,contentAlignment=Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val angle=rotation?.value ?: 0f
            val signal=if(speaking) .55f+.4f*sin(angle*PI.toFloat()/45) else amplitude.value
            val r=size.minDimension*.49f
            val tint=if(speaking) Color(0xff99ffdf) else ice
            drawCircle(Brush.radialGradient(listOf(Color(0xff04101d),tint.copy(.14f+signal*.2f),Color.Transparent),center,r),r)
            repeat(60) {
                val a=it*PI/30
                val v=Offset(cos(a).toFloat(),sin(a).toFloat())
                drawLine(tint.copy(if(it%5==0) .95f else .42f),center+v*r*.94f,
                    center+v*r*(if(it%5==0) .83f else .9f),1.dp.toPx())
            }
            fun arc(f:Float,start:Float,length:Float,width:Float,alpha:Float) {
                val radius=r*f
                drawArc(tint.copy(alpha),start,length,false,center-Offset(radius,radius),
                    Size(radius*2,radius*2),style=Stroke(r*width))
            }
            repeat(3) { arc(.99f,angle+120*it,82f,.012f,.85f) }
            repeat(4) { arc(.74f,-angle*2+90*it,67f,.04f,.68f) }
            arc(.56f+signal*.09f,0f,360f,.014f,.95f)
        }
        if(!blank) Text(if(large) "J.A.R.V.I.S." else "J",fontFamily=FontFamily.Monospace,color=Color.White,fontSize=if(large) 20.sp else 10.sp)
    }
}

@Composable
internal fun VoiceDeck(level:Float,speaking:Boolean,live:String,last:String) {
    if(WindowInsets.ime.getBottom(androidx.compose.ui.platform.LocalDensity.current)>0) return
    val samples=remember { mutableStateListOf<Float>() }
    val latest by rememberUpdatedState(level)
    LaunchedEffect(Unit) {
        while(true) {
            val input=latest.coerceIn(0f,1f)
            if(input>0f || samples.size<48 || samples.any { it>0f }) {
                if(samples.size==48) samples.removeAt(0)
                samples.add(input)
            }
            delay(80)
        }
    }
    Row(Modifier.fillMaxWidth().background(Color(0xee051729),RoundedCornerShape(14.dp))
        .border(1.dp,ice.copy(.32f),RoundedCornerShape(14.dp)).padding(6.dp),
        verticalAlignment=Alignment.CenterVertically) {
        Reactor(Modifier.size(100.dp),level,speaking)
        Column(Modifier.weight(1f).padding(horizontal=8.dp)) {
            SystemStrip()
            Canvas(Modifier.fillMaxWidth().height(24.dp)) {
                val step=size.width/48
                samples.forEachIndexed { i,v ->
                    val x=size.width-step*(samples.size-i-.5f)
                    val dy=max(1f,center.y*v)
                    drawLine(ice.copy(.25f+.75f*i/48),Offset(x,center.y-dy),Offset(x,center.y+dy),step*.55f)
                }
            }
            Text(when { live.isNotBlank() -> "Live • $live"; last.isNotBlank() -> "Last heard • $last"; else -> "J.A.R.V.I.S.   /   MARK II" },color=Color.White,
                fontSize=13.sp,maxLines=2,overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        }
    }
}

@Composable
internal fun CircleChat(level:Float,speaking:Boolean,busy:Boolean,open:()->Unit) {
    val beat=rememberInfiniteTransition(label="breathing").animateFloat(.90f,1f,
        infiniteRepeatable(tween(if(busy) 620 else 1800,easing=FastOutSlowInEasing),RepeatMode.Reverse),
        label="pulse")
    BoxWithConstraints(Modifier.fillMaxSize().background(Brush.radialGradient(
        listOf(Color(0xff062337),Color(0xff010713)))),contentAlignment=Alignment.Center) {
        val size=minOf(maxWidth,maxHeight,660.dp)*.68f
        Reactor(Modifier.size(size).semantics {
            contentDescription="Open conversation, memories and voice controls"
        }.clickable(onClick=open).graphicsLayer {
            scaleX=beat.value
            scaleY=beat.value
        },level=level,speaking=speaking,blank=true)
    }
}
