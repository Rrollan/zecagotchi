package com.solagotchi

import kotlin.math.*

/** Stateless frame for rendering, positions in world space. */
internal data class WildFrame(val kind:Int,val phase:Float,val lit:Int,val lane:Int,val decoy:Int,
    val jumped:Float,val won:Boolean,val cracks:Int,val buddy:Spot,val miss:Boolean,val score:Int)
internal class WildGame(val i:Int,private val variant:Int,private val gentle:Boolean,private val known:Boolean){
    companion object {
        val games=listOf("Tide hop","Moon memory","Snow slalom")
        val friends=listOf("Boba","Mochi","Tobi")
        fun pad(j:Int)=Isles.at(1,(j-1)*1.12f,1.04f)
        val colors=listOf(0xff446b,0xffb300,0x4287f8)
    }
    private var timer=0f
    private var round=0
    private var turn=0
    private var score=0
    private var showing=true
    private var choice=-1
    private var flash=0f
    private var miss=0f
    private var jumpTime=-1f
    private var wanted=1
    private var x=0f
    private var taps=0
    private var hit=false
    private var lastLit=-1
    private val sequences=arrayOf(intArrayOf(0,2,1),intArrayOf(1,0,2,0),intArrayOf(2,1,2,0,1))
    private fun note(n:Int)=(sequences[round][n]+variant)%3
    private val beat get()=if(gentle).95f else .66f
    private val duration get()=(if(i==0)2.04f-.115f*score else 1.96f-.135f*score)*(if(gentle)1.42f else 1f)
    private val u get()=(timer/duration).coerceIn(0f,1f)
    private val lane get()=(turn*2+variant+(turn/3)*2)%3
    private val decoy get()=(lane+1+turn%2)%3
    val height get()=if(jumpTime in 0f.. .66f)sin(jumpTime*4.76f).coerceAtLeast(0f) else 0f
    private val lit:Int get(){
        if(i!=1 || won)return -1
        if(!showing)return if(flash>0)choice else -1
        val v=(timer-.46f)/beat
        return if(v>=0 && v.toInt()<sequences[round].size && v%1f<.70f)note(v.toInt()) else -1
    }
    private val required get()=when(i){0->5;1->3;else->6}
    val won get()=score>=required
    fun resumeEgg(){score=required}
    val done get()=won && if(known)timer>.95f else taps==3 && timer>.62f
    val egg get()=won && !known && taps<3
    val player get()=Isles.at(i,if(won)0f else x,if(i==1).14f else .84f)
    val buddy get()=Isles.at(i,if(i==0)1.28f else if(i==1).92f else -1.66f,if(i==2).44f else -.01f)
    val title get()=when{
        egg->"Mystery egg  $taps/3"
        won->friends[i]+" celebrates!"
        i==1->games[1]+"  "+(round+1)+"/3"
        else->games[i]+"  $score/"+if(i==0)5 else 6
    }
    val detail get()=when{
        egg->"Tap three times to hatch"
        won->"You did it!"
        miss>0f->when(i){0->"Jump as the wave reaches Pip";1->"Try again. Watch the petals";else->"Avoid the snowballs!"}
        i==0->if(u in .51f.. .79f && !hit)"Jump now!" else "Jump over five waves"
        i==1->if(showing)"Watch the flowers light up" else "Repeat the order  $turn/"+sequences[round].size
        else->"Move left or right to catch stars"
    }
    val button get()=when{egg->"Hatch";won->"Yay!";i==1->"Replay";else->"Jump"}
    fun action(){
        if(won){if(egg){taps++;timer=0f};return}
        if(i==1){turn=0;showing=true;timer=0f;return}
        if(jumpTime<0f || jumpTime>.72f)jumpTime=0f
    }
    fun steer(input:Float){
        if(i==2 && !won)wanted=when{input<-.3f->0;input>.3f->2;else->1}
    }
    fun select(j:Int,signal:(TrailSound,Int)->Unit){
        if(won || i!=1 || showing || j !in 0..2)return
        choice=j;flash=.25f
        if(j==note(turn)){
            signal(TrailSound.PICK,j);turn++
            if(turn==sequences[round].size){
                score++;turn=0;timer=0f;showing=true
                if(!won)round++
            }
        }else{
            signal(TrailSound.GATE,0);turn=0;timer=-.48f;showing=true;miss=1.05f
        }
    }
    fun tick(dt:Float,signal:(TrailSound,Int)->Unit){
        timer+=dt;miss-=dt;flash-=dt
        if(jumpTime>=0)jumpTime+=dt
        if(won)return
        if(i==1){
            if(lit>=0 && lit!=lastLit)signal(TrailSound.OBJECT,lit)
            lastLit=lit
            if(showing && timer>.55f+beat*sequences[round].size){showing=false;timer=0f}
            return
        }
        if(i==2)x+=((wanted-1)*1.10f-x)*(1-exp(-dt*16f))
        if(!hit && u>=.80f){
            hit=true
            val success=if(i==0)height>.32f else abs(x-(lane-1)*1.10f)<.47f
            if(success){
                score++
                signal(TrailSound.PICK,score%4)
                if(won)timer=0f
            }else if(i==0 || abs(x-(decoy-1)*1.10f)<.42f && height<.36f){
                miss=.76f;signal(TrailSound.GATE,0)
                if(i==2)score=max(0,score-1)
            }
        }
        if(!won && u>=1f){turn++;timer=if(i==0)-.12f*(turn%3) else 0f;hit=false}
    }
    fun frame()=WildFrame(i,u,lit,lane,decoy,height,won,if(egg)taps else -1,buddy,miss>0f,score)
}
