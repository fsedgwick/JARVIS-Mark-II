package com.google.ai.edge.gallery.ui.workshop

import android.content.Context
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
    drawCircle(tint,12.dp.toPx(),hand.point,style=Stroke(3.dp.toPx()))
}

internal fun pinchDistance(ratio:Float,held:Boolean)=ratio < if(held) .62f else .32f

// Only the model file is downloaded. Recognition runs locally on a single worker.
internal class LabHands(context:Context,private val status:(String)->Unit) {
    private val executor=Executors.newSingleThreadExecutor()
    private val busy=AtomicBoolean(true)
    private var detector:HandLandmarker?=null
    @Volatile var latest:Pinch?=null
        private set
    @Volatile private var stopped=false
    init {
        executor.execute {
            try {
                val file=File(context.noBackupFilesDir,"lab-hand-v1.task")
                if(!file.isFile) {
                    status("Downloading Google hand model…")
                    val connection=URL("https://storage.googleapis.com/mediapipe-models/hand_landmarker/hand_landmarker/float16/1/hand_landmarker.task").openConnection()
                    connection.connectTimeout=15000
                    connection.readTimeout=20000
                    val temp=File.createTempFile("hand",".tmp",file.parentFile)
                    try {
                        connection.getInputStream().use { input -> temp.outputStream().use { input.copyTo(it) } }
                        check(temp.length() in 1000000L..20000000L)
                        check(temp.renameTo(file))
                    } finally { temp.delete() }
                }
                detector=HandLandmarker.createFromFile(context,file)
                status("Pinch over the model to lift • open to release")
                busy.set(false)
            } catch(_:Exception) {
                status("Hands unavailable • check internet and retry")
            }
        }
    }

    @Synchronized fun offer(capture:()->Bitmap) {
        if(stopped || !busy.compareAndSet(false,true)) return
        val bitmap=capture()
        executor.execute {
            val image=BitmapImageBuilder(bitmap).build()
            try {
                val points=detector?.detect(image)?.landmarks()?.firstOrNull()
                latest=points?.let {
                    fun p(i:Int)=Offset(it[i].x()*bitmap.width,it[i].y()*bitmap.height)
                    val tip=(p(4)+p(8))/2f
                    val gap=(p(4)-p(8)).getDistance()/(p(5)-p(17)).getDistance().coerceAtLeast(1f)
                    Pinch(Offset(tip.x/bitmap.width,tip.y/bitmap.height),pinchDistance(gap,latest?.closed==true),it.map { landmark -> Offset(landmark.x(),landmark.y()) })
                }
            } catch(_:Exception) {
                latest=null
                status("Hand detection interrupted")
            } finally {
                image.close()
                bitmap.recycle()
                busy.set(false)
            }
        }
    }
    @Synchronized fun close() {
        stopped=true
        executor.execute { detector?.close() }
        executor.shutdown()
    }
}
