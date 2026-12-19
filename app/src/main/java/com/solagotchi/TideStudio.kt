package com.solagotchi

import android.opengl.GLES30.*
import android.opengl.Matrix
import java.nio.*
import kotlin.math.*

/** Small sculpted sets in Pip's EGL context. A mesh is uploaded once. Each instance
 * supplies its joint transform, albedo and surface finish, in one batch per mesh. */
internal class TideStudio {
    private val cast by lazy(LazyThreadSafetyMode.NONE) {
        FriendRig(program(FRIEND_V,FRIEND_F),checkNotNull(Stage.resources).assets)
    }
    private val terrain by lazy(LazyThreadSafetyMode.NONE) {
        IslandTerrain(program(LAND_V,LAND_F),checkNotNull(Stage.resources).assets)
    }
    private val path=IslandRoute()
    private val props=program(TOY_V,TOY_F)
    private val sky=program(SKY_V,SKY_F)
    private val bg=glGetUniformLocation(sky,"scene")
    private val view=glGetUniformLocation(props,"camera")
    private val vp=FloatArray(16)
    private val stack=Array(12){FloatArray(16)}
    private var depth=0
    private val m get()=stack[depth]
    private val round=Batch(24,16,0,448)
    private val gem=Batch(6,5,1,64)
    private val pearl=Batch(13,9,0,620)
    private val loop=Batch(40,10,2,26)
    private val drop=Batch(20,13,3,152)
    private val shade=Batch(36,1,4,96)
    private val disk=Batch(40,7,5,220)
    private val eggMesh=Batch(48,36,6,2)
    private val batches=arrayOf(shade,gem,pearl,drop,round,loop,disk,eggMesh)
    private var half=8f
    private var t=0f
    private var drift=0f
    private fun program(v:String,f:String):Int {
        val p=glCreateProgram()
        val status=IntArray(1)
        fun shader(type:Int,src:String){
            val n=glCreateShader(type)
            glShaderSource(n,src);glCompileShader(n);glGetShaderiv(n,GL_COMPILE_STATUS,status,0)
            check(status[0]!=0){glGetShaderInfoLog(n)}
            glAttachShader(p,n);glDeleteShader(n)
        }
        shader(GL_VERTEX_SHADER,v);shader(GL_FRAGMENT_SHADER,f)
        glLinkProgram(p);glGetProgramiv(p,GL_LINK_STATUS,status,0)
        check(status[0]!=0){glGetProgramInfoLog(p)}
        return p
    }
    private class Batch(u:Int,v:Int,type:Int,val cap:Int){
        private val data=ByteBuffer.allocateDirect(cap*80).order(ByteOrder.nativeOrder()).asFloatBuffer()
        private val vao:Int
        private val stream:Int
        private val length=u*v*6
        init {
            val id=IntArray(3)
            glGenVertexArrays(1,id,0);vao=id[0];glBindVertexArray(vao)
            glGenBuffers(3,id,0)
            val verts=ByteBuffer.allocateDirect((u+1)*(v+1)*24).order(ByteOrder.nativeOrder()).asFloatBuffer()
            val ix=ByteBuffer.allocateDirect(length*2).order(ByteOrder.nativeOrder()).asShortBuffer()
            for(j in 0..v)for(i in 0..u){
                val a=6.2831853f*i/u
                val b=3.14159265f*(j.toFloat()/v-.5f)
                val h=sin(b);val s=sin(a);val c=cos(a)
                val x=s*cos(b);val z=c*cos(b)
                when(type){
                    1-> {
                        val w=floatArrayOf(.01f,.78f,1f,.98f,.76f,.01f)[j]
                        verts.put(s*w).put(floatArrayOf(-1f,-.75f,-.24f,.39f,.62f,1f)[j]).put(c*w)
                            .put(s).put(if(j<2)-.5f else if(j>=4).85f else .08f).put(c)
                    }
                    5-> {
                        val r=floatArrayOf(0f,.87f,.96f,1f,1f,.96f,.86f,0f)[j]
                        val dy=floatArrayOf(-1f,-1f,-.83f,-.37f,.38f,.85f,1f,1f)[j]
                        val ny=floatArrayOf(-1f,-1f,-.52f,-.09f,.13f,.58f,1f,1f)[j]
                        verts.put(s*r).put(dy).put(c*r).put(s*(1-abs(ny))).put(ny).put(c*(1-abs(ny)))
                    }
                    2-> {
                        val r=cos(b*2f); val l=sin(b*2f)
                        verts.put(s*(1+.108f*r)).put(c*(1+.108f*r)).put(.108f*l)
                            .put(s*r).put(c*r).put(l)
                    }
                    3,6-> {
                        val w=1f-(if(type==6).23f else .42f)*h
                        verts.put(x*w).put(h).put(z*w).put(x).put(h+.37f*(1f-h*h)).put(z)
                    }
                    4->verts.put(s*j).put(c*j).put(0f).put(s*j).put(c*j).put(1f)
                    else->verts.put(x).put(h).put(z).put(x).put(h).put(z)
                }
                if(i<u && j<v){
                    val l=j*(u+1)+i
                    for(n in intArrayOf(l,l+1,l+u+1,l+1,l+u+2,l+u+1))ix.put(n.toShort())
                }
            }
            verts.flip();ix.flip()
            glBindBuffer(GL_ARRAY_BUFFER,id[0]);glBufferData(GL_ARRAY_BUFFER,verts.remaining()*4,verts,GL_STATIC_DRAW)
            for(k in 0..1){
                glEnableVertexAttribArray(k);glVertexAttribPointer(k,3,GL_FLOAT,false,24,k*12)
            }
            glBindBuffer(GL_ELEMENT_ARRAY_BUFFER,id[1]);glBufferData(GL_ELEMENT_ARRAY_BUFFER,ix.remaining()*2,ix,GL_STATIC_DRAW)
            stream=id[2];glBindBuffer(GL_ARRAY_BUFFER,stream)
            for(k in 0..4){
                glEnableVertexAttribArray(2+k);glVertexAttribPointer(2+k,4,GL_FLOAT,false,80,16*k)
                glVertexAttribDivisor(2+k,1)
            }
        }
        fun put(a:FloatArray,c:Int,finish:Float){
            if(data.remaining()<20)return
            data.put(a).put((c shr 16 and 255)/255f).put((c shr 8 and 255)/255f).put((c and 255)/255f).put(finish)
        }
        fun draw(){
            val n=data.position()
            if(n==0)return
            data.flip()
            glBindVertexArray(vao);glBindBuffer(GL_ARRAY_BUFFER,stream)
            glBufferData(GL_ARRAY_BUFFER,n*4,data,GL_STREAM_DRAW)
            glDrawElementsInstanced(GL_TRIANGLES,length,GL_UNSIGNED_SHORT,0,n/20)
            data.clear()
        }
    }
    private fun begin(x:Float,y:Float,z:Float,roll:Float=0f,turn:Float=0f,pitch:Float=0f){
        val from=m;depth++;from.copyInto(m)
        Matrix.translateM(m,0,x,y,z)
        if(roll!=0f)Matrix.rotateM(m,0,roll,0f,0f,1f)
        if(turn!=0f)Matrix.rotateM(m,0,turn,0f,1f,0f)
        if(pitch!=0f)Matrix.rotateM(m,0,pitch,1f,0f,0f)
    }
    private fun end(){depth--}
    private fun scale(s:Float){Matrix.scaleM(m,0,s,s,s)}
    private fun oval(c:Int,x:Float,y:Float,z:Float,a:Float,b:Float=a,d:Float=a,
                     r:Float=0f,mat:Float=0f,mesh:Batch=pearl,turn:Float=0f,pitch:Float=0f){
        begin(x,y,z,r,turn,pitch)
        Matrix.scaleM(m,0,a,b,d);mesh.put(m,c,mat);end()
    }
    private fun shadow(x:Float,y:Float,z:Float,a:Float,b:Float,alpha:Float=.42f){
        oval(0x421b57,x,y,z,a,b,.1f,mat=-alpha,mesh=shade)
    }
    private fun screenY(y:Float)=half*(1f-2f*y)
    fun draw(w:Int,h:Int,s:TidePose){
        half=5f*h.coerceAtLeast(1)/w.coerceAtLeast(1)
        t=if(s.reduced)0f else s.time
        drift=sin(t*.43f)*.19f+s.tilt*.64f
        glViewport(0,0,w,h);glDisable(GL_CULL_FACE);glDisable(GL_BLEND)
        glClearColor(0f,0f,0f,0f);glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)
        if(!s.portrait){
            glDisable(GL_DEPTH_TEST);glUseProgram(sky)
            val sea=when{
                s.walk==null->s.zoom
                s.walk.deck>=0f->s.walk.deck*2f
                s.walk.outer->2f+s.walk.isle
                else->0f
            }
            glUniform4f(bg,s.kind.toFloat(),t,sea,half)
            glDrawArrays(GL_TRIANGLES,0,3)
        }
        glEnable(GL_DEPTH_TEST);glDepthFunc(GL_LEQUAL)
        Matrix.orthoM(vp,0,-5f,5f,-half,half,-30f,30f)
        Matrix.setIdentityM(stack[0],0);depth=0
        if(s.walk!=null)explore(s,s.walk) else if(s.kind==3) archipelago(s) else {
            if(!s.portrait)world(s)
            critter(s)
        }
        glUseProgram(props);glUniformMatrix4fv(view,1,false,vp,0)
        val outer=s.walk?.outer==true
        if(outer)for(i in 1 until batches.size)batches[i].draw()
        glEnable(GL_BLEND);glBlendFunc(GL_ONE,GL_ONE_MINUS_SRC_ALPHA)
        glDepthMask(false);shade.draw();glDepthMask(true)
        glDisable(GL_BLEND)
        if(!outer)for(i in 1 until batches.size)batches[i].draw()
        glBindVertexArray(0);glDepthFunc(GL_LESS)
    }
    private fun disc(c:Int,x:Float,y:Float,z:Float,a:Float,b:Float,d:Float=a,r:Float=0f,finish:Float=0f){
        oval(c,x,y,z,a,b,d,r,finish,disk)
    }
    private fun crystal(x:Float,y:Float,z:Float,k:Float,c:Int,r:Float=0f){
        oval(c,x,y+k*.46f,z,k*.252f,k*.62f,k*.247f,r,.83f,gem,turn=x*25f)
    }
    private fun cloud(x:Float,y:Float,z:Float,k:Float,c:Int=0xfffaf0) {
        begin(x,y,z);scale(k)
        oval(c,0f,0f,0f,1.27f,.29f,.52f,mesh=round)
        oval(c,-.27f,.18f,0f,.59f,.56f,.55f,mesh=round)
        oval(c,.49f,.13f,0f,.47f,.38f,.49f)
        end()
    }
    var heroX=0f;var heroY=0f;var heroSize=0f
    private val petalColors=intArrayOf(0xff5780,0xffce31,0x995aff)
    private val glowColors=intArrayOf(0x37f4ff,0xff6298,0xffde43)
    private fun flower(p:Spot,index:Int,grow:Float){
        if(grow<=.01f)return
        begin(p.x,.025f,p.z,roll=sin(t*2.8f+index)*6)
        scale(.81f*grow)
        oval(0x268944,0f,.148f,0f,.029f,.184f,.031f)
        oval(0x65d92a,.09f,.15f,0f,.129f,.049f,.057f,27f)
        oval(0x319b4c,-.094f,.118f,0f,.108f,.059f,.045f,-24f)
        begin(0f,.345f,0f,pitch=-28f)
        for(k in 0..4){
            val a=k*1.256637f
            oval(petalColors[index],.12f*sin(a),.12f*cos(a),0f,.087f,.124f,.07f,-k*72f,mat=.29f)
        }
        oval(0xffec58,0f,0f,.052f,.101f,.101f,.08f,mat=.6f)
        end();end()
    }
    private fun ball(p:Spot,h:Float,radius:Float,spin:Float){
        begin(p.x,h,p.z,roll=spin,turn=18f,pitch=-20f)
        scale(radius)
        oval(0xffffee,0f,0f,0f,1f,mesh=round)
        for(i in 0..2){
            begin(0f,0f,0f,roll=i*120f)
            oval(if(i==0)0xff425c else if(i==1)0x22bef7 else 0xffbf16,0f,.40f,0f,.46f,.64f,.944f,mat=.74f,mesh=round)
            end()
        }
        oval(0xfffdfa,0f,0f,.964f,.235f,.235f,.075f,mat=.85f)
        end()
    }
    private fun bloom(p:Spot,h:Float,c:Int,size:Float){
        oval(c,p.x,h,p.z,size,size,.03f,mat=-.5f,mesh=shade,pitch=-40f)
    }
    private fun shine(p:Spot,h:Float,r:Float){
        begin(p.x,h,p.z,pitch=-40f)
        oval(0xfffcbe,0f,0f,0f,r*.25f,r,r*.22f,mat=2f,mesh=gem)
        oval(0xffffff,0f,0f,0f,r*.91f,r*.22f,r*.21f,mat=2f,mesh=gem)
        end()
    }
    private fun wildlife(f:WalkFrame){
        val i=f.isle
        val l=f.life
        val age=l.splashAge
        val tap=l.splash
        val center=Isles.at(i)
        val focus=tap!=null && age<3f
        if(focus){
            for(j in 0..2){
                val u=(age-.14f*j)/.85f
                if(u in .01f..1f){
                    val d=.08f+.68f*u
                    oval(0xc5ffff,tap.x,-.047f,tap.z,d,d,d*(1-u),mat=2f,mesh=loop,pitch=90f)
                }
            }
        }
        // The school swims on the open side of the pier, turns toward ripples,
        // then fans out. Individual jump arcs are staggered by swimming distance.
        val side=if(i==2)-1 else 1
        for(j in 0..2){
            val a=t*.82f+j*.23f
            val lane=if(i==0)sin(a)*1.63f else side*(1.43f+.64f*sin(a))
            val loc=center.plus(lane-.35f*j*side,3.44f+.40f*sin(a*1.8f)+j*.21f)
            val u=(age-j*.14f).coerceAtLeast(0f)
            val jump=if(focus && u in .49f..1.17f) sin((u-.49f)*4.62f) else .0f
            val pull=if(focus)min(1f,min(u*1.73f,(3f-u)*.71f)) else 0f
            val p=if(tap!=null && pull>0f)loc.mix(tap.plus((j-1)*.34f,.22f*sin(j*4f)),pull) else loc
            val dir=if(pull>.1f && tap!=null)sign(tap.x-loc.x) else sign(cos(a))*side
            val r=if(j==0)1f else .73f
            val c=if(jump>0f || pull>.71f) (if(j==1)0xff7955 else 0xffbf2e) else 0x189fc2
            begin(p.x,-.085f+jump*.58f,p.z,roll=if(jump>0f)dir*cos((u-.49f)*4.62f)*33f else 0f,
                turn=if(dir<0f)180f else 0f,pitch=if(dir<0)38f else -38f)
            scale(r)
            oval(c,0f,0f,0f,.193f,.111f,.096f,mat=.36f)
            for(k in -1..1 step 2)oval(c,-.206f,.045f*k,.038f*sin(t*11+j),.105f,.055f,.036f,-32f*k)
            oval(0xffffff,.088f,.024f,.078f,.039f)
            oval(0x312346,.095f,.024f,.112f,.022f)
            end()
        }
    }
    private fun butterfly(f:WalkFrame,p:Spot,h:Float){
        val retreat=max(0f,1f-p.distance(f.pip))
        begin(p.x,h+retreat*.54f+.08f*sin(3.7f*t),p.z,roll=27f*sin(t*1.8f),pitch=-38f)
        val c=if(f.isle==2)0xff8251 else 0x4be6ff
        for(k in -1..1 step 2){
            begin(0f,0f,0f,turn=k*(34f+34f*sin(t*12)))
            oval(c,k*.082f,.054f,0f,.084f,.115f,.034f,-38f*k)
            oval(if(f.isle==2)0xffbd1f else 0x249cff,k*.057f,-.049f,0f,.065f,.075f,.03f)
            oval(0xfff8e1,k*.112f,.098f,.03f,.029f)
            end()
        }
        oval(0x472a65,0f,.0f,.012f,.023f,.102f,.027f)
        end()
    }
    private fun islandLife(f:WalkFrame){
        val i=f.isle
        val l=f.life
        val a=l.activity
        val c=Isles.at(i)
        val grown=l.completed and (1 shl i)!=0
        wildlife(f)
        if(f.race!=null)return
        if(l.pet>.01f){
            val p=f.npc
            begin(p.x,1.28f+.61f*(1-l.pet),p.z,roll=sin(t*7)*12f,pitch=-40f)
            scale(min(1f,l.pet*4f))
            for(j in -1..1 step 2)oval(0xff4264,.065f*j,0f,.0f,.10f,.169f,.104f,-j*37f,mat=.6f)
            end()
        }
        val toy=IslandLife.toy(i)
        val h=IslandLife.toyHeight[i]
        if(!f.outer && a==null && f.pip.distance(c)<2.82f && f.destination==null){
            val r=.087f+.047f*sin(t*4f)
            if(i==0)ball(toy,h+.21f+.058f*sin(t*2.5f),.245f,17f*t)
            if(i==2 && !grown)flower(toy.plus(-.04f,.16f),0,.85f)
            shine(toy.plus(.22f,0f),h+.39f,r)
            shine(toy.plus(-.18f,0f),h+.17f,.144f-r*.59f)
        }
        if(i==0 && grown && a==null){
            // A resident starfish remains beside the shell after Mango’s rally.
            begin(c.x-1.65f,.1f,c.z+.89f,roll=sin(t*2f)*6f,pitch=-62f)
            for(n in 0..4){
                val angle=n*1.256637f
                oval(0xff7847,.116f*sin(angle),.116f*cos(angle),0f,.082f,.149f,.063f,-72f*n,mesh=drop)
            }
            oval(0xff8950,0f,0f,.025f,.14f,.14f,.07f)
            for(j in -1..1 step 2)oval(0x352138,.052f*j,.015f,.09f,.017f,.031f,.014f)
            end()
        }
        if(i==0 && a!=null && a.piece!=null){
            val p=a.piece
            foot(p,.076f,.28f,.39f)
            ball(p,a.height,.221f*a.intro,240f*a.progress)
        }
        if(i==1){
            val colors=glowColors
            if(a!=null)for((k,p) in IslandLife.chimes.withIndex()){
                val lit=a.lit and (1 shl k)!=0
                val flash=if(a.played==k)a.glow else 0f
                val r=.48f+.14f*flash
                val tint=colors[k]
                foot(p,.061f,.31f,.47f)
                oval(tint,p.x,.068f,p.z,.331f,.331f,.331f,mat=2f,mesh=loop,pitch=90f)
                crystal(p.x,.13f,p.z,r*1.25f,tint,-8f)
                crystal(p.x+.11f,.092f,p.z+.077f,r*.73f,tint,-27f)
                if(lit)shine(p.plus(.038f,.015f),.92f+flash*.3f,.114f+flash*.061f)
                if(flash>.02f){
                    val d=.29f+(1f-flash)*.51f
                    oval(tint,p.x,.09f,p.z,d,d,d*flash,mat=2f,mesh=loop,pitch=90f)
                    bloom(p,.43f,tint,.72f)
                }
            }
            for(k in 0..if(grown)8 else 4) {
                val p=c.plus(1.45f*sin(t*.83f+k*4.71f),-.71f+.26f*sin(k*1.5f+t))
                val y=1.19f+.59f*sin(k*1.38f+t*.71f)
                val r=.033f+.014f*sin(t*4.1f+k)
                bloom(p,y,colors[k%3],r*4f)
                oval(0xfff59d,p.x,y,p.z,r,mat=2f)
            }
        }else{
            if(a==null && f.step!=TrailStep.FIND)
                butterfly(f,c.plus(1.42f*sin(t*.58f+1f),-.69f+.27f*sin(t*.99f)),1.35f+.35f*cos(t*.84f))
            if(i==2){
                for(k in 0..2){
                    if(grown || k<(a?.tally ?: 0)){
                        val growth=if(!grown && a!=null && k==a.tally-1 && a.returning)a.progress else 1f
                        flower(IslandLife.flowers[k],k,growth)
                    }
                }
                if(a!=null && a.piece!=null){
                    val p=a.piece
                    foot(p,.06f,.17f,.3f)
                    begin(p.x,a.height,p.z,roll=sin(t*3)*23f,pitch=-32f)
                    oval(0xff9c20,0f,0f,0f,.101f,.153f,.095f,mesh=drop)
                    for(k in -1..1 step 2)oval(if(k==1)0x99ef41 else 0x58c533,.092f*k,.169f,0f,.144f,.056f,.049f,32f*k)
                    end()
                    shine(p.plus(.19f,0f),a.height+.11f,.062f)
                }
            }
        }
    }
    // Local +Z faces the player. The upper deck and all landing points sit at Y=0.
    // Landmarks and pickups are separate so replacing terrain never bakes in progress.
    private fun outerShore(i:Int,f:WalkFrame,isolated:Boolean=false,neighbor:Boolean=false) {
        val bed=when(i){0->0xef8c61;1->0x565390;else->0x377fdd}
        val edge=when(i){0->0xffbd66;1->0x149984;else->0x6bceff}
        val top=when(i){0->0xf2bc6b;1->0x57cd9d;else->0xc2dcff}
        val r=if(i==0)2.82f else 2.68f
        if(!isolated)disc(0x9efaea,0f,-.48f,0f,r+.27f+.04f*sin(t*2),.06f,2.41f,finish=2f)
        disc(bed,0f,-.41f,0f,r,.36f,2.15f)
        disc(edge,0f,-.265f,0f,r+.024f,.218f,2.18f)
        disc(top,0f,-.135f,0f,r,.145f,2.14f)
        for(k in 0..18){
            val a=k*2.4f
            val h=.095f+.064f*cos(k*7.23f)
            val x=r*sin(a)
            val z=2.14f*cos(a)
            oval(if(k%3==0)top else edge,x,-.16f,z,h*1.6f,h,h*1.4f,mesh=round)
            if(!isolated && z>.2f)oval(0xf8ffff,x*1.10f,-.403f,z*1.14f,.082f,.028f,.049f,mat=2f)
        }
        for(side in -1..1 step 2) {
            for(k in 0..2){
                val x=side*(2.33f-.28f*k);val z=-.39f-.41f*k
                val h=if(side==1 && i!=1 || side==-1 && i==1).5f else .25f
                oval(bed,x,h*.34f,z,.42f,h,.42f,mesh=round)
                oval(if(i==2)top else edge,x,h*1.11f,z,.40f,h*.44f,.40f,mesh=round)
            }
            for(k in 0..5){
                val a=k*.33f-1f
                val x=side*(2.28f-.27f*abs(a))
                val z=.81f+.56f*sin(a)
                val h=.14f+.061f*sin(2f*k)
                oval(if(i==2)0xa8dbff else if(k%2==0)0x2cba94 else 0xa2e73f,
                    x+.122f*a,h*.51f,z,.078f,h,.093f,side*34f-a*60f,mesh=drop)
            }
        }
        for(k in 0..15){
            val a=2.4f*k
            val x=(1.94f+.27f*sin(a*4))*sin(a);val z=1.58f*cos(a)
            val size=.069f+.037f*cos(k*7f)
            oval(when(i){0->0xffda8b;1->0x96de9e;else->0xd2ecff},x,.011f,z,size,.005f,size*.72f)
        }
        for(j in -1..1 step 2){
            oval(0x42204e,j*1.43f,.026f,-.86f,1.25f,.90f,.1f,mat=-.34f,mesh=shade,pitch=90f)
            oval(0x42204e,j*2.08f,.025f,.65f,.47f,.72f,.1f,mat=-.34f,mesh=shade,pitch=90f)
        }
        val active=!neighbor && i==f.isle && f.focus==i
        when(i){
            0->reef(active, if(neighbor)f.oppositeDone else f.isle==0 && f.step==TrailStep.DONE,isolated)
            1->grove(active, f.isle==1 && f.step==TrailStep.DONE)
            2->snow(active,f.built,isolated)
        }
    }

    private fun coral(x:Float,z:Float,size:Float,c:Int) {
        begin(x,.0f,z,roll=sin(t*1.75f+x)*3f)
        scale(size)
        oval(c,0f,.53f,0f,.132f,.68f,.135f,mesh=round)
        for(j in -1..1 step 2) {
            val y=.41f-.14f*j
            oval(c,.214f*j,y,0f,.31f,.108f,.12f,j*23f)
            oval(c,.419f*j,y+.28f,0f,.113f,.319f,.123f,j*-7f)
            oval(0xffcc80,.45f*j,y+.54f,0f,.098f)
        }
        oval(0xffc686,0f,1.12f,0f,.126f)
        end()
    }
    private fun reef(active:Boolean,done:Boolean,isolated:Boolean){
        coral(1.48f,-1.2f,1.42f,0xff574f)
        coral(2.12f,-.74f,.88f,0xff923d)
        coral(-2.11f,-.55f,.78f,0xfe596d)
        if(!isolated)for(j in 0..5) {
            val u=(t*.24f+j*.19f)%1f
            val x=1.47f+.55f*sin(t*.77f+j*4)
            val y=.64f+1.62f*u
            oval(0xbeffff,x,y,-1.03f,.064f+.054f*sin(j*7f),mat=.88f)
        }
        begin(-1.15f,.2f,-1.01f,turn=14f)
        oval(0xdd4381,0f,0f,0f,.88f,.25f,.61f,mesh=round)
        oval(0xffb6b5,0f,.14f,0f,.82f,.17f,.58f,mesh=round)
        begin(0f,.04f,-.35f,pitch=-10f+sin(t*2.6f)*(if(active)24f else 4f))
        for(k in -3..3){
            begin(0f,0f,0f,roll=k*15f)
            oval(0xf35b93,0f,.70f,0f,.318f,.766f,.218f,mesh=round)
            oval(0xffa6bd,0f,.69f,.079f,.277f,.705f,.19f,mesh=round)
            oval(0xffdbba,0f,.72f,.14f,.18f,.598f,.157f,mesh=round)
            end()
        }
        end()
        oval(if(done)0xffcc35 else 0xfff8ff,0f,.58f+.071f*sin(t*2),.08f,.403f,mat=.98f,mesh=round)
        end()
    }
    private fun cap(x:Float,z:Float,size:Float,c:Int){
        begin(x,0f,z,roll=sin(t*2+x)*3.5f);scale(size)
        oval(0xffebc4,0f,.36f,0f,.153f,.48f,.166f,mesh=drop)
        oval(0xffcaab,0f,.69f,0f,.47f,.12f,.44f)
        oval(c,0f,.81f,0f,.56f,.34f,.52f,mesh=round)
        for(j in 0..4) oval(0xfff7e0,.331f*sin(j*1.26f),1.044f,.319f*cos(j*1.26f),.09f,.057f,.081f)
        end()
    }
    private fun grove(active:Boolean,done:Boolean){
        cap(-1.63f,-1.06f,1.29f,0x9655fc)
        cap(-2.13f,-.47f,.79f,0xff6895)
        cap(1.99f,-.51f,.73f,0x5b89ff)
        begin(.87f,0f,-1.14f,roll=sin(t*2f)*(if(active)8f else 1.8f))
        oval(0x704474,0f,.74f,0f,.31f,1.09f,.342f,mesh=drop)
        for(j in -1..1 step 2)oval(0x744479,j*.31f,1.01f,0f,.145f,.64f,.14f,-41f*j)
        for(j in 0..6){
            val x=.68f*sin(j*2.48f)
            val y=1.63f+.34f*cos(j*2.48f)
            val z=.34f*cos(j*5f)
            oval(if(j%2==0)0xa16aff else 0xf98fdd,x,y,z,.636f,.54f,.545f,mesh=round)
            val d=.15f+.086f*sin(3*t+j)
            oval(if(done)0xffec73 else 0x8bffff,x,y-.51f-d,z+.23f,.073f,.11f,.072f,mat=2f)
        }
        for(j in 0..9) {
            val a=j*.62832f
            oval(0xffd566,.42f*sin(a),1.77f+.42f*cos(a),.86f,.091f,.185f,.08f,-j*36f,mat=.5f)
        }
        oval(0xfff396,0f,1.77f,.91f,.35f,.35f,.131f,mat=.84f,mesh=round)
        oval(0xb160ec,.114f,1.846f,.964f,.308f,.31f,.14f,mesh=round)
        end()
    }
    private fun pine(x:Float,z:Float,k:Float){
        begin(x,0f,z);scale(k)
        disc(0x9a5572,0f,.22f,0f,.13f,.26f)
        for(j in 0..2){
            val y=.61f+j*.414f
            val r=.64f-.104f*j
            oval(if(j==0)0x187591 else 0x16acaf,0f,y,0f,r,.57f,r,mesh=drop)
            oval(0xf4fdff,0f,y+.19f,0f,r*.90f,.53f,r*.90f,mesh=drop)
        }
        end()
    }
    private fun snow(active:Boolean,n:Int,isolated:Boolean){
        pine(1.34f,-1.18f,1.19f)
        pine(2f,-.54f,.82f)
        pine(-1.94f,-.65f,.70f)
        if(isolated)return
        begin(-.87f,0f,-1.16f,roll=if(active)sin(t*7)*6 else 0f)
        if(n==0){
            oval(0xf4fbff,0f,.17f,0f,.52f,.26f,.52f,mesh=round)
            oval(0x49366d,0f,.62f,0f,.37f,.34f,.37f,mesh=round)
            oval(0x49366d,0f,.49f,0f,.54f,.073f,.54f,mesh=round)
            oval(0xffcb38,0f,.61f,0f,.39f,.075f,.39f,mesh=round)
        }
        val y=if(n==0).30f else .135f+.375f*n
        for(j in 0 until n)oval(0xfffeff,0f,.312f+j*.39f,0f,.55f-.075f*j,mesh=round)
        oval(0xff3953,0f,y,.0f,.482f,.137f,.48f,mesh=round)
        oval(0xff4c47,.224f,y-.139f,.385f,.116f,.29f,.081f,17f)
        if(n==3){
            oval(0xffffff,0f,1.63f,0f,.439f,mesh=round)
            for(j in -1..1 step 2)oval(0x312652,j*.163f,1.68f,.386f,.056f,.081f,.054f)
            oval(0xff842c,0f,1.57f,.49f,.09f,.185f,.09f,mesh=drop,pitch=85f)
            oval(0xeb3053,0f,2.013f,0f,.44f,.31f,.422f,mesh=round)
            oval(0xffcc32,0f,1.94f,0f,.49f,.096f,.477f,mesh=round)
            oval(0xfffbeb,0f,2.342f,0f,.154f)
        }
        end()
        for(j in 0..23){
            val u=(t*.23f+j*.382f)%1f
            oval(0xffffff,2.61f*sin(j*2.49f)+.16f*sin(t*2+j),2.75f*(1-u),-1.92f+1.62f*cos(j*6f),.023f+.014f*sin(j*4f),mat=2f)
        }
    }
    private fun offshoreFinds(f:WalkFrame){
        if(f.life.activity!=null)return
        if(f.step==TrailStep.DELIVER && f.isle==2){
            val a=f.yaw*.01745329f
            oval(0xfaffff,f.pip.x+.46f*sin(a),.25f,f.pip.z+.46f*cos(a),.25f,mesh=round)
        }
        if(f.step!=TrailStep.FIND)return
        for((j,spot) in Isles.items(f.isle).withIndex()){
            if(f.mask and (1 shl j)!=0)continue
            val pos=if(f.isle==1 && t>0)OuterIsles.firefly(j,t) else spot
            val x=pos.x;val z=pos.z
            foot(pos,.037f,.245f,.42f)
            when(f.isle){
                0->{
                    val y=.76f+.08f*sin(t*3f+j)
                    oval(0xfffdf1,x,y,z,.209f,mat=1f,mesh=round)
                    oval(0x93efff,x,y,z,.256f,.256f,.24f,mat=.77f,mesh=loop,pitch=-40f)
                    shine(pos.plus(.158f,0f),y+.194f,.088f)
                }
                1->{
                    val on=j==f.mask.countOneBits()
                    val y=.452f+.074f*sin(t*5+j)
                    if(on)bloom(pos,y,0xffb619,.44f)
                    for(d in -1..1 step 2)oval(0xe6fcff,x+.114f*d,y+.083f,z,.064f,.135f,.045f,-d*(36f+23f*sin(16*t)),mat=.57f)
                    oval(if(on)0xffda19 else 0x7166cd,x,y,z,if(on).143f else .10f,mat=.8f)
                }
                else->oval(0xfefeff,x,.192f,z,.204f,mesh=round)
            }
        }
    }
    private fun explore(s:TidePose,f:WalkFrame) {
        path.span=Isles.span;path.scale=1f
        begin(0f,0f,0f,pitch=Isles.pitch)
        scale(10f/f.width)
        begin(-f.camera.x,0f,-f.camera.z)
        val linked=f.passage && f.wild==null
        val shift=if(f.outer)Passage.offset else -Passage.offset
        val visible=half*f.width*.16f+4.8f
        // The far shore and its resident are visible before changing regions.
        for(slot in 0..(if(linked)3 else 2)) {
            val far=slot==3
            val i=if(far)Passage.port(!f.outer) else slot
            val local=!far && i==f.isle
            val sea=f.outer!=far
            val dz=if(far)shift else 0f
            if(f.wild!=null && i!=f.isle)continue
            if(abs(path.shore(i)+dz-f.camera.z)>visible)continue
            begin(path.center(i),0f,path.shore(i)+dz)
            if(sea)outerShore(i,f,neighbor=far) else {
                Matrix.scaleM(m,0,if(i==0)2.78f else 2.65f,2.45f,2.17f)
                val react=when{
                    s.reduced->0f
                    far->if(f.oppositeDone)2.4f else 0f
                    f.focus==i && f.life.activity!=null && i==2->-1f
                    f.focus==i && (f.life.activity==null || i==1)->1f
                    i==2 && f.lit->2.4f
                    else->0f
                }
                terrain.draw(i,vp,m,t,true,react)
            }
            end()
            if(i>s.unlocked)continue
            val p=if(local)f.npc else Isles.friend(i).plus(0f,dz)
            val greet=if(local)max(f.cheer,f.life.hop) else 0f
            val race=if(local)f.race else null
            val look=(f.pip.x-p.x).coerceIn(-1f,1f)
            val hop=abs(sin(greet*6.283f))*sqrt(greet)
            val bob=sin(t*3.2f+i)
            val wing=i==1 || i==2
            foot(p,.048f,.43f,.42f)
            begin(p.x,(if(wing).59f+.068f*bob else .39f+.015f*bob)+hop*.41f+(race?.hop ?: 0f),p.z,
                3f*bob+sin(greet*12f)*greet*16f,race?.rivalYaw ?: (look*14f),-35f)
            scale(if(i==0).355f else .337f)
            val eye=if(s.reduced)1f else min(1f,abs((t+i*1.7f)%3.54f-.19f)*10f)
            if(sea)outerBuddy(i,eye,look*.042f,if(local)f.life.buddyPace else 0f,hop)
            else cast.draw(i,vp,m,t,eye,look*.041f,race?.run ?: if(local)max(greet,f.life.buddyPace) else 0f,hop,if(local && f.focus==i)1f else 0f,
                if(i==1 && f.isle==1 && f.life.activity!=null)glowColors.getOrNull(f.life.activity.played) ?: 0
                else if(i==1 && f.step==TrailStep.FIND && f.isle==1)notes[f.mask.countOneBits()%4] else 0,s.reduced)
            end()
        }
        if(f.wild==null)bridges(Isles.span,1f,true)
        if(linked && abs(Passage.point(f.outer,.5f).z-f.camera.z)<visible){
            boardwalk(f.outer)
            begin(0f,0f,shift)
            bridges(Isles.span,1f,true,if(f.outer)1 else 0)
            end()
        }
        if(s.unlocked<2){
            val i=s.unlocked
            val a=Isles.gate(i)
            val b=Isles.bridge(i,if(i==0).337f else .245f)
            begin(a.x,Isles.height(a),a.z,turn=atan2(a.x-b.x,a.z-b.z)*57.29578f)
            for(j in -1..1 step 2)disc(0x97503a,.42f*j,.18f,0f,.064f,.27f)
            oval(0xffac53,0f,.26f,0f,.52f,.115f,.066f,mesh=round)
            end()
            begin(a.x,Isles.height(a)+.42f,a.z,pitch=-Isles.pitch)
            oval(0x403565,0f,.086f,0f,.105f,.133f,.105f,mesh=loop)
            oval(0x403565,0f,0f,.045f,.174f,.123f,.065f,mesh=round)
            oval(0xffffff,0f,0f,.11f,.027f,.046f,.018f,mat=2f)
            end()
        }
        f.hatchling?.let{baby->
            foot(baby,.055f,.25f,.44f)
            begin(baby.x,.249f+.082f*abs(sin(t*5f))+f.air*.19f,baby.z,roll=sin(t*3.7f)*8f,pitch=-35f)
            scale(if(f.isle==1).147f else .178f)
            outerBuddy(f.isle,min(1f,abs((t+1f)%2.8f-.21f)*10),0f,f.speed,0f)
            end()
        }
        if(f.wild==null)islandLife(f)
        if(f.wild!=null)wildPlay(f,f.wild) else if(f.outer)offshoreFinds(f) else if(f.step==TrailStep.FIND && f.life.activity==null)treasures(f)
        f.race?.let{r->
            r.next?.let{p->oval(0xfffee0,p.x,.074f,p.z,.205f,.205f,.205f,mat=2f,mesh=loop,pitch=90f)}
            for(k in 0..5){
                val a=t*2.55f+k*1.0472f
                oval(0xffdb29,r.ring.x+.30f*sin(a),.15f+.085f*sin(t*4+k),r.ring.z+.30f*cos(a),
                    .035f,.075f,.035f,mat=2f,mesh=gem)
            }
        }
        val goal=f.race?.ring ?: f.target ?: f.next
        if(goal!=null) {
            val h=Isles.height(goal)
            val r=.328f+.031f*sin(t*4.4f)
            oval(0xffba19,goal.x,h+.056f,goal.z,r,r,r,mat=2f,mesh=loop,pitch=90f)
            oval(0xfffee0,goal.x,h+.081f,goal.z,r*.89f,r*.89f,r*.79f,mat=2f,mesh=loop,pitch=90f)
            if(f.step!=TrailStep.FIND && f.race==null && f.life.activity==null && f.pip.distance(goal)>.52f){
                val up=if(goal==Isles.friend(f.isle))1.41f else .78f
                begin(goal.x,h+up+.055f*sin(t*4f),goal.z,pitch=-Isles.pitch)
                for(j in -1..1 step 2){
                    oval(0xf88222,j*.077f,.0f,0f,.158f,.069f,.044f,j*40f,2f,round)
                    oval(0xffdf31,j*.077f,.032f,.034f,.154f,.063f,.05f,j*40f,2f,round)
                }
                end()
            }
        }
        f.destination?.let{p->
            if(goal==null || p.distance(goal)>.22f)
                oval(0xffffff,p.x,Isles.height(p)+.085f,p.z,.208f,.208f,.18f,mat=2f,mesh=loop,pitch=90f)
        }
        if(!s.reduced && f.burst>0f){
            val u=1f-f.burst
            for(i in 0..12){
                val a=i*2.4f
                val c=if(i%3==0)0xfff886 else if(i%3==1)0xffae00 else 0xffffff
                val r=.056f*sqrt(f.burst)
                val d=(.28f+u*.58f)
                oval(c,f.particles.x+d*sin(a),.25f+u*(3.2f+i%4*.48f)-3.26f*u*u,
                    f.particles.z+d*cos(a),r,r*1.87f,r,a*57f+u*176f,mat=2f,mesh=gem)
            }
        }
        if(!s.reduced && f.speed>.23f && f.air<.27f){
            val heading=f.yaw*.017453293f
            val c=if(f.isle==1)0xf4d9ff else 0xffefc6
            for(n in 0..4){
                val u=(f.stride*.119f+n*.2f)%1f
                val side=(if(n%2==0)1 else -1)*(.10f+.12f*u)
                val trail=.19f+u*.46f
                val p=f.pip.plus(-sin(heading)*trail+cos(heading)*side,-cos(heading)*trail-sin(heading)*side)
                oval(c,p.x,Isles.height(p)+.08f+u*.13f,p.z,.059f*(1-u)*f.speed,mat=2f)
            }
        }
        val height=if(f.deck>=0f)Passage.height(f.deck) else Isles.height(f.pip)
        foot(f.pip,height+.062f,.48f-.16f*f.air,.63f)
        begin(f.pip.x,height,f.pip.z)
        heroX=m[12];heroY=m[13];heroSize=1.49f*10f/f.width
        end();end();end()
    }
    private fun foot(p:Spot,y:Float,size:Float,opacity:Float) {
        oval(0x451839,p.x,y,p.z,size,size*.64f,.1f,mat=-opacity,mesh=shade,pitch=90f)
    }
    private fun treasures(f:WalkFrame) {
        val list=Isles.items(f.isle)
        for(j in list.indices){
            if(f.mask and (1 shl j)!=0)continue
            val point=list[j]
            val bob=sin(t*4.3f+j)*.037f
            val active=point==f.target
            when(f.isle){
                0->{
                    val u=((f.age-j*.084f)/.52f).coerceIn(0f,1f)
                    val p=Isles.palm.mix(point,u)
                    foot(point,.053f,.254f,.39f*u)
                    begin(p.x,.23f+bob+(1-u)*1.42f+u*(1-u)*2.66f,p.z,roll=8f*sin(t*3+j)+u*360f,pitch=-28f)
                    oval(0xff8610,0f,0f,0f,.187f,.176f,.18f,mat=.66f)
                    oval(0x9c541f,0f,.172f,0f,.021f,.065f,.021f,r=12f)
                    oval(0x66db27,.079f,.199f,0f,.108f,.047f,.05f,r=22f)
                    oval(0xffeb96,-.075f,.062f,.151f,.034f,.024f,.023f,r=42f,mat=2f)
                    end()
                }
                1->{
                    val c=if(active)0x53fffe else 0xa08ac3
                    foot(point,.07f,.236f,.44f)
                    crystal(point.x,.078f+if(active)bob else 0f,point.z,if(active).57f else .32f,c)
                    if(active)oval(0xffffff,point.x-.077f,.42f+bob,point.z+.10f,.034f,.084f,.036f,mat=2f,mesh=gem)
                }
                2->{
                    foot(point,.061f,.194f,.34f)
                    begin(point.x,.76f+bob,point.z,roll=11f*sin(t*2+j),pitch=-Isles.pitch)
                    for(n in 0..4) {
                        val a=n*1.256637f
                        oval(0xffc20d,.09f*sin(a),.09f*cos(a),0f,.096f,.153f,.088f,-72f*n,1f,drop)
                    }
                    oval(0xffec50,0f,0f,.044f,.143f,.143f,.077f,mat=2f)
                    end()
                }
            }
        }
    }
    private fun boardwalk(outer:Boolean){
        val steps=Passage.planks
        var a=Passage.point(outer,0f)
        for(j in 0 until steps){
            val u=(j+.5f)/steps
            val b=Passage.point(outer,(j+1f)/steps)
            val p=a.mix(b,.5f)
            val len=a.distance(b)
            begin(p.x,Passage.height(u),p.z,turn=atan2(a.x-b.x,a.z-b.z)*57.29578f)
            disc(if(j%2==0)0xc96b3d else 0xd88145,0f,-.116f,0f,.515f,.082f,len*.66f)
            disc(if(j%2==0)0xffab55 else 0xffc368,0f,-.05f,0f,.51f,.054f,len*.61f)
            if(j==2 || j==steps-3)for(side in -1..1 step 2){
                disc(0x96513a,.48f*side,-.10f,0f,.069f,.324f)
                disc(0xffe7af,.48f*side,.18f,0f,.075f,.049f)
            }
            end()
            a=b
        }
    }
    private fun bridges(span:Float,scale:Float,walking:Boolean=false,only:Int=-1){
        for(i in 0..1){
            if(only>=0 && i!=only)continue
            val first=if(walking){if(i==0).235f else .105f} else if(i==0).271f else min(.242f,1.69f*scale/span)
            val last=if(walking).862f else if(i==0)1f-min(.17f,1.17f*scale/span) else 1f-min(.21f,1.31f*scale/span)
            val steps=if(walking)11 else max(6,(half*1.14f).roundToInt())
            val du=(last-first)/steps
            for(j in 0 until steps){
                val u=first+(j+.5f)*du
                val dx=path.x(i,u+du*.5f)-path.x(i,u-du*.5f)
                val dz=path.z(i,u+du*.5f)-path.z(i,u-du*.5f)
                val len=hypot(dx,dz)
                begin(path.x(i,u),path.y(u),path.z(i,u),turn=atan2(-dx,-dz)*57.29578f)
                disc(if(j%2==0)0xc96b3d else 0xd88145,0f,-.116f,0f,.495f,.082f,len*.66f)
                disc(if(j%2==0)0xffab55 else 0xffc368,0f,-.05f,0f,.49f,.054f,len*.61f)
                if(j==1 || j==steps-2)for(sign in -1..1 step 2){
                    disc(0x96513a,.46f*sign,-.10f,0f,.069f,.324f)
                    disc(0xffe7af,.46f*sign,.18f,0f,.075f,.049f)
                }
                end()
            }
        }
    }
    private fun archipelago(s:TidePose){
        val pitch=35f
        val f=s.route.coerceIn(0f,2f)
        val span=half*.538f/sin(pitch*.017453293f)
        val scale=min(1f,half/6.92f)
        path.span=span
        path.scale=scale
        val pan=s.tilt*6f+sin(t*.4f)*.94f+sin(f*PI.toFloat())*2.1f
        begin(0f,-.25f+(1f-f)*.13f,0f,pitch=pitch)
        begin(0f,0f,0f,turn=pan)
        repeat(3){i->
            val active=floor(f+.5f).toInt()==i
            begin(path.center(i),0f,path.shore(i))
            Matrix.scaleM(m,0,1f,scale,scale)
            begin(0f,0f,0f)
            val radius=if(i==0)2.78f else 2.65f
            Matrix.scaleM(m,0,radius,2.45f,2.17f)
            terrain.draw(i,vp,m,t,true)
            end()
            val lit=i<=s.unlocked
            val color=if(active)0xffb500 else if(lit)0x00ac84 else 0x6a7ca6
            disc(color,0f,.024f,.4f,.77f,.053f)
            disc(if(active)0xffef8a else if(lit)0x89ffe6 else 0xb6c7df,0f,.068f,.4f,.685f,.024f)
            if(lit && i<s.unlocked && abs(f-i)>.16f) {
                val emergence=((abs(f-i)-.16f)/.35f).coerceIn(.001f,1f)
                begin(0f,.75f+.058f*sin(t*3+i),.52f,3f*sin(t*2+i),12f*sin(t+i),-29f)
                scale(.54f*emergence)
                val eye=if(s.reduced)1f else min(1f,abs((t+i*1.7f)%3.54f-.19f)*10f)
                cast.draw(i,vp,m,t,eye,0f,still=s.reduced)
                end()
            }
            if(!lit){
                oval(0x454671,0f,.54f,.4f,.33f,.34f,.19f,mesh=loop)
                oval(0x454671,0f,.46f,.52f,.465f,.28f,.25f,mesh=round)
                oval(0xc8d4ff,0f,.55f,.74f,.063f,.086f,.06f)
            }
            end()
        }
        bridges(span,scale)
        val n=if(f>=1f)1 else 0
        val u=f-n
        begin(path.x(n,u),path.y(u)+.012f,path.z(n,u))
        heroSize=2.33f*max(.81f,scale)
        heroX=m[12];heroY=m[13]
        oval(0x986746,0f,.005f,0f,.395f,.019f,.196f)
        end();end();end()
        for(i in 0..11){
            val x=sin(i*2.69f)*4.9f
            val y=half*cos(i*1.394f)
            if(abs(x)>3.6f)oval(0xffffff,x,y+.05f*sin(t*2+i),-16f,.25f,.028f,.028f,mat=2f)
        }
        cloud(-4.7f+drift,half*.58f,12f,.84f)
        cloud(4.83f+drift,-half*.53f,12f,.92f)
    }
    private val notes=intArrayOf(0xff4f97,0xffc633,0x46f9df,0x8180ff)
    private fun skerries(side:Int,offset:Float,level:Float,k:Float){
        begin(side*offset,screenY(level),-16f,turn=side*22f,pitch=32f)
        scale(k)
        oval(0x91fff3,0f,-.08f,0f,1.05f+.052f*sin(t*1.6f),.07f,.87f,mat=2f)
        oval(0xffd283,0f,0f,0f,.94f,.28f,.76f,mesh=round)
        for(i in -1..1) {
            val r=if(i==0).56f else .32f
            oval(if(i==0)0xa46454 else 0xca8462,.5f*i,.23f,.02f,r,.94f*r,r,mesh=round)
        }
        for(i in -2..2)oval(if(i%2==0)0x38bf68 else 0x95d730,.22f*i,.6f-.051f*i*i,-.16f,.29f,.26f,.34f)
        end()
    }
    private fun beachLife(){
        // The rocks, foam, fish and starfish frame a clear lane for Mango.
        skerries(-1,4.89f,.19f,.92f)
        skerries(1,4.64f,.073f,.79f)
        for(i in 0..22){
            val x=4.9f*sin(i*4.13f+.92f)
            val y=screenY(.11f+.79f*(.5f+.5f*cos(i*8.2f)))
            val k=.009f+.042f*max(0f,sin(i+t*1.8f))
            oval(0xf4ffff,x,y,-17f,k,k*1.72f,k,mat=2f)
            oval(0xf4ffff,x,y,-17f,k*1.4f,k*.57f,k,mat=2f)
        }
        for(i in 0..4){
            val x=5.8f-(t*.35f+i*.34f)%12f
            val y=screenY(.16f+.037f*(i%3))+.047f*sin(t*2.3f+i)
            oval(0x148ac4,x,y,-15f,.124f,.05f,.06f,mat=2f)
            for(l in -1..1 step 2)oval(0x148ac4,x+.12f,y+l*.023f,-15f,.051f,.024f,.03f,l*32f+sin(t*8)*17f,mat=2f)
        }
        for(i in 0..2){
            val x=if(i==0)-2.9f else 2.66f+(i-1)*.55f
            val y=screenY(if(i==0).52f else .51f-.029f*(i-1))
            begin(x,y,-3.3f,roll=27f*i,pitch=49f)
            scale(if(i==1).155f else .113f)
            for(j in 0..4){
                val a=j*1.25664f
                oval(if(i==0)0xff7e49 else 0xff6656,.49f*sin(a),.49f*cos(a),0f,.34f,.61f,.24f,-72f*j,mesh=drop)
            }
            oval(0xffb450,0f,0f,.14f,.32f)
            end()
        }
    }
    private fun world(s:TidePose) {
        val z=s.zoom
        // Use the same 3D island as the walk. Keep its landmarks intact at landscape ratios.
        val wide=half<5.75f
        val landY=if(wide).564f else .599f
        val fit=if(wide)(half/3.14f).coerceIn(.68f,1.24f) else 1.36f
        when(s.kind) {
            0-> {
                begin(0f,screenY(landY),-10f,turn=drift*4f,pitch=if(wide)30f else 42f)
                val radius=4.54f+.39f*z
                Matrix.scaleM(m,0,radius,3.27f*fit,(3.28f+.23f*z)*fit)
                terrain.draw(0,vp,m,t,true)
                end()
                beachLife()
                if(z>.05f && s.travel>=0f){
                    val x=(s.target-.5f)*10f
                    val dist=screenY(.248f+.393f*s.travel*s.travel)
                    val k=z*min(1f,.74f+s.travel*1.6f)*if(wide).65f else 1f
                    val floor=.668f+.36f/half
                    shadow(x,screenY(floor),-1f,.86f,.16f)
                    oval(0xfffee4,x,screenY(floor),.4f,.66f,.16f,.31f,mat=2f,mesh=loop)
                    begin(x,dist,1.42f,sin(t*3.2f)*16f,cos(t*3)*22f);scale(k)
                    for(i in -3..3){
                        val a=i*.34f
                        oval(if(i%2==0)0xff497c else 0xff87a2,.35f*sin(a),-.23f+.36f*cos(a),
                            .09f-.028f*abs(i),.152f,.49f,.18f,-i*19.48f,mat=.43f)
                    }
                    oval(0xffcc83,0f,-.303f,.15f,.28f,.123f,.16f)
                    oval(0xfff8ef,0f,-.196f,.345f,.128f,mat=.7f)
                    end()
                    if(s.hazards){
                        val x2=(s.hazard-.5f)*10f
                        begin(x2,dist+.08f,0f,-t*42f);scale(k*.78f)
                        for(i in 0..8) {
                            val a=i*.698f
                            oval(0x653c9a,.42f*sin(a),.42f*cos(a),0f,.105f,.276f,.13f,-i*40f,mesh=drop)
                        }
                        oval(0x452877,0f,0f,0f,.46f)
                        for(i in -1..1 step 2)oval(0xffddab,.144f*i,.02f,.437f,.091f,.045f,.026f,22f*i,mat=2f)
                        end()
                    }
                }
            }
            1->{
                repeat(28){j->
                    val x=4.85f*sin(j*13.47f)+drift*.35f
                    val y=.24f*sin(t*1.47f+j)+half*cos(j*2.81f)
                    oval(if(j%2==0)0xbffcff else 0xffc0ff,x,y,-13f,.024f+.023f*abs(sin(j+t)),mat=2f)
                }
                begin(0f,screenY(.525f),-10f,turn=drift*6f,pitch=if(wide)26f else 38f)
                Matrix.scaleM(m,0,4.56f+.34f*z,3.16f*fit,if(wide)3.8f*fit else min(7f,half*.80f))
                terrain.draw(1,vp,m,t,false)
                end()
                for(i in 0..3) {
                    val x=(i-1.5f)*2.5f
                    val lit=s.light==i
                    val y=screenY(.756f)+.041f*sin(t*2.4f+i)+if(lit).17f else 0f
                    shadow(x,screenY(.793f),-3f,.79f,.19f,.66f)
                    begin(x,y,-2.8f,pitch=18f);scale(if(wide)if(lit).66f else .58f else .86f)
                    disc(0x262356,0f,-.26f,0f,1.074f,.258f)
                    disc(notes[i],0f,-.12f,0f,1.046f,.124f,finish=2f)
                    disc(if(lit)0xfffbdc else 0x544799,0f,0f,0f,.98f,.117f)
                    crystal(0f,.15f,0f,if(lit)1.93f else 1.54f,if(lit)0xffffff else notes[i])
                    for(j in 0..i)oval(0xffffff,(j-i*.5f)*.19f,.075f,1f,.063f,mat=2f)
                    end()
                }
            }
            else->{
                for(i in 0..7) {
                    val x=8f-((t*(.24f+.08f*(i%3))+3.78f*i)%16f)
                    cloud(x,screenY(.625f+.043f*(i%4)),-12f+i*.4f,2.34f,if(i%2==0)0xffd0c0 else 0xfff7dc)
                }
                begin(-.12f+z*(2.4f+sin(t*.19f)*.96f),screenY(.59f+z*.245f),-7f,turn=drift*18f,pitch=29f)
                scale((if(wide)3.57f else 4.21f)*(1f-.41f*z))
                terrain.draw(2,vp,m,t,false)
                end()
                if(z>.06f && s.travel>=0){
                    val x=4.04f-6.64f*s.travel
                    val y=screenY(s.target)
                    val b=.092f*half*2*z
                    oval(0xffa300,x,y,.1f,b*.51f,b,b*.98f,mat=.65f,mesh=loop)
                    oval(0xffff83,x,y,.2f,b*.476f,b*.937f,b*.6f,mat=2f,mesh=loop)
                    repeat(4){i->
                        oval(0xfff59d,x-.82f-i*.33f,y,-.22f,.055f,mat=2f)
                    }
                }
                cloud(-3.93f,screenY(.94f),-3.2f,1.36f)
            }
        }
    }

    private fun critter(s:TidePose) {
        val kind=s.kind
        val amount=s.impulse
        val rush=(1f-amount)
        val press=if(amount>0f)sin(rush*13f)*amount*amount else 0f
        val happy=s.mood>0
        val jump=if(happy)max(0f,sin((rush-.07f)*6.5f))*amount else 0f
        val wiggle=if(!happy && amount>0)sin(rush*31f)*amount else 0f
        val boost=s.zoom
        val size=(when{
            s.portrait -> if(kind==1)2.01f else 2.24f
            s.mode==TideMode.EGG->min(2.02f,half*.281f)
            else -> min(if(kind==1)1.81f else 1.99f,half*.274f)*(1-boost)+boost*when(kind){0->.712f;1->.865f;else->.756f}
        })*if(!s.portrait && half<5.75f) (.71f+.05f*half).coerceIn(.82f,1f) else 1f
        val x=10f*(s.x-.5f)
        val h=if(s.portrait)0f else screenY(if(s.kind==1)s.y-.047f*s.zoom else s.y)
        val flying=if(kind==0 || s.mode==TideMode.EGG)0f else .12f*sin(t*3.4f)
        val pace=abs(s.speed).coerceAtMost(1f)
        val rise=(.53f*jump+flying+.045f*pace*abs(sin(t*14f)))*size
        val yaw=if(s.reduced)0f else sin(t*1.41f)*9f+sin(t*.53f)*6f+
            s.tilt*55f+(s.speed*28f).coerceIn(-32f,32f)+if(kind==2)boost*39f else 0f
        val shadows=when(kind){0->1.12f;1->1.53f;else->1.44f}
        if(boost<.9f || kind==0) {
            shadow(x,h-shadows*size,-2.1f,size*(1.82f-.34f*jump),.30f*size,.34f*(if(kind==0)1f else 1f-boost))
            if(kind==0)shadow(x,h-shadows*size,-2f,1.16f*size,.13f*size,.48f)
        }
        val roll=if(s.mode==TideMode.EGG)sin(t*2.4f)*4f+16f*press else
            sin(t*2.17f)*2.8f+wiggle*13f-8f*press-(s.speed*10f).coerceIn(-17f,17f)
        begin(x,h+rise,2f,roll,yaw,4f+sin(t*1.84f)*3.2f)
        scale(size)
        val squash=.019f*sin(t*3.25f)+press*.115f
        Matrix.scaleM(m,0,1+squash,1-squash,1f)
        if(s.mode==TideMode.EGG)egg(s)
        else {
            val blink=max(0f,1f-abs((t+1.6f)%3.56f-.207f)/.098f)
            val eyes=if((happy && jump>.25f) || !happy && amount>.54f)0f else 1f-blink
            val gaze=if(s.zoom>.8f && kind==0) (s.target-s.x).coerceIn(-.55f,.55f)*.14f else sin(t*1.42f)*.032f
            val note=if(kind==1 && s.light in notes.indices)notes[s.light] else 0
            cast.draw(kind,vp,m,t,eyes,gaze,pace,jump,press,note,s.reduced)
        }
        end()
        if(amount>0f && happy && !s.portrait){
            for(i in 0..11){
                val a=i*2.39996f
                val r=(1.08f+1.45f*sqrt(rush))*size
                oval(if(i%2==0)0xffc41a else 0xfffc9d,x+r*sin(a),h+rise+r*cos(a)+rush*size*.4f,3f,
                    .078f*size*amount,.19f*size*amount,.068f*size*amount,360f*rush+i*31f,mat=.62f,mesh=gem)
            }
        }
    }
    private fun outerBuddy(i:Int,eyes:Float,gaze:Float,pace:Float,joy:Float){
        val size=when(i){0->1.36f;1->1.67f;else->1.23f}
        begin(0f,if(i==2).025f else 0f,0f,turn=180f+gaze*85f)
        scale(size)
        terrain.draw(9+i,vp,m,t,false,pace+joy,eyes)
        end()
    }
    private fun wildPlay(f:WalkFrame,a:WildFrame){
        val i=a.kind
        val p=Isles.at(i)
        if(a.won){
            if(a.cracks<0 && f.life.completed and (1 shl i)==0){
                val u=min(1f,a.phase*3.6f)
                begin(p.x-.92f,.33f+.45f*sin(u*3.14159f),p.z+.35f,roll=(1-u)*-30f,pitch=-35f)
                scale(.18f+.10f*(1f-u))
                outerBuddy(i,1f,0f,0f,1f-u);end()
                for(j in 0..8){
                    val v=j*.69813f
                    oval(0xffdc57,p.x-.92f+.78f*u*cos(v),.44f+.73f*u*sin(v),p.z+.52f,
                        .07f*(1f-u),.15f*(1f-u),.06f,j*40f,mat=.69f,mesh=gem)
                }
            }
            if(a.cracks>=0){
                begin(p.x-.92f,1.12f+.045f*sin(4*t),p.z+.35f,roll=4f*sin(4*t),pitch=-40f)
                scale(.67f);shell(i+3,a.cracks);end()
            }
            return
        }
        val z=p.z-1.32f+2.70f*a.phase
        when(i){
            0->for(j in -8..8){
                val x=.226f*j
                val y=.104f+.035f*sin(t*8+j)
                oval(0x259bfa,x+p.x,y,z,.23f,.174f,.18f)
                oval(0x83f7ff,x+p.x,y+.094f,z+.028f,.201f,.137f,.165f)
                oval(0xf3ffff,x+p.x,y+.169f,z+.062f,.149f,.091f,.113f)
            }
            1->for(j in 0..2){
                val point=WildGame.pad(j)
                val c=WildGame.colors[j]
                val hot=a.lit==j
                if(hot)bloom(point,.30f,0xffff75,.87f)
                begin(point.x,if(hot).525f else .327f,point.z,roll=if(hot)8f else 0f,pitch=-27f)
                if(hot)scale(1.27f)
                for(n in 0..4){
                    val u=1.25664f*n
                    oval(c,.224f*sin(u),.224f*cos(u),0f,.158f,.205f,.117f,-n*72f,if(hot).92f else 0f,round)
                }
                oval(if(hot)0xffef53 else 0xffffff,0f,0f,.094f,.177f,mesh=round)
                end()
            }
            else->{
                for(j in -1..1)for(k in 0..6)oval(0x83bcff,p.x+1.10f*j,.027f,p.z-.84f+k*.36f,.048f,.018f,.073f)
                val x=p.x+(a.lane-1)*1.10f
                begin(x,.271f,z,roll=sin(4*t)*17f,pitch=-38f)
                for(j in 0..4)oval(0xffac14,.145f*sin(1.257f*j),.145f*cos(1.257f*j),0f,.125f,.191f,.091f,-72f*j,mat=.68f)
                oval(0xffe242,0f,0f,.032f,.195f,mat=.66f)
                end()
                oval(0x94beff,p.x+(a.decoy-1)*1.10f,.188f,z,.251f,mesh=round)
                oval(0xffffff,p.x+(a.decoy-1)*1.10f,.23f,z,.231f,mesh=round)
            }
        }
    }
    private fun egg(s:TidePose)=shell(s.kind,s.cracks)
    private fun shell(kind:Int,cracks:Int=0){
        begin(0f,.045f,0f,turn=if(kind==3)-23f else 180f)
        scale(1.56f)
        terrain.draw(3+kind,vp,m,t,false)
        end()
        for(j in 0 until cracks*3){
            val y=1.117f-j*.207f
            val z=1.20f*sqrt(1-y*y/2.44f)*(1-.185f*y/1.55f)
            oval(0x61366a,-.052f,y,z+.04f,.037f,.142f,.05f,if(j%2==0)34f else -34f,mesh=round,pitch=-18f-y*25f)
        }
    }
    // Orthographic render of an isolated asset for the art handoff.
    fun study(type:Int,i:Int,turn:Float,pitch:Float,size:Int) {
        glViewport(0,0,size,size)
        glDisable(GL_CULL_FACE);glDisable(GL_BLEND)
        glClearColor(0f,0f,0f,0f);glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)
        glEnable(GL_DEPTH_TEST);glDepthFunc(GL_LEQUAL)
        val b=if(type==2)3.45f else if(type==1)2.08f else 1.975f
        Matrix.orthoM(vp,0,-b,b,-b,b,-30f,30f)
        Matrix.setIdentityM(stack[0],0);depth=0;t=0f
        begin(0f,if(type==2 && abs(pitch)<60f)-.74f else 0f,0f,pitch=pitch)
        begin(0f,0f,0f,turn=turn)
        when(type){
            0->shell(i)
            1->{scale(1.10f);outerBuddy(i,1f,0f,0f,0f)}
            2->outerShore(i,IslandWalk(i,2).offshore().frame(),true)
        }
        end();end()
        glUseProgram(props);glUniformMatrix4fv(view,1,false,vp,0)
        for(j in 1 until batches.size)batches[j].draw()
        glEnable(GL_BLEND);glBlendFunc(GL_ONE,GL_ONE_MINUS_SRC_ALPHA);shade.draw()
        glDisable(GL_BLEND);glBindVertexArray(0);glDepthFunc(GL_LESS)
    }
}
