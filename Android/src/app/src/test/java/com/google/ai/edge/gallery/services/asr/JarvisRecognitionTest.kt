package com.google.ai.edge.gallery.services.asr

import org.junit.Assert.assertEquals
import org.junit.Test

class JarvisRecognitionTest {
    @Test fun preferCloseWorkshopAlternatives() {
        val cases=listOf("Add a try angle" to "Add a triangle",
            "Hey Jarvis, build a tilting camera with a censor" to "Hey Jarvis, build a tilting camera with a sensor",
            "Move the server motor 2 mm" to "Move the servo motor 2 mm")
        for((heard,expected) in cases) {
            assertEquals(expected,chooseJarvisTranscript(listOf(heard,expected),floatArrayOf(.83f,.78f)))
            assertEquals(heard,chooseJarvisTranscript(listOf(heard,expected),floatArrayOf(.95f,.22f)))
            assertEquals(heard,chooseJarvisTranscript(listOf(heard),null))
        }
    }
    @Test fun preserveOtherSpeechAndMeasurements() {
        for(first in listOf("Who is the censor?", "Open project Censor", "Jarvis stop", "Build project Censor")) {
            assertEquals(first,chooseJarvisTranscript(listOf(first,first.replace("censor","sensor",ignoreCase=true)),null))
        }
        val move="Move the server motor 2 mm"
        assertEquals(move,chooseJarvisTranscript(listOf(move,"Move the servo motor 3 mm"),null))
        assertEquals("",chooseJarvisTranscript(emptyList(),null))
    }
}
