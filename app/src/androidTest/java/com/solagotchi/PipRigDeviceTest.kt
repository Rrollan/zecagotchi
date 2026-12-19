package com.solagotchi

import android.graphics.*
import androidx.core.graphics.createBitmap
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class PipRigDeviceTest {
    private val context=InstrumentationRegistry.getInstrumentation().targetContext
    private fun save(bitmap:Bitmap,name:String) {
        if(InstrumentationRegistry.getArguments().getString("pipArt")!="1") return
        File(context.cacheDir,"$name.png").outputStream().use {bitmap.compress(Bitmap.CompressFormat.PNG,100,it)}
    }

    @Test fun distinctIllustrationsAndAllCostumes() {
        Stage.resources=context.resources
        val fingerprints=mutableSetOf<Int>()
        val board=createBitmap(416*3,416*3)
        val canvas=Canvas(board)
        Postcard.entries.forEachIndexed { i,card->
            val face=card.paint(context.resources)
            val pixels=IntArray(face.width*face.height)
            face.getPixels(pixels,0,face.width,0,0,face.width,face.height)
            assertTrue(pixels.count { it ushr 24>128 }>18000)
            fingerprints.add(pixels.contentHashCode())
            val x=(i%3)*416f
            val y=(i/3)*416f
            canvas.drawBitmap(face,x,y,null)
            if(i==0)save(face,"morning")
        }
        assertEquals(Postcard.entries.size,fingerprints.size)
        save(board,"postcards")
        val outfits=createBitmap(6*280,5*280)
        val paint=Canvas(outfits)
        paint.drawColor(0xffe5f7ff.toInt())
        for(skin in 0..5)for(hat in 0..4){
            paint.save()
            paint.translate(280f*skin,280f*hat)
            val preview=kotlinx.coroutines.runBlocking {
                Portraits.frame(createBitmap(280,280),Pet(skin,hat),Mood.BREEZE,.9f,growth=.7f)
            }
            assertFalse(Stage.fallback)
            paint.drawBitmap(preview,0f,0f,null)
            paint.restore()
        }
        save(outfits,"outfits")
    }

    @Test fun feetStayPlantedWhenPettingAndOnlyOneFootLifts() {
        val rig=PipRig(context.resources)
        val frame=createBitmap(420,420)
        val canvas=Canvas(frame)
        canvas.scale(.5f,.5f)
        for (age in Growth.entries) for(variant in 0..2) for(i in 0..10) {
            frame.eraseColor(0)
            rig.draw(canvas,Pet(xp=age.xp),Mood.BREEZE,i*.122f,Move.HEART,i*.1f,0f,0f,age.shape,variant)
            val bottom=(405 downTo 350).first { y-> (196..287).any { x-> frame.getPixel(x,y) ushr 24>100 } }
            assertTrue("Sole y=$bottom",bottom in 374..378)
        }
    }
}
