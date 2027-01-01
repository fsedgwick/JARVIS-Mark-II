package com.google.ai.edge.gallery.ui.workshop

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import org.junit.Assert.*
import org.junit.Test

class MeasureBoardTest {
    private val model=Project(listOf(Part("Test",x=4f,width=2f,height=1f,depth=3f)))
    @Test fun projectionAndScale() {
        for(size in listOf(IntSize(900,400),IntSize(450,900))) {
            val top=fitBoard(model.copy(yaw=0f,pitch=90f).faces(),size)!!
            assertEquals(100f,top.width*MM,.001f)
            assertEquals(150f,top.height*MM,.001f)
            val corner=Offset(top.width,top.height)
            assertEquals(corner,top.pick(top.screen(corner)+Offset(2f,-1f),4f))
            val middle=Offset(.5f,.75f)
            assertEquals(0f,(middle-top.pick(top.screen(middle),4f)).getDistance(),.001f)
            val side=fitBoard(model.copy(yaw=90f,pitch=0f).faces(),size)!!
            assertEquals(150f,side.width*MM,.001f)
            assertEquals(50f,side.height*MM,.001f)
        }
    }
    @Test fun conversions() {
        assertEquals("0.125 m",Metric.M.display(125f))
        assertEquals("12.5 cm",Metric.CM.display(125f))
        assertEquals("125 mm",Metric.MM.display(125f))
        assertNull(fitBoard(emptyList(),IntSize(600,600)))
    }
}
