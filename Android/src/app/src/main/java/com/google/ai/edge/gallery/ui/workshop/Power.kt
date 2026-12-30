package com.google.ai.edge.gallery.ui.workshop

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

@Composable
internal fun PowerPanel(state: WorkshopState) {
    val scene=state.project
    val devices=scene.parts.filter { it.shape=="Battery" || it.shape=="LED" || it.shape in electricalDrives }
    val cyan=Color(0xff60eaff)
    Text("Power • Select a device",color=cyan)
    Row(Modifier.horizontalScroll(rememberScrollState())) {
        for (device in devices) TextButton(onClick={
            state.running=false
            state.project=scene.copy(selected=scene.parts.indexOf(device))
        }) { Text(device.name,color=if(device==scene.current) cyan else Color.White) }
    }
    val device=scene.current
    if (device==null || device !in devices) {
        Text("Add a battery and an LED module, motor, servo, stepper or fan. Connect a shaft load in Joints.")
        return
    }
    key(device.name, device.ratings) {
        val r=device.ratings
        val battery=device.shape=="Battery"
        val led=device.shape=="LED"
        if (led) Text("LED module with integrated current limiting. Choose a supply or use a single battery.")
        val fields=remember { mutableStateListOf(r.voltage.toString(),r.amps.toString(),r.capacityAh.toString(),
            r.stallNm.toString(),r.idleAmps.toString(),r.rpm.toString()) }
        var enabled by remember { mutableStateOf(r.enabled) }
        var source by remember { mutableStateOf(r.source) }
        Text(if(r.configured) "Saved ratings" else "Example values • enter your device ratings",color=cyan)
        TextButton(onClick={enabled=!enabled}) { Text(if(enabled) "Switch ON" else "Switch OFF",color=cyan) }
        if (!battery) {
            Text("Supply • ${source.ifEmpty { "Auto (single battery)" }}")
            Row(Modifier.horizontalScroll(rememberScrollState())) {
                for (name in listOf("")+devices.filter { it.shape=="Battery" }.map { it.name })
                    TextButton(onClick={source=name}) { Text(name.ifEmpty { "Auto" },color=cyan) }
            }
        }
        val labels=listOf("Rated voltage (V)",if(battery) "Current limit (A)" else if (led) "Module current (A)" else "Stall current (A)",
            "Capacity (Ah)","Stall torque (Nm)","No-load current (A)","No-load speed (RPM)")
        for (i in if (battery) listOf(0,1,2) else if (led) listOf(0,1) else listOf(0,1,3,4,5)) {
            OutlinedTextField(fields[i],{ fields[i]=it },Modifier.fillMaxWidth(),singleLine=true,
                label={Text(labels[i],color=cyan)},
                colors=OutlinedTextFieldDefaults.colors(focusedTextColor=Color.White,unfocusedTextColor=Color.White))
        }
        val values=fields.map { it.toFloatOrNull() ?: Float.NaN }
        val valid=values.all { it in .000001f..1000000f } && (battery || led || values[4]<=values[1])
        if (!valid) Text("Enter positive values. Idle current must not exceed stall current.")
        Button(enabled=valid,onClick={
            state.updatePart { it.copy(ratings=Ratings(values[0],values[1],values[2],values[3],values[4],values[5],enabled,source,true)) }
            state.message="Ratings saved to this design. Run simulation to check loads."
        }) { Text("Apply ratings") }
        Text("Approximate DC model with parallel loads and a 0.5 s start. Collision warnings use bounding boxes. Verify actual hardware separately.")
    }
}
