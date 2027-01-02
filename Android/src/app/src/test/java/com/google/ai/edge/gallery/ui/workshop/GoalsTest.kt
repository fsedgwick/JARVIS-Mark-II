package com.google.ai.edge.gallery.ui.workshop

import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class GoalsTest {
    @get:Rule val folder = TemporaryFolder()
    private val request = "Add your own adjustments to this to make it so the center of mass is near the top of the triangle."
    private val goal = requireNotNull(workshopCommand(request,true))
    private val triangle = Project().add("Triangle")

    @Test fun spokenGoalCanBeSavedAndUndone() = runBlocking {
        val store = ProjectLibrary(folder.root.resolve("models"))
        val state = WorkshopState(store,this) { true }.apply { visible=true; project=triangle }
        assertTrue(state.command(request,true))
        withTimeout(5000) { while (state.building) delay(5) }
        val result = state.project
        assertEquals(.35f,result.centre().y/result.current!!.height,.01f)
        assertEquals(triangle.current,result.current!!.copy(ballast=0f,ballastY=null))
        store.save("Test",result)
        assertEquals(result,store.read()["Test"])
        state.command("undo")
        assertEquals(triangle,state.project)
    }

    @Test fun flightReducesPredictedPitchWithoutChangingGeometry() {
        val action = requireNotNull(workshopCommand("Try keeping the same look, but when its thropwn make it fly horinzontally throw the air.",true))
        val (next, summary) = triangle.edit(action)
        val model = ThrowEstimate(triangle.parts)
        assertTrue(summary, model.pitch(next)<model.pitch(triangle))
        assertTrue(summary.contains("Gravity"))
        assertEquals(triangle.current,next.current!!.copy(ballast=0f,ballastY=null))
        val cube = Project().add("Cube")
        assertEquals(cube,cube.edit(action).first)
    }

    @Test fun refinesAcrossParts() {
        val scene = Project(parts=listOf(Part("Triangle","Triangle"),Part("Right",x=1f),Part("Left",x=-1f,material="Foam")))
        val next = scene.edit(goal).first
        assertTrue(next.parts.count { it.ballast>0 } >= 2)
        assertTrue(kotlin.math.abs(next.centre().x)<kotlin.math.abs(scene.centre().x))
        assertTrue(next.centre().y>scene.centre().y)
    }

    @Test fun limitsQuestionsAndRotations() {
        val capped = triangle.copy(maximumGrams=triangle.total)
        assertEquals(capped,capped.edit(goal).first)
        val turned = triangle.change { it.copy(rz=90f) }
        assertTrue(turned.edit(goal).first.centre().x<turned.centre().x)
        assertEquals("measure",workshopCommand("Is the centre of gravity near the top of the triangle?",true)?.verb)
        assertEquals(triangle,triangle.edit(goal.copy(target="missing")).first)
    }
    @Test fun spokenFlightQuestionThenFollowThrough()=runBlocking {
        val state=WorkshopState(ProjectLibrary(folder.root.resolve("advice")),this){true}.apply {
            visible=true
            project=triangle
            answer={ error("Should not need model inference") }
        }
        assertTrue(state.command("What about ways to make this fly horizontally in the air?",true))
        assertEquals(triangle,state.project)
        assertTrue(state.message.contains("estimated tilt"))
        assertTrue(state.command("Do that yourself.",true))
        withTimeout(5000) { while(state.building) delay(5) }
        assertTrue(state.message,state.message.contains("Gravity"))
        assertFalse(state.thinking)
        assertNull(flightAdvice("how can i make this fly horizontally without changing the weight"))
    }

    @Test fun directTravelPhraseUsesWorkshop()=runBlocking {
        val state=WorkshopState(ProjectLibrary(folder.root.resolve("direct")),this){true}.apply {
            visible=true
            project=triangle
            answer={ error("Unexpected fallback") }
        }
        assertTrue(state.command("Jarvis, adjust this model so it travels horizontally through the air while keeping its appearance.",true))
        withTimeout(5000) { while(state.building) delay(5) }
        assertTrue(state.message,state.message.contains("Gravity"))
    }
}
