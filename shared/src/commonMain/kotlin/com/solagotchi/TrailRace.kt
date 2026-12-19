package com.solagotchi

import kotlin.math.*

internal data class RaceView(val ring:Spot,val next:Spot?,val rival:Spot,val progress:Float,
    val remaining:Int,val rivalYaw:Float,val run:Float,val hop:Float)

/** Two laps around each landmark. Both runners must touch every checkpoint.
 * The rival actually travels the course and slows at corners, no wall-clock deadline. */
internal class TrailRace(val isle:Int,flip:Boolean,private val relaxed:Boolean=false) {
    private val course=when(isle){
        0->listOf(Isles.at(0,1.81f,.34f),Isles.at(0,.26f,-.27f),Isles.at(0,-1.88f,.4f),Isles.at(0,-.3f,1.37f))
        1->listOf(Isles.at(1,1.53f,.42f),Isles.at(1,.11f,.05f),Isles.at(1,-1.63f,.55f),Isles.at(1,.04f,1.51f))
        else->listOf(Isles.at(2,1.74f,.4f),Isles.at(2,.24f,-.45f),Isles.at(2,-1.59f,.26f),Isles.at(2,-.23f,1.34f))
    }.let{ if(flip)it.reversed() else it }
    val start=Isles.at(isle,-.32f,.51f)
    var rival=Isles.at(isle,.31f,.51f);private set
    var passed=0;private set
    var theirs=0;private set
    var elapsed=-2.1f;private set
    private var pause=0f
    private var yaw=0f
    private var stride=0f
    val total=course.size*2
    val finished get()=passed==total || theirs==total
    val won get()=passed==total
    val goal get()=course[passed%course.size]
    val countdown get()=ceil(-elapsed).toInt().coerceAtLeast(0)
    val time get()=max(1,(elapsed*100).roundToInt())
    fun tick(dt:Float,pip:Spot){
        if(finished)return
        elapsed+=dt
        if(elapsed<0f)return
        if(pip.distance(goal)<.365f)passed++
        if(won)return
        if(pause>0f){pause-=dt;return}
        val target=course[theirs%course.size]
        val distance=target.distance(rival)
        val speed=when(isle){0->1.19f;1->1.32f;else->1.44f}*(if(relaxed).68f else 1f)
        val step=min(distance,dt*speed)
        yaw+=(((target.x-rival.x)*49f).coerceIn(-42f,42f)-yaw)*(1-exp(-dt*10))
        if(distance>.0001f)rival=rival.mix(target,step/distance)
        stride+=step*6f
        if(distance<=step){theirs++;pause=.147f}
    }
    fun view()=RaceView(goal,if(passed+1<total)course[(passed+1)%course.size] else null,
        rival,theirs.toFloat()/total,countdown,yaw,if(elapsed>0f && pause<=0f)1f else 0f,abs(sin(stride))*.119f)
}
