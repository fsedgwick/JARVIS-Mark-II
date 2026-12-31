package com.google.ai.edge.gallery.ui.workshop

import org.junit.Assert.*
import org.junit.Test

class MechanismsTest {
    @get:org.junit.Rule val folder=org.junit.rules.TemporaryFolder()

    @Test fun voiceAndUndo()=kotlinx.coroutines.runBlocking {
        val state=WorkshopState(ProjectLibrary(folder.root.resolve("test")),this){true}
        state.visible=true
        state.command("Build a tilting camera with a sensor",true)
        state.awaitSave()
        assertTrue(state.project.chain("Sensor").any { it.child=="Servo" })
        state.command("undo")
        assertTrue(state.project.parts.isEmpty())
        state.answer={camera}
        state.command("Design a panoramic observatory")
        kotlinx.coroutines.yield()
        assertEquals("proposal",state.confirm?.verb)
        state.command("confirm")
        state.awaitSave()
        assertEquals(Project().applyAssemblyPlan(camera),state.project)
    }

    private val camera="""PART Frame 0 fixed top
PART Bracket 1 spin top
PART Camera 2 tilt front
PART LED 3 fixed right"""

    @Test fun branchingPlan() {
        val scene=Project().applyAssemblyPlan(camera)!!
        assertEquals(scene,draftFrom(camera.lines()).first)
        assertEquals("assemblyPlan",Project().proposedEdit(camera)?.verb)
        assertEquals(listOf("Camera","Servo","Bracket","Motor","Frame"),scene.chain("LED").map { it.parent })
        val sim=scene.simulation()
        assertEquals(2,sim.scene.links.count { it.kind=="motor" && it.speed>0 })
        val off=scene.copy(parts=scene.parts.map { if(it.shape=="Battery") it.copy(ratings=it.ratings.copy(enabled=false)) else it })
        assertTrue(off.simulation().scene.links.none { it.kind=="motor" && it.speed!=0f })
        assertEquals(2,scene.applyAssemblyPlan(camera)!!.parts.filter { it.shape=="LED" }.distinctBy { it.ratings.source }.size)
    }

    @Test fun generalRequests() {
        for((text,joint) in mapOf("Build a sliding shelf" to "slider","Build a storage box with a hinged lid" to "hinge",
            "Build a rotating display with a light" to "motor","Build a tilting camera with a sensor" to "motor")) {
            val scene=Project().generate(requireNotNull(assemblyRequest(text)) { text })!!
            assertTrue(scene.links.any { it.kind==joint })
            assertEquals(joint=="motor",scene.parts.any { it.shape=="Battery" })
            assertNotEquals(scene.faces(0f),scene.faces(.4f))
            assertEquals(scene.parts.size,scene.exploded().parts.size)
        }
    }

    @Test fun invalidPlansFailTogether() {
        for(extra in listOf("PART Gear 5 spin top","PART Cube 1 fixed top","Delete it","PART Unknown 1 fixed left")) {
            val plan="$camera\n$extra"
            assertNull(Project().proposedEdit(plan))
            assertTrue(draftFrom(plan.lines()).first.parts.isEmpty())
        }
        assertNull(Project(List(26){Part("Box $it")}).applyAssemblyPlan(camera))
    }
}
