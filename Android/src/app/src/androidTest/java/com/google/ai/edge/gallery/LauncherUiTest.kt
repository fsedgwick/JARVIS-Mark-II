package com.google.ai.edge.gallery

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.google.ai.edge.gallery.ui.common.CircleChat
import com.google.ai.edge.gallery.ui.home.AppGrid
import com.google.ai.edge.gallery.ui.home.Page
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class LauncherUiTest {
    @get:Rule val compose=createComposeRule()

    @Test fun appTilesAndTextFreeCircle() {
        val page=mutableStateOf(Page.HOME)
        compose.setContent {
            when(page.value) {
                Page.HOME -> AppGrid { page.value=it }
                Page.CHAT -> CircleChat(.2f,false,false) { page.value=Page.DETAILS }
                else -> Unit
            }
        }
        compose.onNodeWithText("Workshop").performClick()
        compose.runOnIdle {
            assertEquals(Page.WORKSHOP,page.value)
            page.value=Page.HOME
        }
        compose.onNodeWithText("Chatbot").performClick()
        compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text),
            useUnmergedTree=true).assertCountEquals(0)
        compose.onNodeWithContentDescription("Open conversation, memories and voice controls")
            .assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(Page.DETAILS,page.value) }
    }
}
