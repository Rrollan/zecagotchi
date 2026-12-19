package com.solagotchi

import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class GrowthDeviceTest {
    @Test fun silhouettesAndGroundContact()=runBlocking {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        Stage.resources=context.resources
        val frame=Bitmap.createBitmap(560,560,Bitmap.Config.ARGB_8888)
        val pixels=IntArray(frame.width*frame.height)
        var last=0
        var bottom=-1
        for(age in Growth.entries){
            val pet=Pet(xp=age.xp)
            for (hat in 0..4) {
                Stage.frame(frame,pet.copy(hat=hat),Mood.BREEZE,.55f)
                assertFalse(Stage.fallback)
                if(hat!=0)continue
                frame.getPixels(pixels,0,frame.width,0,0,frame.width,frame.height)
                val top=pixels.indexOfFirst { Color.alpha(it)>100 } / frame.width
                val foot=pixels.indexOfLast { Color.alpha(it)>100 } / frame.width
                assertTrue(top>0 && foot<frame.height-1)
                assertTrue(foot-top>last+12)
                last=foot-top
                if(bottom>=0)assertEquals(bottom.toDouble(),foot.toDouble(),3.0)
                bottom=foot
                context.openFileOutput("growth-${age.ordinal}.png",0).use {frame.compress(Bitmap.CompressFormat.PNG,100,it)}
            }
        }
        if(InstrumentationRegistry.getArguments().getString("growthVideo")=="yes"){
            val stream=context.openFileOutput("growth.rgba",0)
            val bytes=java.nio.ByteBuffer.allocate(frame.byteCount)
            stream.buffered().use { out->
                for(i in 0 until 240) {
                    val t=i/30f
                    val step=(i/60).coerceAtMost(3)
                    val start=Growth.entries[step]
                    val u=GeckoPose.ease(1.1f,1.94f,t-step*2)
                    val age=start.shape+u*((start.next?:start).shape-start.shape)
                    val phase=if(step==0)0f else ((t-step*2)/1.28f).coerceIn(0f,1f)
                    Stage.frame(frame,Pet(xp=start.xp),Mood.BREEZE,t+.53f,
                        if(step==0)Move.IDLE else Move.HEART,phase,.38f*kotlin.math.sin(t*2.3f),
                        if(step==3)GeckoPose.spin(GeckoPose.ease(.25f,1.72f,t-6)) else 0f,age)
                    bytes.clear()
                    frame.copyPixelsToBuffer(bytes)
                    out.write(bytes.array())
                }
            }
        }
        Unit
    }
}
