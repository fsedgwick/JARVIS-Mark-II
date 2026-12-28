package com.google.ai.edge.gallery.ui.workshop

import com.google.ai.edge.gallery.ui.common.chat.ChatMessageText
import com.google.ai.edge.gallery.ui.common.chat.ChatSide
import org.junit.Assert.*
import org.junit.Test

class DraftHistoryTest {
    @Test fun keepsFortyRelevantTurnsInOrder() {
        val messages = (1..45).map { ChatMessageText("part $it", ChatSide.USER) } +
            ChatMessageText("system instructions", ChatSide.SYSTEM) +
            ChatMessageText(" ", ChatSide.AGENT)
        assertEquals((6..45).map { "User: part $it" }, draftHistory(messages))
        assertTrue(draftHistory(emptyList()).isEmpty())
    }

    @Test fun boundsLongDiscussionsAndRetainsCorrections() {
        val history = draftHistory((1..40).map {
            ChatMessageText("part $it " + "x".repeat(1000) + " final $it mm\n\n[Source](url)",
                if (it % 2 == 0) ChatSide.USER else ChatSide.AGENT)
        })
        assertEquals(40, history.size)
        assertTrue(history.first().startsWith("Assistant: part 1 "))
        assertTrue(history.last().endsWith("final 40 mm"))
        assertTrue(history.joinToString("\n").length <= 6000)
    }

    @Test fun shortcutStartsADraftButOpeningAloneDoesNot() {
        assertEquals("draft", workshopCommand("Open workshop and design that model.", false)?.verb)
        assertEquals("show", workshopCommand("Open workshop", false)?.verb)
    }
}
