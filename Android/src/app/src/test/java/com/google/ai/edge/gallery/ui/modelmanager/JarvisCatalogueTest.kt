package com.google.ai.edge.gallery.ui.modelmanager

import com.google.ai.edge.gallery.data.ModelAllowlist
import com.google.gson.Gson
import java.io.File
import org.junit.Assert.*
import org.junit.Test

class JarvisCatalogueTest {
  @Test fun freshInstallCanResolveBothSetupDownloadsWithoutNetworkOrCache() {
    val models = File("src/main/assets", JARVIS_CATALOGUE).reader().use {
      Gson().fromJson(it, ModelAllowlist::class.java)
    }.models.filter { it.disabled != true }
    val chat = models.single { it.name == "Gemma-4-E2B-it" }
    val voice = models.single { it.ttsConfig?.engineModelId == "mediapipe_kokoro_82m" }
    for (model in listOf(chat, voice)) {
      assertTrue(model.modelFile.endsWith(".litertlm"))
      assertTrue(model.modelId.isNotBlank())
      assertTrue(model.commitHash.isNotBlank())
    }
  }
}
