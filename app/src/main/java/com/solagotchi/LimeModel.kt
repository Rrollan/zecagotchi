package com.solagotchi

import android.content.res.Resources
import android.opengl.GLES30.*
import android.opengl.Matrix
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.*

import androidx.compose.ui.geometry.Offset

private fun FloatArray.reset() = Matrix.setIdentityM(this,0)
private fun FloatArray.shift(x:Float,y:Float,z:Float) = Matrix.translateM(this,0,x,y,z)
private fun FloatArray.roll(angle:Float) = Matrix.rotateM(this,0,angle,0f,0f,1f)
private fun FloatArray.turn(angle:Float) = Matrix.rotateM(this,0,angle,0f,1f,0f)
private fun FloatArray.nod(angle:Float) = Matrix.rotateM(this,0,angle,1f,0f,0f)
private fun FloatArray.scale(x:Float,y:Float,z:Float) = Matrix.scaleM(this,0,x,y,z)

private val neck = floatArrayOf(-.146f, 2.40f, .048f, 1f)

/** Both the active GLES model and the flight predictor use these exact neck and head pivots. */
private fun placeHead(a: Acting, age: Float, torso: FloatArray, head: FloatArray, tmp: FloatArray) {
    val squeeze = a.squat
    val young = PipAge.young(age)
    val baby = PipAge.baby(age)
    val elder = PipAge.adult(age)
    torso.reset()
    torso.shift(0f,PipAge.hip(age)+squeeze*.67f,0f)
    torso.roll(a.sway); torso.turn(a.twist)
    torso.scale(1.013f-.203f*squeeze+.043f*young+.077f*baby+.095f*elder,
        PipAge.spine(age)+.26f*squeeze,1f+.088f*baby+.034f*elder)
    Matrix.multiplyMV(tmp,0,torso,0,neck,0)
    head.reset()
    head.shift(tmp[0],tmp[1]+PipAge.chinOffset(age),tmp[2]+.054f*baby)
    head.roll(a.tilt+a.sway*.57f+6f)
    head.turn(a.face+.72f*a.twist)
    head.nod(a.chin-3f)
    val large=PipAge.head(age)
    head.scale(large,large,large)
}

internal class BiteProjection {
    private val torso = FloatArray(16)
    private val head = FloatArray(16)
    private val tmp = FloatArray(4)
    private val actor = Acting()
    // Inner tongue halfway between the lip and arch at the catch pose (see lip in the shader).
    private val target = floatArrayOf(-.02f, -.262f, 1.20f, 1f)
    fun point(t: Float, look: Float, yaw: Float, age: Float, phase: Float, hat: Int = 0): Offset {
        actor.pose(LimePose(t, Mood.BREEZE, Move.EAT, phase, look, yaw, age))
        placeHead(actor, age, torso, head, tmp)
        Matrix.multiplyMV(tmp, 0, head, 0, target, 0)
        val spin = (yaw + actor.spin) * .017453293f
        val x = tmp[0] * cos(spin) + tmp[2] * sin(spin)
        val z = tmp[2] * cos(spin) - tmp[0] * sin(spin)
        val y = tmp[1] * cos(.095f) - z * sin(.095f)
        val scale = studioScale(age, hat)
        return Offset(.5f + (x * scale - .068f) / 6.12f, .892f - y * scale / 6.12f)
    }
}

internal fun studioScale(age: Float, hat: Int) = bodyScale(age) * when (hat) {
    3 -> .854f
    1, 2 -> .90f
    4 -> .95f
    else -> 1f
}

/** Studio.glb, compiled by scripts/bake_studio.py. Mesh and expression targets stay in VRAM. */
internal class LimeModel(resources: Resources) {
    private val program = glCreateProgram()
    private val nodes: Int
    private val frames: Int
    private val matrices: FloatArray
    private val pose: FloatArray
    private val meshes: Array<Mesh>
    private class Mesh(val vao:Int, val count:Int, val node:Int, val color:Int, val hat:Int)

    private fun compile(kind:Int, source:String) {
        val shader = glCreateShader(kind)
        glShaderSource(shader,source)
        glCompileShader(shader)
        val result = IntArray(1)
        glGetShaderiv(shader,GL_COMPILE_STATUS,result,0)
        check(result[0]!=0) { glGetShaderInfoLog(shader) }
        glAttachShader(program,shader)
        glDeleteShader(shader)
    }

    init {
        compile(GL_VERTEX_SHADER,LIME_VERTEX)
        compile(GL_FRAGMENT_SHADER,LIME_FRAGMENT)
        glLinkProgram(program)
        val r = IntArray(1)
        glGetProgramiv(program,GL_LINK_STATUS,r,0)
        check(r[0]!=0) { glGetProgramInfoLog(program) }
        glUseProgram(program)
        val src = resources.assets.open("pip.lime").use { it.readBytes() }
        val input = ByteBuffer.wrap(src).order(ByteOrder.LITTLE_ENDIAN)
        check(input.int==0x50495035)
        nodes=input.int
        frames=input.int
        val parts=input.int
        fun floats(size:Int):FloatArray {
            val data=FloatArray(size)
            input.asFloatBuffer().get(data)
            input.position(input.position()+size*4)
            return data
        }
        matrices=floats(frames*nodes*16)
        input.position(input.position() + frames * nodes * 16) // reserved expression channel
        pose=FloatArray(nodes*16)
        val gpu=ByteBuffer.allocateDirect(input.remaining()).order(ByteOrder.nativeOrder())
        val start=input.position()
        gpu.put(input)
        input.position(start)
        val ids=IntArray(2)
        fun upload(target:Int,size:Int) {
            gpu.position(input.position()-start)
            glBufferData(target,size,gpu,GL_STATIC_DRAW)
            input.position(input.position()+size)
        }
        meshes=Array(parts) {
            val node=input.int
            val color=input.int
            val hat=input.int
            val vertices=input.int
            val stride=input.int*4
            val count=input.int
            glGenVertexArrays(1,r,0)
            glBindVertexArray(r[0])
            glGenBuffers(2,ids,0)
            glBindBuffer(GL_ARRAY_BUFFER,ids[0])
            upload(GL_ARRAY_BUFFER,vertices*stride)
            glBindBuffer(GL_ELEMENT_ARRAY_BUFFER,ids[1])
            upload(GL_ELEMENT_ARRAY_BUFFER,count*2)
            var offset=0
            var slot=0
            while(offset<stride) {
                val dim=when(slot){ 2 -> 4; 3 -> 1; else -> 3 }
                glEnableVertexAttribArray(slot)
                glVertexAttribPointer(slot,dim,GL_FLOAT,false,stride,offset)
                offset+=dim*4
                slot++
            }
            Mesh(r[0],count,node,color,hat)
        }
        check(!input.hasRemaining() && glGetError()==GL_NO_ERROR)
        glEnable(GL_DEPTH_TEST)
        glClearColor(0f,0f,0f,0f)
        android.util.Log.i("LimePip","Pip Studio ready, articulated rig on "+glGetString(GL_RENDERER))
    }

    private fun uniform(name:String)=glGetUniformLocation(program,name)
    private val model=uniform("model[0]")
    private val motion=uniform("motion")
    private val crouch=uniform("crouch")
    private val ramp=uniform("ramp[0]")
    private val pigment=uniform("pigment")
    private val region=uniform("part")
    private val mouth=uniform("mouth")
    private val arm=uniform("arm")
    private val wrist=uniform("wrist")
    private val facial=uniform("facial")
    private val gloss=uniform("gloss")
    private val control=uniform("control")
    private val detail=uniform("detail")
    private val ageWeights=uniform("ageWeights")

    private fun colors(a:Int,b:Int=a,c:Int=a):FloatArray {
        val rgb=intArrayOf(a,b,c)
        return FloatArray(9) { i -> ((rgb[i/3] shr (16-i%3*8)) and 255)/255f }
    }
    private val paint=arrayOf(
        colors(0),colors(0x39AB16,0x91F020,0xC4FF54),colors(0x209620,0x7AE61A,0xB6FF42),
        colors(0xDD7D3B,0xFFD780,0xFFF7C7),colors(0xE0E4FF,0xFFFFFF,0xFFFFFF),
        colors(0x38233C),colors(0x4A2A58,0x34203F,0x291D39),colors(0x26994a),
        colors(0xC81817,0xFF4222,0xFF8C38),colors(0xB70C36,0xF62C2A,0xFF6342),
        colors(0x651CCC,0xA54AF8,0xE593FF),colors(0xF7993E,0xFFC540,0xFFE78E),
        colors(0xFFFFFF),colors(0x372E50,0x403554,0x524468),colors(0x21F5AE),
        colors(0x48C7FF),colors(0xD474FF),colors(0xFF5F86)
    )
    private val coats=arrayOf(paint[1],colors(0xF57638,0xFFAC3D,0xFFDB69),
        colors(0x8863DC,0xBE97FF,0xE8C8FF),colors(0x028BCB,0x22D6EF,0x88F8FF),
        colors(0x37306F,0x6559AD,0x9992EE),colors(0xDC5686,0xFF95BA,0xFFCFD9))

    private val spots=arrayOf(paint[7],colors(0xAF4C2C),colors(0x6338AB),colors(0x007BAC),
        colors(0xBBA9FF),colors(0xC64271))
    private val torso=FloatArray(16)
    private val head=FloatArray(16)
    private val pivot=FloatArray(16)
    private val finger=FloatArray(16)
    private val tmp=FloatArray(16)
    private val curl=FloatArray(16)
    private fun set(n:Int,parent:FloatArray) = Matrix.multiplyMM(pose,n*16,parent,0,matrices,n*16)

    private fun paw(h:Hand,left:Boolean,a:Acting,t:Float,age:Float) {
        torso.copyInto(pivot)
        pivot.shift(h.x,h.y,h.z)
        val shape=PipAge.spine(age)
        val pawScale=1f-.099f*PipAge.baby(age)
        pivot.scale(pawScale,pawScale/shape,pawScale)
        pivot.roll(h.roll)
        pivot.turn(if(left) 14f+22f*h.fold else -12f-27f*h.fold)
        pivot.nod(-2f-22f*h.fold)
        val size=.99f-h.fold*.088f+if(left) .23f*a.palms else 0f
        pivot.scale(size,size,size)
        if(left){set(83,pivot);set(84,pivot)} else set(63,pivot)
        for(i in 0..3) {
            val node=if(left) 67+4*i else 51+3*i
            val count=if(left)3 else 2
            val offset=(node+count)*16
            val x=matrices[offset+12]
            val y=matrices[offset+13]
            pivot.copyInto(finger)
            finger.shift(x,y,0f)
            finger.roll((i-1.5f)*(16f*h.fold-4f*h.fan)+h.fan*6f*sin(13f*t-i*.53f))
            finger.nod(h.fold*(29f+3f*i)+h.fan*11f*sin(t*13f-i*.8f))
            finger.scale(1f,1f-h.fold*.13f,1f)
            finger.shift(-x,-y,0f)
            for(k in 0 until count)set(node+k,finger)
        }
    }
    private val pin=floatArrayOf(0f,0f,0f,1f)
    private fun rig(a:Acting,age:Float,t:Float,s:LimePose) {
        val baby=PipAge.baby(age)
        val young=PipAge.young(age)
        val elder=PipAge.adult(age)
        glUniform3f(ageWeights,baby,young,elder)
        val squeeze=a.squat
        placeHead(a, age, torso, head, tmp)
        set(65,torso);set(86,torso);set(66,torso)
        for(i in 13..39)set(i,head)
        for(i in 40..50)set(i,torso)
        // The first scarf grows out from the knot. The two cloth tips lag independently.
        for(i in 48..49){
            Matrix.rotateM(pose,i*16,a.ribbon*.68f+(i-48)*6f*sin(3.12f*t)+-19f*young-6f*elder,0f,0f,1f)
            Matrix.scaleM(pose,i*16,(1f-.17f*young+.23f*elder)*(1f-.98f*baby),1f+.24f*elder,1f)
        }
        if(baby>0f) for(i in 40..47) if(i==40 || i==47) Matrix.scaleM(pose,i*16,
            1f-.92f*baby,1f-.92f*baby,1f-.92f*baby)
        // Pin and enamel share the pivot of the brooch.
        torso.copyInto(pivot)
        Matrix.multiplyMV(tmp,0,matrices,46*16,pin,0)
        pivot.shift(tmp[0],tmp[1]+PipAge.pinOffset(age),tmp[2]+.039f*baby)
        pivot.roll(2.1f*sin(3.06f*t))
        pivot.turn(-a.twist*.65f)
        val diameter=1.026f+.236f*a.shine-.095f*young-.19f*baby+.134f*elder
        // Cancel the rib cage stretch so the enamel stays circular at every age.
        pivot.scale(diameter/(1.013f+.043f*young+.077f*baby+.095f*elder),
            diameter/PipAge.spine(age),diameter)
        pivot.shift(-tmp[0],-tmp[1],-tmp[2])
        for(i in 41..45)set(i,pivot)
        if(elder>0f) {
            // Gold lip stays behind the dark enamel face.
            val rim=1f+.093f*elder
            Matrix.scaleM(pose,41*16,rim,rim,1f)
        }
        paw(a.left,true,a,t,age)
        paw(a.right,false,a,t,age)
        for(side in 0..1){
            val lift=if(side==0) a.toeL else a.toeR
            pivot.reset()
            val x=if(side==0) -.49f else .49f
            if(s.running) {
                // Each complete leg swings at its own hip, rather than lengthening the feet.
                val sign=if(side==0)1f else -1f
                val swing=sign*cos(s.cadence)*(1f-s.sliding)*(1f-s.flight)
                pivot.shift(x,1.04f+lift,0f)
                pivot.nod((32f-10f*baby+6f*elder)*swing+sign*24f*s.flight-42f*s.sliding)
                pivot.roll(-sign*(lift*18f+9f*s.sliding))
                pivot.shift(0f,-1.04f,0f)
            } else {
                pivot.shift(x,lift,.42f*lift)
                pivot.roll(if(side==0) -lift*54f else lift*54f)
                pivot.nod(-lift*62f)
            }
            pivot.shift(-x,0f,0f)
            for(i in 1..5) {
                val n=i+side*6
                set(n,pivot)
                if(i==2) Matrix.scaleM(pose,n*16,1f,(PipAge.hip(age)/1.18f+squeeze*.45f-.59f*lift).coerceAtLeast(.38f),1f)
            }
        }
        curl.reset()
        val length=PipAge.tail(age)
        curl.shift(0f,squeeze*.36f+PipAge.hip(age)-1.18f+.99f*(1f-length),0f)
        curl.scale(length,length,.84f+.16f*length)
        set(0,curl)
    }
    fun draw(p:Pet,s:LimePose,a:Acting,portrait:Boolean) {
        val time=if(s.still)0f else s.time
        glUseProgram(program)
        rig(a,s.growth,time,s)
        glUniform4f(control,(s.yaw+a.spin)*.017453293f,a.gazeX,a.gazeY,a.flush)
        glUniform4f(detail,if(portrait) -1f else 1f,studioScale(s.growth,p.hat),a.lidL,a.lidR)
        glUniform4f(mouth,a.grin,a.round,a.smile,a.asleep)
        glUniform4f(facial,a.tilt,a.shine,a.palms,time)
        glUniform4f(motion,a.curl,a.flick,if(s.action==Move.TAIL)s.phase else -1f,a.squat)
        glUniform1f(crouch,if(s.running)s.sliding else 0f)
        glUniform1f(gloss,if(p.skin==4) .6f else 1f)
        glFrontFace(if(portrait) GL_CW else GL_CCW)
        val behind=s.running && s.yaw in 150f..210f && s.sliding<.12f && abs(a.twist)<16f
        for(mesh in meshes) {
            if(mesh.hat!=0 && mesh.hat!=p.hat)continue
            val n=mesh.node
            if(behind && (n in 29..38 || n in 41..45 || n==15 || n==17 || n==22 || n==24))continue
            if(s.growth<=.001f && (n==40 || n in 47..49))continue
            if(n==20 && a.lidL<.7f || n==27 && a.lidR<.7f)continue
            if(n==37 && a.grin<.20f)continue
            if(n==86 || n==66){
                val hand=if(n==86)a.left else a.right
                glUniform4f(arm,hand.elbowX,hand.elbowY,if(n==86)-.477f else .295f,hand.z*.21f)
                glUniform3f(wrist,hand.x,hand.y,hand.z)
            }
            glUniformMatrix4fv(model,1,false,pose,n*16)
            glUniform1i(region,n)
            val color=when {
                p.skin in 1..5 && mesh.color in 1..2 -> coats[p.skin]
                mesh.color==7 -> spots[p.skin.coerceIn(0,5)]
                else -> paint[mesh.color]
            }
            glUniform1i(pigment,mesh.color)
            glUniform3fv(ramp,3,color,0)
            glBindVertexArray(mesh.vao)
            glDrawElements(GL_TRIANGLES,mesh.count,GL_UNSIGNED_SHORT,0)
        }
    }
}
private const val LIME_VERTEX = """#version 300 es
precision highp float;
precision highp int;
layout(location=0) in vec3 point;
layout(location=1) in vec3 normal;
layout(location=2) in vec4 weights;
layout(location=3) in float occlusion;
uniform mat4 model[1];
uniform vec4 control,detail,mouth,arm,facial,motion;
uniform vec3 wrist,ageWeights;
uniform float crouch;
uniform int part;
out vec3 N;
out vec3 local;
out vec3 pos;
out float shade;
const float pi=3.14159265;
mat2 rot(float a){float c=cos(a),s=sin(a);return mat2(c,s,-s,c);}
void sleeve(inout vec3 v,inout vec3 n){
    vec3 start=vec3(arm.z,1.056,.02);
    vec3 elbow=vec3(arm.xy,arm.w);
    float t=v.y;
    float a=v.x*pi*2.;
    vec3 ab=mix(start,elbow,t),bc=mix(elbow,wrist,t);
    vec3 dir=normalize(bc-ab);
    vec3 side=normalize(cross(dir,vec3(0.,0.,1.)));
    vec3 front=cross(side,dir);
    n=cos(a)*side+sin(a)*front;
    v=mix(ab,bc,t)+n*mix(.238,.17,t);
    shade=.25*(1.-smoothstep(.0,.28,t))+.09*smoothstep(.88,1.,t);
}
// Reconstruct the front of the sculpted snout, including the squash of the lower jaw.
vec3 lip(vec2 uv,bool tongue){
    float q=clamp(mouth.x,0.,1.),o=mouth.y;
    float u=tongue ? .267+.478*uv.x : uv.x;
    float arch=pow(max(0.,sin(pi*uv.x)),.67);
    float t=tongue ? .055+.39*arch*uv.y*smoothstep(.18,.44,q) : uv.y;
    float k=2.*u-1.;
    float x=mix(-.064+.644*k,.214*k,o);
    float y=mix(-.163+.151*mouth.z*k*k-.029*k+.06*max(0.,-mouth.z),-.154,o);
    float r=max(0.,1.-k*k);
    float thick=mix(.043*sqrt(max(0.,1.-pow(abs(k),12.))),.166*pow(r,.87)+.051*sqrt(max(0.,1.-pow(abs(k),12.))),q);
    y+=mix(thick,.215*sqrt(r),o)*(t*2.-1.);
    float f=y/.769;
    float h=pow(max(.001,1.-pow(abs(f),2.36)),1./2.36);
    float w=1.34*h*(1.-.127*f);
    float z=1.092*h*pow(max(.001,1.-pow(abs(x/w),2.44)),1./2.44);
    return vec3(x,y,z+.115+(tongue?.035:.022));
}
void eyelid(inout vec3 v,inout vec3 n,float closed){
    float a=pi*(v.x-.5),x=sin(a),r=cos(a);
    float s=part<22?-1.:1.;
    bool top=part==19||part==26;
    float end=.07-.55*x*x+(top?-.015:.015);
    float start=top?asin(min(.9999,(.756-.176*s+.131*x*s+.164*ageWeights.x+.067*ageWeights.y-.086*ageWeights.z)/max(.001,r))):-1.405;
    float t=mix(mix(start,end,closed),top?2.59:-2.59,v.y);
    v=vec3(.551*x,.647*r*sin(t),(top?.364:.362)*r*cos(t));
    n=normalize(v/vec3(.304,.419,.132));
    shade=.055*smoothstep(.05,.51,abs(v.x));
}
// Apply smooth overlapping rotations at nine stations, from the tip towards the hip.
void tail(inout vec3 v,inout vec3 n){
    vec3 path[9]=vec3[9](vec3(.04,.99,-.17),vec3(.48,.75,-.56),vec3(.965,.70,-.69),
        vec3(1.47,.887,-.71),vec3(1.87,1.28,-.70),vec3(2.,1.75,-.59),
        vec3(1.938,2.125,-.48),vec3(1.593,2.38,-.31),vec3(1.3,2.37,-.15));
    for(int j=8;j>=0;--j){
        float u=float(j)*.125;
        float factor=smoothstep(-.069,.069,weights.x-u*.947);
        float t=facial.w-u*.32;
        float pulse=motion.z-.275*u;
        float wave=sin(12.75*pulse)*sin(pi*clamp(pulse/.72,0.,1.));
        float b=radians(.076*motion.x+.079*motion.y*u)+.024*sin(3.07*t)+.145*wave*(.28+u);
        float r=radians(.094*motion.y)*(.28+u)+.035*sin(2.2*t+u)-.105*wave;
        mat2 z=rot(factor*b),y=rot(factor*r);
        vec3 pivot=path[j];
        v-=pivot;v.xy=z*v.xy;v.xz=y*v.xz;v+=pivot;
        n.xy=z*n.xy;n.xz=y*n.xz;
    }
}
void main() {
    vec3 v=point,n=normal;
    shade=occlusion;
    if(part==0)tail(v,n);
    if(part==66||part==86)sleeve(v,n);
    if(part==37||part==38)v=lip(v.xy,part==37);
    float closed=part<22?detail.z:detail.w;
    if(part==16||part==19||part==23||part==26)eyelid(v,n,closed);
    if(part==20||part==27){
        v.xy*=smoothstep(.7,.98,closed);
        v.y=mix(v.y,-v.y-.033,mouth.w);
        v.z=.394-.69*v.x*v.x;
    }
    if(part==15||part==17||part==22||part==24){
        v.xy*=1.+.17*ageWeights.x+.07*ageWeights.y-.068*ageWeights.z;
        v.xy+=control.yz*.62;
        vec2 uv=v.xy/vec2(.535,.627);
        uv*=min(1.,.967/max(.001,length(uv)));
        v.xy=uv*vec2(.535,.627);
        v.z=.335*sqrt(max(.001,1.-dot(uv,uv)))+((part==15||part==22)?.015:.008);
    }
    if(part==48||part==49)v.y+=.065*v.x*v.x*sin(facial.w*6.8-3.6*v.x+float(part-48));
    local=v;
    if(part==0) local.x=weights.x;
    vec3 p=(model[0]*vec4(v,1.)).xyz;
    N=mat3(model[0])*n;
    pos=p;
    // A low, feet-first slide. Feet stay forward while the chest leans back.
    if(crouch>0.) {
        if(part>=13){
            mat2 lean=rot(-.88*crouch);
            p.yz=lean*(p.yz-vec2(.79,0.))+vec2(.79,.0);
            N.yz=lean*N.yz;
        }
        p.y-=.25*crouch;
    }
    p.xz=rot(-control.x)*p.xz;
    N.xz=rot(-control.x)*N.xz;
    p*=detail.y;
    p.yz=rot(.095)*p.yz;N.yz=rot(.095)*N.yz;
    gl_Position=vec4((p.x-.068)/3.06,detail.x*(p.y/3.06-.784),-p.z*.14,1.);
}
"""
internal const val STUDIO_LIGHT = """
    // Match the studio reference in linear light. Warm key, cool bounce from the
    // right, sky/ground irradiance and a rear light on rounded silhouettes.
    vec3 key=vec3(-.554,.723,.554);
    float sun=max(dot(n,key),0.);
    float fill=max(dot(n,vec3(.852,.307,.426)),0.);
    float rear=max(dot(n,vec3(.157,.736,-.658)),0.);
    float front=max(dot(n,vec3(-.164,-.098,.982)),0.);
    float edge=1.-clamp(n.z,0.,1.);
    float rim=edge*edge*smoothstep(-.28,1.,n.y+.42*n.x);
    vec3 light=mix(vec3(.357,.324,.305),vec3(.292,.32,.389),n.y*.5+.5)
        +vec3(.619,.567,.458)*sun +vec3(.114,.195,.31)*fill
        +vec3(.743,.66,.499)*rear +vec3(.193,.17,.19)*front;
    float glint=pow(max(0.,dot(n,vec3(-.292,.4,.868))),16.);
    float back=pow(max(0.,dot(n,vec3(.189,.889,.417))),14.);
    vec3 radiance=albedo*light+gloss*(vec3(.034,.03,.022)*glint+
        vec3(.244,.229,.167)*back+vec3(.64,.59,.48)*rim);
"""

private const val LIME_FRAGMENT = """#version 300 es
precision highp float;
precision highp int;
in vec3 N;
in vec3 local;
in vec3 pos;
in float shade;
uniform vec3 ramp[3];
uniform int pigment;
uniform vec4 control,facial,mouth;
uniform vec3 ageWeights;
uniform float gloss;
uniform int part;
out vec4 frag;
void main(){
    vec3 n=normalize(N);
    if(n.z<0.)n=-n;
    vec3 albedo=ramp[1]*ramp[1];
    $STUDIO_LIGHT
    vec3 col=sqrt(max(radiance,vec3(0.)));
    // Art-directed diffuse ramps preserve local hue under the jaw and in
    // the curl of the tail. Keep the badge, sclera and gold in studio light.
    bool painted=(pigment>=1 && pigment<=3)||(pigment>=8 && pigment<=10);
    if(painted){
        float tone=clamp(.30+.36*dot(n,key)+.115*fill+.14*front+.22*rear,0.,1.);
        vec3 base=mix(ramp[0],ramp[1],smoothstep(.02,.60,tone));
        base=mix(base,ramp[2],smoothstep(.51,1.,tone));
        float sheen=gloss*(.08*glint+.63*back+.84*rim);
        col=mix(base,vec3(1.,1.,.965),clamp(sheen,0.,.96));
    }
    float amount=shade;
    if(part==14 && local.z>.48){
        vec2 d=(vec2(abs(local.x),local.y)-vec2(.774,-.011))/vec2(.205,.117);
        col=mix(col,vec3(1.,.61,.29),(1.-smoothstep(.14,1.,dot(d,d)))*control.w*.68);
    }
    if(part==65){
        // The badge and neck cast a small, soft shadow, including during a turn.
        vec2 shadow=(pos.xy-vec2(.055,2.19))/vec2(.43,.38);
        amount=.55*amount+.28*smoothstep(1.53,2.42,pos.y)+.32*exp(-dot(shadow,shadow))*smoothstep(.19,.46,pos.z);
    }
    if(part==13) {
        amount*=.55;
        col=mix(col,vec3(1.,.905,.70),.26);
    }
    if(part==16||part==19||part==23||part==26)col*=vec3(1.025,1.036,1.12);
    if(part==16||part==19||part==23||part==26)amount+=.105*smoothstep(.35,.62,abs(local.x));
    if(part==18||part==25) {
        col=mix(col,vec3(.92,.957,1.),.47);
        amount+=.48*smoothstep(.28,.61,local.y);
    }
    if(part>=1&&part<=11)amount+=.42*(1.-smoothstep(-.04,.213,pos.y));
    if(part==18||part==25)amount*=.47;
    float strength=clamp(amount,0.,.82);
    if(painted){
        col=mix(col,ramp[0]*vec3(.73,.65,.80),strength*.96);
    } else col*=mix(vec3(1.),vec3(.39,.42,.54),strength);
    if(part==17||part==24||part==20||part==27)col=mix(vec3(.44,.185,.402),vec3(.152,.081,.204),smoothstep(-.41,.20,local.y));
    if(part==15||part==22)col=vec3(1.);
    if(part==38)col=vec3(.202,.081,.20);
    if(part==37)col=vec3(1.,.287,.421);
    if(part>=41 && part<=45){
        if(part==42)col=vec3(.157,.125,.235);else if(part!=41)col=ramp[1];
        float streak=1.-smoothstep(.02,.1,abs(local.x-.29*local.y+.4-.81*facial.y));
        col=mix(col,vec3(1.,.99,.86),.43*streak);
    }
    if(part==0){
        // A gold ring on the tail echoes the bezel as Pip reaches Guardian.
        float band=smoothstep(.684,.692,local.x)*(1.-smoothstep(.729,.736,local.x));
        vec3 honey=mix(vec3(.96,.42,.018),vec3(1.,.95,.37),smoothstep(-.7,.8,n.y-.35*n.x));
        col=mix(col,honey,ageWeights.z*band);
        if(pigment==10) col=mix(col,vec3(.81,.62,1.),.45*ageWeights.x);
    }
    if(part==41) {
        float glint=pow(max(0.,dot(n,normalize(vec3(-.4,.7,.45)))),9.);
        col=mix(col,vec3(1.,.69+.22*max(n.y,0.),.072)+glint*vec3(.0,.32,.6),ageWeights.z);
    }
    if(part==42) col=mix(col,vec3(.15,.073,.31),ageWeights.z*.85);
    frag=vec4(col,1.);
}
"""
