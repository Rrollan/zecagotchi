package com.solagotchi

import android.content.Context
import android.graphics.BitmapFactory
import android.opengl.GLES30.*
import android.opengl.GLSurfaceView
import android.opengl.GLUtils
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LifecycleResumeEffect
import java.nio.*
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.atomic.AtomicReference
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.*

/** Build on the game clock, consume on the render thread. The GL thread never
 * reads the mutable simulation. One swap presents the deck, gecko and near gate. */
internal class PierFrame {
    val data:FloatBuffer=ByteBuffer.allocateDirect(1024*6*8*4).order(ByteOrder.nativeOrder()).asFloatBuffer()
    var split=0
    var span=0f
    var hero=Offset.Zero
    lateinit var pose:LimePose
    lateinit var pet:Pet
    lateinit var camera:Pier
    private var count=0
    private val vertices=FloatArray(data.capacity())

    private fun put(a:Offset,u:Float,v:Float,color:Color,alpha:Float) {
        val p=count
        vertices[p]=a.x;vertices[p+1]=a.y;vertices[p+2]=u;vertices[p+3]=v
        vertices[p+4]=color.red;vertices[p+5]=color.green;vertices[p+6]=color.blue
        vertices[p+7]=alpha*color.alpha
        count+=8
    }
    fun quad(a:Offset,b:Offset,c:Offset,d:Offset,color:Color,alpha:Float=1f,
             u:Float=-1f,v:Float=0f,r:Float=u,t:Float=v,bottom:Color=color) {
        put(a,u,v,color,alpha);put(b,r,v,color,alpha);put(c,r,t,bottom,alpha)
        put(c,r,t,bottom,alpha);put(d,u,t,bottom,alpha);put(a,u,v,color,alpha)
    }
    private fun rect(l:Float,y:Float,r:Float,b:Float,ink:Color,alpha:Float,
                     u:Float,v:Float,ex:Float,ey:Float) {
        if(l>camera.w || r<0 || y>camera.h || b<0 || alpha<=0f) return
        quad(Offset(l,y),Offset(r,y),Offset(r,b),Offset(l,b),ink,alpha,u,v,ex,ey)
    }
    fun drawOval(ink:Color,pos:Offset,size:Size,alpha:Float=1f) {
        rect(pos.x,pos.y,pos.x+size.width,pos.y+size.height,ink,alpha,-5f,-1f,-3f,1f)
    }
    fun drawCircle(ink:Color,r:Float,pos:Offset,alpha:Float=1f,ring:Boolean=false) {
        val mode=if(ring) -8f else -4f
        rect(pos.x-r,pos.y-r,pos.x+r,pos.y+r,ink,alpha,mode-1f,-1f,mode+1f,1f)
    }
    fun drawLine(ink:Color,a:Offset,b:Offset,width:Float,alpha:Float=1f) {
        val d=b-a
        val n=Offset(-d.y,d.x)*(max(1f,width)*.5f/max(.001f,d.getDistance()))
        quad(a-n,b-n,b+n,a+n,ink,alpha*min(1f,width))
    }
    fun prop(kind:JettyItem,at:Offset,span:Float,opacity:Float=1f,sx:Float=1f) {
        val id=kind.ordinal
        val crop=if(kind==JettyItem.GATE)112f/418f else 0f
        val dx=span*.5f*abs(sx)
        val dy=span*(.5f-crop)
        val l=(id%3+.007f)/3f
        val r=(id%3+.993f)/3f
        rect(at.x-dx,at.y-dy,at.x+dx,at.y+dy,Color.White,opacity,
            if(sx<0)r else l,(id/3+.007f+crop)/3f,if(sx<0)l else r,(id/3+.993f-crop)/3f)
    }
    fun begin(c:Pier,pan:Float) {
        camera=c;count=0
        val w=max(c.w*1.10f,c.h*.60f)
        val h=w*1672f/941f
        val x=(c.w-w)*.5f-pan*c.w*.017f
        val y=c.horizon-h*.345f
        rect(x,y,x+w,y+h,Color.White,1f,0f,0f,1f,1f)
    }
    fun foreground(){ split=count/8 }
    fun finish(){ data.clear();data.put(vertices,0,count);data.flip() }
}

private class RunDisplay(ctx:Context,val failed:()->Unit):GLSurfaceView(ctx),GLSurfaceView.Renderer {
    private val commands=ArrayBlockingQueue<PierFrame>(3).apply { repeat(3){add(PierFrame())} }
    private val pending=AtomicReference<PierFrame?>()
    private var current:PierFrame?=null
    private var backend:BoardGL?=null
    private var w=0
    private var h=0

    init {
        setEGLContextClientVersion(3)
        setEGLConfigChooser(8,8,8,0,16,0)
        preserveEGLContextOnPause=true
        setRenderer(this)
        renderMode=RENDERMODE_WHEN_DIRTY
        importantForAccessibility=IMPORTANT_FOR_ACCESSIBILITY_NO
        addOnLayoutChangeListener { _,l,t,r,b,_,_,_,_ ->
            val width=r-l;val height=b-t
            if(width>0 && height>0) {
                val ratio=min(1f,864f/min(width,height))
                holder.setFixedSize((width*ratio).roundToInt(),(height*ratio).roundToInt())
            }
        }
    }

    fun submit(pet:Pet,session:RushSession,camera:Pier,motion:Boolean,zoom:Float) {
        val frame=commands.poll() ?: pending.getAndSet(null) ?: return
        frame.project(pet,session,camera,motion,zoom)
        pending.getAndSet(frame)?.let {commands.offer(it)}
        requestRender()
    }

    override fun onSurfaceCreated(gl:GL10?,cfg:EGLConfig?) {
        try {backend=BoardGL(context)}
        catch(e:RuntimeException) {
            android.util.Log.w("CoveRush","Switching to Canvas",e)
            backend=null;post {failed()}
        }
    }
    override fun onSurfaceChanged(gl:GL10?,width:Int,height:Int) {w=width;h=height}
    override fun onDrawFrame(gl:GL10?) {
        val frame=pending.getAndSet(null)
        if(frame!=null) {current?.let{commands.offer(it)};current=frame}
        val f=current?:return
        backend?.draw(f,w,h)
    }
}

@Composable
internal fun RushStage(session:RushSession,p:Pet,c:Pier,motion:Boolean,zoom:State<Float>,
    modifier:Modifier, fallback:@Composable ()->Unit) {
    val context=LocalContext.current
    var failed by remember {mutableStateOf(
        context.getSystemService(android.app.ActivityManager::class.java).deviceConfigurationInfo.reqGlEsVersion<0x30000)}
    if(failed) {fallback();return}
    val display=remember(context){RunDisplay(context){failed=true}}
    AndroidView(factory={display},modifier=modifier)
    LifecycleResumeEffect(display) {
        display.onResume()
        onPauseOrDispose { display.onPause() }
    }
    LaunchedEffect(display,p,c,motion) {
        snapshotFlow { Triple(session.frameId,session.state,zoom.value) }.collect {
            display.submit(p,session,c,motion,it.third)
        }
    }
}

private class BoardGL(ctx:Context) {
    private val program=glCreateProgram()
    private val tex=IntArray(2)
    private val buffer=IntArray(1)
    private val vao=IntArray(1)
    private val bounds:Int
    private val actor=Performance()
    private val pip=LimeModel(ctx.resources)
    init {
        fun attach(type:Int,code:String) {
            val shader=glCreateShader(type)
            glShaderSource(shader,code);glCompileShader(shader)
            val ok=IntArray(1);glGetShaderiv(shader,GL_COMPILE_STATUS,ok,0)
            check(ok[0]!=0){glGetShaderInfoLog(shader)}
            glAttachShader(program,shader);glDeleteShader(shader)
        }
        attach(GL_VERTEX_SHADER,QUAD_VERTEX)
        attach(GL_FRAGMENT_SHADER,QUAD_FRAGMENT)
        glLinkProgram(program)
        val ok=IntArray(1);glGetProgramiv(program,GL_LINK_STATUS,ok,0)
        check(ok[0]!=0){glGetProgramInfoLog(program)}
        bounds=glGetUniformLocation(program,"scale")
        glGenVertexArrays(1,vao,0);glBindVertexArray(vao[0])
        glGenBuffers(1,buffer,0);glBindBuffer(GL_ARRAY_BUFFER,buffer[0])
        for(i in 0..1) {
            glEnableVertexAttribArray(i)
            glVertexAttribPointer(i,4,GL_FLOAT,false,32,i*16)
        }
        glGenTextures(2,tex,0)
        for(i in 0..1) {
            glBindTexture(GL_TEXTURE_2D,tex[i])
            val image=BitmapFactory.decodeResource(ctx.resources,if(i==0)R.drawable.rush_bay else R.drawable.rush_props)
            GLUtils.texImage2D(GL_TEXTURE_2D,0,image,0)
            image.recycle()
            glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_S,GL_CLAMP_TO_EDGE)
            glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_T,GL_CLAMP_TO_EDGE)
            glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MAG_FILTER,GL_LINEAR)
            glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,if(i==0) GL_LINEAR else GL_LINEAR_MIPMAP_LINEAR)
            if(i==1)glGenerateMipmap(GL_TEXTURE_2D)
        }
        glBlendFunc(GL_ONE,GL_ONE_MINUS_SRC_ALPHA)
        check(glGetError()==GL_NO_ERROR)
    }
    fun draw(f:PierFrame,w:Int,h:Int) {
        if(w<=0 || h<=0)return
        val c=f.camera
        glViewport(0,0,w,h)
        glClear(GL_DEPTH_BUFFER_BIT)
        glDisable(GL_DEPTH_TEST)
        glDisable(GL_BLEND)
        glUseProgram(program)
        glUniform2f(bounds,2f/c.w,-2f/c.h)
        glBindVertexArray(vao[0])
        glBindBuffer(GL_ARRAY_BUFFER,buffer[0])
        glBufferData(GL_ARRAY_BUFFER,f.data.limit()*4,f.data,GL_STREAM_DRAW)
        glBindTexture(GL_TEXTURE_2D,tex[0])
        glDrawArrays(GL_TRIANGLES,0,6)
        glEnable(GL_BLEND)
        glBindTexture(GL_TEXTURE_2D,tex[1])
        glDrawArrays(GL_TRIANGLES,6,f.split-6)
        glDisable(GL_BLEND)
        glEnable(GL_DEPTH_TEST)
        val side=(f.span*w/c.w).roundToInt()
        glViewport((f.hero.x*w/c.w-side*.5f).roundToInt(),(h-f.hero.y*h/c.h-(1f-Sole)*side).roundToInt(),side,side)
        pip.draw(f.pet,f.pose,actor.at(f.pose),false)
        val front=f.data.limit()/8-f.split
        if(front>0) {
            glViewport(0,0,w,h)
            glDisable(GL_DEPTH_TEST);glEnable(GL_BLEND)
            glUseProgram(program);glBindVertexArray(vao[0])
            glDrawArrays(GL_TRIANGLES,f.split,front)
        }
    }
}
private const val QUAD_VERTEX="""#version 300 es
layout(location=0) in vec4 point;
layout(location=1) in vec4 color;
uniform vec2 scale;
out vec2 uv;
out vec4 tint;
void main() {
    uv=point.zw;
    tint=vec4(color.rgb*color.a,color.a);
    gl_Position=vec4(point.xy*scale+vec2(-1.,1.),0.,1.);
}
"""
private const val QUAD_FRAGMENT="""#version 300 es
precision highp float;
in vec2 uv;
in vec4 tint;
uniform sampler2D atlas;
out vec4 pixel;
void main() {
    if(uv.x>=0.) pixel=texture(atlas,uv)*tint;
    else if(uv.x< -2.) {
        bool rim=uv.x< -6.;
        float d=length(uv+vec2(rim?8.:4.,0.));
        float aa=max(.004,fwidth(d));
        float cover=1.-smoothstep(1.-aa,1.,d);
        if(rim)cover*=.105+.895*smoothstep(.935,.961,d);
        pixel=cover*tint;
    } else pixel=tint;
}
"""
