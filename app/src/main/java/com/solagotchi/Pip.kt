package com.solagotchi

import kotlin.math.*

private const val INK=0x271932
private const val GOLD=0xffb41c
private const val WHITE=0xfffefa
private const val CORAL=0xff5676
private val colors=intArrayOf(0xaff323,0xffa429,0xc59aff,0x43ceff,0x5546a3,0xff95c1)
private const val VIOLET=0x7749d9
private val sides=floatArrayOf(-1f,1f)
private const val PI_F=3.1415927f
private inline fun Studio.group(x:Float,y:Float,z:Float,run:Studio.()->Unit) {
    indent();offset(x,y,z);run();pop()
}
private fun Studio.dot(k:Int,x:Float,y:Float,z:Float,r:Float,material:Int=0){
    part(k,x,y,z,r,r,r,surface=material)
}
private fun Studio.star(x:Float,y:Float,z:Float,r:Float,rot:Float=0f){
    part(GOLD,x,y,z,r,r,r,rot,2,3)
}
private fun Studio.stroke(k:Int,x:Float,y:Float,z:Float,x2:Float,y2:Float,r:Float) {
    val dx=x2-x; val dy=y2-y
    part(k,x+dx*.5f,y+dy*.5f,z,hypot(dx,dy)/2+r,r,r,atan2(dy,dx)*180f/PI_F)
}

internal const val CamTilt=4.5f
internal fun modelScale(age:Float)=.277f+.123f*age
internal fun headHeight(age:Float)=4.9f+.12f*age
internal fun pipBodyYaw(t:Float,look:Float,turn:Float)=-17f+turn+look*13f+2f*sin(t*1.35f)

internal class Pip {
    private val arm=FloatArray(9)
    private val tail=FloatArray(21)

    /** Forward kinematics: the wrist rides on the forearm. Pads unfold after the elbow rises. */
    private fun Studio.paw(s:Float,c:Int,t:Float,greet:Float,jump:Float,sleep:Float,reach:Float) {
        val wave=if(s<0)greet else 0f
        val beat=sin(14*t)
        val upper=(49+14*wave+20*jump-12*sleep+3*sin(2*t+s))*(PI_F/180)
        val lower=(if(s>0)-49f else 18f)+wave*(117+11*beat)+jump*(134+30*s)-reach*32
        val rad=lower*(PI_F/180)
        val ex=s*(.88f+.94f*sin(upper))
        val ey=.65f-.94f*cos(upper)
        val x=ex+s*.75f*sin(rad)
        val y=ey-(.502f+.26f*wave+.18f*jump)*cos(rad)
        val z=.952f+.14f*s+.25f*wave+.49f*reach
        arm[0]=s*.86f;arm[1]=.63f;arm[2]=.02f
        arm[3]=ex;arm[4]=ey;arm[5]=.215f
        arm[6]=x;arm[7]=y;arm[8]=z
        tube(c,arm)
        group(x,y,z){
            roll(s*(lower-180+wave*22*sin(14*t-.8f)+6*s))
            pitch(24f+reach*16-26*wave)
            part(c,0f,.045f,0f,.29f,.32f,.241f)
            for(i in -1..1)group(i*.115f,.144f,0f){
                roll(-i*(22f+13*wave+11*jump+2*sin(2*t-i*.4f)))
                pitch(11f-17f*wave+6f*sin(2*t-.7f))
                val length=if(i==0).45f else .38f
                part(c,0f,.19f,0f,.101f,.224f,.109f)
                part(0xffb331,0f,length,.024f,.143f,.158f,.133f)
            }
        }
    }

    /** Two cubic spans meet at one tangent. The tip follows the root with a phase delay. */
    private fun Studio.curl(c:Int,t:Float,joy:Float,tuck:Float,u:Float,look:Float) {
        val tick=if(u>=0f)sin(u*21f)*exp(-2.8f*u)*GeckoPose.ease(0f,.08f,u)*(1-GeckoPose.ease(.8f,1f,u)) else 0f
        val root=.16f*sin(t*2.24f)+.16f*joy+.35f*tick
        val tip=.29f*sin(t*2.24f-1.3f)+.107f*sin(t*4.48f-.5f)+1.12f*tick
        val snap=if(u<0f)0f else GeckoPose.pulse(u,.1f,.21f,.25f,.48f)
        val x=2.84f-.56f*tuck-.10f*joy+.11f*look+.23f*tick
        val y=.22f+root-.49f*tuck
        val top=1.61f+tip+.18f*joy-1.17f*tuck
        fun point(i:Int,a:Float,b:Float,d:Float){
            tail[i*3]=a;tail[i*3+1]=b;tail[i*3+2]=d
        }
        point(0,0f,-.18f,-.45f)
        point(1,.65f,-1.23f,-1.69f)
        point(2,x,-1.02f+root,-1.74f)
        point(3,x,y,-1.65f)
        point(4,x,2*y+1.02f-root,-1.56f)
        point(5,x-.21f+tick*.24f,top+.56f*joy,-1.32f)
        point(6,x-.87f+tip*.40f+.44f*snap,top-.42f-.7f*joy+.63f*snap,-1.24f+.42f*tick)
        tailLight(if(u>=0f)u else -1f)
        tube(c,tail=true,points=tail)
    }

    fun draw(studio:Studio,p:Pet,mood:Mood,t:Float,move:Move,u:Float,look:Float,turn:Float,growth:Float)=with(studio){
        val color=colors[p.skin]
        val breath=sin(2.42f*t)
        val wag=sin(t*3.1f)
        val active=if(move==Move.IDLE)0f else GeckoPose.pulse(u,0f,.13f,.78f,1f)
        val idle=1f-active
        val rest=if(move==Move.SLEEP)active else if(mood==Mood.NAP)idle else 0f
        val cold=if(mood==Mood.RAIN)idle else 0f
        val scared=if(mood==Mood.STORM)idle else 0f
        val study=if(mood==Mood.CURIOUS)idle else 0f
        val sunny=if(mood==Mood.SUN)idle else 0f
        val tickle=if(move==Move.TAIL)active else 0f
        val awake=idle*(1-rest)*(1-cold)*(1-scared)
        val jump=when(move){Move.WIN,Move.SPIN,Move.HEART->active;else->0f}
        val joy=max(max(jump,tickle),if(move==Move.SCRATCH)active else 0f)
        val reach=if(move==Move.EAT)GeckoPose.reach(u) else 0f
        val chew=if(move==Move.EAT)GeckoPose.pulse(u,.415f,.48f,.76f,.92f)*(.5f-.5f*cos(u*46)) else 0f
        val cycle=t%12f
        val free=awake*(1-abs(look))*(1-GeckoPose.ease(0f,24f,abs(turn)))
        val greet=free*GeckoPose.pulse(cycle,3.1f,3.68f,4.42f,4.96f)
        val listen=free*GeckoPose.pulse(cycle,7.2f,7.72f,8.62f,9.5f)
        val spin=if(move==Move.SPIN)GeckoPose.spin(u) else 0f
        val xLook=(look+sin(t*1.12f)*.14f+sin(t*.44f)*.08f).coerceIn(-1f,1f)
        val blink=max(max(GeckoPose.blink(t,-1f),rest),chew*.84f)
        val wink=greet*GeckoPose.pulse(cycle,3.65f,3.77f,4.03f,4.2f)
        val laugh=if(move==Move.TAIL)GeckoPose.pulse(u,.21f,.32f,.7f,.84f) else if(joy>0f)GeckoPose.pulse(u,.08f,.2f,.55f,.72f) else 0f
        val grin=(.54f+.36f*sunny+.37f*greet+.4f*joy-.55f*listen-.5f*chew)*(1-max(max(rest,cold),max(study,scared)))
        face.draw(color,(xLook+.18f-.86f*listen+1.19f*tickle).coerceIn(-1f,1f),
            -.54f*study+.41f*cold+.6f*reach,blink,wink,laugh,listen,max(scared,study),grin,max(cold,rest*.44f),reach)
        val k=modelScale(growth)
        offset(0f,.014f,0f)
        scale(k,k,k)
        pitch(CamTilt)
        yaw(pipBodyYaw(t,xLook,turn)+spin-13f*listen+8f*greet)
        for(s in sides)group(s*(.8f+.05f*growth),1.38f,0f){
            yaw(s*9)
            pitch(-jump*(if(s<0)21 else -11))
            part(color,0f,-.27f,0f,.592f,.909f,.545f,surface=7)
            part(color,0f,-1.06f,.24f,.62f,.338f,.78f)
            for(i in -1..1)part(GOLD,i*.345f,-1.174f,.894f-.116f*abs(i),.204f,.18f,.262f)
        }
        val drop=.14f*rest+.19f*landing(move,u)
        group(0f,2.22f+.038f*breath-drop,0f){
            curl(color,t,joy,max(scared,max(rest,cold)),if(move==Move.TAIL)u else -1f,look)
            part(color,0f,0f,0f,1f,1f,1f,surface=2,mesh=6)
            part(0xfff4ac,0f,-.14f,.51f,1.01f,1.2f,.704f,surface=2,mesh=0)
            for(s in sides)paw(s,color,t,greet,jump,max(cold,rest),reach)
            group(0f,1.09f,.014f){
                part(0xff6817,0f,0f,0f,1f,1f,1f,surface=4,mesh=7)
                part(0xff851c,0f,.16f,0f,1.46f,.42f,1.39f,4f,4,0)
                group(1f,0f,-.32f){
                    roll(7f*wag-17f*jump)
                    for(s in sides)part(if(s>0)0xff5616 else 0xff8716,.54f,-.09f-s*.26f,-.18f,.67f,.225f,.16f,-s*28)
                }
                part(0xffc52c,0f,-.24f,1.35f,.478f,.478f,.148f,mesh=0)
                part(INK,0f,-.24f,1.409f,.409f,.409f,.124f,surface=9,mesh=0)
            }
            group(0f,headHeight(growth)-2.22f+.042f*breath-.095f*rest,.17f){
                yaw(6f+xLook*12f+sin(.9f*t)*4f-9f*listen+27f*tickle)
                roll(2.4f*sin(t*1.78f)+xLook*5f+study*10f-11f*greet-9f*listen+rest*9f+joy*7f*wag+scared*sin(t*28))
                pitch(sin(t*1.92f)*2.2f+reach*7f+chew*5f+rest*10f+cold*7f-joy*7f-3f*sunny)
                part(color,0f,0f,0f,1f,1f,1f,surface=1,mesh=5)
                if(reach>.001f)group(0f,-.68f,1.94f){
                    roll(24f*reach)
                    part(CORAL,0f,-.396f*reach,.13f,.165f,.49f*reach,.138f,mesh=0)
                    dot(0xff5488,0f,-.83f*reach,.13f,.176f*reach)
                }
                if(p.hat!=0)group(0f,.32f,.015f){
                    scale(2.13f,1.91f,2.14f)
                if(p.hat==4){
                    for(s in sides){
                        group(.551f*s,.042f,.82f){
                            yaw(14f*s)
                            part(INK,0f,0f,0f,.452f,.414f,.126f,mesh=0)
                            part(0x3e2863,0f,0f,.046f,.408f,.365f,.109f,surface=0)
                            stroke(0x91e4ff,-.125f,.025f,.154f,-.03f,.129f,.018f)
                            stroke(WHITE,-.06f,-.01f,.157f,.017f,.071f,.01f)
                        }
                        part(VIOLET,.964f*s,.023f,.18f,.178f,.339f,.32f)
                        part(GOLD,1.056f*s,.023f,.205f,.10f,.245f,.229f,surface=2)
                    }
                    part(INK,0f,.067f,.906f,.243f,.047f,.044f)
                }
                group(0f,.658f,.02f){
                    roll(-4f*wag)
                    when(p.hat){
                        0,4->{
                            part(0x54b95b,-.008f,.114f,.0f,.051f,.198f,.049f,10f)
                            group(-.046f,.32f,0f){yaw(wag*29f);star(0f,0f,0f,.265f,7f)}
                        }
                        1->{
                            part(GOLD,0f,.049f,0f,.459f,.131f,.456f,surface=2)
                            for(i in 0..4){
                                group(0f,0f,0f){
                                    yaw(i*72f)
                                    part(GOLD,0f,.176f,.335f,.221f,.136f,.096f,90f,2,2)
                                    dot(GOLD,0f,.367f,.335f,.055f,2)
                                }
                            }
                            dot(CORAL,0f,.127f,.438f,.084f,2)
                        }
                        2->{
                            roll(12f);yaw(23f)
                            part(CORAL,0f,.003f,-.038f,.687f,.427f,.658f,mesh=0)
                            part(0xff7c74,0f,-.135f,.481f,.67f,.072f,.529f,mesh=0)
                            dot(VIOLET,0f,.416f,-.061f,.071f)
                            star(0f,.132f,.606f,.147f)
                        }
                        3->{
                            roll(-14f)
                            part(VIOLET,0f,-.046f,0f,.772f,.102f,.721f,mesh=0)
                            part(VIOLET,.05f,.16f,0f,.464f,.417f,.418f,81f,0,2)
                            part(GOLD,0f,.048f,0f,.431f,.088f,.456f,surface=2)
                            star(.192f,.519f,.018f,.131f)
                            dot(WHITE,-.061f,.218f,.391f,.044f)
                        }
                    }
                }
            }
            }
            val blanket=max(cold,rest)
            if(blanket>.015f)group(0f,-1.48f,0f){
                scale(1f,blanket,1f)
                part(0x6858ef,0f,.6f,.24f,1.91f,1.04f,1.33f,mesh=0)
                part(0xbab2ff,0f,1.23f,.36f,1.85f,.43f,1.32f,6f,mesh=0)
                star(0f,.72f,1.55f,.27f)
            }
        }
    }
}
