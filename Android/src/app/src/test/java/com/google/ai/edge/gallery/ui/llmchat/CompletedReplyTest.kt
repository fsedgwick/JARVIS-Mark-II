package com.google.ai.edge.gallery.ui.llmchat

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CompletedReplyTest {
  private val reply = CompletedReply("Gemma", "reply", "Yes")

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
