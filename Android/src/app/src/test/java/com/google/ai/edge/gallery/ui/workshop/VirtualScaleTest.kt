package com.google.ai.edge.gallery.ui.workshop

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class VirtualScaleTest {
    @get:Rule val folder=TemporaryFolder()
    private val project=Project(parts=listOf(Part("Base"),Part("Post",x=2f,ballast=5f),Part("Top",x=4f)))
    @Test fun metricAndPartTotals() {
        assertEquals("125 g",ScaleUnit.G.format(125f))
        assertEquals("0.125 kg",ScaleUnit.KG.format(125f))
        assertEquals("0.000125 t",ScaleUnit.T.format(125f))
        assertEquals("1 t",ScaleUnit.T.format(1000000f))
        assertEquals(project.total,project.weigh("Whole",ScaleUnit.G,emptySet()).grams,0f)
        val selection=project.weigh("Pair",ScaleUnit.G,setOf(1,0))
        assertEquals(project.parts[0].grams+project.parts[1].grams,selection.grams,.001f)
        assertEquals(listOf("Base","Post"),selection.parts)
    }

    @Test fun saveEditRestoreAndDelete() {
        val file=folder.newFile()
        file.writeText("""{"Older":{}}""")
        val library=ProjectLibrary(file)
        assertTrue(library.read().getValue("Older").weights.isEmpty())
        library.save("Model",project)
        val weight=project.weigh("First",ScaleUnit.G,setOf(1))
        val saved=library.changeWeight("Model",project,null,weight)
        val renamed=weight.copy(name="New",unit=ScaleUnit.KG)
        assertThrows(IllegalArgumentException::class.java) { library.changeWeight("Model",saved,null,weight) }
        assertThrows(IllegalStateException::class.java) { library.changeWeight("Model",project,null,renamed) }
        library.changeWeight("Model",saved,weight,renamed)
        val restored=ProjectLibrary(file).read().getValue("Model")
        assertEquals(listOf(renamed),restored.weights)
        assertEquals(project,library.changeWeight("Model",restored,renamed,null))
    }

    @Test fun pickingUsesDisplayedTransform() {
        for(yaw in listOf(0f,30f)) {
            val model=project.copy(yaw=yaw,pitch=12f)
            val frame=scaleFrame(model.faces(),IntSize(1000,500),Offset(21f,17f),1.2f)!!
            val pixel=frame.origin+BenchView(yaw,12f).center(model.parts[1])*frame.scale
            assertEquals(1,frame.pick(pixel))
            assertNull(frame.pick(Offset(-500f,-500f)))
        }
    }

    @Test fun weightVoiceCommandsAreScoped()=runBlocking {
        val state=WorkshopState(ProjectLibrary(folder.root.resolve("projects")),this){true}
        assertNull(scaleVoice("Save this weight as Dagger Weight",false))
        assertNull(scaleVoice("Save this as Dagger Lines",true))
        assertTrue(state.command("Hey Jarvis, open virtual weight.",voice=true))
        assertTrue(state.weighing)
        val actions=mutableListOf<ScaleVoice>()
        state.scaleCommand={ actions.add(it) }
        state.command("Save this weight as Dagger Weight",voice=true)
        state.command("Close virtual weight",voice=true)
        assertEquals(listOf(ScaleVoice.Save("Dagger Weight"),ScaleVoice.Close),actions)
    }
}
