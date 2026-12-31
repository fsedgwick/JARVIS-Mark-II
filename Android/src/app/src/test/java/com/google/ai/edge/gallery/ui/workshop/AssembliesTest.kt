package com.google.ai.edge.gallery.ui.workshop

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AssembliesTest {
    @get:Rule val folder=TemporaryFolder()
    @Test fun poweredKitsUseLiveJointsAndSupply() {
        for(kind in listOf("arm","rover","Gear","Camera")) {
            val scene=Project().generate(kind)!!
            val pack=scene.parts.single { it.shape=="Battery" }
            val sim=scene.simulation()
            assertTrue(sim.report,sim.runtimeSeconds.isFinite())
            val drives=scene.parts.filter { it.shape in electricalDrives }
            assertTrue(drives.isNotEmpty())
            for(part in drives) {
                assertEquals(pack.name,part.ratings.source)
                assertTrue(sim.report,sim.scene.links.any { it.child==part.name && it.kind=="motor" && it.speed!=0f })
            }
            assertNotEquals(sim.scene.faces(0f),sim.scene.faces(.3f))
            val off=scene.copy(parts=scene.parts.map { if(it==pack) it.copy(ratings=it.ratings.copy(enabled=false)) else it }).simulation()
            assertTrue(off.scene.links.filter { it.kind=="motor" }.all { it.speed==0f })
            assertEquals(scene,Json.decodeFromString<Project>(Json.encodeToString(scene)))
        }
    }
    @Test fun expandingWorksEvenWithCoincidentParts() {
        for(camera in listOf("3d","top","side","front")) {
            val scene=Project(List(32) { Part("Box $it") }).cameraView(camera)
            val view=BenchView(scene.yaw,scene.pitch)
            val expanded=scene.exploded()
            val points=expanded.parts.map { view.center(it) }
            for((i,p) in points.withIndex()) {
                assertTrue(points.take(i).all { (it-p).getDistance()>1.73f })
            }
            assertTrue(scene.parts.all { it.x==0f })
        }
    }
    @Test fun stageKeepsUserDesignAndUndo()=runBlocking {
        val state=WorkshopState(ProjectLibrary(folder.root.resolve("test")),this){true}
        state.visible=true
        val before=Project().add("Cube").add("Sphere").copy(links=listOf(Link("Sphere","Cube","fixed")))
        state.project=before
        state.command("Power this model",true)
        val after=state.project
        assertEquals(before.parts,after.parts.take(2))
        assertTrue(after.chain("Sphere").any { it.kind=="motor" })
        state.command("Expand mode",true)
        assertTrue(state.explode)
        state.command("Expand to 50 percent")
        assertEquals(.5f,state.spreadAmount)
        state.command("Collapse the model")
        assertFalse(state.explode)
        assertEquals(after,state.project)
        state.command("undo")
        assertEquals(before,state.project)
    }
    @Test fun customPlansValidateAndCommitTogether()=runBlocking {
        val state=WorkshopState(ProjectLibrary(folder.root.resolve("test")),this){true}
        state.visible=true
        val plan="Build a rover\nAdd a camera on top of the controller\nConnect camera to controller"
        state.answer={plan}
        state.command("Generate a rover with a camera")
        kotlinx.coroutines.yield()
        assertEquals("proposal",state.confirm?.verb)
        assertTrue(state.project.parts.isEmpty())
        state.command("confirm")
        state.awaitSave()
        assertTrue(state.project.chain("Camera").any { it.parent=="Controller" })
        assertEquals(4,state.project.parts.count { it.shape=="Motor" })
        state.command("undo")
        assertTrue(state.project.parts.isEmpty())
        assertNull(state.project.proposedEdit("$plan\nDelete it"))
        assertNull(state.project.proposedEdit("$plan\nSave as test"))
    }

    @Test fun dialogueDraftAndManualMovement()=runBlocking {
        val state=WorkshopState(ProjectLibrary(folder.root.resolve("test")),this){true}
        state.history={listOf("User: Generate a robotic arm with motors and power stuff")}
        state.plan={error("Known model can build locally")}
        state.command("Open workshop and design that model")
        kotlinx.coroutines.yield()
        val before=state.project
        assertEquals(3,before.parts.count { it.shape=="Servo" })
        state.command("Move the arm up")
        assertNotEquals(before.parts.first { it.name=="Wrist" },state.project.parts.first { it.name=="Wrist" })
        assertEquals(before.parts.first { it.name=="Battery" },state.project.parts.first { it.name=="Battery" })
        assertEquals("arm",assemblyRequest("Build a complex motorised robotic arm"))
        assertEquals("Camera",assemblyRequest("Create a rotating camera"))
    }

    @Test fun capacityAndUniqueNames() {
        val scene=Project().generate("rover")!!.generate("rover")!!
        assertEquals(scene.parts.size,scene.parts.distinctBy {it.name}.size)
        assertEquals(2,scene.parts.filter {it.shape=="Motor"}.map {it.ratings.source}.distinct().size)
        assertNull(scene.generate("arm"))
        assertNull(Project(List(27){ Part("Box $it") }).onStage())
        assertNull(assemblyRequest("How can I build a powered robotic arm?"))
        assertNull(assemblyRequest("Build a robotic arm without motors"))
    }
}
