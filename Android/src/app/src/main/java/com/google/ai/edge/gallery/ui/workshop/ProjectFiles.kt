package com.google.ai.edge.gallery.ui.workshop

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.*
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

internal fun projectDocument(name: String, project: Project) = Json.encodeToString(mapOf(name to project))

@Composable
internal fun rememberExport(state: WorkshopState): (String) -> Unit {
    val resolver = LocalContext.current.contentResolver
    val scope = rememberCoroutineScope()
    var document by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        val content = document
        document = null
        if (uri != null && content != null) scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    checkNotNull(resolver.openOutputStream(uri,"wt")).bufferedWriter().use { it.write(content) }
                }
                state.message = "Project exported to Files"
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                state.message = "Couldn't write that file. Choose another location."
            }
        }
    }
    return { name ->
        document = projectDocument(name,state.library.getValue(name))
        try {
            picker.launch(name.replace('/','-')+".jarvis.json")
        } catch (_: android.content.ActivityNotFoundException) {
            state.message = "No Android file picker available."
        }
    }
}

@Composable
internal fun ProjectRow(state: WorkshopState,name: String,project: Project,export: (String)->Unit) {
    var menu by remember { mutableStateOf(false) }
    var operation by remember { mutableStateOf("") }
    var draft by remember { mutableStateOf(name) }
    Row(verticalAlignment=Alignment.CenterVertically) {
        TextButton(modifier=Modifier.weight(1f),onClick={state.act(WorkshopAction("open",name))}) {
            Text("$name    •    ${project.parts.size} parts", color=Color(0xff60eaff))
        }
        Box {
            IconButton(enabled=!state.saving,onClick={menu=true},
                modifier=Modifier.semantics { contentDescription="Options for $name" }) { Text("☰",color=Color.White) }
            DropdownMenu(expanded=menu,onDismissRequest={menu=false}) {
                for (label in listOf("Rename","Save to Files","Delete")) {
                    DropdownMenuItem(text={Text(label)},onClick={
                        menu=false
                        if (label=="Save to Files") export(name)
                        else { draft=name; operation=label }
                    })
                }
            }
        }
    }
    if (operation.isEmpty()) return
    val remove=operation=="Delete"
    val duplicate=state.library.keys.any { it!=name && it.equals(draft.trim(),true) }
    AlertDialog(onDismissRequest={operation=""},title={Text("$operation $name?")},
        text={
            if (remove) Text("This permanently deletes the saved project. Exported copies are kept.")
            else OutlinedTextField(draft,{ draft=it.take(48) },singleLine=true,isError=duplicate,
                label={Text(if (duplicate) "Name already used" else "Project name")})
        },
        confirmButton={ TextButton(enabled=!state.saving && (remove || (draft.isNotBlank() && !duplicate)),onClick={
            state.manage(name, if (remove) null else draft.trim())
            operation=""
        }) { Text(operation) } },
        dismissButton={ TextButton(onClick={operation=""}) {Text("Cancel")} })
}
