package com.solagotchi

import android.graphics.*
import androidx.core.graphics.createBitmap
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Test

class ZestArtTest {
    @Test fun paint() = runBlocking {
        val ctx=InstrumentationRegistry.getInstrumentation().targetContext
        Stage.resources=ctx.resources
        val size=780
        val src=createBitmap(size,size)
        val dst=createBitmap(size,size)
        val c=Canvas(dst)
        val bg=Paint().apply {
            shader=LinearGradient(0f,0f,0f,size.toFloat(),0xff242688.toInt(),0xff120e4b.toInt(),Shader.TileMode.CLAMP)
        }
        for (i in 0..2) {
            Stage.frame(src,Pet(xp=300,skin=if(i==2) 1 else 0),Mood.BREEZE,1.63f,
                if(i==0) Move.HEART else Move.IDLE,if(i==0) .45f else 0f,look=-.22f,turn=-10f,variant=1)
            assertFalse(Stage.fallback)
            c.drawPaint(bg)
            c.drawBitmap(src,0f,0f,null)
            ctx.openFileOutput("grade$i.png",0).use { dst.compress(Bitmap.CompressFormat.PNG,100,it) }
        }
        Unit
    }
}
