package com.google.ai.edge.gallery.ui.workshop

import android.content.Context
import com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarker
import android.os.SystemClock
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import kotlinx.coroutines.flow.MutableStateFlow
import java.nio.channels.FileChannel
import android.graphics.Bitmap
import androidx.compose.ui.geometry.Offset
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarker
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import java.io.File
import java.net.URL
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

internal data class Pinch(val point:Offset,val closed:Boolean,val joints:List<Offset> = emptyList()) {
    fun screen(w:Float,h:Float,sourceWidth:Float=w,sourceHeight:Float=h):Pinch {
        val scale=maxOf(w/sourceWidth,h/sourceHeight)
        fun map(p:Offset)=Offset(w*.5f+(p.x-.5f)*sourceWidth*scale,h*.5f+(p.y-.5f)*sourceHeight*scale)
        return copy(point=map(point),joints=joints.map(::map))
    }
}

internal fun DrawScope.drawGesture(hand:Pinch) {
    val tint=if(hand.closed) Color.Yellow else accent
    val joints=hand.joints
    if(joints.size==21) {
        for(i in 1..20) {
            val parent=if(i%4==1) 0 else i-1
            drawLine(tint.copy(.8f),joints[parent],joints[i],2.dp.toPx())
            drawCircle(tint,if(i==4 || i==8) 5.dp.toPx() else 2.dp.toPx(),joints[i])
        }
    }
    val radius=(if(hand.closed) 9.dp else 16.dp).toPx()
    drawCircle(tint.copy(.15f),radius+6.dp.toPx(),hand.point)
    drawCircle(tint,radius,hand.point,style=Stroke(2.dp.toPx()))
    drawCircle(Color.White,2.dp.toPx(),hand.point)
}

internal fun pinchDistance(ratio:Float,held:Boolean)=ratio < if(held) .62f else .32f

// Smooth tiny tremors, but follow deliberate motion and release immediately.
internal class PinchFilter {
    private var prior:Pinch?=null
    private var seen=0L
    fun sample(raw:Pinch?,now:Long):Pinch? {
        val last=prior?.takeIf { now-seen in 0L..85L }
        if(raw==null) return last.also { prior=it }
        seen=now
        val output=if(last==null || raw.closed!=last.closed) raw else {
            val d=(raw.point-last.point).getDistance()
            val gain=(.32f+d*21f).coerceAtMost(1f)
            raw.copy(point=last.point+(raw.point-last.point)*gain)
        }
        prior=output
        return output
    }
}

// Only the model file is downloaded. Recognition runs locally on a single worker.
internal class LabHands(context:Context,private val poseMode:Boolean=false,private val status:(String)->Unit) {
    private val executor=Executors.newSingleThreadExecutor()
    private val busy=AtomicBoolean(true)
    private var detector:HandLandmarker?=null
    private var pose:PoseLandmarker?=null
    val landmarks=MutableStateFlow<List<Offset?>>(emptyList())
    private val filter=PinchFilter()
    val samples=MutableStateFlow<Pinch?>(null)
    val latest:Pinch? get()=samples.value
    private var previousTime=-1L
    @Volatile private var stopped=false
    init {
        executor.execute {
            try {
                val kind=if(poseMode) "pose_landmarker/pose_landmarker_lite/float16/1/pose_landmarker_lite" else "hand_landmarker/hand_landmarker/float16/1/hand_landmarker"
                val file=File(context.noBackupFilesDir,if(poseMode) "lab-pose-v1.task" else "lab-hand-v1.task")
                if(!file.isFile) {
                    status("Downloading tracking model…")
                    val connection=URL("https://storage.googleapis.com/mediapipe-models/$kind.task").openConnection()
                    connection.connectTimeout=15000
                    connection.readTimeout=20000
                    val temp=File.createTempFile("hand",".tmp",file.parentFile)
                    try {
                        connection.getInputStream().use { input -> temp.outputStream().use { input.copyTo(it) } }
                        check(temp.length() in 1000000L..20000000L)
                        check(temp.renameTo(file))
                    } finally { temp.delete() }
                }
                val mapped=file.inputStream().use { it.channel.map(FileChannel.MapMode.READ_ONLY,0,file.length()) }
                val base=BaseOptions.builder().setModelAssetBuffer(mapped).build()
                if(poseMode) {
                    pose=PoseLandmarker.createFromOptions(context,PoseLandmarker.PoseLandmarkerOptions.builder()
                        .setBaseOptions(base).setRunningMode(RunningMode.VIDEO).build())
                    status("Step back so the camera sees your body")
                } else {
                    detector=HandLandmarker.createFromOptions(context,HandLandmarker.HandLandmarkerOptions.builder()
                        .setBaseOptions(base).setRunningMode(RunningMode.VIDEO).setNumHands(1).build())
                    status("Pinch over the model to lift • open to release")
                }
                busy.set(false)
            } catch(_:Exception) {
                status("Tracking unavailable • check internet and retry")
            }
        }
    }

    val ready get()=!stopped && !busy.get()

    @Synchronized fun offer(capture:()->Bitmap) {
        if(stopped || !busy.compareAndSet(false,true)) return
        val timestamp=maxOf(previousTime+1,SystemClock.elapsedRealtime())
        previousTime=timestamp
        val bitmap=try { capture() } catch(_:Exception) {
            busy.set(false)
            samples.value=null
            return
        }
        executor.execute {
            val image=BitmapImageBuilder(bitmap).build()
            try {
                if(poseMode) {
                    landmarks.value=pose?.detectForVideo(image,timestamp)?.landmarks()?.firstOrNull()?.map {
                        if(it.visibility().orElse(1f)<.55f || it.presence().orElse(1f)<.55f) null
                        else Offset(it.x(),it.y())
                    }.orEmpty()
                    return@execute
                }
                val points=detector?.detectForVideo(image,timestamp)?.landmarks()?.firstOrNull()
                val raw=points?.let {
                    fun p(i:Int)=Offset(it[i].x()*bitmap.width,it[i].y()*bitmap.height)
                    val tip=(p(4)+p(8))/2f
                    val gap=(p(4)-p(8)).getDistance()/(p(5)-p(17)).getDistance().coerceAtLeast(1f)
                    Pinch(Offset(tip.x/bitmap.width,tip.y/bitmap.height),pinchDistance(gap,latest?.closed==true),it.map { landmark -> Offset(landmark.x(),landmark.y()) })
                }
                landmarks.value=raw?.joints.orEmpty()
                samples.value=filter.sample(raw,timestamp)
            } catch(_:Exception) {
                samples.value=null
                landmarks.value=emptyList()
                status("Tracking interrupted")
            } finally {
                image.close()
                bitmap.recycle()
                busy.set(false)
            }
        }
    }
    @Synchronized fun close() {
        stopped=true
        executor.execute { detector?.close(); pose?.close() }
        executor.shutdown()
    }
}
