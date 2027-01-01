package com.google.ai.edge.gallery.ui.tablet

import org.junit.Assert.*
import org.junit.Test

class TabletCommandTest {
    @Test fun routesDirectCommands() {
        for((text,op) in mapOf("Hey Jarvis, open YouTube" to Operation.OPEN,"Go home" to Operation.HOME,
            "Go back" to Operation.BACK,"Show recent apps" to Operation.RECENTS,"Scroll up" to Operation.UP,
            "Scroll down" to Operation.DOWN,"Please tap Search" to Operation.TAP,"Volume down" to Operation.VOLUME)) {
            assertEquals(text,op,tabletCommand(text)?.op)
        }
        assertEquals("50",tabletCommand("Set media volume to 50 percent")?.argument)
        assertEquals("Hello, Sam!",tabletCommand("Type Hello, Sam!")?.argument)
        assertEquals(appKey("YouTube"),appKey("You Tube"))
    }
    @Test fun preserveWorkshopAndChat() {
        for(text in listOf("open workshop","open project Rover","open the claw","open 3D workspace",
            "start simulation","How do I open Chrome?","Do not tap Search","open workshop and build a rover",
            "Build a camera","Open the work shop","open my project Atlas")) assertNull(text,tabletCommand(text))
        assertTrue(supportedTap("search"))
        for(text in listOf("send","pay","delete","confirm","allow","search and buy")) assertFalse(supportedTap(text))
    }
    @Test fun neverReplaceSelectionOrSubmit() {
        assertEquals("Hello Sam",insertDictation("Hello",5,5,"Sam"))
        assertEquals("Hello",insertDictation("",-1,-1,"Hello"))
        assertNull(insertDictation("Existing",1,3,"New"))
        assertNull(insertDictation("Existing",-1,-1,"New"))
        assertNull(insertDictation("",0,0,"New\n"))
    }
}
