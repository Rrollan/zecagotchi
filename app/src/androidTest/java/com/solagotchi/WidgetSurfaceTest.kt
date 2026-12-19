package com.solagotchi

import android.graphics.*
import androidx.core.graphics.createBitmap
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class WidgetSurfaceTest {
    @Test fun actualLauncherLayouts() = runBlocking {
        val app=InstrumentationRegistry.getInstrumentation().targetContext
        val export=InstrumentationRegistry.getArguments().getString("pipArt")=="1"
        val board=createBitmap(1504,1970)
        val canvas=Canvas(board)
        canvas.drawColor(0xfff6f4fd.toInt())
        val ink=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val prices= listOf(48.6,50.2,47.8,44.0,51.3,49.0,52.0,50.0,54.0,55.0,53.0,54.0,
            56.0,60.0,64.2,60.9,61.2,63.1,60.9,61.5,64.5,63.9,65.0,66.5,69.0)
        val hashes=mutableSetOf<Int>()
        for((i,card) in Postcard.entries.withIndex()){
            val down=card==Postcard.SHOWER
            val data=(if(down) prices.reversed() else prices).map { 60.0+it*.09 }
            val holding=Coin(ZEC,"ZEC",data.last(),changeSince(data.first(),data.last()),1.0,spark=data)
            val report=Forecast(listOf(holding),null,1,time=System.currentTimeMillis())
            val pet=Pet(xp=70,done=if(i==4) setOf("feed") else emptySet())
            val quote=widgetQuote(report,false,false,report.time)
            val face=widgetSample(app,pet,false,true,false,card,quote)
            val w=face.width
            assertTrue(w>0)
            assertTrue(face.getPixel(w/2,w/2) ushr 24>230)
            hashes.add(face.getPixel(w/2,w/7))
            val x=32f+(i%3)*488f
            val y=31f+(i/3)*408f
            canvas.drawBitmap(face,null,RectF(x+47,y,x+440,y+393),ink)
            if(i in 4..7) {
                val privateMode=i==4
                val wide=widgetSample(app,pet,false,false,privateMode,card,widgetQuote(report,privateMode,false,report.time))
                val l=32f+(i%2)*732f
                val t=1264f+((i-4)/2)*367f
                canvas.drawBitmap(wide,null,RectF(l,t,l+706,t+342),ink)
            }
        }
        assertTrue(hashes.size>4)
        for((w,h) in listOf(105 to 110,252 to 110,312 to 146)) {
            val image=widgetSample(app,Pet(),false,w<252,true,Postcard.SIGNAL,widgetQuote(Forecast(),true,false,0L),w,h)
            assertTrue(image.width>0)
        }
        if(export)File(app.cacheDir,"widgets.png").outputStream().use { board.compress(Bitmap.CompressFormat.PNG,100,it) }
        Unit
    }
}
