package com.google.ai.edge.gallery.ui.workshop

import org.junit.Assert.*
import org.junit.Test

class PlaybackPreviewTest {
    @Test fun speechLimitsWorkWithoutChangingTime() {
        assertTrue(previewDue(-1f,0f,true))
        assertFalse(previewDue(0f,.016f,true))
        assertTrue(previewDue(0f,.033f,true))
        assertTrue(previewDue(0f,.016f,false))
        val scene=Project().generate("rover")!!.simulation().scene
        val renderer=PreviewRenderer(scene)
        for(time in listOf(.016f,.05f,.123f,.84f)) {
            val frame=renderer.frame(time)
            assertNull(frame.collision)
            assertEquals(scene.faces(time),frame.faces)
        }
    }

    @Test fun orbitAndEditKeepExactPickingGeometry() {
        val cache=EditFaces()
        val scene=Project().generate("arm")!!
        val turned=scene.copy(yaw=37f,pitch=-15f)
        val painted=turned.change { it.copy(colour="purple") }
        for(p in listOf(scene,turned,painted,painted.remove(),scene))
            assertEquals(p.faces(),cache.render(p))
    }
}
