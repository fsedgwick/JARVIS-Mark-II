package com.google.ai.edge.gallery.ui.workshop

import com.google.ai.edge.gallery.ui.llmchat.WebHit
import org.junit.Assert.*
import org.junit.Test

class VoiceDesignTest {
    @Test fun foamVoiceWeightStorageAndShopping() {
        val scene = Project().applyVoice("Add a foam cube")
        assertEquals("Foam", scene.current?.material)
        assertEquals(6.25f, scene.total, .001f)
        val steel = scene.applyVoice("Make the cube steel")
        assertTrue(steel.total > scene.total)
        assertEquals(scene, steel.applyVoice("Make it out of EVA foam"))
        val disk = ProjectLibrary(kotlin.io.path.createTempDirectory().resolve("foam.json").toFile())
        disk.save("Lightweight", scene)
        assertEquals(scene, disk.read()["Lightweight"])
        val supply = scene.supplies(Market.AU).single()
        assertTrue(supply.amazon.contains("EVA+foam+sheets"))
        val hit = WebHit("EVA foam sheets", "$12.50", "https://www.amazon.com.au/dp/TEST")
        assertEquals("$12.50", supply.price(hit))
        assertNull(supply.price(hit.copy(title="Shaving foam")))
    }

    @Test fun voiceEditsWithoutWaitingForPlaybackAndOnlyConfirmsAfterDiskWrite() = kotlinx.coroutines.runBlocking {
        val file = kotlin.io.path.createTempDirectory().resolve("scene.json").toFile()
        val disk = ProjectLibrary(file)
        var unlocked = true
        val state = WorkshopState(disk,this) { unlocked }
        assertEquals(Market.AU,state.market)
        val heard = mutableListOf<String>()
        state.speak = {
            if (it.contains("saved on")) assertEquals(state.project,disk.read()["Dagger"])
            heard.add(it)
        }
        state.command("add a steel cylinder", true)
        assertEquals("Of course, sir. Adding it now.",heard.first())
        assertEquals(2,heard.size)
        assertEquals("Steel",state.project.current?.material)
        state.command("Okay save it as project Dagger",true)
        kotlinx.coroutines.withTimeout(5000) { while(state.saving) kotlinx.coroutines.delay(5) }
        assertTrue(heard.last().contains("saved on"))
        state.command("delete it",true)
        assertTrue(state.project.parts.isEmpty())
        state.command("undo",true)
        assertEquals(disk.read()["Dagger"],state.project)
        state.command("new project",true)
        state.command("open project Dagger",true)
        assertEquals("Steel",state.project.current?.material)
        unlocked = false
        state.command("delete it",true)
        assertEquals(1,state.project.parts.size)
    }

    @Test fun failedSaveNeverAnnouncesSuccess() = kotlinx.coroutines.runBlocking {
        val missing = kotlin.io.path.createTempDirectory().resolve("absent/scene.json").toFile()
        val state = WorkshopState(ProjectLibrary(missing),this) { true }
        val heard = mutableListOf<String>()
        state.speak = { heard.add(it) }
        state.command("open Workshop",true)
        state.command("save it as project Dagger",true)
        kotlinx.coroutines.withTimeout(5000) { while(state.saving) kotlinx.coroutines.delay(5) }
        assertTrue(heard.last().contains("Could not save"))
        assertFalse(heard.any { it.contains("saved on") })
    }
    @Test fun compoundBuildIsAtomicAndKeepsVoiceControls() {
        val empty = Project()
        val design = empty.applyVoice("Build a steel cylinder, then make it 80 mm in diameter then add a cone on top of it then paint the cone red")
        assertEquals(2,design.parts.size)
        assertEquals(1.6f,design.parts.first().depth,.01f)
        assertEquals("red",design.current?.colour)
        assertEquals(empty,empty.applyVoice("Add a cube then add a cone on top of the cylinder"))
        assertEquals("show",say("open the workshop").verb)
        assertEquals("projects",say("show my projects").verb)
        assertEquals("undo",say("undo that").verb)
        assertEquals("confirm",say("confirm").verb)
        assertEquals("cancel",say("cancel").verb)
        assertEquals("measure",say("What is the overall weight?").verb)
        assertEquals("close",say("close workshop").verb)
    }
    private fun say(text: String) = requireNotNull(workshopCommand(text,true)) { text }
    private fun Project.applyVoice(text: String) = edit(say(text)).first

    @Test fun daggerConversation() {
        val p = Project().applyVoice("Add a cylinder")
            .applyVoice("Add a triangle on top of the cylinder, make sure its put on evenly.")
            .applyVoice("Now add a ring to the bottom of the cylinder.")
        assertEquals(listOf("Cylinder","Triangle","Ring"),p.parts.map { it.shape })
        assertTrue(p.parts.all { it.x == 0f && it.z == 0f })
        assertEquals(1f,p.parts[1].y,.0001f)
        assertEquals(-.61f,p.parts[2].y,.0001f)
        assertEquals("balance",say("What is the overall weight and how can i balance it out more its so the gravity is centerd.").verb)
        assertEquals(WorkshopAction("save","Dagger"),say("Okay save it as project Dagger."))
        assertEquals("shop",say("Where can i find these materials and where can i buy them for and how much will they cost.").verb)
    }

    @Test fun materialSizeMotionAndDeletion() {
        val cube = Project().applyVoice("Create a steel cube")
        assertEquals(981.25f,cube.total,.01f)
        val edited = cube.applyVoice("Make it 2 cm wide").applyVoice("make it aluminium")
            .applyVoice("move it up 15 millimetres")
        assertEquals(135f,edited.total,.01f)
        assertEquals(.3f,edited.current!!.y,.001f)
        assertEquals(edited,edited.applyVoice("add a ring on top of the missing part"))
        assertEquals(0,edited.applyVoice("delete it").parts.size)
        assertEquals(1f,Part("A").drag(1f,0f,0f,0f).x,.01f)
        val dragged = Part("A").drag(1f,0f,-90f,0f)
        val view = Project(listOf(dragged),yaw=-90f,pitch=0f)
        assertTrue(view.faces().any { it.contains(1f,0f) })
        assertFalse(view.faces().any { it.contains(0f,0f) })
    }

    @Test fun balanceUsesMassAndChecksSupport() {
        val p = Project().add("Cube").applyVoice("add a steel cube above the cube")
            .applyVoice("move it right 10 mm")
        val balanced = p.balance().first
        assertEquals(.2f,balanced.parts.first().x,.001f)
        assertEquals(.2f,balanced.centre().x,.001f)
        assertEquals(p.total,balanced.total,.01f)
        val gap = p.applyVoice("move it up 5 mm")
        assertEquals(gap,gap.balance().first)
    }

    @Test fun geometryAndWeights() {
        for (shape in shapes) {
            val p = Project().add(shape)
            assertTrue(shape,p.faces().isNotEmpty() && p.total>0)
            assertTrue(shape,p.faces().all { it.shade.isFinite() })
        }
        val ring = Project(pitch=89f,yaw=0f).add("Ring")
        assertFalse(ring.faces().any { it.contains(0f,0f) })
        assertEquals(17.14f,ring.total,.1f)
        assertEquals(77.5f,Project().add("Triangle").total,.01f)
    }

    @Test fun pricesRequireCorrectDomainCurrencyPackAndMaterial() {
        val s = Supply("PLA",155f,Market.UK)
        val hit = WebHit("PLA filament 1kg","£19.50","https://www.amazon.co.uk/dp/ABCD")
        assertEquals("£19.50",s.price(hit))
        assertNull(s.price(hit.copy(url="https://www.amazon.co.uk.evil.example/dp/ABCD")))
        assertNull(s.price(hit.copy(snippet="£10.50 £20.50")))
        assertNull(s.price(hit.copy(title="ABS 1kg")))
        assertNull(s.price(hit.copy(title="PLA 2kg")))
        val au = s.copy(market=Market.AU)
        assertNull(au.price(hit))
        assertTrue(au.amazon.startsWith("https://www.amazon.com.au/"))
        val listing = hit.copy(url="https://www.amazon.com.au/dp/ABCD",snippet="AUD $29.95")
        assertEquals("$29.95",au.price(listing))
        assertNull(au.price(listing.copy(snippet="US$19.99")))
    }
}
