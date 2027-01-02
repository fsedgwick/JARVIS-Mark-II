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
    @Test fun cylinderSnapsInsideLargerAssemblyAndReleases() {
        val scene=Project(listOf(Part("Cylinder","Cylinder",height=2f),Part("Post",x=3f,height=6f)),yaw=0f,pitch=0f)
        val plane=MeasurePlane("Front",scene.faces())
        val (a,b)=plane.local(plane.bounds(0,"Cylinder"))
        val x=(a.x+b.x)/2f
        val top=plane.snap(Offset(x,a.y+.03f),.05f)
        assertEquals(a.y,top.y,.001f)
        val bottom=plane.snap(Offset(x+.02f,b.y-.03f),.05f,top)
        assertEquals(x,bottom.x,.001f)
        assertEquals(b.y,bottom.y,.001f)
        assertEquals(b.y+.2f,plane.snap(Offset(x,b.y+.2f),.05f,top).y,.001f)
    }

    @Test fun editedStylePositionAndDeletionRoundTrip() {
        val plane=MeasurePlane("Front",model.copy(yaw=0f,pitch=0f).faces())
        val original=plane.bounds(0,"Test")
        val key=LineKey("Pair",0)
        val first=BoardLine(key,original,plane.local(original))
        assertEquals(0f,first.distance((first.segment.first+first.segment.second)/2f),.001f)
        val segment=Offset(.2f,.3f) to Offset(1.4f,.8f)
        val edited=plane.reposition(original,segment).copy(metric=Metric.CM,ink=LineInk.Pink,bold=true)
        assertEquals(original.start.z,edited.start.z,0f)
        assertEquals(0f,(plane.local(edited).second-segment.second).getDistance(),.001f)
        val file=java.io.File.createTempFile("lines",".json")
        try {
            file.writeText("{}")
            val library=ProjectLibrary(file)
            val before=model.copy(measurements=listOf(LineGroup("Pair","Front",listOf(original,original))))
            library.save("Model",before)
            library.updateLines("Model",before,before.measurements.editLine(key,edited))
            val after=library.read().getValue("Model")
            assertEquals(listOf(edited,original),after.measurements.single().lines)
            assertThrows(IllegalStateException::class.java) { library.updateLines("Model",before,emptyList()) }
            val one=after.measurements.editLine(key,null)
            assertEquals(listOf(original),one.single().lines)
            assertTrue(one.editLine(key,null).isEmpty())
        } finally { file.delete() }
    }
    @Test fun fingerBesideCylinderHoldsThroughOvershootThenReleases() {
        val scene=Project(listOf(Part("Cylinder","Cylinder",height=2f),Part("Post",x=3f,height=6f)),yaw=0f,pitch=0f)
        val plane=MeasurePlane("Front",scene.faces())
        val (a,b)=plane.local(plane.bounds(0,"Cylinder"))
        for(scale in listOf(150f,300f,600f)) {
            val r=24f/scale
            val x=b.x+42f/scale
            val first=plane.acquire(Offset(x,a.y+17f/scale),r)
            assertEquals(a.y,first.point.y,.001f)
            val end=plane.acquire(Offset(x,b.y-16f/scale),r,first.point)
            assertTrue(end.locked)
            assertEquals(100f,(end.point.y-first.point.y)*MM,.001f)
            val held=plane.acquire(Offset(x,b.y+32f/scale),r,first.point,end)
            assertEquals(b.y,held.point.y,.001f)
            val past=Offset(x,b.y+40f/scale)
            assertEquals(past,plane.acquire(past,r,first.point,held).point)
            assertFalse(plane.acquire(a,0f).locked)
        }
    }

    @Test fun movingWholeLineSnapsWithoutResizing() {
        val plane=MeasurePlane("Front",model.copy(yaw=0f,pitch=0f).faces())
        val segment=Offset(.5f,.3f) to Offset(1.4f,.6f)
        val (next,guide)=plane.moveWithSnap(segment,Offset(.58f,.38f),.05f)
        assertTrue(guide.locked)
        assertEquals(2f,next.second.x,.001f)
        assertEquals(1f,next.second.y,.001f)
        assertEquals(0f,((next.second-next.first)-(segment.second-segment.first)).getDistance(),.001f)
    }
    @Test fun orbitProjectsLineAndModelTogether() {
        val angle=Orbit(0f,0f).drag(Offset(150f,0f),300f)
        assertEquals(90f,angle.yaw,.001f)
        val camera=BenchView(angle.yaw,angle.pitch)
        val face=model.copy(yaw=angle.yaw,pitch=angle.pitch).faces().first()
        val point=face.vertices.first()
        val v=worldPoint("Side",Offset(point.x,point.y),point.z)
        assertEquals(0f,(camera.project(v.x,v.y,v.z)-Offset(point.x,point.y)).getDistance(),.001f)
        assertEquals(90f,angle.drag(Offset(0f,-150f),300f).pitch,.001f)
    }
}
