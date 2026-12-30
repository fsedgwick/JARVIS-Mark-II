package com.google.ai.edge.gallery.ui.workshop

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class HologramTest {
    @get:Rule val folder=TemporaryFolder()
    @Test fun spokenInspectionDoesNotRebuildArm()=runBlocking {
        val state=WorkshopState(ProjectLibrary(folder.root.resolve("test")),this){true}
        state.answer={error("Expected a local command")}
        state.command("Jarvis, bring up my robotic arm",true)
        val arm=state.project
        assertEquals(8,arm.parts.size)
        state.command("Hide controls")
        assertTrue(state.focused)
        state.command("Separate all the components")
        assertTrue(state.explode)
        state.command("Show me the elbow mechanism")
        assertEquals("Elbow",state.project.current?.name)
        assertFalse(state.explode)
        assertEquals(arm.parts,state.project.parts)
        state.command("Reassemble everything and run a simulation")
        assertTrue(state.running)
        state.command("Show controls")
        assertFalse(state.focused)
    }

    @Test fun swapRenamesConnectionsAndCanUndo()=runBlocking {
        val state=WorkshopState(ProjectLibrary(folder.root.resolve("test")),this){true}
        val before=Project().add("Motor").add("Wheel").add("Servo").copy(selected=0,
            links=listOf(Link("Wheel","Motor","fixed"),Link("Motor","","motor")))
        state.visible=true
        state.project=before
        state.command("Replace that motor with a servo",true)
        assertEquals("Servo 2",state.project.current?.name)
        assertEquals("Servo 2",state.project.links.first().parent)
        assertEquals("Servo 2",state.project.links.last().child)
        state.command("undo")
        assertEquals(before,state.project)
    }

    @Test fun savedArmTakesPriorityOverTemplate()=runBlocking {
        val state=WorkshopState(ProjectLibrary(folder.root.resolve("test")),this){true}
        val saved=Project().add("Arm").add("Camera")
        state.library=mapOf("Robotic Arm" to saved)
        state.command("Bring up my robotic arm")
        assertEquals(saved,state.project)
    }
}
