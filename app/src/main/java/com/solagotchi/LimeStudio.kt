package com.solagotchi

import android.graphics.Bitmap
import android.opengl.EGL14.*
import android.opengl.GLES30.*
import android.opengl.Matrix
import java.nio.*
import java.util.concurrent.Executors
import kotlinx.coroutines.*
import kotlin.math.*

internal class LimeStudio {
    private val size=1280
    private val bytes by lazy(LazyThreadSafetyMode.NONE) { ByteBuffer.allocateDirect(size*size*4).order(ByteOrder.nativeOrder()) }
    private val pip:LimeModel
    private val display = eglGetDisplay(EGL_DEFAULT_DISPLAY)
    private val config: android.opengl.EGLConfig
    private val context: android.opengl.EGLContext
    private val offscreen: android.opengl.EGLSurface
    private var current = EGL_NO_SURFACE
    init {
        val d=display
        check(eglInitialize(d,IntArray(2),0,IntArray(2),0))
        val cfg=arrayOfNulls<android.opengl.EGLConfig>(1)
        val n=IntArray(1)
        for((surfaces,samples) in listOf((EGL_PBUFFER_BIT or EGL_WINDOW_BIT) to 4,
            (EGL_PBUFFER_BIT or EGL_WINDOW_BIT) to 2, (EGL_PBUFFER_BIT or EGL_WINDOW_BIT) to 0, EGL_PBUFFER_BIT to 0)){
            val attr=intArrayOf(EGL_RENDERABLE_TYPE,0x40,EGL_SURFACE_TYPE,surfaces,
                EGL_RED_SIZE,8,EGL_GREEN_SIZE,8,EGL_BLUE_SIZE,8,EGL_ALPHA_SIZE,8,
                EGL_DEPTH_SIZE,16,EGL_SAMPLE_BUFFERS,if(samples>0)1 else 0,EGL_SAMPLES,samples,EGL_NONE)
            if(eglChooseConfig(d,attr,0,cfg,0,1,n,0) && n[0]>0) break
        }
        check(n[0]>0)
        val ctx=eglCreateContext(d,cfg[0],EGL_NO_CONTEXT,intArrayOf(EGL_CONTEXT_CLIENT_VERSION,3,EGL_NONE),0)
        val surface=eglCreatePbufferSurface(d,cfg[0],intArrayOf(EGL_WIDTH,size,EGL_HEIGHT,size,EGL_NONE),0)
        check(eglMakeCurrent(d,surface,surface,ctx))
        config=checkNotNull(cfg[0]); context=ctx; offscreen=surface; current=surface
        pip=LimeModel(checkNotNull(Stage.resources))
    }

    private fun select(target: android.opengl.EGLSurface): Boolean {
        if (current == target) return true
        if (!eglMakeCurrent(display,target,target,context)) return false
        current = target
        return true
    }

    fun detach(window: TerraceWindow) {
        val target = window.target ?: return
        if (current == target) select(offscreen)
        eglDestroySurface(display,target)
        window.target = null
    }

    fun present(window: TerraceWindow, span: Float, base: Float, p: Pet, pose:LimePose): Boolean {
        val target = window.target ?: eglCreateWindowSurface(display,config,window.surface,
            intArrayOf(EGL_NONE),0).also { if (it != EGL_NO_SURFACE) window.target = it }
        if (target == EGL_NO_SURFACE || !select(target)) return false
        val side = span.roundToInt().coerceAtLeast(1)
        glViewport((window.viewportWidth-side)/2,
            (window.viewportHeight-base-(1f-Sole)*side).roundToInt(),side,side)
        glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)
        pip.draw(p,pose,window.performance.at(pose),false)
        return eglSwapBuffers(display,target)
    }

    private val cove by lazy(LazyThreadSafetyMode.NONE) { TideStudio() }
    fun tide(window:TerraceWindow,p:Pet,frame:TidePose):Boolean{
        val target=window.target ?: eglCreateWindowSurface(display,config,window.surface,
            intArrayOf(EGL_NONE),0).also { if(it!=EGL_NO_SURFACE)window.target=it }
        if(target==EGL_NO_SURFACE || !select(target))return false
        val w=window.viewportWidth
        val h=window.viewportHeight
        cove.draw(w,h,frame)
        if(frame.kind==3){
            val f=frame.walk
            val walking=if(f!=null)f.speed>.09f || f.air>.02f else abs(frame.speed)>.01f
            val hop=if(f!=null)(f.air*.62f+abs(sin(f.stride))*f.speed*.047f)*10f/f.width else if(walking)abs(sin(frame.route*18.84956f))*.18f else frame.impulse*.20f
            val span=(w*cove.heroSize*.1f).roundToInt()
            val pose=if(f!=null)LimePose(frame.time,Mood.SUN,if(f.cheer>.01f)Move.WIN else Move.IDLE,
                1f-f.cheer,0f,f.yaw,Growth.at(p.xp).shape,still=frame.reduced,
                running=walking,cadence=f.stride,flight=f.air,landing=f.landing)
            else LimePose(frame.time,Mood.SUN,if(frame.impulse>.01f)Move.WIN else Move.IDLE,
                1f-frame.impulse,frame.speed*.4f,frame.speed*40f,Growth.at(p.xp).shape,
                still=frame.reduced,running=walking,cadence=frame.route*18.84956f)
            glViewport((w*(.5f+cove.heroX*.1f)-span*.5f).roundToInt(),
                (h*.5f+(cove.heroY+hop)*w*.1f-span*(1f-Sole)).roundToInt(),span,span)
            glClear(GL_DEPTH_BUFFER_BIT)
            pip.draw(p,pose,window.performance.at(pose),false)
        }
        return eglSwapBuffers(display,target)
    }
    private val still=Acting()
    private val filter=android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)
    private var supersampled: Bitmap? = null
    fun render(out:Bitmap,p:Pet,pose:LimePose) {
        check(select(offscreen))
        // Supersample only exported stills. Never read pixels or allocate bitmaps in live play.
        val scale = (size/max(out.width,out.height)).coerceIn(1,2)
        val target = if(scale==1) out else {
            val w=out.width*scale
            val h=out.height*scale
            supersampled?.takeIf { it.width==w && it.height==h }
                ?: Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888).also{ supersampled=it }
        }
        glViewport(0,0,target.width,target.height)
        glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)
        still.pose(pose)
        pip.draw(p,pose,still,true)
        bytes.clear()
        glReadPixels(0,0,target.width,target.height,GL_RGBA,GL_UNSIGNED_BYTE,bytes)
        bytes.rewind()
        target.copyPixelsFromBuffer(bytes)
        if(target!==out) {
            out.eraseColor(0)
            android.graphics.Canvas(out).drawBitmap(target,null,android.graphics.Rect(0,0,out.width,out.height),filter)
        }
    }
}
