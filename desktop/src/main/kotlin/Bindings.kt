package com.solagotchi

import java.nio.*
import java.awt.image.BufferedImage
import org.lwjgl.opengl.GL33C as GL
import org.lwjgl.system.MemoryUtil
import kotlin.math.*

internal class AssetManager {
    fun open(name:String)=checkNotNull(javaClass.getResourceAsStream("/$name")){name}
}
internal class Resources { val assets=AssetManager() }
internal object Stage { val resources=Resources() }
internal data class Offset(val x:Float,val y:Float)

internal object GLUtils {
    fun texImage2D(target:Int,level:Int,b:BufferedImage,border:Int) {
        GL.glTexImage2D(target, level, GL.GL_RGBA8,b.width,b.height,border,GL.GL_BGRA,GL.GL_UNSIGNED_BYTE,b.getRGB(0,0,b.width,b.height,null,0,b.width))
    }
}
internal fun glGenBuffers(n:Int,a:IntArray,i:Int){repeat(n){a[i+it]=GL.glGenBuffers()}}
internal fun glGenTextures(n:Int,a:IntArray,i:Int){repeat(n){a[i+it]=GL.glGenTextures()}}
internal fun glGenVertexArrays(n:Int,a:IntArray,i:Int){repeat(n){a[i+it]=GL.glGenVertexArrays()}}
internal fun glGetShaderiv(s:Int,q:Int,a:IntArray,i:Int){a[i]=GL.glGetShaderi(s,q)}
internal fun glGetProgramiv(s:Int,q:Int,a:IntArray,i:Int){a[i]=GL.glGetProgrami(s,q)}
internal fun glBufferData(t:Int,size:Int,b:Buffer,u:Int){
    check(b.isDirect && size <= b.remaining()*when(b){is ByteBuffer->1;is ShortBuffer->2;else->4})
    GL.nglBufferData(t,size.toLong(),MemoryUtil.memAddress(b),u)
    java.lang.ref.Reference.reachabilityFence(b)
}
internal fun glVertexAttribPointer(slot:Int,n:Int,type:Int,normalized:Boolean,stride:Int,o:Int)=GL.glVertexAttribPointer(slot,n,type,normalized,stride,o.toLong())
internal fun glDrawElements(mode:Int,n:Int,t:Int,o:Int)=GL.glDrawElements(mode,n,t,o.toLong())
internal fun glDrawElementsInstanced(mode:Int,n:Int,t:Int,o:Int,k:Int)=GL.glDrawElementsInstanced(mode,n,t,o.toLong(),k)
internal fun glUniform3fv(loc:Int,n:Int,a:FloatArray,i:Int){
    require(i==0 && n*3==a.size)
    GL.glUniform3fv(loc,a)
}
private val oneMatrix=FloatArray(16)
internal fun glUniformMatrix4fv(loc:Int,n:Int,tr:Boolean,a:FloatArray,i:Int){
    val src=when {
        i==0 && a.size==n*16 -> a
        n==1 -> a.copyInto(oneMatrix,0,i,i+16)
        else -> a.copyOfRange(i,i+16*n)
    }
    GL.glUniformMatrix4fv(loc,tr,src)
}

// Column-major postmultiplication matches android.opengl.Matrix, including joint offsets.
internal object Matrix {
    fun setIdentityM(m:FloatArray,o:Int){
        m.fill(0f,o,o+16)
        for(i in 0..3)m[o+5*i]=1f
    }
    fun orthoM(m:FloatArray,o:Int,l:Float,r:Float,b:Float,t:Float,n:Float,f:Float){
        setIdentityM(m,o)
        m[o]=2/(r-l);m[o+5]=2/(t-b);m[o+10]=-2/(f-n)
        m[o+12]=(l+r)/(l-r);m[o+13]=(b+t)/(b-t);m[o+14]=(f+n)/(n-f)
    }
    fun translateM(m:FloatArray,o:Int,x:Float,y:Float,z:Float){
        for(i in o until o+4)m[i+12]+=m[i]*x+m[i+4]*y+m[i+8]*z
    }
    fun scaleM(m:FloatArray,o:Int,x:Float,y:Float,z:Float){
        for(i in o until o+4){m[i]*=x;m[i+4]*=y;m[i+8]*=z}
    }
    fun rotateM(m:FloatArray,o:Int,deg:Float,x:Float,y:Float,z:Float){
        val a=when{ x==1f->4;y==1f->8;z==1f->0;else->error("Expected a principal axis") }
        val b=(a+4)%12
        val c=cos(deg*.017453293f);val s=sin(deg*.017453293f)
        for(i in o until o+4){
            val u=m[i+a];val v=m[i+b]
            m[i+a]=u*c+v*s;m[i+b]=v*c-u*s
        }
    }
    fun multiplyMV(r:FloatArray,i:Int,m:FloatArray,o:Int,v:FloatArray,j:Int){
        for(k in 0..3)r[i+k]=m[o+k]*v[j]+m[o+4+k]*v[j+1]+m[o+8+k]*v[j+2]+m[o+12+k]*v[j+3]
    }
    fun multiplyMM(r:FloatArray,i:Int,m:FloatArray,o:Int,v:FloatArray,j:Int){
        for(k in 0..3)multiplyMV(r,i+4*k,m,o,v,j+4*k)
    }
}
