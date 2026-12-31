package com.google.ai.edge.gallery.ui.workshop

import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class WorkshopIntentTest {
    @get:Rule val folder=TemporaryFolder()
    @Test fun spokenRequestsStayInEditor()=runBlocking {
        val state=WorkshopState(ProjectLibrary(folder.root.resolve("bench")),this){true}
        assertTrue(state.command("Can you help me generate a 3D model of a robotic arm inside the workshop?",true))
        assertTrue(state.project.parts.any { it.shape=="Servo" })
        state.command("undo")
        state.command("Inside the workshop, could you help me build a tilting camera with a sensor?",true)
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
        assertEquals(2,state.project.parts.size)
        val before=state.project
        state.plan={"Delete it"}
        state.command("Help me generate a clock")
        yield()
        assertNull(state.confirm)
        assertEquals(before,state.project)
    }
}
