package com.solagotchi

import kotlin.math.*
import kotlin.random.Random

internal const val TidePage = 64
internal enum class TideMode { ARRIVE, READY, PLAY, REST, WON, EGG, FRIEND }

/** Coordinates are fractions of the visible stage. The renderer and collisions share these values. */
internal data class TidePose(
    val kind:Int, val time:Float, val mode:TideMode=TideMode.ARRIVE, val zoom:Float=0f,
    val x:Float=.5f, val y:Float=.47f, val tilt:Float=0f, val speed:Float=0f, val target:Float=.5f,
    val travel:Float=0f, val light:Int=-1, val impulse:Float=0f, val mood:Int=0, val cracks:Int=0,
    val streak:Int=0, val hazards:Boolean=false, val portrait:Boolean=false, val reduced:Boolean=false, val route:Float=0f, val unlocked:Int=0, val walk:WalkFrame?=null
) {
    val sparkleX get()=if(mode==TideMode.ARRIVE || mode==TideMode.FRIEND) .5f else x
    val sparkleY get()=if(mode==TideMode.ARRIVE || mode==TideMode.FRIEND) .38f else y-.07f
    val hazard get()=if(target>.5f) target-.34f else target+.34f
}
internal enum class TideEvent { TAP, NOTE, GOOD, MISS, WON, HATCH, PET }

/** Time moves only while the host is resumed. No touch carries over a pause or a new run. */
internal class TideRun(val kind:Int, private val seed:Int, val gentle:Boolean,
    pending:Boolean=false, val event:(TideEvent,Int)->Unit={_,_->}) {
    var mode=if(pending) TideMode.EGG else TideMode.ARRIVE
        private set
    private var beforeRest=TideMode.PLAY
    val goal=if(kind==0)6 else if(kind==1)3 else 5
    var score=0; private set
    var missed=0; private set
    var streak=0; private set
    var best=0; private set
    var time=0f; private set

    var travel=0f; private set
    var cracks=0; private set
    var path=islandPattern(seed,0); private set
    var noteIndex=0; private set
    var flash=-1; private set
    var watching=false; private set
    var age=10f; private set
    var mood=0; private set
    var desired=.5f; private set
    var x=.5f; private set
    var y=.47f; private set
    private var down=false
    private val random=Random(seed)
    private var velocity=0f
    private var camera=0f
    private var transition=0f
    private var nextTone=0f
    private var toneIndex=0
    private var flashEnds=0f
    private var heading=0f
    private var yaw=0f
    private var gap=0f
    private var dragging=false
    private var counter=0
    var target=.5f; private set
    private val hazard get()=kind==0 && !gentle && score>=2
    private fun pop(value:Int) { mood=value;age=0f }
    fun pet(dir:Float) {
        if(mode!=TideMode.ARRIVE && mode!=TideMode.FRIEND)return
        yaw=dir.coerceIn(-1f,1f)*.8f
        if(age>.26f){pop(2);event(TideEvent.PET,kind)}
    }
    fun turn(dir:Float) {yaw=dir.coerceIn(-1f,1f);dragging=true}
    fun start(){
        if(mode !in listOf(TideMode.ARRIVE,TideMode.FRIEND))return
        score=0;missed=0;streak=0;best=0;counter=0
        desired=.5f;velocity=0f;x=if(kind==2).24f else .5f;y=if(kind==0).668f else .46f
        yaw=0f;heading=0f;gap=0f;down=false;dragging=false
        mode=TideMode.READY;age=10f;flash=-1;mood=0;pick()
        if(kind==1) {mode=TideMode.PLAY;hear(true)}
    }
    fun pause(){
        release()
        if(mode==TideMode.PLAY || mode==TideMode.READY){beforeRest=mode;mode=TideMode.REST}
    }
    fun resume(){
        if(mode!=TideMode.REST)return
        mode=beforeRest
        if(kind==1)hear(false) else if(mode==TideMode.PLAY)mode=TideMode.READY
    }
    fun release(){down=false;dragging=false;yaw=0f}
    fun finger(u:Float,v:Float,press:Boolean){
        if(mode==TideMode.READY)mode=TideMode.PLAY
        if(mode!=TideMode.PLAY)return
        when(kind){
            0 -> desired=u.coerceIn(.104f,.896f)
            1 -> if(press && v in .51f.. .83f)key((u*4f).toInt().coerceIn(0,3))
            2 -> {down=true;if(gentle)desired=v.coerceIn(.24f,.71f)}
        }
    }
    fun assist(right:Boolean) {
        if(mode==TideMode.READY)mode=TideMode.PLAY
        if(mode==TideMode.PLAY){
            if(kind==0)desired=(desired+if(right).13f else -.13f).coerceIn(.1f,.9f)
            if(kind==2) {desired=(y+if(right).09f else -.09f).coerceIn(.24f,.71f);y=desired;velocity=0f}
        }
    }
    fun tapEgg() {
        if(mode!=TideMode.EGG || age<.10f)return
        cracks++;pop(1)
        if(cracks==3){mode=TideMode.FRIEND;pop(2);event(TideEvent.HATCH,3)}
        else event(TideEvent.TAP,cracks)
    }
    fun finish(egg:Boolean){
        if(mode==TideMode.WON){mode=if(egg)TideMode.EGG else TideMode.FRIEND;pop(if(egg)1 else 2)}
    }
    private fun pick() {
        var n=target
        repeat(10) {
            if(abs(n-target)<(if(kind==0).28f else .14f))
                n=if(kind==0) .15f+random.nextInt(5)*.175f else .30f+random.nextInt(5)*.083f
        }
        target=if(counter++==0) (if(kind==0).325f else .383f) else n
        travel=0f
    }
    private fun hear(new:Boolean){
        if(new)path=islandPattern(seed,score)
        watching=true;noteIndex=0;toneIndex=0;nextTone=time+if(new).93f else .64f
        flash=-1;desired=.5f
    }
    fun repeatTune(){if(kind==1 && mode==TideMode.PLAY && !watching)hear(false)}
    fun key(n:Int){
        if(kind!=1 || mode!=TideMode.PLAY || watching || n !in 0..3)return
        flash=n;flashEnds=time+.31f;desired=.125f+n*.25f
        if(n!=path[noteIndex]){judge(false);hear(false);return}
        pop(1);event(TideEvent.NOTE,n);noteIndex++
        if(noteIndex==path.size){judge(true);if(mode!=TideMode.WON)hear(true)}
    }
    private fun judge(ok:Boolean) {
        if(ok){
            score++;streak++;best=max(best,streak);pop(1)
            if(score==goal){mode=TideMode.WON;transition=0f;event(TideEvent.WON,score);return}
            event(TideEvent.GOOD,score)
        } else {
            streak=0;missed++;pop(-1);event(TideEvent.MISS,missed)
        }
        if(kind!=1){pick();gap=.47f}
    }
    fun tick(seconds:Float) {
        if(mode==TideMode.REST)return
        val dt=seconds.coerceIn(0f,.08f)
        time+=dt;age+=dt
        heading+=((if(dragging)yaw else 0f)-heading)*(1f-exp(-12f*dt))
        val live=mode==TideMode.PLAY || mode==TideMode.READY
        val aim=if(live)1f else 0f
        camera=if(gentle)aim else camera+(aim-camera)*(1f-exp(-6f*dt))
        if(mode==TideMode.WON) { transition+=dt;return }
        if(!live)return
        if(flashEnds<=time)flash=-1
        if(kind==1 && watching && time>=nextTone){
            if(toneIndex==path.size){watching=false;desired=.5f}
            else {
                flash=path[toneIndex++];flashEnds=time+.40f
                nextTone=time+if(gentle).89f else .64f
                desired=.125f+flash*.25f;event(TideEvent.NOTE,flash)
            }
        }
        if(mode!=TideMode.PLAY)return
        val h=dt/6
        repeat(6) {
            if(kind!=2){
                val k=if(kind==0)21f else 12f
                velocity+=((desired-x)*k*k-1.76f*k*velocity)*h
                x=(x+velocity*h).coerceIn(.09f,.91f)
            } else {
                if(gentle)y+=(desired-y)*min(1f,20f*h)
                else {
                    velocity+=((if(down)-.88f else .77f)-velocity*2.48f)*h
                    y+=velocity*h
                    if(y !in .235f.. .714f){y=y.coerceIn(.235f,.714f);velocity=0f}
                }
            }
        }
        if(kind==1)return
        if(gap>0){gap-=dt;return}
        val duration=(if(kind==0)2.33f-score*.16f else 2.8f-score*.16f)+min(missed,4)*.19f
        val aligned=abs((if(kind==0)x else y)-target) <
            (if(kind==0).118f else .092f)+min(missed,4)*.008f
        if(gentle)travel=if(aligned)travel+dt*2.8f else .50f
        else travel+=dt/duration
        if(travel>=1f)judge(aligned)
    }
    val wonReady get()=mode==TideMode.WON && transition>=.68f
    fun pose():TidePose {
        val z=camera*camera*(3-2*camera)
        return TidePose(kind,time,mode,z,.5f+(x-.5f)*z,.46f+(y-.46f)*z,
            heading,velocity*z,target,if(gap>0)-1f else travel,flash,
            if(gentle)0f else (1f-age/1.05f).coerceIn(0f,1f),mood,cracks,streak,hazard,reduced=gentle)
    }
}
