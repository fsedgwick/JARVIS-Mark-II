package com.google.ai.edge.gallery.ui.workshop

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.*
import org.junit.Test

class SnappingTest {
    private val part = Part("Moving")
    private val anchor = Part("Base",x=2f,y=2f,z=.5f)
    private val bench = Project(listOf(part,anchor),0,yaw=0f,pitch=0f)

    @Test fun alignsIndependentAxesAndReleasesBeyondThreshold() {
        val targets = SnapTargets(bench,.1f)
        val snap = targets.align(part.copy(x=.05f,y=2.06f))
        assertTrue(snap.alignedX && snap.alignedY)
        assertEquals(0f,snap.part.x,.0001f)
        assertEquals(2f,snap.part.y,.0001f)
        val free = part.copy(x=.11f,y=.5f)
        assertEquals(SnapResult(free),targets.align(free))
        assertTrue(targets.align(free.copy(x=1.96f)).alignedX)
        assertFalse(targets.align(free.copy(x=1.96f)).alignedY)
    }

    @Test fun rotatedCameraKeepsDepthOnCentreSnapResult() {
        val scene = bench.copy(yaw=-37f,pitch=25f)
        val view = BenchView(scene.yaw,scene.pitch)
        val raw = view.move(part,Offset(.03f,.45f))
        val result = SnapTargets(scene,.06f).align(raw)
        assertTrue(result.alignedX)
        assertFalse(result.alignedY)
        assertEquals(0f,view.center(result.part).x,.0001f)
        assertEquals(.45f,view.center(result.part).y,.0001f)
        val expected = view.move(part,Offset(0f,.45f))
        assertEquals(expected.z,result.part.z,.0001f)
    }

    @Test fun docksAtTrueBoundsInAllFourDirections() {
        val scene = bench.change { it.copy(width=2f,rz=90f) }.copy(yaw=-30f,pitch=22f)
        val targets = SnapTargets(scene,.1f)
        for (side in listOf("top","bottom","left","right")) {
            val expected = scene.place(1,side)!!.current!!
            val result = targets.align(expected.copy(x=expected.x+.04f))
            assertEquals(expected,result.part)
            assertEquals("$side of Base",result.dock)
        }
    }

    @Test fun linkedChildrenAreNotSnapTargetsAndFollowParent() {
        val scene = bench.copy(links=listOf(Link("Base","Moving","fixed")))
        val raw = part.copy(x=2.03f,y=3.02f)
        assertEquals(SnapResult(raw),SnapTargets(scene,.1f).align(raw))
        val aligned = SnapTargets(scene,.1f).align(raw.copy(x=.04f))
        val moved = scene.change { aligned.part }.follow(scene)
        assertEquals(2f,moved.parts[1].x,.0001f)
        assertEquals(5.02f,moved.parts[1].y,.0001f)
    }

    @Test fun voiceToggleOnlyWorksInWorkshop() {
        assertNull(workshopCommand("Turn off snapping",false))
        assertEquals("off",workshopCommand("Turn off snapping",true)?.value)
        assertEquals("on",workshopCommand("Switch snapping on",true)?.value)
    }
}
