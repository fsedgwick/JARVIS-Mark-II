package com.google.ai.edge.gallery.ui.workshop

import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class WorkshopIntentTest {
    @get:Rule val folder=TemporaryFolder()
    @Test fun spokenPartNames()=runBlocking {
        val state=WorkshopState(ProjectLibrary(folder.root.resolve("parts")),this){true}
        state.visible=true
        state.project=Project().add("Servo").add("Servo").add("LED").add("Cube").add("Panel")
        state.command("Make the servo motor number two red",true)
        assertEquals("red",state.project.parts[1].colour)
        state.command("Move the red servo motor left by 5 mm",true)
        assertEquals(1.05f,state.project.parts[1].x,.001f)
        assertEquals(1,state.project.locate("second servo"))
        assertEquals(2,state.project.locate("L E D"))
        assertEquals(3,state.project.locate("box"))
        assertEquals(4,state.project.locate("solar panel"))
        assertEquals(-1,state.project.locate("servo motor number three"))
        assertEquals(-1,state.project.locate("servo motor"))
        assertTrue(state.project.partHint("servo motor").contains("Servo 2"))
    }
    @Test fun spokenRequestsStayInEditor()=runBlocking {
        val state=WorkshopState(ProjectLibrary(folder.root.resolve("bench")),this){true}
        assertTrue(state.command("Can you help me generate a 3D model of a robotic arm inside the workshop?",true))
        state.awaitSave()
        assertTrue(state.project.parts.any { it.shape=="Servo" })
        state.command("undo")
        state.command("Inside the workshop, could you help me build a tilting camera with a sensor?",true)
        state.awaitSave()
        assertTrue(state.project.parts.any { it.shape=="Camera" })
        state.command("undo")
        state.command("Help me add a red cylinder",true)
        assertEquals("red",state.project.current!!.colour)
        state.command("Can you help me make it wider?",true)
        assertTrue(state.project.current!!.width>1f)
        val before=state.project
        state.command("What can you generate in the workshop?",true)
        assertTrue(state.message.startsWith(workshopHelp))
        state.answer={"I cannot generate anything inside the workshop."}
        state.command("How do I build a rover?",true)
        yield()
        assertTrue(state.message.startsWith(workshopHelp))
        assertEquals(before,state.project)
    }

    @Test fun refusalRetriesWithValidatedDraft()=runBlocking {
        val state=WorkshopState(ProjectLibrary(folder.root.resolve("bench")),this){true}
        state.visible=true
        state.answer={"I can't create models."}
        state.plan={"Add a cube\nAdd a pyramid on top of the cube"}
        state.command("Can you help me design a little house?",true)
        yield()
        assertEquals("proposal",state.confirm?.verb)
        assertTrue(state.project.parts.isEmpty())
        state.command("yes")
        state.awaitSave()
        assertEquals(2,state.project.parts.size)
        val before=state.project
        state.plan={"Delete it"}
        state.command("Help me generate a clock")
        yield()
        assertNull(state.confirm)
        assertEquals(before,state.project)
    }
}
