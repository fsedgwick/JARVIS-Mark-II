package com.google.ai.edge.gallery.ui.workshop

import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import kotlin.math.abs

// Recompute from the press pose, so event frequency never changes travel.
internal fun Project.manipulate(index:Int,delta:Offset,released:Boolean,yaw:Float,pitch:Float):Project {
    val part=parts.getOrNull(index) ?: return this
    val scene=copy(selected=index)
    val pull=if(abs(delta.x)>abs(delta.y)) delta.x else -delta.y
    val toggle=if(part.output>0f) 0f else 1f
    when {
        part.shape=="Button" -> return scene.change { it.copy(output=if(released) part.output else 1f) }
        part.shape in listOf("Switch","LED","Claw") -> return scene.change { it.copy(output=toggle) }
        part.role() in listOf("Top claw","Bottom claw","Wrist") && parts.any { it.role()=="Elbow" && it.group()==part.group() } ->
            return scene.joint(WorkshopAction("grip",if(pull>0) "open" else "close")).first
        part.role() in listOf("Elbow","Forearm","Upper arm","Shoulder") && parts.any { it.role()=="Elbow" && it.group()==part.group() } ->
            return scene.joint(if(abs(delta.x)>abs(delta.y)) WorkshopAction("swing",amount=-delta.x*60f)
                else WorkshopAction("lift",amount=-delta.y*60f)).first
    }
    val link=links.firstOrNull { it.child==part.name }
    val pivot=parts.find { it.name==link?.parent } ?: part
    val attached=parts.map { p -> p==part || chain(p.name).any { it.parent==part.name } }
    fun shift(v:Vertex)=scene.copy(parts=parts.mapIndexed { i,p ->
        if(attached[i]) p.copy(x=p.x+v.x,y=p.y+v.y,z=p.z+v.z) else p
    })
    if(part.shape=="Piston") {
        val stroke=(part.output+pull).coerceIn(0f,1f)
        return shift(part.rotation.apply(0f,(stroke-part.output)*part.height*.25f,0f))
            .change { part.copy(output=stroke) }
    }
    if(link?.kind=="slider") {
        val amount=(pull*MM).coerceIn(-abs(link.limit),abs(link.limit))/MM
        return shift(when(link.axis) {
            "x" -> Vertex(amount,0f,0f)
            "z" -> Vertex(0f,0f,amount)
            else -> Vertex(0f,amount,0f)
        })
    }
    if(link?.kind=="hinge" || part.shape in shaftLoads || part.shape in electricalDrives || part.shape=="Hinge") {
        val hinge=link?.kind=="hinge"
        val axis=if(hinge) link?.axis else if(part.shape=="Hinge") "z" else "y"
        val angle=when {
            hinge -> (pull*90).coerceIn(-abs(requireNotNull(link).limit),abs(link.limit))
            part.shape=="Servo" -> (part.output+pull*90).coerceIn(-90f,90f)-part.output
            else -> pull*180
        }
        val rx=if(axis=="x") angle else 0f
        val ry=if(axis=="y") angle else 0f
        val rz=if(axis=="z") angle else 0f
        val r=Rotation(rx,ry,rz)
        return scene.copy(parts=parts.mapIndexed { i,p ->
            when {
                !attached[i] -> p
                !hinge && p==part && p.shape in electricalDrives -> p.copy(output=p.output+angle)
                else -> p.around(if(hinge) pivot else part,r).copy(rx=p.rx+rx,ry=p.ry+ry,rz=p.rz+rz)
            }
        })
    }
    return scene.change { it.drag(delta.x,delta.y,yaw,pitch) }.follow(scene)
}

internal class LabGrip(val initial:Project,val apply:(Project,String)->Unit) {
    private var target=-1
    private var start=Offset.Zero
    private var before=initial
    private var model=initial
    private var finger=false
    private var travel=Offset.Zero
    private val jointTravel=mutableMapOf<Int,Float>()
    private var previousTravel=0f
    var yaw=-30f
    var pitch=22f
    var scale=200f
    fun down(index:Int?,point:Offset,touch:Boolean) {
        if(target>=0 || index==null || index !in model.parts.indices) return
        finger=touch
        start=point
        before=model
        travel=Offset.Zero
        previousTravel=jointTravel[index] ?: 0f
        target=index
        update(false)
    }
    fun drag(point:Offset,touch:Boolean) {
        if(target<0 || touch!=finger) return
        travel=(point-start)/scale.coerceAtLeast(1f)
        update(false)
    }
    fun release(touch:Boolean) {
        if(target<0 || touch!=finger) return
        update(true)
        target=-1
    }
    private fun update(end:Boolean) {
        val joint=before.links.find { it.child==before.parts[target].name }
        val motion=if(joint!=null && joint.kind in listOf("slider","hinge")) {
            val units=if(joint.kind=="slider") MM else 90f
            val delta=if(abs(travel.x)>abs(travel.y)) travel.x else -travel.y
            val limit=abs(joint.limit)/units
            val next=(previousTravel+delta).coerceIn(-limit,limit)
            if(end) jointTravel[target]=next
            Offset(next-previousTravel,0f)
        } else travel
        model=before.manipulate(target,motion,end,yaw,pitch)
        apply(model,model.parts[target].name+if(end) " • released" else " • held")
    }
}

@Composable
internal fun InteractionLayer(grip:LabGrip,hand:Pinch?,pick:(Offset)->Int?) {
    val hit by rememberUpdatedState(pick)
    LaunchedEffect(hand,grip) {
        if(hand?.closed==true) {
            grip.down(hit(hand.point),hand.point,false)
            grip.drag(hand.point,false)
        } else grip.release(false)
    }
    DisposableEffect(grip) { onDispose { grip.release(false); grip.release(true) } }
    Box(Modifier.fillMaxSize().pointerInput(grip) {
        awaitEachGesture {
            val down=awaitFirstDown()
            down.consume()
            grip.down(hit(down.position),down.position,true)
            try {
                do {
                    val change=awaitPointerEvent().changes.firstOrNull { it.id==down.id } ?: break
                    change.consume()
                    if(change.pressed) grip.drag(change.position,true)
                } while(change.pressed)
            } finally { grip.release(true) }
        }
    })
}
