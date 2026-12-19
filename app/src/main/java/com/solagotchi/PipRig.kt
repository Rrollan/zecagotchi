package com.solagotchi

import android.content.res.Resources
import android.graphics.*
import androidx.core.graphics.createBitmap
import kotlinx.coroutines.*
import kotlin.math.*

/** Source drawings are individual transparent Rive passes. All bones, pupils, particles and
 * the contact shadow are sampled at the same vsync. No frame queue or readback on Home. */
private class Bones(private val res: Resources) {
    fun load(id: Int) = BitmapFactory.decodeResource(res, id)
    val head = load(R.drawable.rig_head)
    val muzzle = load(R.drawable.rig_muzzle)
    val body = load(R.drawable.rig_body)
    val hip = load(R.drawable.rig_hip)
    val arm = load(R.drawable.rig_fore)
    val palm = load(R.drawable.rig_palm)
    val toes = load(R.drawable.rig_toes)
    val heel = load(R.drawable.rig_heel)
    val bib = load(R.drawable.rig_bib)
    val ribbon = load(R.drawable.rig_ribbon)
    companion object {
        private var value: Bones? = null
        @Synchronized fun get(res: Resources) = value ?: Bones(res).also { value=it }
    }
}

internal class PipRig(resources: Resources) {
    private val b = Bones.get(resources)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        strokeJoin=Paint.Join.ROUND
        strokeCap=Paint.Cap.ROUND
    }
    private val path = Path()
    private val ink=0xff291933
    private val filters = arrayOf(null, tint(.42f,-.25f,.02f),tint(0f,-.44f,1.05f),
        tint(-.63f,-.05f,1.05f),tint(-.36f,-.57f,.69f),tint(.44f,-.36f,.75f))
    private fun tint(r:Float,g:Float,b:Float) = ColorMatrixColorFilter(floatArrayOf(
        1f,r,-r,0f,0f, 0f,1+g,-g,0f,0f, 0f,b,1-b,0f,0f, 0f,0f,0f,1f,0f))
    private var skin:ColorFilter?=null
    private val tailShade=LinearGradient(0f,425f,0f,720f,0xffd6f51a.toInt(),0xff379722.toInt(),Shader.TileMode.CLAMP)
    private val lidShade=LinearGradient(0f,-66f,0f,60f,0xffeffc28.toInt(),0xff94c511.toInt(),Shader.TileMode.CLAMP)
    private fun brush(color:Long, width:Float=0f, coat:Boolean=false, shader:Shader?=null):Paint {
        paint.shader=shader
        paint.style=if(width>0) Paint.Style.STROKE else Paint.Style.FILL
        paint.strokeWidth=width
        paint.color=color.toInt()
        paint.colorFilter=if(coat)skin else null
        return paint
    }
    private fun Canvas.part(bitmap:Bitmap,x:Float,y:Float,coat:Boolean=true) =
        drawBitmap(bitmap,x,y,brush(0xffffffff,coat=coat))
    private inline fun Canvas.joint(angle:Float,x:Float,y:Float,block:Canvas.()->Unit) {
        save(); rotate(angle,x,y); block(); restore()
    }
    private fun Canvas.tail(t:Float,lash:Float,curl:Float) {
        val a=10*sin(t*2.05f)
        val y=485+14*sin(t*2.05f-1.34f)-56*lash-28*curl
        val x=537+12*sin(t*2.05f-2.08f)+16*lash-27*curl
        path.rewind()
        path.moveTo(402f,598f)
        path.cubicTo(535f,696+a,644f,y+22,x,y+31)
        path.cubicTo(x-41,y+33,x-49,y-28,x+3,y-40)
        path.cubicTo(x+134,y-76,730f,621+a,584f,693+a)
        path.cubicTo(490f,739+a,385f,676f,402f,598f)
        path.close()
        drawPath(path,brush(0xffffffff,coat=true,shader=tailShade))
        save(); clipPath(path)
        for(i in 0..1) {
            val left=x+14+39*i
            path.rewind();path.moveTo(left-3,y+79+3*i)
            path.quadTo(left-20,y-8,left+44,y-84+13*i)
            drawPath(path,brush(if(i==0)0xff8b3ee3 else 0xff6426bc,22f))
        }
        restore()
    }

    private fun Canvas.eye(x:Float,y:Float,dx:Float,dy:Float,lid:Float,shut:Float) = joint(-15f,x,y) {
        translate(x,y)
        drawOval(-63f,-67f,63f,67f,brush(0xffffffff,coat=true,shader=lidShade))
        val bottom=60f-29f*shut
        val top=(-58f+lid*117f)*(1-shut)+bottom*shut
        path.rewind()
        path.moveTo(-63f,top+4)
        path.quadTo(0f,top-6+shut*32,63f,top+4)
        path.lineTo(63f,bottom+1);path.lineTo(-63f,bottom+1);path.close()
        if(shut<.98f) {
            save()
            clipPath(path)
            drawOval(-56f,-58f,56f,60f,brush(0xffffffff))
            path.rewind();path.addOval(-56f,-58f,56f,60f,Path.Direction.CW)
            clipPath(path)
            drawOval(dx-28,dy-38,dx+28,dy+38,brush(ink))
            drawCircle(dx+10,dy-6,7.5f,brush(0xffffffff))
            restore()
        }
        if(shut>.4f) {
            val v=GeckoPose.ease(.4f,1f,shut)
            path.rewind();path.moveTo(-37*v,22f)
            path.quadTo(0f,22+29*v,37*v,20f)
            drawPath(path,brush(ink,7*v))
        }
    }

    private fun Canvas.hat(id:Int) = joint(-18f,349f,128f) {
        translate(349f,134f)
        when(id) {
            1 -> {
                path.rewind();path.moveTo(-62f,-18f);path.lineTo(-80f,-85f);path.lineTo(-31f,-54f)
                path.lineTo(0f,-105f);path.lineTo(31f,-54f);path.lineTo(80f,-85f);path.lineTo(62f,-18f);path.close()
                drawPath(path,brush(0xffffcd22)); drawRoundRect(-69f,-34f,69f,-12f,10f,10f,brush(0xffff9029))
                drawCircle(0f,-50f,14f,brush(0xffff5064))
            }
            2 -> {
                drawArc(-96f,-102f,90f,48f,180f,180f,true,brush(0xff5042cc))
                drawRoundRect(-82f,-37f,145f,-11f,14f,14f,brush(0xff8972ff))
                drawCircle(-3f,-62f,17f,brush(0xffffc62e))
            }
            3 -> {
                path.rewind();path.moveTo(-73f,-24f);path.quadTo(8f,-185f,88f,-95f)
                path.quadTo(38f,-96f,61f,-22f);path.close()
                drawPath(path,brush(0xff7641ce))
                drawOval(-111f,-44f,111f,-6f,brush(0xff4c2a99));drawCircle(2f,-59f,11f,brush(0xffffdc55))
            }
            4 -> {
                drawArc(-124f,-61f,145f,192f,176f,186f,false,brush(ink,22f))
                for(j in -1..1 step 2) {
                    val x=131f*j+8
                    drawRoundRect(x-20,22f,x+20,115f,19f,19f,brush(0xff5835b9))
                    drawRoundRect(x-9,47f,x+9,89f,9f,9f,brush(0xff4af5c9))
                }
            }
        }
    }

    private fun Canvas.face(p:Pet,look:Float,down:Float,open:Float,sleep:Float,wink:Float,
                            joy:Float,worry:Float,tongue:Float,chew:Float) {
        part(b.head,236f,48f)
        val lid=(.40f-.36f*open+.17f*joy+.13f*worry).coerceIn(0f,.6f)
        val dx=look*21-5
        eye(428f,144f,dx,down,lid,sleep)
        eye(328f,188f,dx+4,down+3,lid+.055f,max(wink,sleep))
        part(b.muzzle,358f+look*5,118f)
        joint(-13f,449f,245f) {
            translate(449+look*4,246f)
            val smile=1-worry*1.75f
            val w=58f-34*open-29*chew
            path.rewind();path.moveTo(-w,0f)
            path.quadTo(-w*.32f,26*smile,w,-2f)
            path.quadTo(0f,47*smile+joy*18+open*30,-w,0f)
            drawPath(path,brush(ink,5f));drawPath(path,brush(ink))
            if(tongue>.01f) {
                save();translate(2f,11f);scale(.7f+.3f*tongue,tongue)
                drawRoundRect(-21f,1f,22f,46f,20f,20f,brush(0xffff6275))
                drawLine(0f,3f,0f,21f,brush(0xffdd365c,4f));restore()
            }
        }
        if(p.hat!=0)hat(p.hat)
    }

    fun draw(c:Canvas,p:Pet,mood:Mood,t:Float,move:Move,q:Float,gaze:Float,turn:Float,age:Float,
             variant:Int=0,inspect:Float=0f,previous:Mood=mood,blend:Float=1f) = with(c) {
        skin=filters.getOrNull(p.skin)
        fun mix(m:Mood)=(if(previous==m)1-blend else 0f)+(if(mood==m)blend else 0f)
        val action=if(move==Move.IDLE)0f else GeckoPose.pulse(q,0f,.18f,.69f,1f)
        val calm=1-action
        val rest=calm*mix(Mood.NAP)+if(move==Move.SLEEP)action else 0f
        val sad=calm*(mix(Mood.RAIN)+mix(Mood.STORM))
        val free=calm*(1-rest)*(1-sad)
        val tickle=if(move==Move.TAIL)action else 0f
        val pet=if(move==Move.HEART)action else 0f
        val hands=if(move==Move.SCRATCH)action else 0f
        val win=if(move==Move.WIN||move==Move.SPIN)action else 0f
        val food=if(move==Move.EAT)action else 0f
        val bite=if(move==Move.EAT)GeckoPose.pulse(q,.06f,.24f,.39f,.53f) else 0f
        val chew=if(move==Move.EAT)GeckoPose.pulse(q,.42f,.48f,.76f,.95f)*(.5f-.5f*cos(43*q)) else 0f
        val joy=pet+tickle+win+chew
        val tilt=sin(turn*.0174533f)
        val faceTurn=gaze*.7f+tilt*.5f
        val wave=free*GeckoPose.pulse(t%23.7f,5.4f,5.91f,6.8f,7.42f)+win+if(variant==1)pet else 0f
        val glance=free*GeckoPose.pulse(t%17.8f,2.9f,3.32f,4.3f,4.95f)
        val flick=free*GeckoPose.pulse(t%14.2f,8f,8.32f,8.39f,9.4f)
        val lookDown=max(inspect,glance)
        val open=maxOf(free*mix(Mood.CURIOUS),lookDown,food*.69f,mix(Mood.STORM)*calm)
        val wink=max(free*GeckoPose.pulse(t%19.2f,10.1f,10.24f,10.45f,10.66f),if(variant==0)pet else hands*.92f)
        val blink=maxOf(GeckoPose.blink(t,1f)*calm,rest,tickle,chew,if(variant==2)pet else 0f)
        val jiggle=tickle*sin(q*19)
        val liftFoot=wave*.75f+win*.15f+if(variant==1)0f else pet*.52f
        val breath=sin(2.31f*t+.39f*sin(t*.63f))
        val bob=4*breath+15*rest+10*bite+6*chew+8*jiggle+10*sad+4*pet
        val head=6*lookDown+10*bite+11*rest+5*sad+7*jiggle-6*wink-4*wave+2*sin(t*1.94f)
        val poke=free*GeckoPose.pulse(t%27.3f,12.2f,12.51f,13.26f,13.83f)
        save()
        translate(420f,753f)
        scale(.96f+.04f*age,.86f+.14f*age)
        translate(-420f,-753f)
        tail(t,flick+tickle*(.62f+.43f*sin(20*q))+win*.65f+hands*.3f,rest+sad)
        joint(24*liftFoot,343f,623f) {part(b.toes,172f,574f)}
        part(b.heel,372f,574f)
        translate(0f,bob)
        joint(2.9f*tilt+2.2f*lookDown-3*wave+3*jiggle+.91f*breath,389f,638f) {
            joint(-6+6*rest+6*wave+4*sin(t*2.82f),416f,369f) {part(b.ribbon,382f,294f,false)}
            part(b.body,240f,240f)
            joint(6*open-9*joy,402f,390f) {part(b.hip,370f,330f)}
            joint(-21f+21*wave-7*rest+5*breath+18*pet+8*hands,329f,393f) {
                part(b.arm,200f,306f)
                joint(-18+wave*(18+21*sin(t*11))+10*jiggle,245f,358f) {part(b.palm,148f,254f)}
            }
            val headScale=1.015f+.12f*(1-age)
            joint(head,370f,333f) {
                translate(370+30*tilt,333f);scale(headScale,headScale);translate(-370f,-333f)
                face(p,faceTurn+.52f*glance,7+15*lookDown+13*bite+8*sad,open,blink,wink,joy,sad,
                    max(bite,max(poke,if(variant==1)pet else 0f)),chew)
            }
            part(b.bib,284f,318f,false)
        }
        restore()
    }
}

internal object Portraits {
    suspend fun frame(bitmap:Bitmap,p:Pet,mood:Mood,t:Float,move:Move=Move.IDLE,u:Float=0f,
                      look:Float=0f,turn:Float=0f,growth:Float=Growth.at(p.xp).shape):Bitmap=
        Stage.frame(bitmap,p,mood,t,move,u,look,turn,growth)
}
