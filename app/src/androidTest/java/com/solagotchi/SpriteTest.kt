package com.solagotchi

import android.graphics.*
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Test
import org.junit.Assert.*
import kotlinx.coroutines.runBlocking

class SpriteTest {
    @Test fun allPosesAndIcon() = runBlocking {
        val frame=Bitmap.createBitmap(512,512,Bitmap.Config.ARGB_8888)
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        Stage.resources=context.resources
        fun export(b:Bitmap,name:String){
            context.openFileOutput(name,0).use { b.compress(Bitmap.CompressFormat.PNG,100,it) }
        }
        Stage.frame(frame,Pet(),Mood.BREEZE,.6f)
        assertFalse("Gecko must render in GLES",Stage.fallback)
        // Center the hatchling inside the Android adaptive icon safe zone.
        val portrait=Bitmap.createBitmap(512,512,Bitmap.Config.ARGB_8888)
        Canvas(portrait).drawBitmap(frame,0f,-68f,null)
        export(portrait,"face.png")
        val icon=Bitmap.createBitmap(696,696,Bitmap.Config.ARGB_8888)
        Canvas(icon).drawBitmap(portrait,null,Rect(14,14,682,682),Paint(Paint.FILTER_BITMAP_FLAG))
        export(icon,"pip.png")
        val sheet=Bitmap.createBitmap(256*5,256*6,Bitmap.Config.ARGB_8888)
        val canvas=Canvas(sheet)
        canvas.drawColor(0xffffeabf.toInt())
        for(skin in 0..5) for(hat in 0..4) {
            Stage.frame(frame,Pet(skin,hat),Mood.entries[skin],.76f)
            assertTrue(frame.getPixel(256,256)!=0)
            canvas.drawBitmap(frame,null,Rect(hat*256,skin*256,(hat+1)*256,(skin+1)*256),Paint(Paint.FILTER_BITMAP_FLAG))
        }
        export(sheet,"poses.png")
    }
}
