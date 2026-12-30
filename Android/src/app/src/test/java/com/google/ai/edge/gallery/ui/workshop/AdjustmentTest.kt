package com.google.ai.edge.gallery.ui.workshop

import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AdjustmentTest {
    @get:Rule val folder=TemporaryFolder()
    private fun bench(scope: CoroutineScope)=WorkshopState(ProjectLibrary(folder.root.resolve("test")),scope) { true }.apply {
        visible=true
        project=Project().add("Cylinder")
    }

    @Test fun armInspectionUsesLocalCommandsAndPreservesAssembly() = runBlocking {
        val state=bench(this)
        state.answer={ error("No model needed") }
        state.command("Add a robotic arm",true)
        val original=state.project
        state.command("Show exploded view",true)
        assertTrue(state.explode)
        assertNotEquals(original.parts,original.exploded().parts)
        assertEquals(original,state.project)
        state.command("Show wireframe",true)
        assertTrue(state.wireframe)
        state.command("Show arm controls",true)
        assertEquals("Motion",state.tool)
        state.command("Reassemble",true)
        assertFalse(state.explode)
        state.command("Show top view",true)
        assertEquals(90f,state.project.pitch)
        assertTrue(original.sameDesign(state.project))
    }

    @Test fun changedPartsBlockFollowThrough() = runBlocking {
        val state=bench(this)
        state.answer={ "Use paint." }
        state.command("How do I make it red?")
        val changed=state.project.add("Sphere")
        state.project=changed
        yield()
        state.command("You do it")
        assertEquals(changed,state.project)
        assertNull(state.confirm)
    }

    @Test fun followThroughKeepsOriginalTarget() = runBlocking {
        val state=bench(this)
        state.project=state.project.add("Cube").copy(selected=0)
        state.answer={ "Choose the red paint." }
        state.command("How do I make it red?",true)
        state.project=state.project.copy(yaw=52f,selected=1)
        yield()
        assertEquals("Choose the red paint.",state.message)
        state.command("Can you do it yourself?",true)
        assertEquals("red",state.project.parts.first().colour)
        assertNotEquals("red",state.project.parts.last().colour)
        assertEquals(52f,state.project.yaw)
    }

    @Test fun approvalSurvivesNavigation() = runBlocking {
        val state=bench(this)
        state.project=state.project.add("Cube").copy(selected=0)
        state.answer={ "make it red" }
        state.command("Rework the finish",true)
        state.project=state.project.copy(zoom=2f,selected=1)
        yield()
        assertEquals("proposal",state.confirm?.verb)
        state.project=state.project.copy(pitch=15f)
        state.command("You do it yourself",true)
        assertEquals("red",state.project.parts.first().colour)
        assertEquals(2f,state.project.zoom)
    }

    @Test fun ordinaryRequestsEditImmediatelyAndUndo() = runBlocking {
        val state=bench(this)
        state.answer={ error("Expected a direct edit") }
        fun part()=state.project.current!!
        state.command("Could you adjust the diameter of the cylinder to 3 centimetres please?",true)
        assertEquals(.6f,part().width,.0001f)
        assertEquals(.6f,part().depth,.0001f)
        state.command("Make the cylinder 0.5 millimetres thinner")
        assertEquals(.59f,part().depth,.0001f)
        state.command("Increase its height by 1 cm")
        assertEquals(1.2f,part().height,.0001f)
        state.command("Move it 5 mm to the left and paint it purple")
        assertEquals(-.1f,part().x,.0001f)
        assertEquals("purple",part().colour)
        state.command("Undo")
        assertEquals(0f,part().x,.0001f)
        assertEquals("cyan",part().colour)
        state.command("Change the material of the cylinder to rubber")
        assertEquals("Rubber",part().material)
        state.command("Change the cylinder's colour to black")
        assertEquals("black",part().colour)
        state.command("Make it a little wider")
        assertEquals(.649f,part().width,.0001f)
        state.command("Make it black")
        assertTrue(state.message.startsWith("No change"))
    }

    @Test fun questionsRemainReadOnlyAndEditProposalsRequireConfirmation() = runBlocking {
        val state=bench(this)
        val initial=state.project
        state.answer={ if(it.contains("Give advice only")) "Use a lighter material." else "Make it foam" }
        state.command("How do I make this lighter?")
        yield()
        assertEquals("Use a lighter material.",state.message)
        assertEquals(initial,state.project)
        state.command("Do that")
        yield()
        assertEquals("proposal",state.confirm?.verb)
        assertEquals(initial,state.project)
        state.command("confirm")
        assertEquals("Foam",state.project.current!!.material)
        state.command("undo")
        assertEquals(initial,state.project)
    }

    @Test fun unsafeIncompleteOrStaleEditsCannotChangeScene() = runBlocking {
        val state=bench(this)
        val before=state.project
        for (reply in listOf("Delete it","Save as project Test","Buy parts","Make it blue\nDelete it",
            "To adjust the model, tap Edit.", "Move it up 900 mm")) {
            state.answer={ reply }
            state.command("Adjust this for me")
            yield()
            assertNull(state.confirm)
            assertEquals(before,state.project)
            assertTrue(state.message.startsWith("Nothing changed"))
        }
        state.answer={ "make it red" }
        state.command("Adjust this for me")
        yield()
        state.project=before.add("Sphere")
        state.command("confirm")
        assertEquals(before.add("Sphere"),state.project)
    }

    @Test fun pluralEditsAreAtomicAndRespectPercentages() = runBlocking {
        val state=bench(this)
        val original=Project().add("Wheel").add("Cube").add("Wheel")
        state.project=original
        state.command("Make all the wheels 20 percent wider")
        assertEquals(1.56f,state.project.parts.first().width,.001f)
        assertEquals(1.56f,state.project.parts.last().width,.001f)
        assertEquals(original.parts[1],state.project.parts[1])
        state.command("Undo")
        assertEquals(original,state.project)
        state.command("Adjust the width of the cube by 1 cm")
        assertEquals(1.2f,state.project.parts[1].width,.001f)
    }

    @Test fun staticFaceReusePreservesAnimatedView() {
        val scene=Project().add("Cube").add("Motor").add("Wheel")
            .edit(workshopCommand("connect wheel to motor",true)!!).first.withDrives()
        val fixed=scene.stationaryFaces()
        assertEquals(setOf(0),fixed.keys)
        assertEquals(scene.faces(.33f),scene.faces(.33f,fixed))
    }
}
