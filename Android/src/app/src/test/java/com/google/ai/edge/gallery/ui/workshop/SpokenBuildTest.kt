package com.google.ai.edge.gallery.ui.workshop

import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SpokenBuildTest {
    @get:Rule val folder=TemporaryFolder()
    private fun bench(scope: CoroutineScope)=WorkshopState(ProjectLibrary(folder.root.resolve("voice")),scope) { true }

    @Test fun handsFreeConversation() = runBlocking {
        val state=bench(this)
        state.answer={ error("Should edit directly") }
        state.command("Hey Jarvis, open work shop",true)
        assertTrue(state.listening())
        state.command("Can you please build me a black steel cylinder with a red triangle on top and a ring at the bottom of the cylinder?",true)
        state.awaitSave()
        assertEquals(state.message,3,state.project.parts.size)
        val (base,top,bottom)=state.project.parts
        assertEquals("Steel",base.material)
        assertEquals("black",base.colour)
        assertEquals("red",top.colour)
        assertTrue(top.y>base.y && bottom.y<base.y)
        state.command("Make the triangle 5 millimetres taller",true)
        assertEquals(top.height+.1f,state.project.current!!.height,.001f)
        state.command("That's finished",true)
        assertFalse(state.listening())
    }

    @Test fun openingAndBuildingTogether() = runBlocking {
        val state=bench(this)
        state.command("Open workshop and build a robotic arm",true)
        state.awaitSave()
        assertTrue(state.project.parts.map { it.name }.containsAll(arm().map { it.name }))
        assertTrue(state.project.parts.any { it.shape=="Servo" })
        state.command("Add two wheels",true)
        assertEquals(2,state.project.parts.count { it.shape=="Wheel" })
        state.command("Ad a try angle",true)
        assertEquals("Triangle",state.project.current!!.shape)
        assertEquals("Ad a try angle",state.lastRequest)
        state.command("undo",true)
        assertEquals("Wheel",state.project.current!!.shape)
    }

    @Test fun conversationShortcutFromChat() = runBlocking {
        val state=bench(this)
        state.history={ listOf("User: A cylinder supporting a sphere") }
        state.plan={ "add a cylinder\nadd a sphere on top of the cylinder" }
        assertTrue(state.command("Do this model on workshop",true))
        yield()
        assertEquals(2,state.project.parts.size)
        assertTrue(state.listening())
    }

    @Test fun multiPartPlanIsValidatedAndUndoable() = runBlocking {
        val state=bench(this)
        state.command("open workshop",true)
        state.answer={ prompt ->
            assertFalse(prompt.contains("Give advice only"))
            "1. Add a cube\n2. Add a cone on top of the cube\n3. Make it red"
        }
        state.command("Design a little house",true)
        yield()
        assertEquals("proposal",state.confirm?.verb)
        assertTrue(state.project.parts.isEmpty())
        state.command("yes",true)
        state.awaitSave()
        assertEquals("red",state.project.current!!.colour)
        assertTrue(state.project.current!!.y>0f)
        state.command("undo",true)
        assertTrue(state.project.parts.isEmpty())
        assertNull(state.project.proposedEdit("add a cube\ndelete it"))
        assertNull(state.project.proposedEdit("add a cube\nmove the missing part right by 5 mm"))
    }

    @Test fun compoundRequestNeverFallsThroughToChat() = runBlocking {
        val state=bench(this)
        state.answer={ "add a cube\nadd a pyramid on top of the cube" }
        assertTrue(state.command("Open Workshop and design a little house",true))
        yield()
        assertTrue(state.listening())
        assertEquals("proposal",state.confirm?.verb)
        state.command("yes",true)
        state.awaitSave()
        assertEquals(2,state.project.parts.size)
        state.command("Wider",true)
        assertTrue(state.project.current!!.width>1f)
    }

    @Test fun historyFallbackKeepsRelativePlacement() = runBlocking {
        val state=bench(this)
        state.history={ listOf("User: I want a blue cylinder with a triangle on top","Assistant: Add a ring") }
        state.plan={ "" }
        state.command("Open workshop and design that model",true)
        yield()
        assertEquals(2,state.project.parts.size)
        assertEquals("blue",state.project.parts.first().colour)
        assertTrue(state.project.parts.last().y>0f)
    }
}
