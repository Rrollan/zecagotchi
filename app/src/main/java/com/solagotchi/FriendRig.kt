package com.solagotchi

import android.content.res.AssetManager
import android.opengl.GLES30.*
import android.opengl.Matrix
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.*
import org.json.JSONObject

/** A single indexed draw per character. The offline GLBs use rigid joint-local vertices.
 * Bind poses and colors come from the same files that open in an external 3D viewer.
 * The app drives the pivots from gestures and game events instead of looping a clip. */
internal class FriendRig(private val shader:Int,assets:AssetManager) {
    private val projection=glGetUniformLocation(shader,"projection")
    private val bone=glGetUniformLocation(shader,"bones[0]")
    private val expression=glGetUniformLocation(shader,"expression")
    private val gem=glGetUniformLocation(shader,"crystal")
    private val all=arrayOf("mango","lumi","puff").map{Model(assets,it)}
    private val pose=FloatArray(24*16)
    private class Joint(val name:String,val x:Float,val y:Float,val z:Float) {
        var parent = -1
        val side=if(name.endsWith(".L"))-1f else 1f
        val part=name.substringBefore('.')
    }

    /** Only the tightly packed layout emitted by sculpt_friends.py is supported. */
    private class Model(assets:AssetManager,name:String) {
        val joints:Array<Joint>
        private val vao:Int
        private val count:Int
        init {
            val src=assets.open("friends/$name.glb").use { it.readBytes() }
            val buf=ByteBuffer.wrap(src).order(ByteOrder.LITTLE_ENDIAN)
            check(buf.int==0x46546c67 && buf.int==2 && buf.int==src.size)
            val size=buf.int
            check(buf.int==0x4e4f534a)
            val json=JSONObject(String(src,20,size,Charsets.UTF_8))
            val nodes=json.getJSONArray("nodes")
            val views=json.getJSONArray("bufferViews")
            val vertices=views.getJSONObject(0)
            val indices=views.getJSONObject(1)
            val offset=28+size
            check(vertices.getInt("byteStride")==40 && vertices.getInt("byteOffset")==0)
            val bytes=vertices.getInt("byteLength")
            count=indices.getInt("byteLength")/2
            check(bytes%40==0 && bytes/40<=65535 && nodes.length() in 1..24)
            joints=Array(nodes.length()){i->
                val node=nodes.getJSONObject(i)
                val pos=node.getJSONArray("translation")
                Joint(node.getString("name"),pos.getDouble(0).toFloat(),pos.getDouble(1).toFloat(),pos.getDouble(2).toFloat())
            }
            val gpu=ByteBuffer.allocateDirect(max(bytes,count*2)).order(ByteOrder.nativeOrder())
            val ids=IntArray(2)
            glGenVertexArrays(1,ids,0);vao=ids[0]
            glBindVertexArray(vao)
            glGenBuffers(2,ids,0)
            glBindBuffer(GL_ARRAY_BUFFER,ids[0])
            gpu.put(src,offset,bytes).flip()
            glBufferData(GL_ARRAY_BUFFER,bytes,gpu,GL_STATIC_DRAW)
            for(k in 0..2) {
                glEnableVertexAttribArray(k)
                glVertexAttribPointer(k,3,GL_FLOAT,false,40,k*12)
            }
            glEnableVertexAttribArray(3)
            glVertexAttribPointer(3,4,GL_UNSIGNED_BYTE,false,40,36)
            val ix=offset+indices.getInt("byteOffset")
            val meshes=json.getJSONArray("meshes")
            val accessors=json.getJSONArray("accessors")
            gpu.clear()
            for(i in joints.indices) {
                val info=nodes.getJSONObject(i)
                info.optJSONArray("children")?.let{children->
                    for(c in 0 until children.length()){
                        val child=children.getInt(c)
                        check(child>i)
                        joints[child].parent=i
                    }
                }
                if(!info.has("mesh")) continue
                val prim=meshes.getJSONObject(info.getInt("mesh")).getJSONArray("primitives").getJSONObject(0)
                val pos=accessors.getJSONObject(prim.getJSONObject("attributes").getInt("POSITION"))
                val base=pos.getInt("byteOffset")/40
                val part=accessors.getJSONObject(prim.getInt("indices"))
                check(part.getInt("componentType")==5123)
                buf.position(ix+part.getInt("byteOffset"))
                repeat(part.getInt("count")) { gpu.putShort((base+(buf.short.toInt() and 65535)).toShort()) }
            }
            check(gpu.position()==count*2)
            gpu.flip()
            glBindBuffer(GL_ELEMENT_ARRAY_BUFFER,ids[1])
            glBufferData(GL_ELEMENT_ARRAY_BUFFER,count*2,gpu,GL_STATIC_DRAW)
            glBindVertexArray(0)
        }
        fun draw(){
            glBindVertexArray(vao)
            glDrawElements(GL_TRIANGLES,count,GL_UNSIGNED_SHORT,0)
            glBindVertexArray(0)
        }
    }

    fun draw(kind:Int,vp:FloatArray,world:FloatArray,time:Float,eyes:Float,gaze:Float,
             pace:Float=0f,jump:Float=0f,press:Float=0f,note:Int=0,still:Boolean=false){
        val model=all[kind]
        val t=if(still)0f else time
        val blink=if(still)1f else eyes
        val flap=when(kind){0->3.35f;1->6.7f;else->9.3f}
        for(i in model.joints.indices){
            val pivot=model.joints[i]
            val k=i*16
            if(pivot.parent<0)world.copyInto(pose,k) else
                pose.copyInto(pose,k,pivot.parent*16,pivot.parent*16+16)
            val d=pivot.side
            Matrix.translateM(pose,k,pivot.x,pivot.y,pivot.z)
            when(pivot.part){
                "Head" -> {
                    Matrix.translateM(pose,k,0f,.028f*sin(t*3.26f)-press*.15f,0f)
                    Matrix.rotateM(pose,k,3.4f*sin(t*2.31f)+jump*8f,0f,0f,1f)
                    Matrix.rotateM(pose,k,76*gaze,0f,1f,0f)
                    Matrix.rotateM(pose,k,2.8f*sin(t*3.11f)+press*12f,1f,0f,0f)
                }
                "Eye" -> Matrix.scaleM(pose,k,1f,max(.068f,blink),1f)
                "Gaze" -> Matrix.translateM(pose,k,gaze,.018f*sin(t*1.94f)+jump*.027f,0f)
                "Smile" -> Matrix.scaleM(pose,k,1f+.16f*jump,1f+.14f*sin(t*4.07f)+jump*.25f,1f)
                "Tuft" -> Matrix.rotateM(pose,k,d*(6f*sin(t*3.56f+d)+jump*13f+press*16f),0f,0f,1f)
                "Leg0","Leg1","Leg2" -> {
                    val step=sin(6f*t+pivot.part.last().digitToInt()*2.09f+d*1.5f)
                    Matrix.rotateM(pose,k,d*(step*(3f+22f*pace)+jump*23f),0f,0f,1f)
                    Matrix.translateM(pose,k,0f,max(0f,step)*.13f*pace,0f)
                }
                "Arm" -> {
                    val phase=t*flap+d*(if(kind==0)1.34f else .13f)
                    val amplitude=when(kind){0->12f;1->25f;else->31f}
                    val lift=if(kind==0)jump*52f else jump*34f
                    Matrix.rotateM(pose,k,d*(lift+amplitude*sin(phase)-press*21f),0f,0f,1f)
                    Matrix.rotateM(pose,k,d*16f*cos(phase),0f,1f,0f)
                }
                "Tip" -> Matrix.rotateM(pose,k,d*(12f*sin(t*flap-.88f)+jump*17f),0f,0f,1f)
                "Scarf" -> Matrix.rotateM(pose,k,11f*sin(5.2f*t)+press*26f,0f,0f,1f)
            }
        }
        glUseProgram(shader)
        glUniformMatrix4fv(projection,1,false,vp,0)
        glUniformMatrix4fv(bone,model.joints.size,false,pose,0)
        glUniform2f(expression,blink,if(note==0)0f else 1f)
        glUniform3f(gem,(note shr 16 and 255)/255f,(note shr 8 and 255)/255f,(note and 255)/255f)
        model.draw()
    }
}

internal const val FRIEND_V="""#version 300 es
precision highp float;
layout(location=0) in vec3 point;
layout(location=1) in vec3 normal;
layout(location=2) in vec3 paint;
layout(location=3) in vec4 rig;
uniform mat4 bones[24];
uniform mat4 projection;
out vec3 N;
out vec3 body;
out float shade;
flat out int finish;
void main(){
    mat4 m=bones[int(rig.x)];
    mat3 q=mat3(m);
    vec3 l=vec3(dot(q[0],q[0]),dot(q[1],q[1]),dot(q[2],q[2]));
    N=normalize(q*(normal/max(l,vec3(1e-10))));
    finish=int(rig.y);
    body=1.055*pow(paint,vec3(.4166667))-.055;
    shade=1.-rig.z/255.;
    gl_Position=projection*m*vec4(point,1.);
}"""

internal const val FRIEND_F="""#version 300 es
precision highp float;
precision highp int;
in vec3 N;
in vec3 body;
in float shade;
flat in int finish;
uniform vec2 expression;
uniform vec3 crystal;
out vec4 frag;
void main(){
    vec3 n=normalize(N);
    if(n.z<0.)n=-n;
    vec3 albedo=body*body;
    float gloss=.84;
    $STUDIO_LIGHT
    vec3 col=sqrt(max(radiance,vec3(0.)));
    if(finish==0 || finish==8) {
        float tone=clamp(.30+.36*dot(n,key)+.115*fill+.14*front+.22*rear,0.,1.);
        vec3 shadow=body*vec3(.74,.61,.78);
        vec3 lit=mix(shadow,body,smoothstep(.02,.60,tone));
        lit=mix(lit,min(vec3(1.),body*1.10+vec3(.06,.04,.019)),smoothstep(.51,1.,tone));
        float sheen=gloss*(.08*glint+.63*back+.84*rim);
        col=mix(lit,vec3(1.,1.,.965),clamp(sheen,0.,.96));
    }
    col*=mix(vec3(1.),vec3(.48,.41,.59),shade*.68);
    if(finish==1)col=mix(col,vec3(.94,.955,1.),.36);
    if(finish==2)col=mix(vec3(.44,.185,.402),vec3(.152,.081,.204),smoothstep(-.69,.04,n.y));
    if(finish==3 || finish==4 || finish==5)col=body;
    if(((finish>=1 && finish<=3) || finish==8) && expression.x<.18)col=vec3(.19,.081,.22);
    if(finish==7)col=mix(col,crystal,expression.y*.84);
    frag=vec4(col,1.);
}"""
