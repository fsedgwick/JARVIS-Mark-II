package com.google.ai.edge.gallery.ui.workshop

import androidx.compose.ui.geometry.Offset
import kotlin.math.*

internal val bodySites = listOf("Wrist","Hand","Face","Chest","Waist") +
    listOf("Shoulder","Upper arm","Elbow","Forearm","Thigh","Knee","Shin","Ankle","Foot")
        .flatMap { listOf("Left $it","Right $it") }

internal fun String.usesHand() = this=="Wrist" || this=="Hand"

internal data class BodyFit(val centre:Offset,val width:Float,val angle:Float) {
    fun smooth(old:BodyFit?):BodyFit {
        if(old==null || (centre-old.centre).getDistance()>width) return this
        val delta=(angle-old.angle+540f)%360f-180f
        val gain=(.36f+(centre-old.centre).getDistance()/width).coerceAtMost(1f)
        return BodyFit(old.centre+(centre-old.centre)*gain,old.width*.55f+width*.45f,
            (old.angle+delta*gain+360f)%360f)
    }
}

// Axis points run from the project's bottom to its top. Distances are image pixels.
internal fun bodyFit(site:String, points:List<Offset?>, mirrored:Boolean=false):BodyFit? {
    val side=if(site.startsWith("Right") xor mirrored) 1 else 0
    fun fit(i:Int,j:Int,fraction:Float,multiple:Float,horizontal:Boolean=false):BodyFit? {
        val a=points.getOrNull(i) ?: return null
        val b=points.getOrNull(j) ?: return null
        val axis=b-a
        val length=axis.getDistance()
        if(!length.isFinite() || length<6f) return null
        val angle=atan2(axis.y,axis.x)*180f/PI.toFloat() + if(horizontal) 0f else 90f
        return BodyFit(a+axis*fraction,length*multiple,(angle+360f)%360f)
    }
    fun across(i:Int,j:Int,multiple:Float):BodyFit? {
        val a=points.getOrNull(i) ?: return null
        val b=points.getOrNull(j) ?: return null
        return if(a.x<b.x) fit(i,j,.5f,multiple,true) else fit(j,i,.5f,multiple,true)
    }
    return when(site.removePrefix("Left ").removePrefix("Right ")) {
        "Wrist" -> fit(0,9,0f,.95f)
        "Hand" -> fit(0,9,.55f,1.1f)
        "Face" -> across(7,8,1.12f) ?: across(2,5,2.5f)
        "Chest" -> across(11,12,1f)?.let { shoulders ->
            val hips=across(23,24,1f)
            shoulders.copy(centre=shoulders.centre+((hips?.centre ?: (shoulders.centre+Offset(0f,shoulders.width)))-shoulders.centre)*.32f)
        }
        "Waist" -> across(23,24,1.25f)
        "Shoulder" -> fit(13+side,11+side,1f,.64f)
        "Upper arm" -> fit(13+side,11+side,.5f,.55f)
        "Elbow" -> fit(13+side,11+side,0f,.45f)
        "Forearm" -> fit(15+side,13+side,.5f,.5f)
        "Thigh" -> fit(25+side,23+side,.5f,.52f)
        "Knee" -> fit(27+side,25+side,1f,.45f)
        "Shin" -> fit(27+side,25+side,.5f,.45f)
        "Ankle" -> fit(27+side,25+side,0f,.32f)
        "Foot" -> fit(29+side,31+side,.5f,.6f)
        else -> null
    }
}
