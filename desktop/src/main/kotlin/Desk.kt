package com.solagotchi

import java.awt.*
import java.awt.geom.RoundRectangle2D
import java.awt.image.BufferedImage
import javax.imageio.ImageIO
import kotlin.math.*

internal const val ink=0x30234c
internal const val muted=0x71678a
internal const val purple=0x7344ed
internal const val lilac=0xefe9ff
internal const val white=0xffffff
internal const val gold=0xffd32e
internal const val cream=0xfffbf4
internal const val green=0x16815e
internal val friends=listOf("buddy_mango","buddy_lumi","buddy_puff","wild_0","wild_1","wild_2")
internal val names=listOf("Mango","Lumi","Puff","Boba","Mochi","Tobi")

/** Coordinates in a shared logical space. Only upload a new texture when the view changes. */
internal class Desk {
    private val canvas=Canvas()
    private val display=Font.createFont(Font.TRUETYPE_FONT,Stage.resources.assets.open("nunito950.ttf"))
    private val body=Font.createFont(Font.TRUETYPE_FONT,Stage.resources.assets.open("nunito750.ttf"))
    private val art=mutableMapOf<String,BufferedImage>()
    fun asset(key:String)=art.getOrPut(key){Stage.resources.assets.open("$key.png").use{ImageIO.read(it)}}
    lateinit var g:Graphics2D
    var iconFrame=0
    var mini=false
    var scale=1.0
    private var left=0.0
    private var top=0.0
    fun x(screen:Double)=((screen-left)/scale).toInt()
    fun y(screen:Double)=((screen-top)/scale).toInt()
    fun px(v:Int)=(left+scale*v).roundToInt()
    fun py(v:Int)=(top+scale*v).roundToInt()
    var revision=0
    private class Zone(val rect:Rectangle,val click:()->Unit)
    private val zones=mutableListOf<Zone>()
    var hot=-1
    var down=-1
    fun hit(x:Int,y:Int)=zones.indexOfLast{it.rect.contains(x,y)}
    fun release(){
        val z=zones.getOrNull(down)?.takeIf{down==hot}
        down=-1
        if(z!=null){revision++;z.click()}
    }
    fun invalidate(){revision++;zones.clear();down=-1;hot=-1}
    fun paint(w:Int,h:Int,active:Boolean,overlay:Boolean=false,block:()->Unit) {
        val width=if(mini)360 else 1180
        val height=if(mini)420 else 736
        scale=min(w.toDouble()/width,h.toDouble()/height);left=(w-scale*width)*.5;top=(h-scale*height)*.5
        val q=if(active)min(1.0,1.0/scale) else 1.0
        val bw=(w*q).roundToInt();val bh=(h*q).roundToInt()
        canvas.paint(0,w,h,"$w/$h/$revision/$down/$hot/$active/$overlay",bw,bh,overlay){
            g=it;g.scale(q,q);g.translate(left,top);g.scale(scale,scale)
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON)
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BILINEAR)
            zones.clear();block()
        }
    }
    fun box(x:Int,y:Int,w:Int,h:Int,c:Int,r:Int=18){
        g.color=Color(c);g.fillRoundRect(x,y,w,h,2*r,2*r)
    }
    fun card(x:Int,y:Int,w:Int,h:Int,c:Int=white,r:Int=26){
        box(x-2,y-2,w+4,h+7,0xebe4dc,r+2);box(x,y,w,h,c,r)
    }
    fun text(s:String,x:Int,y:Int,sz:Int=21,c:Int=ink,max:Int=1110,center:Boolean=false,soft:Boolean=false){
        val f=if(soft)body else display
        g.font=f.deriveFont(sz.toFloat())
        val width=g.fontMetrics.stringWidth(s)
        if(width>max)g.font=f.deriveFont(max.toFloat()/width*sz)
        g.color=Color(c);g.drawString(s,if(center)x-g.fontMetrics.stringWidth(s)/2 else x,y)
    }
    fun paragraph(s:String,x:Int,y:Int,w:Int,sz:Int=23,c:Int=ink):Int{
        g.font=body.deriveFont(sz.toFloat())
        var line="";var at=y
        for(word in s.split(" ")){
            val next=if(line.isEmpty())word else "$line $word"
            if(g.fontMetrics.stringWidth(next)>w && line.isNotEmpty()){
                text(line,x,at,sz,c,w,soft=true);at+=sz+9;line=word
            }else line=next
        }
        text(line,x,at,sz,c,w,soft=true)
        return at
    }
    fun pic(key:String,x:Int,y:Int,w:Int,h:Int=w,r:Int=0,tile:Int=-1,cols:Int=3,rows:Int=3,anchor:Double=.5){
        val img=asset(key)
        val tw=if(tile<0)img.width else img.width/cols
        val th=if(tile<0)img.height else img.height/rows
        val sx=if(tile<0)0 else tile%cols*tw
        val sy=if(tile<0)0 else tile/cols*th
        val factor=max(w.toDouble()/tw,h.toDouble()/th)
        val dw=(w/factor).roundToInt();val dh=(h/factor).roundToInt()
        val u=sx+(tw-dw)/2;val v=sy+((th-dh)*anchor).roundToInt()
        val clip=g.clip
        if(r>0)g.clip(RoundRectangle2D.Double(x.toDouble(),y.toDouble(),w.toDouble(),h.toDouble(),2.0*r,2.0*r))
        g.drawImage(img,x,y,x+w,y+h,u,v,u+dw,v+dh,null)
        if(r>0)g.clip=clip
    }
    fun zone(x:Int,y:Int,w:Int,h:Int,action:()->Unit):Int{
        val i=zones.size
        zones.add(Zone(Rectangle(x,y,w,h),action))
        return if(i==down && i==hot)4 else if(i==hot)-2 else 0
    }
    fun button(s:String,x:Int,y:Int,w:Int,c:Int=purple,h:Int=52,icon:String?=null,action:()->Unit){
        val o=zone(x,y,w,h+4,action)
        val fg=when(c){purple,ink,green->white;lilac->purple;else->ink}
        val base=when(c){purple->0x4c28bc;lilac->0xcfbdf8;white->0xe4ddd5;gold->0xe4a51a;else->Color(c).darker().rgb}
        box(x,y+4,w,h,base);box(x,y+o,w,h,c)
        val shift=if(icon==null)0 else h-5
        if(icon!=null)pic(icon,x+10,y+o+4,h-8,tile=if(o>0)6 else if(o<0)2 else if(icon=="cove_feed")iconFrame else 0,cols=4,rows=4)
        text(s,x+(w+shift)/2,y+o+h/2+7,if(h>46)21 else 18,fg,w-shift-19,true)
    }
    fun meter(x:Int,y:Int,w:Int,f:Float,c:Int=purple){
        box(x,y,w,14,0xede7ec,7)
        if(f>0f)box(x,y,(w*f.coerceAtMost(1f)).roundToInt().coerceAtLeast(14),14,c,7)
    }
    val edgeX get()=x(0.0)+30
    val edgeY get()=y(0.0)+26
    fun pill(x:Int,y:Int,w:Int,h:Int=56,c:Int=white){
        g.color=Color(21,23,69,42);g.fillRoundRect(x,y+4,w,h,h,h)
        box(x,y,w,h,c,h/2)
    }
    fun roundKey(x:Int,y:Int,symbol:String,f:()->Unit) {
        val offset=zone(x,y,56,56,f)
        val v=y+offset
        pill(x,v,56)
        g.color=Color(ink)
        g.stroke=BasicStroke(4.5f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND)
        when(symbol){
            "back"->{g.drawLine(x+16,v+28,x+39,v+28);g.drawPolyline(intArrayOf(x+27,x+16,x+27),intArrayOf(v+17,v+28,v+39),3)}
            "pause"->for(j in 0..1)box(x+18+j*13,v+16,7,24,ink,3)
            "resume"->g.fillPolygon(intArrayOf(x+20,x+40,x+20),intArrayOf(v+14,v+28,v+42),3)
            "close"->{g.drawLine(x+19,v+19,x+37,v+37);g.drawLine(x+19,v+37,x+37,v+19)}
            else->text(symbol,x+28,v+36,23,ink,42,true)
        }
    }
    fun hint(s:String,w:Int=334){
        val y=736-edgeY-47
        g.color=Color(32,23,68,211);g.fillRoundRect(590-w/2,y,w,47,47,47)
        text(s,590,y+31,19,white,w-32,true)
    }
    fun shadow(x:Int,y:Int,r:Int){
        val old=g.paint
        g.paint=RadialGradientPaint(x.toFloat(),y.toFloat(),r.toFloat(),floatArrayOf(0f,.65f,1f),arrayOf(Color(55,26,55,83),Color(55,26,55,39),Color(55,26,55,0)))
        val tr=g.transform
        g.translate(0.0,y*.88);g.scale(1.0,.12);g.fillOval(x-r,y-r,2*r,2*r)
        g.transform=tr;g.paint=old
    }
}
