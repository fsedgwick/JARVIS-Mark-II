package com.google.ai.edge.gallery.ui.llmchat

import com.google.ai.edge.gallery.ui.common.tts.segmentSpeakableText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CompletedReplyTest {
  @Test fun streamsSentenceBoundariesBeforeTheFinalEvent() {
    assertFalse(speechBoundary("hello", "hello"))
    assertTrue(speechBoundary(".", "Hello."))
    assertTrue(speechBoundary(" Next", "Hello. Next"))
    assertTrue(speechBoundary("yes! More", "yes! More"))
    assertFalse(reply.copy(isDone = false).isDone)
    assertTrue(reply.isDone)
  }

  private val reply = CompletedReply("Gemma", "reply", "Yes")

  @Test fun speechHoldsUnfinishedWordsAndKeepsTheSameFirstSentence() {
    val text = "France won. The match"
    val early = segmentSpeakableText(text, includeIncompleteTail = false)
    assertEquals(listOf("France won."), early.sentences.map { it.text })
    val done = segmentSpeakableText(text, includeIncompleteTail = true)
    assertEquals(listOf("France won.", "The match"), done.sentences.map { it.text })
    assertTrue(segmentSpeakableText("It is 3.", false).sentences.isEmpty())
  }

  @Test fun speaksACompleteShortReplyWithoutAnIntermediateTokenOrPunctuation() {
    assertTrue(reply.shouldSpeak("Gemma", autoPlay = true, activeId = null))
  }

  @Test fun respectsDisabledAutoplayWhileAllowingManualPlaybackToFinish() {
    assertFalse(reply.shouldSpeak("Gemma", false, null))
    assertFalse(reply.shouldSpeak("Gemma", false, "other"))
    assertTrue(reply.shouldSpeak("Gemma", false, "reply"))
  }

  @Test fun skipsBlankOrStaleReplies() {
    assertFalse(reply.copy(text = " ").shouldSpeak("Gemma", true, null))
    assertFalse(reply.shouldSpeak("Other", true, null))
  }
}
