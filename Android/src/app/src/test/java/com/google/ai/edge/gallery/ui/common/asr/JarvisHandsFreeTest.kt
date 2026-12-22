package com.google.ai.edge.gallery.ui.common.asr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class JarvisHandsFreeTest {

    @Test
    fun `activates and strips wake word from the start of the transcript`() {
        val result = resolveJarvisQuestion("Hey Jarvis what's the weather", activated = false)

        assertTrue(result.activated)
        assertEquals("what's the weather", result.question)
    }

    @Test
    fun `wake word is case insensitive and tolerates punctuation between words`() {
        val result = resolveJarvisQuestion("hey, jarvis, what time is it", activated = false)

        assertTrue(result.activated)
        assertEquals("what time is it", result.question)
    }

    @Test
    fun `wake word alone with no question leaves an empty question`() {
        val result = resolveJarvisQuestion("HEY JARVIS", activated = false)

        assertTrue(result.activated)
        assertEquals("", result.question)
    }

    @Test
    fun `transcript without the wake word does not activate`() {
        val result = resolveJarvisQuestion("just some random speech", activated = false)

        assertFalse(result.activated)
        assertEquals("", result.question)
    }

    @Test
    fun `wake word must appear at the start, not mid sentence`() {
        val result = resolveJarvisQuestion("not hey jarvis at start", activated = false)

        assertFalse(result.activated)
        assertEquals("", result.question)
    }

    @Test
    fun `jarvis must be a whole word, not a prefix of a longer word`() {
        val result = resolveJarvisQuestion("hey jarvisophone", activated = false)

        assertFalse(result.activated)
    }

    @Test
    fun `once activated the next transcript is treated as the question without needing the wake word`() {
        val result = resolveJarvisQuestion("what's the weather", activated = true)

        assertTrue(result.activated)
        assertEquals("what's the weather", result.question)
    }

    @Test
    fun `a fresh wake word while already activated still re-strips the prefix`() {
        val result = resolveJarvisQuestion("hey jarvis turn on the lights", activated = true)

        assertTrue(result.activated)
        assertEquals("turn on the lights", result.question)
    }
}
