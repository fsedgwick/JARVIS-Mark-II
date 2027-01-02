package com.google.ai.edge.gallery.ui.workshop

import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class WorkshopLaunchTest {
    @get:Rule val folder=TemporaryFolder()
    @Test fun closedBenchOwnsBuilds()=runBlocking {
        val state=WorkshopState(ProjectLibrary(folder.root.resolve("projects")),this){true}
        for((command,shape) in listOf(
            "Hey Jarvis, build a tilting camera with a sensor" to "Camera",
            "Can you help me design a miniature automatic garage door with a motor, a supporting frame and a sensor?" to "Motor",
            "Design a 3D model of a robotic arm" to "Servo",
            "Build a red cylinder" to "Cylinder")) {
            assertFalse(state.visible)
            assertTrue(command,state.command(command,true))
            assertTrue(state.listening())
            state.awaitSave()
            assertTrue(state.message,state.project.parts.any { it.shape==shape })
            state.command("Close project",true)
        }
        assertEquals(4,state.library.size)
    }
    @Test fun unfamiliarRequestAndHistoryStayInWorkshop()=runBlocking {
        val state=WorkshopState(ProjectLibrary(folder.root.resolve("custom")),this){true}
        assertFalse(state.command("How do I build a house?",true))
        assertFalse(state.command("What is the best design for a shed?",true))
        state.answer={"Add a cube\nAdd a pyramid on top of the cube"}
        assertTrue(state.command("Design a little house",true))
        yield()
        assertTrue(state.visible)
        assertEquals("proposal",state.confirm?.verb)
        state.command("yes",true)
        state.awaitSave()
        assertEquals(2,state.project.parts.size)
        state.command("Close project")
        state.history={listOf("User: Build a rover")}
        assertTrue(state.command("Build what we just discussed",true))
        yield()
        assertTrue(state.visible)
        assertEquals(4,state.project.parts.count { it.shape=="Wheel" })
    }
    @Test fun lockedBuildDoesNotFallThrough()=runBlocking {
        val state=WorkshopState(ProjectLibrary(folder.root.resolve("locked")),this){false}
        assertTrue(state.command("Build a rover",true))
        assertFalse(state.visible)
        assertTrue(state.project.parts.isEmpty())
    }

    @Test fun measurementCommandsTakePriorityOnlyOnBoard()=runBlocking {
        val state=WorkshopState(ProjectLibrary(folder.root.resolve("voiceBoard")),this){true}
        val actions=mutableListOf<MeasurementVoice>()
        state.boardCommand={ actions.add(it) }
        assertNull(measurementVoice("Save this as Dagger Lines",false))
        assertNull(measurementVoice("How do I open online measurements?",true))
        assertTrue(state.command("Hey Jarvis, open Online Measurements.",voice=true))
        assertTrue(state.measuring)
        for(text in listOf("Save this a Dagger Lines","Save this as Dagger Lines.","Save these lines as Dagger Lines"))
            assertTrue(state.command(text,voice=true))
        assertEquals(List(3) { MeasurementVoice.Save("Dagger Lines") },actions)
        assertTrue(state.command("Close Online Measurements.",voice=true))
        assertEquals(MeasurementVoice.Close,actions.last())
        assertEquals(MeasurementVoice.Open,measurementVoice("Open Online Measuring Tool",false))
        val locked=WorkshopState(ProjectLibrary(folder.root.resolve("lockedBoard")),this){false}
        assertTrue(locked.command("Open Online Measurements",voice=true))
        assertFalse(locked.measuring)
    }
    @Test fun lineOverlayIsOptInAndDoesNotChangeSavedMeasurements()=runBlocking {
        val state=WorkshopState(ProjectLibrary(folder.root.resolve("lines")),this){true}
        state.visible=true
        state.toggleLines()
        assertFalse(state.showLines)
        val line=DimensionLine(Vertex(0f,0f,0f),Vertex(1f,0f,0f))
        val scene=Project(parts=arm(),measurements=listOf(LineGroup("Length","Top",listOf(line))))
        state.project=scene
        state.explode=true
        state.toggleLines()
        assertTrue(state.showLines)
        assertFalse(state.explode)
        state.toggleLines()
        assertFalse(state.showLines)
        state.toggleLines()
        state.visible=false
        assertFalse(state.showLines)
        assertEquals(scene,state.project)
    }
}
