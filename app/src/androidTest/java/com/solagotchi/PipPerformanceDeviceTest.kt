package com.solagotchi

import android.graphics.*
import androidx.core.graphics.createBitmap
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class PipPerformanceDeviceTest {
    @Test fun poseBoard() = runBlocking {
        val ctx=InstrumentationRegistry.getInstrumentation().targetContext
        Stage.resources=ctx.resources
        if(InstrumentationRegistry.getArguments().getString("pipArt")=="1") {
            val frame=Stage.frame(createBitmap(640,640),Pet(),Mood.BREEZE,1.59f,growth=.7f)
            File(ctx.cacheDir,"salute.png").outputStream().use {frame.compress(Bitmap.CompressFormat.PNG,100,it)}
        }
        val size=380
        val bitmap=createBitmap(size,size)
        val pixels=IntArray(size*size)
        val board=createBitmap(size*5,size*6)
        val canvas=Canvas(board)
        canvas.drawColor(0xfffff7ec.toInt())
        var at=0
        val hashes=HashSet<Int>()
        suspend fun take(t:Float=4.25f,mood:Mood=Mood.BREEZE,move:Move=Move.IDLE,u:Float=.4f,
                         variant:Int=0,turn:Float=0f,hat:Int=0) {
            Stage.frame(bitmap,Pet(hat=hat,xp=70),mood,t,move,u,0f,turn,.77f,variant)
            assertFalse(Stage.fallback)
            bitmap.getPixels(pixels,0,size,0,0,size,size)
            assertTrue(pixels.count { it ushr 24 >128 } > 12000)
            assertTrue(hashes.add(pixels.contentHashCode()))
            canvas.drawBitmap(bitmap,(at%5)*size.toFloat(),(at/5)*size.toFloat(),null)
            at++
        }
        for(t in floatArrayOf(.1f,1.12f,1.59f,4.25f,7.12f)) take(t)
        for(t in floatArrayOf(13.2f,19.68f,25.95f,32.89f,35.43f)) take(t)
        for(m in listOf(Mood.SUN,Mood.RAIN,Mood.STORM,Mood.CURIOUS,Mood.NAP)) take(mood=m)
        for(i in 0..2) take(move=Move.HEART,variant=i)
        take(move=Move.TAIL,u=.28f); take(move=Move.TAIL,u=.65f)
        take(move=Move.EAT,u=.35f); take(move=Move.SLEEP,u=.5f)
        take(move=Move.WIN,hat=1); take(turn=77f,hat=2); take(turn=-147f,hat=4)
        take(move=Move.HEART,u=.425f,variant=3); take(move=Move.HEART,u=.54f,variant=4)
        take(move=Move.TAIL,u=.5f,variant=1); take(move=Move.SPIN,u=.5f)
        take(move=Move.SCRATCH,u=.3f)
        if(InstrumentationRegistry.getArguments().getString("pipArt")=="1")
            File(ctx.cacheDir,"acting.png").outputStream().use { board.compress(Bitmap.CompressFormat.PNG,100,it) }
        Unit
    }
}
