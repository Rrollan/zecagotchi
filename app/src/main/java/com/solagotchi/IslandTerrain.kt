package com.solagotchi

import android.content.res.AssetManager
import android.graphics.BitmapFactory
import android.opengl.GLES30.*
import android.opengl.GLUtils
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** ISL1 data is preprocessed from the three GLBs by scripts/pack-islands.mjs.
 * Resources live on the same EGL worker as the rig. No files are read during gestures. */
internal class IslandTerrain(private val program:Int, assets:AssetManager) {
    private val model=glGetUniformLocation(program,"model")
    private val projection=glGetUniformLocation(program,"projection")
    private val frame=glGetUniformLocation(program,"frame")
    private val eyes=glGetUniformLocation(program,"eyesOpen")
    private val response=glGetUniformLocation(program,"react")
    private val shores=(listOf("beach","cave","beacon")+(0..5).map{"egg$it"}+(0..2).map{"wild$it"})
        .map { name->lazy(LazyThreadSafetyMode.NONE){Mesh(assets,name)} }
    private class Mesh(assets:AssetManager,name:String) {
        private val vao:Int
        private val count:Int
        private val texture:Int
        init {
            val bytes=assets.open("islands/$name.mesh").use { it.readBytes() }
            val data=ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.LITTLE_ENDIAN)
            data.put(bytes).flip()
            check(data.int==0x314c5349)
            val vertices=data.int
            count=data.int
            check(vertices in 3..65535 && count in 3..300000 && count%3==0)
            check(data.remaining()==vertices*16+count*2)
            val ids=IntArray(2)
            glGenVertexArrays(1,ids,0)
            vao=ids[0]
            glBindVertexArray(vao)
            glGenBuffers(2,ids,0)
            glBindBuffer(GL_ARRAY_BUFFER,ids[0])
            glBufferData(GL_ARRAY_BUFFER,vertices*16,data,GL_STATIC_DRAW)
            glEnableVertexAttribArray(0)
            glVertexAttribPointer(0,3,GL_SHORT,false,16,0)
            glEnableVertexAttribArray(1)
            glVertexAttribPointer(1,1,GL_UNSIGNED_SHORT,true,16,6)
            glEnableVertexAttribArray(2)
            glVertexAttribPointer(2,3,GL_BYTE,true,16,8)
            glEnableVertexAttribArray(3)
            glVertexAttribPointer(3,2,GL_UNSIGNED_SHORT,true,16,12)
            data.position(12+vertices*16)
            glBindBuffer(GL_ELEMENT_ARRAY_BUFFER,ids[1])
            glBufferData(GL_ELEMENT_ARRAY_BUFFER,count*2,data,GL_STATIC_DRAW)
            glBindVertexArray(0)
            val bitmap=assets.open("islands/$name.webp").use { checkNotNull(BitmapFactory.decodeStream(it)) }
            glGenTextures(1,ids,0)
            texture=ids[0]
            glActiveTexture(GL_TEXTURE0)
            glBindTexture(GL_TEXTURE_2D,texture)
            GLUtils.texImage2D(GL_TEXTURE_2D,0,bitmap,0)
            bitmap.recycle()
            glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,GL_LINEAR_MIPMAP_LINEAR)
            glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MAG_FILTER,GL_LINEAR)
            glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_S,GL_CLAMP_TO_EDGE)
            glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_T,GL_CLAMP_TO_EDGE)
            glGenerateMipmap(GL_TEXTURE_2D)
        }
        fun bind(){
            glActiveTexture(GL_TEXTURE0)
            glBindTexture(GL_TEXTURE_2D,texture)
            glBindVertexArray(vao)
        }
        fun draw() = glDrawElements(GL_TRIANGLES,count,GL_UNSIGNED_SHORT,0)
    }

    fun draw(id:Int, vp:FloatArray, matrix:FloatArray, t:Float, sea:Boolean,react:Float=0f,eye:Float=1f) {
        val mesh=shores[id].value
        glUseProgram(program)
        glUniformMatrix4fv(model,1,false,matrix,0)
        glUniformMatrix4fv(projection,1,false,vp,0)
        mesh.bind()
        glUniform1f(response,react)
        glUniform1f(eyes,eye)
        glUniform3f(frame,t,id.toFloat(),0f)
        mesh.draw()
        if(sea){
            glUniform3f(frame,t,id.toFloat(),1f)
            mesh.draw()
        }
        glBindVertexArray(0)
    }
}

internal const val LAND_V="""#version 300 es
precision highp float;
layout(location=0) in vec3 point;
layout(location=1) in float visibility;
layout(location=2) in vec3 normal;
layout(location=3) in vec2 uv;
uniform mat4 model,projection;
uniform highp vec3 frame;
uniform highp float react;
uniform highp float eyesOpen;
out vec3 n;
out vec2 st;
out float ao;
out vec3 loc;
void main() {
    vec3 p=point/24000.;
    loc=p;
    mat3 m=mat3(model);
    vec3 scale2=vec3(dot(m[0],m[0]),dot(m[1],m[1]),dot(m[2],m[2]));
    n=normalize(m*(normal/scale2));
    st=uv; ao=visibility;
    float t=frame.x;
    if(frame.z>.5){
        p.xz*=1.095+.016*sin(t*2.+p.x*7.+p.z*4.+frame.y);
        p.y=-.157+min(0.,p.y)*.18;
    }else if(frame.y>8.5){
        float side=abs(p.x);
        float beat=sin(t*5.1);
        float swim=clamp(react,0.,1.);
        float ey=0.;
        float ex=.23;
        if(frame.y<9.5){
            float tentacle=1.-smoothstep(-.50,-.24,p.y);
            p.y+=tentacle*(.044+.080*swim)*sin(t*5.+atan(p.x,p.z)*4.);
            p.x*=1.+tentacle*.036*beat;
            ey=.125;
        }else if(frame.y<10.5){
            float wing=smoothstep(.28,.65,side)*smoothstep(-.23,.09,p.z);
            float angle=wing*(.31+.26*sin(t*8.+p.y*.8)+.18*swim);
            vec2 flap=mat2(cos(angle),sin(angle),-sin(angle),cos(angle))*vec2(side-.27,p.z);
            p.x=sign(p.x)*(flap.x+.27);
            p.z=flap.y;
            ey=.035;ex=.184;
        }else{
            float fin=smoothstep(.49,.74,side)*smoothstep(-.76,-.38,p.y)*(1.-smoothstep(-.08,.09,p.y));
            p.y+=fin*(.09*beat+.27*swim);
            p.z+=.14*swim*sign(p.x)*sin(t*12.)*(1.-smoothstep(-.83,-.60,p.y));
            ey=.14;ex=.226;
        }
        float blink=(1.-smoothstep(.09,.22,abs(side-ex)))*(1.-smoothstep(.13,.25,abs(p.y-ey)))*(1.-smoothstep(-.29,-.14,p.z));
        p.y=mix(p.y,ey+(p.y-ey)*max(.12,eyesOpen),blink);
        p.y*=1.+.014*beat;
    }else if(frame.y>2.5){
        // Egg motion is driven by the tapping animation in the parent transform.
    }else if(frame.y>1.5 && p.x>.12) {
        // Keep the lighthouse and roots still. Only bend the tree canopy.
        p.x+=smoothstep(.16,.52,p.y)*(.009*sin(t*1.9)+.045*max(0.,-react)*sin(t*18.));
    }else if(frame.y<.5 && p.x<.0) {
        p.x+=smoothstep(.32,.98,p.y)*(.018*sin(t*1.51+p.z*3.)+.094*react*sin(20.*t));
    }
    gl_Position=projection*model*vec4(p,1.);
}"""

internal const val LAND_F="""#version 300 es
precision highp float;
uniform sampler2D albedo;
uniform highp vec3 frame;
uniform highp float react;
in vec3 n;
in vec2 st;
in float ao;
in vec3 loc;
out vec4 o;
void main(){
    float t=frame.x;
    if(frame.z>.5){
        if(loc.y>.0)discard;
        float surf=.5+.5*sin(9.*loc.x-7.*loc.z+2.2*t);
        o=vec4(mix(vec3(.34,.96,.97),vec3(.94,1.,.97),smoothstep(.22,.96,surf)),1.);
        return;
    }
    vec3 base=texture(albedo,st,-.35).rgb;
    vec3 N=normalize(n);
    vec3 key=normalize(vec3(-.45,.77,.57));
    float f=smoothstep(-.57,.96,dot(N,key));
    vec3 tint=mix(vec3(.71,.64,.83),vec3(1.07,1.065,1.015),f);
    vec3 rgb=base*tint*mix(vec3(.56,.52,.73),vec3(1.),ao);
    rgb+=.066*pow(max(0.,dot(N,normalize(key+vec3(0.,0.,1.)))),17.);
    rgb+=.125*pow(1.-abs(N.z),3.)*max(0.,N.y)*vec3(1.,.95,.72);
    if(frame.y>2.5){
        rgb+=.08*pow(max(0.,dot(N,normalize(vec3(-.32,.51,1.)))),27.);
    }
    if(frame.y==2. && loc.y>.69 && loc.y<.91 && base.r>.72 && base.g>.48)
        rgb+=vec3(.37,.28,.13)*(max(0.,react)+1.)*pow(.5+.5*cos(3.*t+loc.x*19.),3.);
    if(frame.y==1. && base.b>base.r*1.6 && loc.y>.4)
        rgb+=vec3(.17,.21,.26)*(max(0.,react)+1.)*pow(.5+.5*sin(2.3*t+loc.x*10.+loc.y*4.),4.);
    if(frame.y<2.5 && frame.z<.5 && loc.y<-.14) rgb=mix(rgb,vec3(.20,.82,.86),smoothstep(.14,.23,-loc.y)*.78);
    o=vec4(rgb,1.);
}"""
