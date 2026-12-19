package com.solagotchi

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.*
import androidx.compose.ui.unit.*
import kotlin.math.*

@Composable
internal fun rushSheet():ImageBitmap {
    val res=LocalResources.current
    return remember(res) { ImageBitmap.imageResource(res,R.drawable.rush_props) }
}

internal fun DrawScope.prop(atlas:ImageBitmap, item:JettyItem, at:Offset, span:Float, opacity:Float=1f) {
    val cell=atlas.width/3
    val side=max(1,span.roundToInt())
    val crop=if(item==JettyItem.GATE) 112 else 0
    val offset=IntOffset(item.ordinal%3*cell,item.ordinal/3*cell+crop)
    val extent=IntSize(cell,cell-2*crop)
    val h=max(1,side*extent.height/cell)
    drawImage(atlas,offset,extent,IntOffset((at.x-side*.5f).roundToInt(),(at.y-h*.5f).roundToInt()),
        IntSize(side,h),alpha=opacity,filterQuality=FilterQuality.Low)
}

private val edges=intArrayOf(-1,1)
private val seam=Color(0xffc57a49)
private val light=Color(0xffffebac)
private val rope=Color(0xfffff1be)
private val stripe=Color(0xfffff5da)

/** A single ground projection shared by planks, props, pickups, shadow and 3D hero. */
internal class Pier(val w:Float,val h:Float) {
    val horizon=.306f*h
    val feet=.794f*h
    val unit=min(w*.304f,h*.209f)
    val body=unit*1.39f
    fun scale(z:Float)=1f/(1f+z*.092f)
    fun y(z:Float)=horizon+(feet-horizon)*scale(z)
    fun x(lane:Float,z:Float,player:Float):Float =
        w*.5f+unit*((lane-player*.25f)*scale(z)+player*.022f)
    fun pipX(run:RushRun)=x(run.x,0f,run.cameraX)
    fun lift(run:RushRun,motion:Boolean,stride:Float=1f):Float {
        if(!motion)return unit*run.jump*1.14f
        return unit*(run.jump*1.14f+.033f*sin(run.stepPhase*stride).let { it*it }*(1f-run.duck)*(1f-run.jump))
    }
}

internal fun RushSession.racePose(pet:Pet,u:Float,motion:Boolean):LimePose {
    val r=frame
    val turn=if(motion)r.bank*(1f-u) else 0f
    val angle=(1f-u)*(174f-16f*turn-37f*r.duck)+u*(-15f)
    val result=state==RoundState.Result && u>=.52f
    val t=if(!motion)0f else if(u>=.52f)1.57f else r.time
    return LimePose(t,Mood.SUN,if(result)Move.WIN else Move.IDLE,
        if(result).44f else 0f,turn,angle,Growth.at(pet.xp).shape,still=!motion,
        running=u<.52f,flight=r.jump*(1f-u),sliding=r.duck*(1f-u),
        cadence=if(motion)r.stepPhase*PipAge.stride(Growth.at(pet.xp).shape) else 0f,landing=if(motion)r.landing else 0f)
}

internal fun PierFrame.project(p:Pet,session:RushSession,camera:Pier,motion:Boolean,u:Float) {
        val run=session.frame
        val lane=run.cameraX
        val w=camera.w
        val h=camera.h
        val unit=camera.unit
        pet=p
        val stride=PipAge.stride(Growth.at(p.xp).shape)
        pose=session.racePose(p,u,motion)
        begin(camera,if(motion)lane else 0f)
        val far=74f
        val near=-5.7f
        fun pt(x:Float,z:Float)=Offset(camera.x(x,z,lane),camera.y(z))
        fun strip(l:Float,r:Float,z0:Float,z1:Float,c:Color) {
            val a=pt(l,z0);val b=pt(r,z0);val d=pt(l,z1);val e=pt(r,z1)
            quad(a,b,e,d,c)
        }
        fun ground(a:Offset,d:Float,strength:Float=1f) {
            drawOval(Color(0xff743347).copy(alpha=strength*.32f),a-Offset(.46f*d,.078f*d),Size(.92f*d,.17f*d))
        }
        val travel=run.distance
        // One continuous deck with perspective seams instead of ~130 overlapping
        // trapezoids. Stop drawing a seam once it would be smaller than a pixel.
        val planks=floor(travel/2.35f)
        strip(-1.635f,1.635f,far,near,Color(0xffac593c))
        val a=pt(-1.51f,far);val b=pt(1.51f,far)
        val c=pt(1.51f,near);val e=pt(-1.51f,near)
        quad(a,b,c,e,Color(0xffefa565),bottom=Color(0xffffcf88))
        for(j in 25 downTo -2) {
            val z=(j+planks)*2.35f-travel
            if(z<near || z>58f)continue
            val fade=(1f-z/58f).coerceIn(0f,1f)
            val d=unit*camera.scale(z)
            val l=pt(-1.505f,z)
            val r=pt(1.505f,z)
            drawLine(seam,l,r,d*.019f,alpha=.68f*fade)
            val shine=Offset(0f,d*.012f)
            drawLine(light,l+shine,r+shine,d*.008f,alpha=fade)
            if(z<28f) {
                val k=((j+planks).toInt().mod(7)*.72f)%2.31f-1.27f
                drawLine(Color(0x27a54e36),pt(k,z+.77f),pt(k+.31f,z+.77f),max(.5f,d*.012f))
            }
        }
        for(i in edges) {
            val side=i.toFloat()
            strip(1.49f*side,1.61f*side,far,near,Color(0xffec713a))
            strip(1.50f*side,1.585f*side,far,near,light)
            strip(1.32f*side,1.49f*side,far,near,Color(0x22a34915))
            strip(.488f*side,.52f*side,far,near,Color(0x24612737))
            for(j in 14 downTo -2) {
                val z=(floor(travel/5f)+j)*5f-travel
                if(z<near)continue
                strip(.473f*side,.525f*side,z+2.92f,z,stripe)
            }
            val base=floor(travel/6f).toInt()
            for(j in 10 downTo 0) {
                val id=j+base
                val z=id*6f-travel
                if(z<near) continue
                val d=unit*camera.scale(z)
                val anchor=pt(1.57f*side,z)
                val island=(id+i).mod(8)
                if(island==1 || island==3) {
                    val pos=pt(3.92f*side,z)
                    fun bank(ink:Color,r:Float,lift:Float) {
                        drawOval(ink,pos-Offset(r*d,(lift+.22f)*d),Size(r*2f*d,.44f*d))
                    }
                    bank(Color(0xffc8ffff),1.31f,-.076f)
                    bank(Color(0xfff99c4e),1.22f,-.02f)
                    bank(Color(0xffffda82),1.23f,.056f)
                    bank(Color(0xffa4db47),.87f,.122f)
                    if(island==1) {
                        val tall=3.09f*d
                        val center=pos-Offset(.84f*side*d,tall*.47f+.08f*d)
                        prop(JettyItem.PALM,center,tall,sx=-side)
                    } else prop(JettyItem.PARASOL,pos-Offset(0f,1.02f*d),1.87f*d)
                }
                val outer=pt(1.57f*side,z+6f)-Offset(0f,unit*camera.scale(z+6f)*.58f)
                val start=anchor-Offset(0f,d*.58f)
                val middle=(start+outer)*.5f+Offset(0f,.085f*d)
                drawLine(rope,start,middle,d*.033f)
                drawLine(rope,middle,outer,d*.028f)
                ground(anchor,d*.61f)
                prop(JettyItem.POST,anchor-Offset(0f,.37f*d),d*.81f)
            }
        }
        for(i in run.items.indices.reversed()) {
            val obj=run.items[i]
            val z=obj.z-travel
            if(z>RushHorizon || z< -3.4f) continue
            val d=unit*camera.scale(z)
            val at=pt(obj.lane.toFloat(),z)
            if (run.done && z<=16f) continue
            val visible=((RushHorizon-z)/9f).coerceIn(0f,1f)
            val fade=if(z<0f) (1f-GeckoPose.ease(-.15f,2.45f,-z)) else visible
            if(obj.taken) {
                if(motion && run.time-obj.stamp<.3f) {
                    val dt=(run.time-obj.stamp)/.3f
                    val pos=Offset(camera.pipX(run),camera.feet-camera.lift(run,motion,stride)-camera.body*.53f)
                    for(n in 0..7) {
                        val angle=.7854f*n
                        val dir=Offset(sin(angle),cos(angle))
                        val base=pos+dir*(unit*(.4f+.39f*dt))
                        drawLine(if(n%2==0)Butter else snow,base,base+dir*unit*.105f,
                            unit*.036f,alpha=1f-dt)
                    }
                }
                continue
            }
            if(fade<=0f) continue
            val prop=obj.kind
            when(prop) {
                JettyItem.GATE -> {
                    for(sign in edges) {
                        val a=at+Offset(sign*.45f*d,0f)
                        drawLine(Color(0xff8f403e),a,a-Offset(0f,d*1.04f),.071f*d,alpha=fade)
                        drawLine(stripe,a-Offset(0f,d*.16f),a-Offset(0f,d*.47f),.071f*d,alpha=fade)
                    }
                    if(z>0f)prop(prop,at-Offset(0f,d*.99f),1.01f*d,fade)
                }
                JettyItem.CRATE,JettyItem.COOLER -> {
                    val cooler=prop==JettyItem.COOLER
                    ground(at,d*.94f,fade)
                    prop(prop,at-Offset(0f,d*(if(cooler).30f else .45f)),d*(if(cooler).82f else 1.01f),fade)
                }
                else -> {
                    val coin=prop==JettyItem.COIN
                    val bob=if(motion)sin(run.time*5.4f+obj.z*.37f) else 0f
                    val source=at-Offset(0f,(.40f+.053f*bob)*d)
                    val pull=if(coin && run.magnet>0f && motion) GeckoPose.ease(0f,1f,(10f-z)/7.25f) else 0f
                    val target=Offset(camera.pipX(run),camera.feet-camera.lift(run,motion,stride)-camera.body*.47f)
                    val pos=source+(target-source)*pull-Offset(0f,unit*.53f*4f*pull*(1f-pull))
                    ground(at,d*.42f,fade*(1f-pull))
                    drawCircle(if(coin) Color(0x46fff66e) else Color(0x77ffffff),if(coin)d*.244f else d*.38f,pos,fade)
                    val turn=if(coin).85f+.15f*bob else 1f
                    prop(prop,pos,d*(if(coin).455f else .69f),fade,turn)
                }
            }
        }
        val px=camera.pipX(run)
        val shadow=Offset(px+(w*.5f-px)*u,camera.feet-h*.042f*u)
        val shade=1f-run.jump*.76f*(1f-u)
        val diameter=camera.body*(1f+u*.43f)
        hero=shadow-Offset(0f,camera.lift(run,motion,stride)*(1f-u))
        span=diameter
        drawOval(Color(0xff602543),shadow-Offset(.30f*diameter,.044f*diameter),
            Size(.60f*diameter,.088f*diameter),.19f*shade)
        drawOval(Color(0xff602543),shadow-Offset(.20f*diameter,.026f*diameter),
            Size(.40f*diameter,.052f*diameter),.20f*shade*shade)
        if(run.shield && u<.05f) drawCircle(Color(0x9b59fff7),camera.body*.485f,
            shadow-Offset(0f,camera.body*.42f+camera.lift(run,motion,stride)),ring=true)
        if(motion && run.time>0f && run.jump<.18f && u<.1f) {
            for(s in 0..7) {
                val t=(run.time*3f+s*.127f)%1f
                val side=if(s%2==0)1 else -1
                val at=shadow+Offset(side*unit*(.13f+t*.28f),t*t*unit*.41f)
                drawCircle(light,unit*(.028f+t*.044f),at,(1f-t)*.8f)
            }
        }
        if(motion && run.landing>.01f) for(i in edges) {
            val span=unit*(.16f+.44f*GeckoPose.ease(0f,1f,run.landing))
            drawOval(light,shadow+Offset(i*span-.13f*unit,-.014f*unit),Size(unit*.26f,unit*.044f),.75f*run.landing)
        }
        foreground()
        if(motion && run.time-run.impact<.36f)
            quad(Offset.Zero,Offset(w,0f),Offset(w,h),Offset(0f,h),Color(0xffff435b),
                .21f*(1f-(run.time-run.impact)/.36f)*(1f-u))
        val r=run
        for(i in r.items.indices){
            val it=r.items[i]
            val z=it.z-r.distance
            if(z>0f)break
            if(r.done || it.kind!=JettyItem.GATE || z< -2.45f)continue
            val d=camera.unit*camera.scale(z)
            val center=Offset(camera.x(it.lane.toFloat(),z,r.cameraX),camera.y(z)-d*.99f)
            prop(JettyItem.GATE,center,d*1.01f,1f-GeckoPose.ease(-.15f,2.45f,-z))
        }
        finish()
}

/** Non-ES3 devices still get the same lanes, obstacles and collision timing. */
@Composable
internal fun PierFallback(session:RushSession,camera:Pier,motion:Boolean,sheet:ImageBitmap,
    zoom:State<Float>,modifier:Modifier) {
    val sky=painterResource(R.drawable.rush_bay)
    val frame=remember { PierFrame() }
    val path=remember{Path()}
    Canvas(modifier.graphicsLayer()) {
        frame.project(Pet(),session,camera,motion,zoom.value)
        val data=frame.data
        fun at(i:Int)=Offset(data[i],data[i+1])
        val top=at(0)
        val dim=at(16)-top
        translate(top.x,top.y){with(sky){draw(Size(dim.x,dim.y))}}
        var i=48
        while(i<data.limit()) {
            val a=at(i);val c=at(i+16);val u=data[i+2]
            val ink=Color(data[i+4],data[i+5],data[i+6],data[i+7])
            if(u>=0f){
                val index=(data[i+3]*3f).toInt()*3+(u*3f).toInt()
                prop(sheet,JettyItem.entries[index],(a+c)*.5f,c.x-a.x,ink.alpha)
            } else if(u< -2f) {
                drawOval(ink,a,Size(c.x-a.x,c.y-a.y),style=if(u< -6f)Stroke(3.dp.toPx()) else Fill)
            } else {
                val b=at(i+8);val d=at(i+32)
                path.rewind();path.moveTo(a.x,a.y);path.lineTo(b.x,b.y);path.lineTo(c.x,c.y)
                path.lineTo(d.x,d.y);path.close()
                drawPath(path,ink)
            }
            i+=48
        }
    }
}
