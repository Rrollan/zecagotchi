package com.solagotchi

import android.graphics.Bitmap
import android.opengl.EGL14.*
import android.opengl.GLES30.*
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.nio.ByteBuffer
import org.junit.Assert.*
import org.junit.Test

/** Renders the shipping GLBs, both as isolated portraits and in the island renderer.
 * Pass -e portraits true to regenerate the fallback icons from these exact assets. */
class IslandStageTest {
    @Test fun drawEachCompanion() {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val before=Stage.resources
        val display=eglGetDisplay(EGL_DEFAULT_DISPLAY)
        assertTrue(eglInitialize(display,IntArray(2),0,IntArray(2),0))
        val configs=arrayOfNulls<android.opengl.EGLConfig>(1)
        val spec=intArrayOf(EGL_RENDERABLE_TYPE,64,EGL_SURFACE_TYPE,EGL_PBUFFER_BIT,EGL_RED_SIZE,8,
            EGL_GREEN_SIZE,8,EGL_BLUE_SIZE,8,EGL_ALPHA_SIZE,8,EGL_DEPTH_SIZE,16,EGL_NONE)
        assertTrue(eglChooseConfig(display,spec,0,configs,0,1,IntArray(1),0))
        val gl=eglCreateContext(display,configs[0],EGL_NO_CONTEXT,intArrayOf(EGL_CONTEXT_CLIENT_VERSION,3,EGL_NONE),0)
        val size=1024
        val surface=eglCreatePbufferSurface(display,configs[0],intArrayOf(EGL_WIDTH,size,EGL_HEIGHT,size,EGL_NONE),0)
        try {
            assertTrue(eglMakeCurrent(display,surface,surface,gl))
            Stage.resources=context.resources
            val stage=TideStudio()
            val pixels=ByteBuffer.allocateDirect(size*size*4)
            val export=InstrumentationRegistry.getArguments().getString("portraits")=="true"
            for((i,name) in listOf("mango","lumi","puff").withIndex()){
                fun render(t:Float,yaw:Float):Int {
                    stage.draw(size,size,TidePose(i,t,tilt=yaw,portrait=true))
                    pixels.clear()
                    glReadPixels(0,0,size,size,GL_RGBA,GL_UNSIGNED_BYTE,pixels)
                    assertEquals(GL_NO_ERROR,glGetError())
                    assertEquals(0,pixels.get(3).toInt())
                    assertEquals(255,pixels.get((size*size/2+size/2)*4+3).toInt() and 255)
                    pixels.rewind()
                    return pixels.hashCode()
                }
                val rotated=render(1.42f,-.59f)
                assertNotEquals(rotated,render(floatArrayOf(.47f,.34f,.20f)[i],floatArrayOf(.092f,-.18f,-.21f)[i]))
                if(export){
                    val bitmap=Bitmap.createBitmap(size,size,Bitmap.Config.ARGB_8888)
                    bitmap.copyPixelsFromBuffer(pixels)
                    val portrait=Bitmap.createBitmap(bitmap,0,0,size,size,android.graphics.Matrix().apply {setScale(1f,-1f)},false)
                    File(context.cacheDir,"$name.png").outputStream().use { portrait.compress(Bitmap.CompressFormat.PNG,100,it) }
                    bitmap.recycle()
                    portrait.recycle()
                }
                stage.draw(size,size,TidePose(i,.87f,mode=TideMode.PLAY,zoom=1f))
                assertEquals(GL_NO_ERROR,glGetError())
            }
            for(i in 0..2){
                val game=IslandWalk(i,2)
                game.guide()
                repeat(90){game.tick(.02f)}
                assertEquals(TrailStep.FIND,game.stage)
                stage.draw(size,size,TidePose(3,game.time,walk=game.frame(),unlocked=3))
                assertEquals(GL_NO_ERROR,glGetError())
                assertTrue(stage.heroX in -5f..5f && stage.heroY in -5f..5f && stage.heroSize>1f)
                game.restoreGardens(7)
                game.cuddle()
                stage.draw(size,size,TidePose(3,game.time,walk=game.frame(),unlocked=3))
                game.playTogether()
                assertNotNull(game.outing)
                repeat(65){game.tick(.02f)}
                for (reduced in listOf(false,true)){
                    stage.draw(size,size,TidePose(3,game.time,walk=game.frame(),unlocked=3,reduced=reduced))
                    assertEquals(GL_NO_ERROR,glGetError())
                }
            }
            val home=IslandWalk(2,2)
            val sea=IslandWalk(0,2).offshore()
            home.connect(sea)
            for(game in listOf(home,sea)){
                game.viewport(2.16f,6.38f)
                game.cross(if(game.outer)-1 else 3)
                var samples=0
                repeat(28){
                    game.tick(.1f)
                    if(game.crossing){
                        stage.draw(474,size,TidePose(3,game.time,walk=game.frame(),unlocked=2))
                        assertEquals(GL_NO_ERROR,glGetError())
                        assertTrue(stage.heroX in -4f..4f && stage.heroY in -6f..6f)
                        samples++
                    }
                }
                assertTrue(samples>=16)
                assertSame(if(game.outer)home else sea,game.takeArrival())
            }
            for(i in 0..8){
                stage.draw(size,size,TidePose(3,.787f,route=i/4f,unlocked=3))
                assertEquals(GL_NO_ERROR,glGetError())
            }
        } finally {
            Stage.resources=before
            eglMakeCurrent(display,EGL_NO_SURFACE,EGL_NO_SURFACE,EGL_NO_CONTEXT)
            eglDestroySurface(display,surface)
            eglDestroyContext(display,gl)
            eglTerminate(display)
        }
    }
}
