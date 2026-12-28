package com.google.ai.edge.gallery.ui.workshop

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import java.net.URLEncoder

internal fun paintValue(name: String): Long = colours[name]
    ?: name.removePrefix("#").toLongOrNull(16)?.let { 0xff000000L or it }
    ?: colours.getValue("cyan")

@Composable
internal fun DrawingTools(state: WorkshopState) {
    val accent=Color(0xff60eaff)
    Row(Modifier.horizontalScroll(rememberScrollState())) {
        for (name in listOf("Cursor","Paint","Crater")) {
            TextButton(onClick={state.brush=name}) {
                Text(name,color=if (name==state.brush) accent else Color.White)
            }
        }
    }
    when (state.brush) {
        "Paint" -> {
            Text("Tap a part to paint • ${state.paint}",color=accent)
            Row(Modifier.horizontalScroll(rememberScrollState())) {
                colours.forEach { (name,value) ->
                    Box(Modifier.size(42.dp).clickable { state.paint=name }
                        .semantics { contentDescription=name }.padding(5.dp)
                        .background(Color(value)).border(if(state.paint==name) 3.dp else 1.dp,Color.White))
                }
            }
            Text("Mix any RGB colour")
            for ((label,shift) in listOf("Red" to 16,"Green" to 8,"Blue" to 0)) {
                val channel=(paintValue(state.paint).toInt() shr shift) and 255
                Text("$label $channel")
                Slider(channel.toFloat(),{ value ->
                    val old=paintValue(state.paint).toInt()
                    val updated=(old and (255 shl shift).inv()) or (value.toInt() shl shift)
                    state.paint="#"+(updated and 0xffffff).toString(16).padStart(6,'0')
                },valueRange=0f..255f)
            }
            Box(Modifier.fillMaxWidth().height(28.dp).background(Color(paintValue(state.paint))))
        }
        "Crater" -> {
            Text("Tap or drag a line • ${state.diameter.fmt()} mm diameter",color=accent)
            Slider(state.diameter,{state.diameter=it},valueRange=2f..100f)
            Row {
                TextButton(onClick={state.through=false}) { Text("Dent",color=if(!state.through) accent else Color.White) }
                TextButton(onClick={state.through=true}) { Text("Through hole",color=if(state.through) accent else Color.White) }
            }
            Text("Drag for a groove or through-slot. Cuts affect housings, leaving moving internals intact. Holes follow the local axis facing you. Cuts use a 32-cell grid per axis. Small cuts may need a larger diameter.")
            if (state.project.current?.carving!=null) {
                TextButton(onClick={state.updatePart { it.copy(carving=null) }}) { Text("Clear selected cuts",color=accent) }
            }
        }
        else -> Text("Select, drag and resize. Use Paint or Crater to edit by tapping.")
    }
}

@Composable
internal fun ToolLinks(item: Supply,holes: Boolean,visit: (String)->Unit) {
    for (query in toolQueries(item.material,holes)) {
        val encoded=URLEncoder.encode(query,"UTF-8")
        Text(query.replaceFirstChar { it.uppercase() })
        Row {
            TextButton(onClick={visit("https://www.${item.market.domain}/s?k=$encoded")}) { Text("Amazon",color=Color.White) }
            if(item.market==Market.AU) TextButton(onClick={visit("https://www.bunnings.com.au/search/products?q=$encoded")}) {
                Text("Bunnings",color=Color.White)
            }
        }
    }
}
