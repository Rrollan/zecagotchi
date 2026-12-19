package com.solagotchi

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class GeckoDeviceTest {
    @Test fun gesturesAndAngles()=runBlocking {
        val instr=InstrumentationRegistry.getInstrumentation()
        val context=instr.targetContext
        Stage.resources=context.resources
        val frame=Bitmap.createBitmap(420,420,Bitmap.Config.ARGB_8888)
        val sheet=Bitmap.createBitmap(420*4,420*3,Bitmap.Config.ARGB_8888)
        val canvas=Canvas(sheet)
        canvas.drawColor(Color.rgb(40,43,78))
        val paint=Paint(Paint.ANTI_ALIAS_FLAG)
        val pet=Pet()
        val poses=listOf(Move.IDLE,Move.HEART,Move.EAT,Move.WIN,Move.SCRATCH,Move.SLEEP,Move.SPIN,Move.IDLE)
        for(i in 0..11){
            val t=if(i==7) 2.106f else .68f
            Stage.frame(frame,pet,Mood.BREEZE,t,poses.getOrElse(i){Move.IDLE},if(i==6).28f else .35f,
                if(i==4)1f else 0f,if(i<8)0f else 90f*(i-7))
            assertFalse(Stage.fallback)
            assertTrue(Color.alpha(frame.getPixel(210,210))>0)
            canvas.drawBitmap(frame,420f*(i%4),420f*(i/4),paint)
        }
        context.openFileOutput("gecko-check.png",0).use{sheet.compress(Bitmap.CompressFormat.PNG,100,it)}
        if(InstrumentationRegistry.getArguments().getString("exportMotion")=="true"){
            context.openFileOutput("gecko.rgba",0).buffered().use { out->
                val bytes=java.nio.ByteBuffer.allocate(frame.byteCount)
                for(i in 0 until 240){
                    val time=i/30f
                    val a=time-1.4f
                    val move=when{
                        a<0f->Move.IDLE
                        a<1.9f->Move.EAT
                        a<2.3f->Move.IDLE
                        a<3.55f->Move.HEART
                        a<4.1f->Move.IDLE
                        a<5.22f->Move.SPIN
                        else->Move.IDLE
                    }
                    val u=when(move){Move.EAT->a/1.9f;Move.HEART->(a-2.3f)/1.25f;Move.SPIN->(a-4.1f)/1.12f;else->0f}
                    Stage.frame(frame,pet,Mood.BREEZE,time,move,u,.32f*kotlin.math.sin(time*1.57f))
                    bytes.clear()
                    frame.copyPixelsToBuffer(bytes)
                    out.write(bytes.array())
                }
            }
        }
        Unit
    }
}
