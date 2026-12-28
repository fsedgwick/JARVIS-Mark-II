package com.google.ai.edge.gallery.ui.workshop

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CarvingTest {
    @get:Rule val folder=TemporaryFolder()
    private val block=Project(yaw=0f,pitch=0f).add("Cube")

    private fun Project.cut(x: Float, through: Boolean, size: Float=15f): Project {
        val face=faces().last { it.contains(x,.001f) }
        return carve(face,x,.001f,size,through).first
    }

    @Test fun cutChangesWeightAndBalanceAndSurvivesSaving() {
        val cut=block.cut(.22f,true)
        assertTrue(cut.total<block.total)
        assertTrue(cut.centre().x<0)
        assertEquals(cut.total,cut.supplies(Market.AU).single().grams,.001f)
        assertFalse(cut.faces().any { it.contains(.22f,.001f) })
        val disk=ProjectLibrary(folder.root.resolve("cut"))
        disk.save("Demo",cut)
        val restored=disk.read().getValue("Demo")
        assertEquals(cut,restored)
        assertEquals(cut.faces(),restored.faces())
    }

    @Test fun dentLeavesABackAndHolesCannotDestroyPart() {
        val dent=block.cut(.1f,false)
        assertTrue(dent.total<block.total)
        assertTrue(dent.total>block.cut(.1f,true).total)
        assertTrue(dent.faces().any { it.contains(.1f,.001f) })
        assertEquals(block,block.cut(0f,true,100f))
        val rotated=block.copy(yaw=-30f,pitch=22f).change { it.copy(rx=25f,ry=20f) }
        assertTrue(rotated.cut(.04f,false).total<rotated.total)
    }

    @Test fun namedAndCustomPaintAndSupplies() {
        assertEquals(0xffaabbccL,paintValue("#aabbcc"))
        for (colour in colours.keys) {
            val scene=block.edit(workshopCommand("paint the cube $colour",true)!!).first
            assertEquals(colour,scene.current!!.colour)
        }
        for (material in density.keys) {
            val scene=block.edit(workshopCommand("make the cube $material",true)!!).first
            assertEquals(material,scene.current!!.material)
            assertTrue(scene.total>0f)
            assertEquals(2,toolQueries(material,true).size)
        }
        assertTrue(toolQueries("Rubber",true).last().contains("punch"))
        assertTrue(toolQueries("Steel",true).last().contains("metal"))
    }
}
