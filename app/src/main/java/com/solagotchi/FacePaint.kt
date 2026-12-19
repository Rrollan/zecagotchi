package com.solagotchi

import android.graphics.*
import android.opengl.GLES30.*
import android.opengl.GLUtils
import kotlin.math.*

/** One reusable face decal per GL context. All coordinates are in angular space on the skull. */
internal class FacePaint {
    private val image=Bitmap.createBitmap(512,384,Bitmap.Config.ARGB_8888)
    private val canvas=Canvas(image)
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap=Paint.Cap.ROUND }
    private val path=Path()
    private val ink=0x15132b
    private val key=IntArray(11) { -1 }
    init {
        canvas.translate(256f,192f)
        val id=IntArray(1)
        glActiveTexture(GL_TEXTURE0)
        glGenTextures(1,id,0)
        glBindTexture(GL_TEXTURE_2D,id[0])
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MAG_FILTER,GL_LINEAR)
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,GL_LINEAR_MIPMAP_LINEAR)
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_S,GL_CLAMP_TO_EDGE)
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_T,GL_CLAMP_TO_EDGE)
        GLUtils.texImage2D(GL_TEXTURE_2D,0,image,0)
    }
    private fun color(c:Int,w:Float=0f):Paint{
        paint.color=c or Color.BLACK
        paint.style=if(w>0f)Paint.Style.STROKE else Paint.Style.FILL
        paint.strokeWidth=w
        return paint
    }
    private fun oval(x:Float,y:Float,a:Float,b:Float,c:Int){
        canvas.drawOval(x-a,y-b,x+a,y+b,color(c))
    }
    private fun curve(x:Float,y:Float)=path.apply { rewind();moveTo(x,y) }
    fun draw(skin:Int,gaze:Float,up:Float,blink:Float,wink:Float,joy:Float,doubt:Float,surprise:Float,smile:Float,sad:Float,bite:Float) {
        // Ignore sub-pixel gaze drift in idle poses.
        var changed=false
        fun update(i:Int,value:Int){ if(key[i]!=value){key[i]=value;changed=true} }
        update(0,skin);update(1,(gaze*34).roundToInt());update(2,(up*36).roundToInt())
        update(3,(blink*90).roundToInt());update(4,(wink*90).roundToInt());update(5,(joy*90).roundToInt())
        update(6,(doubt*100).roundToInt());update(7,(surprise*48).roundToInt());update(8,(smile*70).roundToInt())
        update(9,(sad*60).roundToInt());update(10,(bite*60).roundToInt())
        if(!changed)return
        image.eraseColor(skin or Color.BLACK)
        for(i in -1..1 step 2){
            val side=i.toFloat()
            oval(side*21,-128f,10f,14f,if(skin==0xaff323)0x70ce29 else 0xffbf49)
            oval(side*235,-42f,13f,16f,if(skin==0xaff323)0x64ce29 else 0xffbf49)
            canvas.save()
            canvas.translate(102f*side,-34f)
            val shut=max(blink,max(joy,if(i>0)wink else 0f))
            val low=doubt*(if(i<0).8f else .08f)
            val w=90+4*surprise;val h=89+4*surprise
            if(shut<.992f){
                canvas.save()
                path.rewind();path.addOval(-w,-h,w,h,Path.Direction.CW)
                canvas.clipPath(path)
                val top=-h-14+(h+24)*shut+110*low*(1-shut)
                val bot=h-(h-10)*shut
                val slope=side*low*25
                canvas.save()
                curve(-w,top+slope).apply {
                    quadTo(0f,top-18*shut,w,top-slope);lineTo(w,bot)
                    quadTo(0f,bot-18*shut,-w,bot); close()
                }
                canvas.clipPath(path)
                canvas.drawColor(Color.WHITE)
                canvas.save()
                canvas.translate(-side*(23+11*surprise)+key[1],6f+key[2])
                val k=1-.42f*surprise
                canvas.scale(k,k)
                canvas.drawRoundRect(-43f,-60f,43f,61f,43f,43f,color(ink))
                oval(-25f,-29f,17f,17f,0xffffff)
                canvas.restore();canvas.restore()
                if(low>.2f)canvas.drawLine(-90f,top+slope,90f,top-slope,color(ink,6f))
                canvas.restore()
            }
            if(shut>.7f){
                curve(-53f,10f).quadTo(0f,9-83*max(joy,wink)+27*sad,53f,10f)
                canvas.drawPath(path,color(ink,15*GeckoPose.ease(.7f,.96f,shut)))
            }
            canvas.translate(0f,-108-10*surprise+17*shut-side*24*doubt+sad*16)
            canvas.rotate(-7*side+15*doubt+side*31*sad)
            curve(-48f,3f).apply{
                cubicTo(-32f,-23f,26f,-25f,46f,0f)
                quadTo(54f,17f,38f,14f);quadTo(1f,0f,-39f,16f);quadTo(-55f,17f,-48f,3f)
            }
            canvas.drawPath(path,color(0x155337))
            canvas.restore()
        }
        curve(-256f,90f).apply{
            cubicTo(-216f,83f,-186f,80f,-128f,59f)
            cubicTo(-56f,32f,-31f,23f,0f,23f)
            cubicTo(36f,23f,54f,34f,128f,59f)
            cubicTo(186f,80f,216f,83f,256f,90f)
            lineTo(256f,192f);lineTo(-256f,192f);close()
        }
        canvas.drawPath(path,color(0xfff4b8))
        for(i in -1..1 step 2){
            oval(i*174f,48f,36f,17f,0xff9236)
            for(j in -1..1)oval(i*174f+j*14f,if(j==0)42f else 49f,4f,4f,0xfff8ba)
            oval(i*14f,39f,4f,6f,0x856323)
        }
        canvas.save()
        canvas.translate(0f,76+surprise*6+sad*13)
        val u=78-54*surprise-17*doubt-34*sad-11*bite
        val hi=16-49*surprise-9*smile-29*sad-29*bite
        val lo=24+73*max(joy,smile)+15*surprise-29*sad+31*bite
        val a=-9+10*doubt+21*sad
        val b=-9-14*doubt+21*sad
        curve(-u,a).apply{
            cubicTo(-u*.59f,hi,u*.53f,hi,u,b);cubicTo(u*.7f,lo,-u*.8f,lo,-u,a)
        }
        canvas.drawPath(path,color(ink));canvas.drawPath(path,color(ink,6f))
        canvas.clipPath(path)
        if(smile>.14f||joy>.2f){oval(8f,74f,60f,45f,0xff5268);oval(-34f,7f,12f,18f,0xffffff)}
        canvas.restore()
        GLUtils.texSubImage2D(GL_TEXTURE_2D,0,0,0,image)
        glGenerateMipmap(GL_TEXTURE_2D)
    }
}
