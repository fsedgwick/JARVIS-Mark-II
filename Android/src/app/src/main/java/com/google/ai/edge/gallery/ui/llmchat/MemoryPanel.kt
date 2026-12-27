package com.google.ai.edge.gallery.ui.llmchat

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun MemoryPanel(chat: LlmChatViewModelBase, stopMemorySpeech: () -> Unit) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  var open by remember { mutableStateOf(false) }
  val response by chat.memoryResponse.collectAsState()
  Row {
    TextButton(onClick = { open = true }) { Text("MEMORY") }
    if (response.isNotBlank()) {
      TextButton(onClick = { chat.memoryResponse.value = "" }) {
        Text(response, maxLines = 3, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
      }
    }
  }
  val stop by rememberUpdatedState(stopMemorySpeech)
  DisposableEffect(chat, context) {
    val receiver = object : android.content.BroadcastReceiver() {
      override fun onReceive(context: android.content.Context, intent: android.content.Intent) {
        open = false
        chat.memoryResponse.value = ""
        stop()
      }
    }
    context.registerReceiver(receiver, android.content.IntentFilter(android.content.Intent.ACTION_SCREEN_OFF))
    onDispose { context.unregisterReceiver(receiver) }
  }
  if (!open) return
  var notes by remember { mutableStateOf(emptyList<String>()) }
  var selected by remember { mutableStateOf<String?>(null) }
  var draft by remember { mutableStateOf("") }
  var error by remember { mutableStateOf("") }
  fun load(action: (List<String>) -> MemoryResult?) {
    scope.launch {
      try {
        val result = withContext(Dispatchers.IO) {
          check(context.memoryUnlocked())
          MemoryStore.update(context.memoryFile(), action)
        }
        notes = result?.notes.orEmpty()
        selected = null
        error = ""
        chat.memoryResponse.value = ""
      } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
      } catch (_: Exception) {
        error = "Could not access memory. Unlock and reopen Memory."
      }
    }
  }
  LaunchedEffect(Unit) { load { MemoryResult(it, "") } }
  AlertDialog(
    properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
    onDismissRequest = { open = false },
    title = { Text("JARVIS • Memory") },
    text = {
      Column {
        if (error.isNotBlank()) Text(error)
        val old = selected
        if (old != null) {
          OutlinedTextField(value = draft, onValueChange = { if (it.length <= NOTE_LIMIT) draft = it },
            label = { Text("Edit memory") }, maxLines = 8)
          Row {
            TextButton(onClick = { load { MemoryResult(it - old, "") } }) { Text("Delete") }
            TextButton(enabled = draft.isNotBlank(), onClick = {
              val replacement = draft.trim()
              load { current ->
                check(old in current)
                MemoryResult(current.map { if (it == old) replacement else it }.distinct(), "")
              }
            }) { Text("Save") }
            TextButton(onClick = { selected = null }) { Text("Cancel") }
          }
        } else {
          Text("Anyone using this unlocked tablet can access these notes. Saved on this tablet. Say “Remember my birthday is 15 March” or “Remember this conversation”. Deleting a note leaves chat history intact.")
          if (notes.isEmpty()) Text("No memories yet.", modifier = Modifier.padding(top = 16.dp))
          LazyColumn {
            items(notes.asReversed()) { note ->
              TextButton(onClick = { selected = note; draft = note }) {
                Text(note, Modifier.weight(1f))
                Text("Edit")
              }
              HorizontalDivider()
            }
          }
        }
      }
    },
    confirmButton = { TextButton(onClick = { open = false }) { Text("Done") } }
  )
}
