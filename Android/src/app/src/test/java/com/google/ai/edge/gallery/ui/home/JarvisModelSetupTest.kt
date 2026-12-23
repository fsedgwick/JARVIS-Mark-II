package com.google.ai.edge.gallery.ui.home

import com.google.ai.edge.gallery.data.ModelDownloadStatusType as Status
import com.google.ai.edge.gallery.data.ModelDownloadStatus
import org.junit.Assert.*
import org.junit.Test

class JarvisModelSetupTest {
  @Test fun freshInstallQueuesBothModels() {
    val models = listOf("Gemma", "Kokoro")
    val statuses = models.associateWith { ModelDownloadStatus(Status.NOT_DOWNLOADED) }
    assertEquals(models, approvedSetupDownloads(models, statuses))
  }

  @Test fun wifiWaitDoesNotAddNewModelsOrRestartCompletedOnes() {
    val statuses = mapOf(
      "Gemma" to ModelDownloadStatus(Status.SUCCEEDED),
      "Kokoro" to ModelDownloadStatus(Status.NOT_DOWNLOADED),
      "Other" to ModelDownloadStatus(Status.NOT_DOWNLOADED),
    )
    assertEquals(listOf("Kokoro"), approvedSetupDownloads(listOf("Gemma", "Kokoro"), statuses))
    assertTrue(approvedSetupDownloads(emptyList(), statuses).isEmpty())
  }

  @Test fun skipsInstalledAndActiveModels() {
    for (status in listOf(Status.SUCCEEDED, Status.IN_PROGRESS, Status.UNZIPPING)) {
      assertFalse(needsJarvisDownload(status))
    }
  }

  @Test fun incompleteDownloadsCanBeRetried() {
    assertTrue(needsJarvisDownload(Status.FAILED))
    assertTrue(needsJarvisDownload(Status.PARTIALLY_DOWNLOADED))
  }

  @Test fun neverQueuesUnsupportedOrUnknownModels() {
    assertFalse(needsJarvisDownload(null))
    assertFalse(needsJarvisDownload(Status.UNAVAILABLE))
  }
}
