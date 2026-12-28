package com.google.ai.edge.gallery.ui.workshop

import androidx.compose.ui.geometry.Offset
import com.google.ai.edge.gallery.ui.llmchat.arithmeticAnswer
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class InteractionTest {
    @get:Rule val folder=TemporaryFolder()

    @Test fun arithmeticUsesTheEntireQuestion() {
        assertEquals("3611", arithmeticAnswer("What is 157 multiplied by 23?"))
        assertEquals("3611", arithmeticAnswer("157 × 23"))
        assertEquals("0.3", arithmeticAnswer("Calculate 0.1 plus 0.2"))
        assertEquals("-5", arithmeticAnswer("2 minus 7"))
        assertEquals("0.5", arithmeticAnswer("1 divided by 2"))
        assertTrue(arithmeticAnswer("5/0")!!.contains("undefined"))
        assertNull(arithmeticAnswer("What is 2 times 3 plus 5?"))
        assertNull(arithmeticAnswer("Build a 3 x 4 grid"))
    }

    @Test fun voiceWorksAcrossTheCatalogue() {
        for (shape in shapes) {
            val action=workshopCommand(", could you please add another $shape for me?",true)
            assertEquals(shape,action?.value)
            assertEquals("add",action?.verb)
        }
    }

    @Test fun questionsStayInTheCurrentWorkspace() = runBlocking {
        val state=WorkshopState(ProjectLibrary(folder.root.resolve("projects")),this) { true }
        val prompts=mutableListOf<String>()
        val spoken=mutableListOf<String>()
        state.answer={ prompts.add(it); "Use a fixed joint." }
        state.speak={ spoken.add(it) }
        assertFalse(state.command("What should I use?"))
        state.command("open workspace")
        state.command(", add a steel cylinder into the workspace please.")
        assertEquals("Cylinder",state.project.current?.name)
        assertTrue(state.command("How heavy is it?"))
        assertTrue(state.message.startsWith("Cylinder is Steel"))
        assertTrue(state.command("How should I connect it?",true))
        yield()
        assertTrue(prompts.single().contains("Selected: Cylinder"))
        assertTrue(prompts.single().contains("Steel"))
        assertEquals("Use a fixed joint.",spoken.single())
        state.command("Why that one?")
        yield()
        assertTrue(prompts.last().contains("Use a fixed joint."))
        state.command("157 times 23",true)
        assertEquals("3611",spoken.last())
        state.command("close workspace")
        state.command("confirm")
        assertFalse(state.command("How should I connect it?"))
    }

    @Test fun gripsScaleAndTurnOnlyTheTarget() {
        val scene=Project().add("Cube").add("Ring")
        val handles=scene.faces().handles(1,Offset(300f,300f),100f,1f)!!
        val part=scene.current!!
        for (corner in handles.corners) {
            assertEquals(corner,handles.hit(corner,21f))
            val larger=handles.transform(part,corner,corner-handles.center)
            assertEquals(part.width*2,larger.width,.001f)
            assertEquals(part.height*2,larger.height,.001f)
            assertEquals(part.depth*2,larger.depth,.001f)
            assertEquals(part.x,larger.x,0f)
        }
        assertNull(handles.hit(handles.center,21f))
        val arm=handles.rotate-handles.center
        val turned=handles.transform(part,handles.rotate,Offset(-arm.y,arm.x)-arm)
        assertEquals(-90f,turned.rz,.001f)
        assertEquals(part.width,turned.width,0f)
    }
}
