package com.solagotchi

import java.awt.*
import java.awt.geom.*
import java.awt.image.BufferedImage
import java.awt.image.DataBufferInt
import java.awt.font.TextAttribute
import javax.imageio.ImageIO
import org.lwjgl.opengl.GL33C.*
import kotlin.math.*

internal class Canvas {
    private val background=0xfffbf2
    private val tex=glGenTextures()
    private val vao=glGenVertexArrays()
    private var last=""
    private var bitmap:BufferedImage?=null
    private val program=glCreateProgram().also{p->
        fun add(kind:Int,source:String){
            val s=glCreateShader(kind)
            glShaderSource(s,"#version 330 core\n"+source);glCompileShader(s)
            check(glGetShaderi(s,GL_COMPILE_STATUS)==GL_TRUE){glGetShaderInfoLog(s)}
            glAttachShader(p,s);glDeleteShader(s)
        }
        add(GL_VERTEX_SHADER,"out vec2 uv;void main(){vec2 v=vec2((gl_VertexID<<1)&2,gl_VertexID&2);uv=vec2(v.x,1.-v.y);gl_Position=vec4(v*2.-1.,0.,1.);}")
        add(GL_FRAGMENT_SHADER,"uniform sampler2D art;in vec2 uv;out vec4 col;void main(){col=texture(art,uv);}")
        glLinkProgram(p);check(glGetProgrami(p,GL_LINK_STATUS)==GL_TRUE){glGetProgramInfoLog(p)}
    }
    fun paint(x:Int,w:Int,h:Int,token:String,bw:Int=w,bh:Int=h,overlay:Boolean=false,draw:(Graphics2D)->Unit){
        glDisable(GL_DEPTH_TEST)
        if(overlay){
            glEnable(GL_BLEND);glBlendFunc(GL_SRC_ALPHA,GL_ONE_MINUS_SRC_ALPHA)
        }else glDisable(GL_BLEND)
        glViewport(x,0,w,h);glBindVertexArray(vao);glUseProgram(program)
        glActiveTexture(GL_TEXTURE0);glBindTexture(GL_TEXTURE_2D,tex)
        if(last!=token){
            last=token
            val resize=bitmap?.let{it.width!=bw || it.height!=bh}!=false
            if(resize){
                bitmap=BufferedImage(bw,bh,BufferedImage.TYPE_INT_ARGB)
                glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,GL_LINEAR)
                glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MAG_FILTER,GL_LINEAR)
                glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_S,GL_CLAMP_TO_EDGE)
                glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_T,GL_CLAMP_TO_EDGE)
            }
            val img=bitmap!!
            val g=img.createGraphics()
            g.composite=AlphaComposite.Src
            g.color=if(overlay)Color(0,true) else Color(background);g.fillRect(0,0,bw,bh)
            g.composite=AlphaComposite.SrcOver
            draw(g)
            g.dispose()
            val pixels=(img.raster.dataBuffer as DataBufferInt).data
            if(resize)glTexImage2D(GL_TEXTURE_2D,0,GL_RGBA8,bw,bh,0,GL_BGRA,GL_UNSIGNED_BYTE,pixels)
            else glTexSubImage2D(GL_TEXTURE_2D,0,0,0,bw,bh,GL_BGRA,GL_UNSIGNED_BYTE,pixels)
        }
        glDrawArrays(GL_TRIANGLES,0,3)
        glDisable(GL_BLEND)
    }
}
