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

    @Test fun applyLastSuggestionAndUndo()=runBlocking {
        val state=WorkshopState(ProjectLibrary(folder.root.resolve("advice")),this){true}
        state.visible=true
        val start=Project().add("Cylinder")
        state.project=start
        state.command("How could we make this lighter?",true)
        assertEquals(start,state.project)
        state.command("Do that yourself",true)
        assertTrue(state.project.total<start.total)
        state.command("undo")
        assertEquals(start,state.project)
        state.answer={"I recommend making the cylinder purple."}
        state.command("What colour would you recommend?",true)
        yield()
        state.command("Do that yourself",true)
        assertEquals("purple",state.project.current!!.colour)
        assertNull(state.confirm)
        assertNull(start.adviceEdit("Delete it"))
        assertNull(start.adviceEdit("Make it red or blue"))
    }

    @Test fun closeNamedProjectGoesHomeOnlyAfterConfirmation()=runBlocking {
        val disk=ProjectLibrary(folder.root.resolve("close"))
        val state=WorkshopState(disk,this){true}
        var home=false
        state.returnHome={home=true}
        state.visible=true
        state.command("Build a rover")
        state.awaitSave()
        state.command("Close project Atlas",true)
        assertFalse(home)
        assertTrue(state.visible)
        state.command("Add a cube")
        state.command("Close project Rover",true)
        assertFalse(home)
        assertEquals("closeProject",state.confirm?.verb)
        state.command("cancel")
        assertTrue(state.visible)
        state.command("Hey Jarvis, close project Rover",true)
        state.command("confirm")
        assertTrue(home)
        assertFalse(state.visible)
        assertTrue(state.project.parts.isEmpty())
        assertTrue(disk.read().containsKey("Rover"))
    }
}
