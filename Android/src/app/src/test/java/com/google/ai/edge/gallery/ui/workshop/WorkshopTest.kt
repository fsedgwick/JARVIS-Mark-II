package com.google.ai.edge.gallery.ui.workshop

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class WorkshopTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun savesMultipleProjectsAndRestoresExactGeometry() {
        val file = folder.newFolder().resolve("workshop.json")
        val bench = ProjectLibrary(file)
        val arm = Project().add("Arm").change { it.copy(width = 3f, colour = "gold") }
            .copy(yaw = 70f, zoom = 1.8f)
        bench.save("Atlas", arm)
        bench.save("Test", Project().add("Cube"))
        val reopened = ProjectLibrary(file).read()
        assertEquals(arm, reopened["Atlas"])
        assertEquals(8, reopened.getValue("Atlas").parts.size)
        assertTrue(runCatching { bench.save("atlas", Project()) }.isFailure)
        assertEquals(arm, bench.read()["Atlas"])
        assertEquals(2, bench.save("atlas", arm.add("Sphere"), replace = true).size)
        assertEquals(9, ProjectLibrary(file).read().getValue("Atlas").parts.size)
    }

    @Test fun tapPicksNearestVisiblePartAndReversesAfterOrbit() {
        val p = Project(listOf(Part("A", z = 1f), Part("B", z = -1f)), yaw = 0f, pitch = 0f)
        fun pick(project: Project) = project.faces().last { it.contains(0f, 0f) }.index
        assertEquals(0, pick(p))
        assertEquals(1, pick(p.copy(yaw = 180f)))
        assertFalse(p.faces().any { it.contains(4f, 5f) })
        for (shape in listOf("Cube","Sphere","Cylinder")) {
            val faces = Project().add(shape).faces()
            assertTrue(faces.any { it.contains(.01f, .01f) })
            assertTrue(faces.all { it.shade.isFinite() })
        }
    }

    @Test fun selectionAndPartLimit() {
        var p = Project().add("Arm").add("Arm")
        assertEquals(16, p.parts.map { it.name }.distinct().size)
        assertEquals("Base 2", p.current?.name)
        p = p.remove()
        assertEquals(15, p.parts.size)
        repeat(25) { p = p.add("Cube") }
        assertEquals(32, p.parts.size)
    }

    @Test fun speechCommandsAreScopedToTheBench() {
        assertEquals(WorkshopAction("add", "Arm"), workshopCommand("Create a model of a robotic arm.", false))
        assertEquals(WorkshopAction("save", "Atlas"), workshopCommand("Save this as Project Atlas", true))
        assertEquals(WorkshopAction("open", "Atlas"), workshopCommand("Open Project Atlas", false))
        assertEquals(WorkshopAction("rotate", "90"), workshopCommand("Rotate it 90 degrees", true))
        assertEquals(WorkshopAction("widen", "base"), workshopCommand("Make the base twice as wide", true))
        assertNull(workshopCommand("Make it blue", false))
        assertNull(workshopCommand("How do I create a cube?", true))
        assertNull(workshopCommand("What is the time?", false))
    }
}
