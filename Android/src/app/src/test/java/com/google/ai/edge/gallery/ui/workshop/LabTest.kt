package com.google.ai.edge.gallery.ui.workshop

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import org.junit.Assert.*
import org.junit.Test

class LabTest {
    @Test fun placementsTrackVisibleLandmarksOnly() {
        val points=List(33) { Offset(it*18f,it*26f) }
        for(site in bodySites) {
            assertNotNull(site,bodyFit(site,points))
            assertNull(site,bodyFit(site,List(33){null}))
        }
        assertEquals(points[0],bodyFit("Wrist",points)!!.centre)
        assertEquals(points[11],bodyFit("Left Shoulder",points)!!.centre)
        assertEquals(points[12],bodyFit("Left Shoulder",points,true)!!.centre)
        assertNull(bodyFit("Wrist",points.mapIndexed { i,p -> if(i==9) null else p }))
    }

    @Test fun placementSurvivesProjectSaveAndOldProjectsStayFree() {
        val file=java.io.File.createTempFile("fit",".json")
        try {
            file.writeText("""{"Old":{}}""")
            val library=ProjectLibrary(file)
            library.save("New",Project(bodyPlacement="Right Shin"))
            val saved=library.read()
            assertEquals("",saved.getValue("Old").bodyPlacement)
            assertEquals("Right Shin",saved.getValue("New").bodyPlacement)
        } finally { file.delete() }
    }
    @Test fun handFilterDampsTremorWithoutDelayingReleaseOrLargeMoves() {
        val filter=PinchFilter()
        val start=Pinch(Offset(.5f,.5f),true)
        assertEquals(start,filter.sample(start,100))
        val small=filter.sample(Pinch(Offset(.504f,.5f),true),132)!!
        assertTrue(small.point.x>.5f && small.point.x<.504f)
        val moved=Pinch(Offset(.8f,.5f),true)
        assertEquals(moved,filter.sample(moved,160))
        assertEquals(moved,filter.sample(null,200))
        val released=moved.copy(closed=false)
        assertEquals(released,filter.sample(released,201))
        assertNull(filter.sample(null,300))
        assertEquals(start,filter.sample(start,320))
    }
    @Test fun hologramPreservesPickingAndShowsEdges() {
        val model=labDemo()
        val size=IntSize(640,480)
        val fit=scaleFrame(model.faces(),size,Offset.Zero,1f)!!
        val solid=fit.raster(model,size,-1)
        val holo=fit.raster(model,size,-1,hologram=true)
        assertArrayEquals(solid.ids,holo.ids)
        assertTrue(holo.pixels.any { it==0xffa5ffff.toInt() })
        assertTrue(holo.pixels.any { it ushr 24==190 })
    }
    @Test fun solidPreviewMatchesTapAndShowsDemo() {
        val model=labDemo()
        val size=IntSize(900,700)
        val tap=Offset(220f,580f)
        val base=model.footprint()
        val lens=DeskLens(previewMatrix(size,tap,5.3f),size,base,-.44f)
        val at=lens.point(Vertex(base.x,-base.floor,base.z))!!
        assertEquals(tap.x,at.x,.01f)
        assertEquals(tap.y,at.y,.01f)
        val mesh=model.copy(yaw=0f,pitch=0f).faces(allSides=true)
        val pixels=ScaleFrame(lens.faces(mesh),Offset.Zero,1f).raster(model,size,-1)
        assertTrue(pixels.ids.count { it>=0 }>10000)
        assertTrue(pixels.ids.distinct().size>12)
        assertTrue(pixels.pixels.distinct().size>20)
        assertNotEquals(model.parts,model.joint(WorkshopAction("lift",amount=15f)).first.parts)
        assertNotEquals(model.parts,model.joint(WorkshopAction("grip","close")).first.parts)
    }
    @Test fun nearestSurfaceWinsEvenWhenFaceOrderIsReversed() {
        val scene=Project(listOf(Part("A"),Part("B")))
        fun face(i:Int,z:Float)=Face(i,listOf(Vertex(0f,0f,z),Vertex(0f,10f,z),Vertex(10f,10f,z),Vertex(10f,0f,z)),.6f)
        for(faces in listOf(listOf(face(0,1f),face(1,2f)),listOf(face(1,2f),face(0,1f)))) {
            val result=ScaleFrame(faces,Offset.Zero,1f).raster(scene,IntSize(10,10),-1)
            assertTrue(result.ids.all { it.toInt()==1 })
        }
    }
    @Test fun buttonReleasesSwitchLatchesAndOriginalSurvives() {
        val scene=Project(listOf(Part("Push","Button"),Part("Power","Switch")))
        var copy=scene
        val grip=LabGrip(scene) { p,_ -> copy=p }
        grip.down(0,Offset.Zero,true)
        assertEquals(1f,copy.parts[0].output,0f)
        grip.down(1,Offset.Zero,false)
        grip.release(false)
        assertEquals(1f,copy.parts[0].output,0f)
        grip.release(true)
        assertEquals(scene.parts,copy.parts)
        grip.down(1,Offset.Zero,false)
        grip.drag(Offset(60f,0f),false)
        grip.release(false)
        assertEquals(1f,copy.parts[1].output,0f)
        assertEquals(0f,scene.parts[1].output,0f)
        grip.down(1,Offset.Zero,false)
        grip.release(false)
        assertEquals(scene.parts,copy.parts)
    }
    @Test fun pullKeepsTargetAndMovesLinkedParts() {
        val scene=Project(listOf(Part("Base"),Part("Rail"),Part("Light","LED")),links=listOf(
            Link("Rail","Base","slider","x",20f),Link("Light","Rail","fixed")))
        var copy=scene
        val grip=LabGrip(scene) { p,_ -> copy=p }
        grip.down(1,Offset.Zero,false)
        grip.down(2,Offset.Zero,false)
        repeat(8) { grip.drag(Offset(300f,0f),false) }
        grip.release(false)
        assertEquals(0f,copy.parts[0].x,0f)
        grip.down(1,Offset.Zero,false)
        grip.drag(Offset(300f,0f),false)
        grip.release(false)
        assertEquals(.4f,copy.parts[1].x,.001f)
        assertEquals(.4f,copy.parts[2].x,.001f)
        assertEquals(0f,copy.parts[2].output,0f)
    }
    @Test fun hingeTurnsAboutParentAndPistonExtends() {
        val scene=Project(listOf(Part("Pin"),Part("Door",x=1f),Part("Ram","Piston")),
            links=listOf(Link("Door","Pin","hinge","z",90f)))
        val swung=scene.manipulate(1,Offset(2f,0f),true,0f,0f)
        assertEquals(1f,swung.parts[1].y,.001f)
        assertEquals(0f,swung.parts[1].x,.001f)
        assertEquals(1f,scene.manipulate(2,Offset(0f,-2f),true,0f,0f).parts[2].output,0f)
    }
    @Test fun manualCameraModesKeepPreviewAndHandAligned() {
        assertTrue(LabMode.Camera.manualCamera)
        assertTrue(LabMode.Front.manualCamera)
        assertFalse(LabMode.AR.manualCamera)
        val hand=Pinch(Offset(.5f,.5f),true,listOf(Offset(.25f,.25f)))
        val wide=hand.screen(800f,400f,400f,400f)
        assertEquals(Offset(400f,200f),wide.point)
        assertEquals(Offset(200f,0f),wide.joints.single())
        assertEquals(Offset(0f,200f),hand.screen(400f,800f,400f,400f).joints.single())
    }
    @Test fun untrackedTapShowsPreviewAtTap() {
        val size=IntSize(800,600)
        val tap=Offset(320f,420f)
        val mesh=requireNotNull(Project().generate("arm")).copy(yaw=0f,pitch=0f).faces(allSides=true)
        val ghost=scaleFrame(mesh,size,tap-Offset(size.width*.5f,size.height*.79f),.55f)!!
        assertEquals(tap.y,ghost.origin.y+mesh.maxOf { f -> f.vertices.maxOf { it.y } }*ghost.scale,.01f)
    }
    @Test fun trackedProjectionUsesMetresAndPerspective() {
        val model=Project(listOf(Part("Cube",x=3f,y=7f,width=2f,height=2f,depth=2f)))
        val base=model.footprint()
        assertEquals(6f,base.floor,0f)
        val matrix=FloatArray(16)
        matrix[0]=1f; matrix[5]=1f; matrix[11]=-1f; matrix[15]=1f
        val lens=DeskLens(matrix,IntSize(1000,1000),base,0f)
        assertEquals(500f,lens.point(Vertex(3f,-6f,0f))!!.x,.001f)
        assertEquals(450f,lens.point(Vertex(3f,-8f,0f))!!.y,.001f)
        assertEquals(550f,lens.point(Vertex(5f,-6f,0f))!!.x,.001f)
        assertNull(lens.point(Vertex(3f,-6f,30f)))
        val faces=lens.faces(model.copy(yaw=0f,pitch=0f).faces(allSides=true))
        assertTrue(faces.any { it.contains(500f,480f) })
    }
    @Test fun palmRelativePinchHasReleaseHysteresis() {
        assertTrue(pinchDistance(.2f,false))
        assertFalse(pinchDistance(.5f,false))
        assertTrue(pinchDistance(.5f,true))
        assertFalse(pinchDistance(.8f,true))
    }
    @Test fun demoMechanismsRespond() {
        val scene=requireNotNull(Project().generate("arm"))
        for(request in listOf("raise the arm","move arm left","close the claw")) {
            val next=scene.joint(requireNotNull(motionCommand(request))).first
            assertNotEquals(request,scene.parts,next.parts)
        }
    }
    @Test fun spreadOnlyMovesDemoGeometry() {
        val arm=requireNotNull(Project().generate("arm"))
        assertSame(arm,arm.spread(0f))
        assertEquals(arm.exploded(),arm.spread(1f))
        val mid=arm.spread(.5f)
        assertEquals(arm.total,mid.total,0f)
        assertEquals(arm.links,mid.links)
        assertNotEquals(arm.parts,mid.parts)
        assertTrue(mid.faces().isNotEmpty())
    }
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
