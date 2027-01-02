package com.google.ai.edge.gallery.ui.workshop

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.opengl.GLES20.*
import android.opengl.GLES11Ext.GL_TEXTURE_EXTERNAL_OES
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.*
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.ar.core.*
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

private fun floats(n:Int)=ByteBuffer.allocateDirect(n*4).order(ByteOrder.nativeOrder()).asFloatBuffer()

internal class TrackingControls {
    @Volatile var tap:Offset?=null
    @Volatile var hand:LabHands?=null
    @Volatile var hovered=false
    @Volatile var height=0f
    @Volatile var holding=false
}

private class DeskRenderer(val surface:GLSurfaceView,val session:Session,val controls:TrackingControls,
    val update:(FloatArray?,String)->Unit):GLSurfaceView.Renderer {
    private var width=1
    private var height=1
    private var anchor:Anchor?=null
    private var estimate:InstantPlacementPoint?=null
    private var missed=false
    private var texture=0
    private var program=0
    private val vertices=floats(8).apply { put(floatArrayOf(-1f,-1f,1f,-1f,-1f,1f,1f,1f)); rewind() }
    private val inverted=floats(8).apply { put(floatArrayOf(-1f,1f,1f,1f,-1f,-1f,1f,-1f)); rewind() }
    private val readback=ByteBuffer.allocateDirect(384*384*4)
    private val uv=floats(8)
    private var last=0L
    private var held:Pose?=null
    private var distance=.5f
    private var failed=false

    override fun onSurfaceCreated(gl:GL10?,config:EGLConfig?) {
        val ids=IntArray(1)
        glGenTextures(1,ids,0)
        texture=ids[0]
        glBindTexture(GL_TEXTURE_EXTERNAL_OES,texture)
        glTexParameteri(GL_TEXTURE_EXTERNAL_OES,GL_TEXTURE_MIN_FILTER,GL_LINEAR)
        glTexParameteri(GL_TEXTURE_EXTERNAL_OES,GL_TEXTURE_MAG_FILTER,GL_LINEAR)
        glTexParameteri(GL_TEXTURE_EXTERNAL_OES,GL_TEXTURE_WRAP_S,GL_CLAMP_TO_EDGE)
        glTexParameteri(GL_TEXTURE_EXTERNAL_OES,GL_TEXTURE_WRAP_T,GL_CLAMP_TO_EDGE)
        program=glCreateProgram()
        fun shader(type:Int,src:String) {
            val id=glCreateShader(type)
            glShaderSource(id,src)
            glCompileShader(id)
            glAttachShader(program,id)
            glDeleteShader(id)
        }
        shader(GL_VERTEX_SHADER,"attribute vec2 p,t; varying vec2 u; void main(){u=t;gl_Position=vec4(p,0.,1.);}")
        shader(GL_FRAGMENT_SHADER,"#extension GL_OES_EGL_image_external : require\nprecision mediump float; varying vec2 u; uniform samplerExternalOES tex; void main(){gl_FragColor=texture2D(tex,u);}")
        glLinkProgram(program)
        session.setCameraTextureName(texture)
    }
    override fun onSurfaceChanged(gl:GL10?,w:Int,h:Int) {
        width=w; height=h
    }
    private fun camera(w:Int,h:Int,flip:Boolean=false) {
        glViewport(0,0,w,h)
        glUseProgram(program)
        glBindTexture(GL_TEXTURE_EXTERNAL_OES,texture)
        val p=glGetAttribLocation(program,"p")
        val t=glGetAttribLocation(program,"t")
        val positions=if(flip) inverted else vertices
        positions.rewind(); uv.rewind()
        glVertexAttribPointer(p,2,GL_FLOAT,false,0,positions)
        glVertexAttribPointer(t,2,GL_FLOAT,false,0,uv)
        glEnableVertexAttribArray(p); glEnableVertexAttribArray(t)
        glDrawArrays(GL_TRIANGLE_STRIP,0,4)
    }

    private fun capture():Bitmap {
        val edge=minOf(384,maxOf(width,height))
        val w=(width*edge/maxOf(width,height)).coerceAtLeast(1)
        val h=(height*edge/maxOf(width,height)).coerceAtLeast(1)
        camera(w,h,true)
        readback.clear()
        glReadPixels(0,0,w,h,GL_RGBA,GL_UNSIGNED_BYTE,readback)
        readback.rewind()
        return Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888).apply { copyPixelsFromBuffer(readback) }
    }

    override fun onDrawFrame(gl:GL10?) {
        if(failed) return
        try { render() } catch(_:Exception) {
            failed=true
            update(null,"Tracking interrupted • switch to Virtual and retry")
        }
    }

    private fun render() {
        session.setDisplayGeometry(surface.display?.rotation ?: 0,width,height)
        val frame=session.update()
        if(frame.timestamp==0L) return
        vertices.rewind(); uv.rewind()
        frame.transformCoordinates2d(Coordinates2d.OPENGL_NORMALIZED_DEVICE_COORDINATES,vertices,Coordinates2d.TEXTURE_NORMALIZED,uv)
        if(frame.timestamp-last>=30000000L) {
            controls.hand?.offer { capture() }
            last=frame.timestamp
        }
        camera(width,height)
        val cam=frame.camera
        if(cam.trackingState!=TrackingState.TRACKING) {
            held=null; controls.holding=false
            val guide=when(cam.trackingFailureReason) {
                TrackingFailureReason.INSUFFICIENT_LIGHT -> "More light needed • avoid glare"
                TrackingFailureReason.EXCESSIVE_MOTION -> "Slow down and hold the tablet steady"
                TrackingFailureReason.INSUFFICIENT_FEATURES -> "Place a printed page on the desk and scan its edges"
                TrackingFailureReason.CAMERA_UNAVAILABLE -> "Close other camera apps and retry AR"
                TrackingFailureReason.BAD_STATE -> "Restart AR or use Rear"
                else -> "Scan side to side over a printed page • Rear skips tracking"
            }
            return update(null,guide)
        }
        controls.tap?.let { tap ->
            controls.tap=null
            val hit=frame.hitTest(tap.x,tap.y).firstOrNull {
                val plane=it.trackable as? Plane
                plane?.type==Plane.Type.HORIZONTAL_UPWARD_FACING && plane.isPoseInPolygon(it.hitPose)
            }
            val candidate=hit ?: frame.hitTestInstantPlacement(tap.x,tap.y,1f).firstOrNull()
            val next=try { candidate?.createAnchor() } catch(_:com.google.ar.core.exceptions.NotTrackingException) { null }
            missed=next==null
            if(next!=null) {
                anchor?.detach()
                anchor=next
                estimate=candidate?.trackable as? InstantPlacementPoint
                held=null
            }
        }
        val base=anchor
        if(base==null || base.trackingState!=TrackingState.TRACKING)
            return update(null,when {
                missed -> "No surface found • move slowly and tap again"
                base!=null -> "Finding position • keep the surface in view"
                else -> "Rear AR • scan the desk or floor and tap to place"
            })
        val proj=FloatArray(16)
        val view=FloatArray(16)
        val vp=FloatArray(16)
        cam.getProjectionMatrix(proj,0,.025f,50f)
        cam.getViewMatrix(view,0)
        Matrix.multiplyMM(vp,0,proj,0,view,0)
        val hand=controls.hand?.latest
        if(hand?.closed==true && (held!=null || controls.hovered)) {
            if(held==null) {
                val p=base.pose
                distance=(-(view[2]*p.tx()+view[6]*p.ty()+view[10]*p.tz()+view[14])).coerceIn(.18f,3f)
            }
            // Unproject the pinch onto the initial camera-depth plane, preserving metric scale.
            val x=(2*hand.point.x-1+proj[8])*distance/proj[0]
            val y=(1-2*hand.point.y+proj[9])*distance/proj[5]
            val pos=cam.displayOrientedPose.transformPoint(floatArrayOf(x,y,-distance))
            pos[1]-=controls.height*.5f
            held=Pose(pos,base.pose.rotationQuaternion)
        } else if(held!=null) {
            if(hand!=null) {
                val replacement=session.createAnchor(requireNotNull(held))
                base.detach()
                anchor=replacement
                estimate=null
            }
            held=null
        }
        controls.holding=held!=null
        val local=FloatArray(16)
        (held ?: requireNotNull(anchor).pose).toMatrix(local,0)
        val mvp=FloatArray(16)
        Matrix.multiplyMM(mvp,0,vp,0,local,0)
        update(mvp,when {
            held!=null -> "Held • estimated depth"
            missed -> "Could not move • try another spot"
            estimate?.trackingMethod==InstantPlacementPoint.TrackingMethod.SCREENSPACE_WITH_APPROXIMATE_DISTANCE ->
                "Estimated distance • move slowly to refine"
            else -> "Anchored  /  1:1"
        })
    }
}

@Composable
internal fun DeskCamera(modifier:Modifier,controls:TrackingControls,update:(FloatArray?,String)->Unit) {
    val context=LocalContext.current
    val activity=remember { generateSequence(context) { (it as? ContextWrapper)?.baseContext }.filterIsInstance<Activity>().firstOrNull() }
    val life=LocalLifecycleOwner.current.lifecycle
    val surface=remember { GLSurfaceView(context).apply { setEGLContextClientVersion(2); preserveEGLContextOnPause=true } }
    var permitted by remember { mutableStateOf(context.checkSelfPermission(android.Manifest.permission.CAMERA)==0) }
    val respond by rememberUpdatedState(update)
    val permission=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        permitted=it
        if(!it) respond(null,"Camera permission required • use Virtual")
    }
    LaunchedEffect(Unit) { if(!permitted) permission.launch(android.Manifest.permission.CAMERA) }
    if(!permitted || activity==null) return
    AndroidView(factory={surface},modifier=modifier)
    DisposableEffect(life,surface) {
        var session:Session?=null
        var requested=false
        var running=false
        fun pause() {
            if(running) { surface.onPause(); session?.pause(); running=false }
        }
        val observer=LifecycleEventObserver { _,event ->
            if(event==Lifecycle.Event.ON_PAUSE) pause()
            if(event==Lifecycle.Event.ON_RESUME && !running) {
                try {
                    if(session==null) {
                        val ar=ArCoreApk.getInstance()
                        if(ar.requestInstall(activity,!requested)==ArCoreApk.InstallStatus.INSTALL_REQUESTED) {
                            requested=true
                            return@LifecycleEventObserver
                        }
                        val s=Session(context)
                        session=s
                        s.configure(Config(s).apply { planeFindingMode=Config.PlaneFindingMode.HORIZONTAL
                            instantPlacementMode=Config.InstantPlacementMode.LOCAL_Y_UP })
                        surface.setRenderer(DeskRenderer(surface,s,controls) { matrix,text -> respond(matrix,text) })
                    }
                    session?.resume()
                    surface.onResume()
                    running=true
                } catch(_:Exception) { respond(null,"AR unavailable • tap Rear for manual placement") }
            }
        }
        life.addObserver(observer)
        onDispose {
            life.removeObserver(observer)
            pause()
            session?.close()
        }
    }
}
