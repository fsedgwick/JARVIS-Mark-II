package com.google.ai.edge.gallery.ui.workshop

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import org.junit.Assert.*
import org.junit.Test

class LabTest {
    private val cube=Project(listOf(Part("Block",material="Oak")))
    @Test fun referenceKeepsBaseAndMapsMillimetres() {
        val view=scaleFrame(cube.copy(yaw=0f,pitch=0f).faces(),IntSize(800,600),Offset.Zero,1f)!!
        val scaled=view.calibrated(300f)
        assertEquals(150f,scaled.scale,.001f)
        assertEquals(view.origin.y+view.scale/2,scaled.origin.y+scaled.scale/2,.001f)
    }
    @Test fun loadingAndWater() {
        assertTrue(cube.evaluateLab(Trial.Water,Conditions()).text.contains("Floats"))
        assertTrue(cube.evaluateLab(Trial.Water,Conditions(load=1f)).text.contains("Sinks"))
        assertTrue(cube.evaluateLab(Trial.Gravity,Conditions(gravity=10f,load=1f)).text.contains("10.9 N"))
        assertTrue(cube.evaluateLab(Trial.Temperature,Conditions(temperature=40f,expansion=10f)).text.contains("10.0 µm"))
    }
    @Test fun reportsStressWindAndOverlap() {
        val thin=Project(listOf(Part("Beam",height=.02f)))
        assertTrue(thin.evaluateLab(Trial.Structure,Conditions(load=10f)).text.contains("over limit"))
        assertTrue(cube.evaluateLab(Trial.Balance,Conditions(wind=-30f,friction=0f)).text.contains("slide risk"))
        val pair=Project(listOf(Part("A"),Part("B")))
        assertTrue(pair.evaluateLab(Trial.Collision,Conditions()).text.contains("A / B"))
    }
    @Test fun allTestsPreserveDesign() {
        val arm=Project(components("Arm"))
        val original=arm.toString()
        Trial.entries.forEach {
            val result=arm.evaluateLab(it,Conditions())
            assertEquals(it.animated,result.simulation!=null)
            assertTrue(result.text.contains("Centre XYZ"))
        }
        assertEquals(original,arm.toString())
    }
    @Test fun labVoice() {
        assertTrue(opensLab("Hey Jarvis, open augmented reality."))
        assertFalse(opensLab("Open workshop"))
        assertEquals(Trial.Motors,spokenTrial("run a motor simulation"))
        assertEquals(Trial.Structure,spokenTrial("show me which components are under too much stress"))
    }
}
