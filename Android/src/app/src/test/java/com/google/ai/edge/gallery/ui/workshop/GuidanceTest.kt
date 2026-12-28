package com.google.ai.edge.gallery.ui.workshop

import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class GuidanceTest {
    @get:Rule val folder = TemporaryFolder()
    private val discussion = "Can you build this in workspace with all the things we just discussed."
    private val steps = listOf("Add a cylinder","Add a triangle on top of the cylinder",
        "Add a ring to the bottom of the cylinder")
    private fun Project.say(input: String) = edit(requireNotNull(workshopCommand(input,true))).first

    @Test fun guidedConversation() = runBlocking {
        val bench=WorkshopState(ProjectLibrary(folder.root.resolve("projects")),this) { true }
        val replies=mutableListOf<String>()
        bench.speak={ replies.add(it) }
        bench.history={ listOf("User: A cylinder with a triangle and ring") }
        bench.plan={ steps.joinToString("\n") }
        assertTrue(bench.command(discussion,true))
        yield()
        assertTrue(bench.listening())
        assertEquals(3,bench.project.parts.size)
        assertTrue(bench.command("Make the cylinder thinner by 0.5mm",true))
        assertEquals(49.5f,bench.project.parts.first().width*MM,.001f)
        assertEquals(49.5f,bench.project.parts.first().depth*MM,.001f)
        assertTrue(replies.last().contains("Any adjustments"))
        assertTrue(bench.command("Thats finished.",true))
        assertFalse(bench.listening())
        assertFalse(replies.last().contains("Any adjustments"))
        assertTrue(bench.dirty)
    }

    @Test fun massShiftIsVirtualAndPersistent() {
        val scene=draftFrom(steps).first
        val next=scene.say("Make it so the center of gravity more at the tip of the dagger instead of the middle")
        assertTrue(next.centre().y>scene.centre().y)
        assertTrue(next.total>scene.total)
        assertEquals(scene.supplies(Market.AU).single().grams,next.supplies(Market.AU).single().grams,.001f)
        val library=ProjectLibrary(folder.root.resolve("projects"))
        library.save("Demo",next)
        assertEquals(next,library.read()["Demo"])
        val ambiguous=scene.add("Cone")
        assertEquals(ambiguous,ambiguous.say("Move centre of mass towards the tip"))
    }

    @Test fun plannerCanOnlyEditDraft() {
        val (scene,rejected)=draftFrom(steps+listOf("delete cylinder","save as project test","close workshop","start motors","buy parts"))
        assertEquals(5,rejected)
        assertEquals(3,scene.parts.size)
        assertEquals(scene,scene.say("Make the cylinder thinner by 49 mm"))
        assertEquals(listOf("add a cube"),suggestedParts(listOf("User: A cube","Assistant: ring")))
    }

    @Test fun savedMotorKitsGetOneDriveEach() {
        val scene=Project().add("Motor").add("Fan").withDrives()
        assertEquals(2,scene.links.count { it.kind=="motor" })
        assertEquals(scene,scene.withDrives())
        assertNotEquals(scene.faces(),scene.faces(.25f))
    }

    @Test fun nestedJointsAndRigidMotion() {
        val scene=draftFrom(steps).first.say("connect triangle to cylinder with a hinge")
            .say("group ring with triangle")
        assertEquals(listOf("fixed","hinge"),scene.chain("Ring").map { it.kind })
        assertEquals(scene,scene.say("connect cylinder to ring with a slider"))
        assertNotEquals(scene.faces(),scene.faces(.5f))
        val moved=scene.say("move the cylinder right by 10mm").follow(scene)
        assertTrue(moved.parts.all { it.x==.2f })
        assertTrue(scene.copy(selected=1).remove().links.isEmpty())
        assertEquals(50f,workshopCommand("Start the motors at 50% speed",true)!!.amount,0f)
    }

    @Test fun unsavedChangesAndLockAreProtected() = runBlocking {
        var unlocked=true
        val bench=WorkshopState(ProjectLibrary(folder.root.resolve("projects")),this) { unlocked }
        bench.command("Add a cube")
        val before=bench.project
        bench.command(discussion)
        assertEquals("draft",bench.confirm?.verb)
        bench.command("cancel")
        bench.command(discussion)
        bench.history={ listOf("User: ring") }
        bench.plan={ unlocked=false; "add a ring" }
        bench.command("confirm")
        yield()
        assertEquals(before,bench.project)
        assertFalse(bench.listening())
    }
}
