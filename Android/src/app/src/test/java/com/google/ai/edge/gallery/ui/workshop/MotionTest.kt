package com.google.ai.edge.gallery.ui.workshop

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import kotlin.math.*

class MotionTest {
    @get:Rule val folder=TemporaryFolder()
    private fun action(text:String)=requireNotNull(workshopCommand(text,true)) { text }
    private fun Project.say(text:String)=edit(action(text)).first
    private fun Project.part(name:String)=parts.first { it.name==name }
    private fun distance(a:Part,b:Part)=sqrt((a.x-b.x).pow(2)+(a.y-b.y).pow(2)+(a.z-b.z).pow(2))

    @Test fun jointAndClawRemainAttachedThroughMotion() {
        val original=Project().add("Arm")
        val raised=original.say("Hey Jarvis, move the arm up 30 degrees")
        val swung=raised.say("move the robotic arm left 45 degrees")
        assertTrue(raised.part("Wrist").y>original.part("Wrist").y)
        assertTrue(swung.part("Wrist").z<0)
        val closed=swung.say("close the claw")
        val opened=closed.say("open the gripper")
        fun gap(p:Project)=distance(p.part("Top claw"),p.part("Bottom claw"))
        assertEquals(.12f,gap(closed),.001f)
        assertTrue(gap(opened)>gap(closed))
        val half=Transition(original,raised,action("raise the arm")).frame(.5f)
        for (p in listOf(half,raised,swung,opened,opened.say("lower the arm"))) {
            assertEquals(1.33f,distance(p.part("Elbow"),p.part("Wrist")),.0001f)
            assertEquals(original.part("Base").x,p.part("Base").x)
        }
        val restored=swung.say("move arm right 45 degrees").say("move arm down 30 degrees")
        assertEquals(0f,distance(original.part("Wrist"),restored.part("Wrist")),.0001f)
    }

    @Test fun oneArmDoesNotMoveTheOtherOrLegacyAssemblies() {
        val old=Project(arm(),selected=0)
        assertNotEquals(old,old.say("raise arm"))
        val pair=old.add("Arm")
        val raised=pair.say("raise the arm")
        assertEquals(old.parts,raised.parts.take(8))
        assertNotEquals(pair.parts,raised.parts)
    }

    @Test fun turnsAreIndependentOfCameraAndPersist() {
        val p=Project().add("Triangle")
        val q=p.say("rotate it 90 degrees").say("flip it").say("twist it 45 degrees").say("resize it to 150 percent")
        assertEquals(p.yaw,q.yaw)
        assertEquals(90f,q.current!!.rz,0f)
        assertEquals(180f,q.current!!.rx,0f)
        assertEquals(45f,q.current!!.ry,0f)
        assertEquals(1.5f,q.current!!.height,.001f)
        assertNotEquals(p.faces(),q.faces())
        assertNotEquals(q.yaw,q.say("rotate the view 15 degrees").yaw)
        assertEquals(q,Json.decodeFromString<Map<String,Project>>(projectDocument("Demo",q))["Demo"])
    }

    @Test fun fuzzyAndRelatedPartsAreAddableByVoice() {
        assertTrue(searchParts("motor").containsAll(listOf("Motor","Servo","Stepper")))
        assertTrue("Motor" in searchParts("motr"))
        assertTrue("Cylinder" in searchParts("cylidner"))
        for (name in catalogue.keys) {
            assertEquals(name,action("add a $name").value)
            assertTrue(Project().add(name).faces().isNotEmpty())
        }
        val m=Project().say("add a servo motor")
        val rotated=m.say("turn the motor 90 degrees")
        assertEquals(1,m.parts.size)
        assertEquals(m.current!!.copy(output=90f),rotated.current)
        assertNotEquals(m.faces(),rotated.faces())
    }

    @Test fun previouslySavedServoKitsStillMove() {
        val m=Project(listOf(Part("Servo",kit="Servo#1"),Part("Shaft","Cylinder",kit="Servo#1"),
            Part("Horn",x=.28f,kit="Servo#1")),selected=0)
        val rotated=m.say("turn the motor 90 degrees")
        assertEquals(m.current,rotated.current)
        assertNotEquals(m.part("Horn").z,rotated.part("Horn").z)
    }

    @Test fun fileActionsPreserveOtherProjectsAndRejectDuplicates() {
        val disk=ProjectLibrary(folder.root.resolve("library.json"))
        val p=Project().add("Servo")
        disk.save("Main",p)
        disk.save("Backup",Project().add("Sphere"))
        assertTrue(runCatching { disk.manage("Main","backup") }.isFailure)
        disk.manage("Main","Drive")
        assertEquals(p,disk.read()["Drive"])
        assertEquals(setOf("Backup"),disk.manage("Drive",null).keys)
    }

    @Test fun spokenEditsApplyInAnExistingProjectEvenWhenSpeechIsUnavailable()=runBlocking {
        val disk=ProjectLibrary(folder.root.resolve("library.json"))
        disk.save("Atlas",Project().add("Cube"))
        val state=WorkshopState(disk,this) { true }
        state.load()
        state.command("open project Atlas",true)
        state.speak={false}
        state.command("add a motor to project Atlas",true)
        assertEquals("Motor",state.project.current!!.name)
        state.command("rotate the cube 60 degrees",true)
        assertEquals(60f,state.project.part("Cube").rz,.01f)
        assertEquals(0f,disk.read().getValue("Atlas").current!!.rz,0f)
    }
}
