package com.solagotchi

import android.graphics.Bitmap
import android.opengl.EGL14.*
import android.opengl.GLES30.*
import android.opengl.Matrix
import java.nio.*
import java.util.concurrent.Executors
import kotlinx.coroutines.*
import kotlin.math.*

private class Shape(val steps:Int,val rings:Int, build:(Double,Double)->DoubleArray) {
    val vao:Int
    private val count=steps*rings*6
    init {
        val vb=ByteBuffer.allocateDirect((steps+1)*(rings+1)*32).order(ByteOrder.nativeOrder()).asFloatBuffer()
        val ib=ByteBuffer.allocateDirect(count*2).order(ByteOrder.nativeOrder()).asShortBuffer()
        for(i in 0..rings) for(j in 0..steps){
            val u=2*PI*j/steps
            val v=PI*(i.toDouble()/rings-.5)
            val p=build(u,v)
            val k=v.coerceIn(-PI*.4999,PI*.4999)
            val a=build(u+.0001,k)
            val b=build(u-.0001,k)
            val d=build(u,k+.0001)
            val e=build(u,k-.0001)
            for(l in 0..2){ vb.put(p[l].toFloat());a[l]-=b[l];d[l]-=e[l] }
            for(l in 0..2){
                val x=(l+1)%3;val y=(l+2)%3
                vb.put(((a[x]*d[y]-a[y]*d[x])*25000000).toFloat())
            }
            vb.put(j.toFloat()/steps).put(i.toFloat()/rings)
            if(i<rings && j<steps) {
                val q=i*(steps+1)+j
                val r=q+steps+1
                ib.put(q.toShort()).put((q+1).toShort()).put(r.toShort())
                ib.put(r.toShort()).put((q+1).toShort()).put((r+1).toShort())
            }
        }
        vb.position(0);ib.position(0)
        val ids=IntArray(2)
        glGenVertexArrays(1,ids,0);vao=ids[0];glBindVertexArray(vao)
        glGenBuffers(2,ids,0)
        glBindBuffer(GL_ARRAY_BUFFER,ids[0])
        glBufferData(GL_ARRAY_BUFFER,vb.capacity()*4,vb,GL_STATIC_DRAW)
        glBindBuffer(GL_ELEMENT_ARRAY_BUFFER,ids[1])
        glBufferData(GL_ELEMENT_ARRAY_BUFFER,ib.capacity()*2,ib,GL_STATIC_DRAW)
        glEnableVertexAttribArray(0);glEnableVertexAttribArray(1)
        glVertexAttribPointer(0,3,GL_FLOAT,false,32,0)
        glVertexAttribPointer(1,3,GL_FLOAT,false,32,12)
        glEnableVertexAttribArray(2)
        glVertexAttribPointer(2,2,GL_FLOAT,false,32,24)
    }
    fun draw(){glBindVertexArray(vao); glDrawElements(GL_TRIANGLES,count,GL_UNSIGNED_SHORT,0)}
}
private fun sphere(u:Double,v:Double)=doubleArrayOf(sin(u)*cos(v),sin(v),cos(u)*cos(v))

// Keep the GL context and buffers on a single worker, off the UI thread.
// A shared renderer also supplies the Android widget and wardrobe portraits.
internal object Stage {
    val worker=Executors.newSingleThreadExecutor { Thread(it,"Pip GLES").apply { isDaemon=true } }.asCoroutineDispatcher()
    private var stage:LimeStudio?=null
    @Volatile var resources:android.content.res.Resources?=null
    @Volatile var fallback=false
        private set
    private var portrait:Bitmap?=null

    fun drawTide(window:TerraceWindow,p:Pet,frame:TidePose):Boolean {
        if(window.closed)return true
        return try {
            (stage ?: LimeStudio().also{stage=it}).tide(window,p,frame)
        } catch(e:RuntimeException){
            android.util.Log.e("Tide","Cannot render stage",e)
            false
        }
    }
    fun detach(window: TerraceWindow) { stage?.detach(window) }

    fun present(window: TerraceWindow, span: Float, base: Float, p: Pet, pose: LimePose): Boolean {
        if (fallback) return false
        return try {
            val renderer = stage ?: LimeStudio().also { stage = it }
            renderer.present(window,span,base,p,pose)
        } catch (failure: RuntimeException) {
            android.util.Log.w("Pip", "Using offscreen renderer", failure)
            false
        }
    }
    suspend fun frame(bitmap:Bitmap,p:Pet,mood:Mood,t:Float,move:Move=Move.IDLE,u:Float=0f,look:Float=0f,turn:Float=0f,growth:Float=Growth.at(p.xp).shape,variant:Int=0):Bitmap=withContext(worker){
        if(!fallback) try {
            val s=stage ?: LimeStudio().also {stage=it}
            s.render(bitmap,p,LimePose(t,mood,move,u,look,turn,growth,variant))
        } catch(error:RuntimeException) {
            if(resources==null)throw error
            android.util.Log.w("Pip","OpenGL ES unavailable. Using the offline portrait.",error)
            fallback=true
        }
        if(fallback) {
            val cover=portrait ?: android.graphics.BitmapFactory.decodeResource(resources,R.drawable.pip_lime).also{portrait=it}
            bitmap.eraseColor(0)
            android.graphics.Canvas(bitmap).drawBitmap(cover,null,android.graphics.Rect(0,0,bitmap.width,bitmap.height),null)
        }
        bitmap
    }
}

internal class Studio {
    private val size=640
    private val bytes=ByteBuffer.allocateDirect(size*size*4).order(ByteOrder.nativeOrder())
    private val program:Int
    private val loc:Int
    private val tint:Int
    private val mat:Int
    private val shapes:Array<Shape>
    private val stack=Array(18){FloatArray(16)}
    private var sp=0
    private val m get()=stack[sp]
    private val model=FloatArray(16)
    private val light:Int
    private val joints:Int
    val face:FacePaint
    private val pip=Pip()
    private val display = eglGetDisplay(EGL_DEFAULT_DISPLAY)
    private val config: android.opengl.EGLConfig
    private val context: android.opengl.EGLContext
    private val offscreen: android.opengl.EGLSurface
    private val axis: Int
    private var current = EGL_NO_SURFACE
    init {
        val d=display
        check(eglInitialize(d,IntArray(2),0,IntArray(2),0))
        val cfg=arrayOfNulls<android.opengl.EGLConfig>(1)
        val n=IntArray(1)
        for((surfaces,samples) in listOf((EGL_PBUFFER_BIT or EGL_WINDOW_BIT) to 4,
            (EGL_PBUFFER_BIT or EGL_WINDOW_BIT) to 0, EGL_PBUFFER_BIT to 0)){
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
        fun shader(type:Int,source:String):Int {
            val s=glCreateShader(type);glShaderSource(s,source);glCompileShader(s)
            glGetShaderiv(s,GL_COMPILE_STATUS,n,0)
            check(n[0]!=0){glGetShaderInfoLog(s)}
            return s
        }
        program=glCreateProgram()
        glAttachShader(program,shader(GL_VERTEX_SHADER,VERT))
        glAttachShader(program,shader(GL_FRAGMENT_SHADER,FRAG))
        glLinkProgram(program);glGetProgramiv(program,GL_LINK_STATUS,n,0)
        check(n[0]!=0){glGetProgramInfoLog(program)}
        glUseProgram(program)
        axis=glGetUniformLocation(program,"yAxis")
        glUniform1f(axis,1f)
        face=FacePaint()
        light=glGetUniformLocation(program,"flick")
        joints=glGetUniformLocation(program,"joints[0]")
        glUniform1i(glGetUniformLocation(program,"albedo"),0)
        loc=glGetUniformLocation(program,"model")
        tint=glGetUniformLocation(program,"base")
        mat=glGetUniformLocation(program,"material")
        glEnable(GL_DEPTH_TEST)
        glEnable(GL_CULL_FACE)
        glFrontFace(GL_CW)
        glClearColor(0f,0f,0f,0f)
        shapes=arrayOf(
            Shape(40,26,::sphere),
            Shape(24,16,::sphere),
            Shape(32,18){a,b->
                val p=sphere(a,b)
                val k=1.0-.34*p[0]
                doubleArrayOf(p[0],p[1]*k+.12*p[0]*p[0],p[2]*k)
            },
            Shape(80,22){a,b->
                val r=cos(b)*(.809+.191*sin(5*a)*cos(b).pow(2))
                doubleArrayOf(r*cos(a),r*sin(a),sin(b)*.55)
            },
            Shape(52,16){a,b->
                val r=.884+.116*cos(2*b)
                doubleArrayOf(r*cos(a),r*sin(a),.116*sin(2*b))
            },
            Shape(120,72,::skull),
            Shape(48,28,::trunk),
            Shape(48,28,::bandana),
            Shape(24,64,::sphere),
            Shape(20,24,::sphere)
        )
    }
    fun tailLight(phase:Float)=glUniform1f(light,phase)
    fun tube(color:Int,points:FloatArray,tail:Boolean=false){
        glUniform3fv(joints,points.size/3,points,0)
        part(color,0f,0f,0f,1f,1f,1f,surface=if(tail)3 else 8,mesh=if(tail)8 else 9)
    }
    fun indent(){val src=m;sp++;src.copyInto(m)}
    fun pop(){sp--}
    fun offset(x:Float,y:Float,z:Float){Matrix.translateM(m,0,x,y,z)}
    fun yaw(deg:Float){Matrix.rotateM(m,0,deg,0f,1f,0f)}
    fun pitch(deg:Float){Matrix.rotateM(m,0,deg,1f,0f,0f)}
    fun roll(deg:Float){Matrix.rotateM(m,0,deg,0f,0f,1f)}
    fun scale(x:Float,y:Float,z:Float){Matrix.scaleM(m,0,x,y,z)}
    fun part(color:Int,x:Float,y:Float,z:Float,w:Float,h:Float,d:Float,rot:Float=0f,surface:Int=0,mesh:Int=1){
        m.copyInto(model)
        Matrix.translateM(model,0,x,y,z)
        if(rot!=0f)Matrix.rotateM(model,0,rot,0f,0f,1f)
        Matrix.scaleM(model,0,w,h,d)
        glUniformMatrix4fv(loc,1,false,model,0)
        glUniform3f(tint,(color shr 16 and 255)/255f,(color shr 8 and 255)/255f,(color and 255)/255f)
        glUniform1f(mat,surface.toFloat())
        shapes[mesh].draw()
    }
    private fun select(target: android.opengl.EGLSurface): Boolean {
        if (current == target) return true
        if (!eglMakeCurrent(display,target,target,context)) return false
        current = target
        // Bitmap row zero is the top edge. EGL window surfaces use bottom-left origin.
        glUniform1f(axis, if (target == offscreen) 1f else -1f)
        glFrontFace(if (target == offscreen) GL_CW else GL_CCW)
        return true
    }

    fun detach(window: TerraceWindow) {
        val target = window.target ?: return
        if (current == target) select(offscreen)
        eglDestroySurface(display,target)
        window.target = null
    }

    fun present(window: TerraceWindow, span: Float, base: Float, p: Pet, mood: Mood, t: Float,
                move: Move, phase: Float, look: Float, yaw: Float, growth: Float): Boolean {
        val target = window.target ?: eglCreateWindowSurface(display,config,window.surface,
            intArrayOf(EGL_NONE),0).also { if (it != EGL_NO_SURFACE) window.target = it }
        if (target == EGL_NO_SURFACE || !select(target)) return false
        val side = span.roundToInt().coerceAtLeast(1)
        glViewport((window.viewportWidth-side)/2,
            (window.viewportHeight-base-(1f-Sole)*side).roundToInt(),side,side)
        glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)
        sp=0
        Matrix.setIdentityM(m,0)
        pip.draw(this,p,mood,t,move,phase,look,yaw,growth)
        return eglSwapBuffers(display,target)
    }

    fun render(out:Bitmap,p:Pet,mood:Mood,t:Float,move:Move,u:Float,look:Float,turn:Float,growth:Float) {
        check(select(offscreen))
        glViewport(0,0,out.width,out.height)
        glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)
        sp=0;Matrix.setIdentityM(m,0)
        pip.draw(this,p,mood,t,move,u,look,turn,growth)
        bytes.clear()
        glReadPixels(0,0,out.width,out.height,GL_RGBA,GL_UNSIGNED_BYTE,bytes)
        bytes.rewind()
        out.copyPixelsFromBuffer(bytes)
    }
}
