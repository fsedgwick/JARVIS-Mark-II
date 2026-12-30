package com.google.ai.edge.gallery.ui.workshop

import org.junit.Assert.*
import org.junit.Test

class LightingTest {
    private fun Project.say(text: String)=edit(requireNotNull(workshopCommand(text,true))).first

    @Test fun moduleUsesPowerAndKeepsItsColour() {
        val design=Project().say("add a battery").say("add an LED").say("make it purple")
            .say("add a wire").say("wire the LED to the battery")
        val preview=design.simulation()
        assertEquals("Wire",design.parts.last().shape)
        assertEquals("Battery",design.current!!.ratings.source)
        assertTrue(preview.report.contains("LED • lit"))
        assertTrue(preview.runtimeSeconds.isFinite())
        assertNotEquals(design.faces(),preview.scene.faces())
        assertEquals(0f,design.say("switch the LED off").simulation().scene.current!!.output,0f)
        val limited=design.copy(selected=0).change { it.copy(ratings=Ratings(amps=.01f)) }
        assertFalse(limited.simulation().report.contains("LED • lit"))
        assertTrue(limited.remove().simulation().report.contains("select a battery"))
    }

    @Test fun generateFromChatIsAWorkshopCommand() {
        for (request in listOf("Generate this model in the workshop","Generate that model in Workshop",
            "Can you generate this model in the workshop?")) {
            assertEquals("draft",spokenBuild(requestBody(request),false)?.verb)
        }
    }

    @Test fun untouchedCylinderFacesArePreserved() {
        val scene=Project(yaw=0f,pitch=0f).add("Cylinder")
        val face=scene.faces().last { it.contains(.01f,.01f) }
        val cut=scene.carve(face,.01f,.01f,10f,true).first
        val side=scene.faces().filter { it.vertices.all { v -> v.x>.2f } }
        assertTrue(side.isNotEmpty())
        assertTrue(cut.faces().containsAll(side))
        assertFalse(cut.faces().any { it.contains(.01f,.01f) })
    }
}
