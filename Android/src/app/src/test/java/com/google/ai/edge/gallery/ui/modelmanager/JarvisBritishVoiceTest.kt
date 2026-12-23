package com.google.ai.edge.gallery.ui.modelmanager

import com.google.ai.edge.gallery.services.tts.TtsModelIdentifier
import com.google.ai.edge.gallery.services.tts.jarvisBritishVoice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class JarvisBritishVoiceTest {
  private val kokoro = TtsModelIdentifier.MEDIAPIPE_KOKORO_82M

  @Test
  fun prefersGeorgeRegardlessOfListOrder() {
    assertEquals("bm_george", jarvisBritishVoice(kokoro, listOf("bm_daniel", "bm_george")))
  }

  @Test
  fun fallsBackToAnAvailableBritishMale() {
    assertEquals("bm_lewis", jarvisBritishVoice(kokoro, listOf("bf_emma", "am_adam", "bm_lewis")))
  }

  @Test
  fun hidesPresetWithoutAMatch() {
    assertNull(jarvisBritishVoice(kokoro, listOf("bf_emma", "am_adam", "bm_")))
    assertNull(jarvisBritishVoice(kokoro, emptyList()))
  }

  @Test
  fun ignoresOtherEngines() {
    assertNull(jarvisBritishVoice(TtsModelIdentifier.ANDROID_NATIVE, listOf("bm_george")))
  }
}
