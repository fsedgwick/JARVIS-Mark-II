package com.google.ai.edge.gallery.ui.home

import org.junit.Assert.*
import org.junit.Test

class LauncherTest {
    @Test fun appsHaveDistinctDestinationsAndNoSetupTiles() {
        val routes=launcherApps.map { it.page }
        assertEquals(routes.size,routes.distinct().size)
        assertEquals(listOf(Page.CHAT,Page.WORKSHOP,Page.MEASURE,Page.SCALE),routes)
        assertEquals(listOf("Chatbot","Workshop","Online Measuring Tool","Scale"),launcherApps.map { it.label })
    }

    @Test fun returningFromControlsRestoresVoiceBeforeLauncher() {
        assertEquals(Page.CHAT,Page.DETAILS.parentPage())
        assertEquals(Page.HOME,Page.CHAT.parentPage())
        assertEquals(Page.HOME,Page.WORKSHOP.parentPage())
    }
}
