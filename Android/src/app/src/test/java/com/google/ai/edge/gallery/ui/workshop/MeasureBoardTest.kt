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
    @Test fun panZoomAndPickStayAligned() {
        val size=IntSize(900,600)
        val fit=fitBoard(model.copy(yaw=0f,pitch=0f).faces(),size)!!
        val point=Offset(.8f,.6f)
        val focus=fit.screen(point)
        val delta=Offset(35f,-20f)
        val camera=BoardCamera().transform(focus,delta,2f,size,fit)
        val moved=camera.applyTo(fit)
        assertEquals(0f,(focus+delta-moved.screen(point)).getDistance(),.001f)
        assertEquals(0f,(point-moved.pick(focus+delta,2f)).getDistance(),.001f)
        assertEquals(fit.width,moved.width,0f)
        val edge=camera.transform(focus,Offset(10000f,-10000f),1f,size,fit).applyTo(fit)
        assertTrue(edge.origin.x<size.width && edge.screen(Offset(0f,edge.height)).y>0f)
        assertEquals(fit,BoardCamera().applyTo(fit))
    }
    @Test fun lineCoordinatesMatchWorkshopCamera() {
        for((plane,yaw,pitch) in listOf(Triple("Top",0f,90f),Triple("Front",0f,0f),Triple("Side",90f,0f))) {
            val projection=MeasurePlane(plane,model.copy(yaw=yaw,pitch=pitch).faces())
            val part=projection.bounds(0,"Test")
            val bounds=projection.local(part)
            assertEquals(0,projection.hit((bounds.first+bounds.second)/2f))
            val line=Offset(.1f,.2f) to Offset(.7f,.9f)
            val restored=projection.local(projection.manual(line))
            assertEquals(0f,(restored.first-line.first).getDistance(),.0001f)
            assertEquals(0f,(restored.second-line.second).getDistance(),.0001f)
        }
    }

    @Test fun savedGroupsFollowProjectAndProtectChangedGeometry() {
        val file=java.io.File.createTempFile("workshop",".json")
        try {
            file.writeText("""{"Legacy":{}}""")
            val library=ProjectLibrary(file)
            assertTrue(library.read().getValue("Legacy").measurements.isEmpty())
            library.save("Test",model)
            val projection=MeasurePlane("Front",model.copy(yaw=0f,pitch=0f).faces())
            val group=LineGroup("Frame","Front",listOf(projection.bounds(0,"Test"),
                projection.manual(Offset.Zero to Offset(1f,.5f))))
            library.appendLines("Test",model,group)
            val second=group.copy(name="Frame 2")
            library.appendLines("Test",model,second)
            assertThrows(IllegalArgumentException::class.java) { library.appendLines("Test",model,group) }
            library.manage("Test","Renamed")
            val saved=ProjectLibrary(file).read().getValue("Renamed")
            assertEquals(listOf(group,second),saved.measurements)
            assertEquals(model.parts,saved.parts)
            assertThrows(IllegalStateException::class.java) { library.appendLines("Renamed",Project(),group) }
            assertEquals(saved,library.read().getValue("Renamed"))
        } finally { file.delete() }
    }
}
