package com.google.ai.edge.gallery.ui.llmchat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class JarvisOnlineToolsTest {

    @Test
    fun `recognises direct weather requests`() {
        assertTrue(JarvisOnlineTools.isWeatherRequest("weather"))
        assertTrue(JarvisOnlineTools.isWeatherRequest("weather in London"))
        assertTrue(JarvisOnlineTools.isWeatherRequest("Weather for Paris please"))
    }

    @Test
    fun `recognises conversational weather requests`() {
        assertTrue(JarvisOnlineTools.isWeatherRequest("what's the weather like today"))
        assertTrue(JarvisOnlineTools.isWeatherRequest("tell me the weather in Tokyo"))
        assertTrue(JarvisOnlineTools.isWeatherRequest("show me the weather"))
        assertTrue(JarvisOnlineTools.isWeatherRequest("give me the weather for Rome"))
    }

    @Test
    fun `does not treat unrelated questions as weather requests`() {
        assertFalse(JarvisOnlineTools.isWeatherRequest("what time is it"))
        assertFalse(JarvisOnlineTools.isWeatherRequest("tell me a joke"))
        assertFalse(JarvisOnlineTools.isWeatherRequest("how are you"))
        assertFalse(JarvisOnlineTools.isWeatherRequest(""))
    }

    @Test
    fun `extracts city after preposition`() {
        assertEquals("London", JarvisOnlineTools.extractCity("what's the weather in London"))
        assertEquals("Paris", JarvisOnlineTools.extractCity("weather for Paris"))
        assertEquals("New York", JarvisOnlineTools.extractCity("check the weather at New York"))
    }

    @Test
    fun `extracts city after the word weather when no preposition is used`() {
        assertEquals("Tokyo", JarvisOnlineTools.extractCity("weather Tokyo"))
    }

    @Test
    fun `strips trailing noise words and punctuation from extracted city`() {
        assertEquals("Rome", JarvisOnlineTools.extractCity("what's the weather in Rome today?"))
        assertEquals(
            "Berlin",
            JarvisOnlineTools.extractCity("tell me the weather in Berlin right now please.")
        )
    }

    @Test
    fun `returns blank city when none is mentioned`() {
        assertEquals("", JarvisOnlineTools.extractCity("weather"))
        assertEquals("", JarvisOnlineTools.extractCity("what's the weather like"))
    }
}
