package com.google.ai.edge.gallery.ui.workshop

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal val panel=Color(0xff0b2034)
internal val accent=Color(0xff66e7ff)
internal fun Modifier.deck()=background(panel,RoundedCornerShape(14.dp))
    .border(1.dp,accent.copy(alpha=.18f),RoundedCornerShape(14.dp))

@Composable
internal fun StudioKey(label:String, active:Boolean=false, modifier:Modifier=Modifier, onClick:()->Unit) {
    Surface(onClick=onClick,modifier=modifier.heightIn(min=44.dp),shape=RoundedCornerShape(9.dp),
        color=if(active) accent else Color(0xff12304a),
        contentColor=if(active) Color(0xff031827) else Color(0xffc4efff)) {
        Box(Modifier.padding(horizontal=10.dp,vertical=7.dp),contentAlignment=Alignment.Center) {
            Text(label,fontSize=13.sp,maxLines=1,overflow=TextOverflow.Ellipsis)
        }
    }
}

@Composable
internal fun Assembly(state:WorkshopState) {
    val scene=state.project
    Column(Modifier.width(172.dp).fillMaxHeight().deck().padding(9.dp),
        verticalArrangement=Arrangement.spacedBy(6.dp)) {
        Text("ASSEMBLY   /   "+scene.parts.size,color=accent,fontSize=11.sp,letterSpacing=1.sp)
        StudioKey("+ Powered arm",modifier=Modifier.fillMaxWidth()) {
            state.act(WorkshopAction("generate","arm"))
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement=Arrangement.spacedBy(4.dp)) {
            scene.parts.forEachIndexed { index,part ->
                val selected=index==scene.selected
                Row(Modifier.fillMaxWidth().background(if(selected) Color(0xff195072) else Color.Transparent,
                    RoundedCornerShape(8.dp)).clickable {
                    state.project=state.project.copy(selected=index)
                    state.tool="Edit"
                }.padding(8.dp),verticalAlignment=Alignment.CenterVertically) {
                    Box(Modifier.size(9.dp).background(Color(paintValue(part.colour)),RoundedCornerShape(2.dp)))
                    Column(Modifier.padding(start=8.dp)) {
                        Text(part.name,color=if(selected) accent else Color.White,fontSize=13.sp)
                        Text(part.material,color=Color(0xff96b4cd),fontSize=11.sp)
                    }
                }
            }
        }
        StudioKey("Arm controls",state.tool=="Motion",Modifier.fillMaxWidth()) { state.tool="Motion" }
        StudioKey("Joints",state.tool=="Joints",Modifier.fillMaxWidth()) { state.tool="Joints" }
    }
}

@Composable
internal fun PartTile(shape:String, modifier:Modifier, add:()->Unit) {
    val faces=remember(shape) { Project().add(shape).faces() }
    val radius=remember(faces) { faces.maxOfOrNull { face ->
        face.vertices.maxOf { maxOf(kotlin.math.abs(it.x),kotlin.math.abs(it.y)) }
    } ?: 1f }
    Column(modifier.padding(2.dp).background(Color(0xff102f49),RoundedCornerShape(8.dp))
        .clickable(onClick=add).padding(vertical=6.dp),horizontalAlignment=Alignment.CenterHorizontally) {
        Canvas(Modifier.size(36.dp)) {
            val scale=size.minDimension*.46f/radius.coerceAtLeast(.01f)
            val path=Path()
            faces.forEach { f ->
                path.reset()
                f.vertices.forEachIndexed { i,v ->
                    val pt=center+Offset(v.x,v.y)*scale
                    if(i==0) path.moveTo(pt.x,pt.y) else path.lineTo(pt.x,pt.y)
                }
                path.close()
                drawPath(path,Color(0xff136187))
                drawPath(path,accent.copy(alpha=.58f),style=Stroke(.65f))
            }
        }
        Text(shape,color=Color.White,fontSize=12.sp,maxLines=1)
    }
}

@Composable
internal fun StudioCanvas(state:WorkshopState, modifier:Modifier, viewport:@Composable (Modifier)->Unit) {
    var placement by remember { mutableStateOf(false) }
    if(placement) AlertDialog(
        onDismissRequest={ placement=false }, containerColor=panel,
        title={ Text("Body placement",color=accent) },
        text={
            Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(5.dp)) {
                Text("Save your project after choosing. In AR select Rear or Front and enable Try on. Wrist and Hand follow the visible hand.",color=Color.White)
                for(site in listOf("")+bodySites) {
                    StudioKey(site.ifEmpty { "None • free placement" },state.project.bodyPlacement==site,Modifier.fillMaxWidth()) {
                        if(site!=state.project.bodyPlacement) {
                            state.previous=state.project
                            state.project=state.project.copy(bodyPlacement=site)
                            state.message="Save project to keep body placement."
                        }
                        placement=false
                    }
                }
            }
        },confirmButton={ StudioKey("Cancel") { placement=false } })
    var showWeight by remember(state.name) { mutableStateOf(false) }
    Column(modifier,verticalArrangement=Arrangement.spacedBy(6.dp)) {
        Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(5.dp)) {
            StudioKey(if(state.focused) "Controls" else "Full screen",state.focused) {
                state.focused=!state.focused
            }
            StudioKey("Body placement"+state.project.bodyPlacement.let { if(it.isEmpty()) "" else " · $it" },
                state.project.bodyPlacement.isNotEmpty()) { placement=true }
            StudioKey(if(showWeight) "Hide Weight" else "Show Weight",showWeight) { showWeight=!showWeight }
            if(state.project.measurements.isNotEmpty()) {
                StudioKey(if(state.showLines) "Hide Lines" else "Show Lines",state.showLines) {
                    state.toggleLines()
                }
            }
            StudioKey(if(state.wireframe) "Solid" else "Wireframe",state.wireframe) { state.wireframe=!state.wireframe }
            if(state.project.parts.size>1 && !state.running) {
                StudioKey(if(state.explode) "Assemble" else "Expand",state.explode) { state.spreadAmount=1f; state.explode=!state.explode }
            }
            for(label in listOf("3D","Front","Top","Side")) {
                StudioKey(label) {
                    state.setCamera(label.lowercase())
                }
            }
        }
        if(state.explode && !state.running && state.project.parts.size>1) {
            Row(Modifier.fillMaxWidth().deck().padding(horizontal=10.dp),verticalAlignment=Alignment.CenterVertically) {
                Text("Spacing  ${(100*state.spreadAmount).toInt()}%",color=accent,fontSize=12.sp)
                Slider(state.spreadAmount,{ state.spreadAmount=it },Modifier.weight(1f),valueRange=.1f..1f)
            }
        }
        if(showWeight) WeightStrip(state.project)
        viewport(Modifier.weight(1f).fillMaxWidth())
        if(state.explode && !state.running && state.project.parts.size>1) {
            Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(5.dp)) {
                state.project.parts.forEachIndexed { i,part ->
                    StudioKey(part.name,i==state.project.selected) {
                        state.project=state.project.copy(selected=i)
                    }
                }
            }
        }
        if(state.focused) {
            Row(Modifier.fillMaxWidth().deck().padding(6.dp),verticalAlignment=Alignment.CenterVertically) {
                com.google.ai.edge.gallery.ui.common.Reactor(Modifier.size(68.dp),state.level,state.speaking)
                val status=when {
                    state.speaking -> "SPEAKING"
                    state.thinking || state.building -> "PROCESSING"
                    state.micActive -> "LISTENING"
                    else -> "WORKSHOP"
                }
                Text("$status   /   "+state.message,Modifier.weight(1f).padding(horizontal=8.dp),color=accent,maxLines=2,fontSize=13.sp)
                StudioKey(if(state.running) "Stop" else "Simulate",state.running) {
                    state.act(WorkshopAction(if(state.running) "stop" else "start",amount=-1f))
                }
            }
        }
    }
}
