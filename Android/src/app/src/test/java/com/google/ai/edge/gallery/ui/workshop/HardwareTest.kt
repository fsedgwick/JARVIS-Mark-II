package com.google.ai.edge.gallery.ui.workshop

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.Rule
import org.junit.rules.TemporaryFolder

class HardwareTest {
    @get:Rule val folder=TemporaryFolder()

    @Test fun cachedEditsMatchFreshProjection() {
        val cache=EditFaces()
        val p=Project().add("Camera").add("Controller").add("Frame")
        val first=cache.render(p)
        assertSame(first,cache.render(p.copy(zoom=2f,selected=0)))
        for (next in listOf(p.change { it.copy(x=3f) },p.remove(),p.copy(yaw=75f))) {
            assertEquals(next.faces(),cache.render(next))
        }
    }

    @Test fun naturalPartNames() {
        for ((phrase,shape) in extraNames) {
            assertEquals(phrase,shape,workshopCommand("add a $phrase",true)?.value)
            assertTrue(phrase,shape in searchParts(phrase))
        }
    }

    @Test fun eachComponentHasOneSelectableMesh() {
        for (shape in hardwareSizes.keys) {
            val scene=Project().add(shape)
            assertEquals(shape,scene.parts.single().shape)
            assertTrue(shape,scene.faces().size>3)
            assertTrue(scene.faces().all { it.index==0 })
            assertTrue(scene.total>0f)
            assertTrue(scene.remove().parts.isEmpty())
        }
    }

    @Test fun housingsStayStillAndOutputsMove() {
        for (shape in drives) {
            val scene=Project().add(shape).withDrives()
            val part=scene.parts.single()
            assertEquals(part.mesh(0f).first(),part.mesh(.21f).first())
            assertNotEquals(shape,scene.faces(0f),scene.faces(.42f))
        }
        val claw=Project().add("Claw")
        val closed=claw.edit(workshopCommand("close the claw",true)!!).first
        assertNotEquals(claw.faces(),closed.faces())
    }

    @Test fun fixedLoadFollowsTiltedShaft() {
        val scene=Project().add("Motor").change { it.copy(rz=90f) }.add("Gear")
            .edit(workshopCommand("connect gear to motor",true)!!).first.withDrives()
        assertEquals(0f,scene.current!!.y,.001f)
        assertTrue(scene.current!!.x<0f)
        assertEquals(90f,scene.current!!.rz,0f)
        val turn=scene.transforms("Gear",.5f).single()
        val tip=turn(Vertex(0f,1f,0f))
        assertEquals(-1f,tip.z,.001f)
        assertEquals(0f,tip.y,.001f)
        assertTrue(scene.transforms("Motor",.5f).isEmpty())
    }

    @Test fun wheelMountAndArmPreview() {
        val scene=Project().add("Motor").add("Wheel")
        val mounted=scene.edit(workshopCommand("attach a motor to the wheel",true)!!).first
        assertEquals("Motor",mounted.links.single().parent)
        assertEquals("Wheel",mounted.links.single().child)
        assertEquals(0f,mounted.current!!.x,.001f)
        assertTrue(mounted.current!!.y>0)
        val arm=Project().add("Arm")
        assertTrue(arm.hasFreeArm())
        assertNotEquals(arm.parts,arm.previewArms(.5f).parts)
        assertEquals(arm.selected,arm.previewArms(.5f).selected)
    }

    @Test fun weightLimitsAndPreview() = runBlocking {
        val disk=ProjectLibrary(folder.root.resolve("projects"))
        val state=WorkshopState(disk,this) { true }
        state.command("Add a motor")
        assertTrue(state.project.weightCheck().contains("Set a target"))
        state.command("Set the target weight between 1 and 2 grams")
        assertTrue(state.project.weightCheck().contains("Too heavy"))
        state.command("Set weight range to 200 and 300 grams")
        assertTrue(state.project.weightCheck().contains("Too light"))
        state.command("Set weight range to 0 and 300 grams")
        val original=state.project
        assertTrue(original.weightCheck().contains("Within"))
        state.command("Run simulation")
        assertTrue(state.running)
        state.command("Stop simulation")
        assertFalse(state.running)
        assertEquals(original,state.project)
        disk.save("Machine",original)
        assertEquals(original,disk.read()["Machine"])
    }
}
