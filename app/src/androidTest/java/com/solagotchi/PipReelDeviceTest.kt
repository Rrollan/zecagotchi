package com.solagotchi

import android.graphics.*
import androidx.core.graphics.createBitmap
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.util.zip.Deflater
import java.util.zip.DeflaterOutputStream

/** Optional motion review. Record the Android GL renderer at fixed times without screen-grab jitter. */
class PipReelDeviceTest {
    @Test fun review() = runBlocking {
        if(InstrumentationRegistry.getArguments().getString("motionReview")!="1") return@runBlocking
        val ctx=InstrumentationRegistry.getInstrumentation().targetContext
        Stage.resources=ctx.resources
        val size=640
        val src=createBitmap(size,size)
        val out=createBitmap(size,size)
        val canvas=Canvas(out)
        val paint=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val actor=Pet(xp=300)
        Stage.frame(src,actor,Mood.BREEZE,.13f)
        File(ctx.cacheDir,"fallback.png").outputStream().use { src.compress(Bitmap.CompressFormat.PNG,100,it) }
        val buf=ByteBuffer.allocate(src.byteCount)
        val ground=size*PipSole
        val file=File(ctx.cacheDir,"motion.deflate")
        DeflaterOutputStream(file.outputStream().buffered(),Deflater(1)).use { stream ->
            val clips=listOf(
                Triple(3.25f,Move.HEART,0),Triple(4.88f,Move.HEART,1),
                Triple(6.49f,Move.HEART,4),Triple(8.10f,Move.HEART,3),
                Triple(9.76f,Move.TAIL,0),Triple(11.39f,Move.EAT,0),
                Triple(13.77f,Move.SPIN,0),Triple(15.12f,Move.WIN,0),
                Triple(17.1f,Move.SLEEP,0))
            for(i in 0 until 22*60) {
                val t=i/60f
                val clip=clips.firstOrNull { t>=it.first && t<it.first+actionDuration(it.second) }
                val m=clip?.second?:Move.IDLE
                val v=clip?.third?:0
                val u=if(clip!=null) (t-clip.first)/actionDuration(m) else 0f
                Stage.frame(src,actor,Mood.BREEZE,t,m,u,variant=v)
                assertFalse(Stage.fallback)
                val hop=sceneLift(m,u)*when(m) {
                    Move.HEART-> if(v==0) .52f else 0f
                    Move.WIN,Move.SPIN->.81f
                    else->0f
                }
                canvas.drawColor(0xfffff7ec.toInt())
                val w=size*.233f*(1f-2.75f*hop)
                paint.color=0x2264393b
                canvas.drawOval(320f-w,ground-14f,320f+w,ground+14f,paint)
                paint.color=0x25571a19
                canvas.drawOval(320f-w*.68f,ground-8f,320f+w*.68f,ground+8f,paint)
                paint.color=Color.WHITE
                canvas.save()
                canvas.translate(0f,-size*hop)
                val squash=landing(m,u)*.06f
                canvas.scale((1f+squash)*(1f-hop*JumpDepth),(1f-squash)*(1f-hop*JumpDepth),320f,ground)
                canvas.drawBitmap(src,0f,0f,paint)
                canvas.restore()
                buf.rewind()
                out.copyPixelsToBuffer(buf)
                stream.write(buf.array())
            }
        }
        Unit
    }
}
