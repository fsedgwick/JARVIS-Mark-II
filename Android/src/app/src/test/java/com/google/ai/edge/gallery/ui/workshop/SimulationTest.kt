package com.google.ai.edge.gallery.ui.workshop

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SimulationTest {
    @get:Rule val folder=TemporaryFolder()

    @Test fun sampledContactsDistinguishTouchAndOverlap() {
        val a=Part("A")
        val b=Part("B",x=1f)
        assertTrue(Project(listOf(a,b)).contacts(0f).isEmpty())
        assertTrue(Project(listOf(a,b.copy(rz=45f))).contacts(0f).isNotEmpty())
        val moving=Project(listOf(a,b.copy(x=1.4f)),links=listOf(Link("B","","slider","x",30f,-50f)))
        assertTrue(moving.contacts(0f).isEmpty())
        assertTrue(moving.contacts(.5f).isNotEmpty())
    }

    @Test fun gravityTorqueAndStall() {
        val driver=hardware("Motor").single().copy(rz=90f)
        val load=Part("Load",y=2f,material="Steel")
        val scene=Project(listOf(driver,load),links=listOf(Link("Load","Motor","fixed")))
        val expected=load.grams/1000*.1f*9.80665f
        assertEquals(expected,scene.requiredTorque(driver,0f),.0001f)
        assertTrue(scene.requiredTorque(driver,50f)>expected)
        val run=scene.simulation()
        assertTrue(run.report.contains("Stalled"))
        assertEquals(0f,run.scene.links.first { it.child=="Motor" }.speed,0f)
        assertEquals(0f,scene.requiredTorque(driver.copy(rz=0f),0f),.0001f)
    }

    @Test fun parallelLoadsAndVoltageLimits() {
        val scene=Project().add("Motor").add("Fan").add("Battery")
        fun supply(v: Float,a: Float)=scene.change { it.copy(ratings=Ratings(voltage=v,amps=a)) }.simulation()
        assertEquals(36000f,supply(6f,3f).runtimeSeconds,.01f)
        assertTrue(supply(6f,3f).report.contains("600.0 min"))
        assertTrue(supply(12f,3f).report.contains("Overvoltage"))
        val overload=supply(6f,.15f)
        assertTrue(overload.report.contains("over current limit"))
        assertTrue(overload.scene.links.all { it.speed==0f })
        assertTrue(supply(3f,3f).scene.links.all { it.speed==25f })
    }

    @Test fun removingExplicitBatteryDisconnectsThatDrive() {
        val scene=Project().add("Motor").change { it.copy(ratings=Ratings(source="Battery")) }.add("Battery")
        val replaced=scene.remove().add("Battery")
        assertTrue(replaced.simulation().report.contains("Select a battery"))
        assertEquals(0f,replaced.simulation().scene.links.single().speed,0f)
    }

    @Test fun continuousCurvedGroovesAndSlotsPersist() {
        val scene=Project(yaw=0f,pitch=0f).add("Cube")
        val face=scene.faces().first { it.contains(0f,0f) }
        val trail=listOf(StrokeHit(face,.25f,-.25f),StrokeHit(face,.25f,.25f))
        val groove=scene.carve(face,-.25f,-.25f,8f,false,trail).first
        val slot=scene.carve(face,-.25f,-.25f,8f,true,trail).first
        assertTrue(groove.total<scene.total && groove.total>slot.total)
        assertTrue(slot.faces().none { it.contains(0f,-.25f) || it.contains(.25f,0f) })
        assertTrue(slot.faces().any { it.contains(0f,0f) })
        val library=ProjectLibrary(folder.root.resolve("test"))
        library.save("slot",slot)
        assertEquals(slot,library.read()["slot"])
    }

    @Test fun cutHousingKeepsShaftAnimated() {
        val scene=Project(yaw=0f,pitch=0f).add("Motor")
        val face=scene.faces().last { it.contains(.01f,.01f) }
        val cut=scene.carve(face,.01f,.01f,12f,true).first.withDrives()
        assertTrue(cut.total<scene.total)
        assertNotEquals(cut.faces(0f),cut.faces(.4f))
    }
}
