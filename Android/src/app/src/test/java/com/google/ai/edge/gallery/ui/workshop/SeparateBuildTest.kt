package com.google.ai.edge.gallery.ui.workshop

import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

internal suspend fun WorkshopState.awaitSave() {
    withTimeout(5000) { while(saving) delay(1) }
}

class SeparateBuildTest {
    @get:Rule val folder=TemporaryFolder()

    @Test fun repeatedBuildsAreSavedSeparately()=runBlocking {
        val disk=ProjectLibrary(folder.root.resolve("library"))
        val state=WorkshopState(disk,this){true}
        state.visible=true
        val before=Project().add("Cube")
        state.project=before
        state.name="Atlas"
        for(request in listOf("Build a tilting camera with a sensor",
            "Build a tilting camera with a sensor in a new project",
            "In another project, build a tilting camera with a sensor")) {
            state.command(request,true)
            state.awaitSave()
            assertEquals(1,state.project.parts.count { it.shape=="Camera" })
            assertTrue(state.project.parts.none { it.shape=="Cube" })
        }
        assertEquals(before,disk.read()["Atlas"])
        assertEquals(4,disk.read().size)
        assertEquals("Tilting camera with a sensor 3",state.name)
        state.command("Add a sphere")
        assertEquals("Sphere",state.project.current!!.shape)
        assertEquals(4,state.library.size)
        state.command("build a rover in a new project")
        state.awaitSave()
        assertTrue(disk.read().values.any { it.current?.shape=="Sphere" })
        assertEquals(4,state.project.parts.count { it.shape=="Wheel" })
        val rover=state.project
        state.command("Build it in a new project",true)
        state.awaitSave()
        assertEquals("Rover 2",state.name)
        assertEquals(rover,disk.read()["Rover 2"])
    }
}
