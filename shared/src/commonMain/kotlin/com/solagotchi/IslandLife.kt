package com.solagotchi

import kotlin.math.*

/** Short diversions share the existing shoreline, camera and input. All spatial
 * decisions live here so a renderer never advances the game or awards items. */
internal object IslandLife {
    val toys=listOf(Isles.at(0,1.04f,-1.04f),Isles.at(1,1.68f,-.79f),Isles.at(2,1.43f,-1f))
    val toyHeight=listOf(1.58f,1.04f,1.73f)
    val names=listOf("Beach ball","Crystal duet","Puff’s garden")
    val hints=listOf("Tap the ball by the umbrella","Tap the pink mushrooms","Tap the tree to shake it")
    val chimes=listOf(Isles.at(1,-1.55f,.51f),Isles.at(1,.1f,1.25f),Isles.at(1,1.52f,.60f))
    val throws=listOf(Isles.at(0,-1.20f,.59f),Isles.at(0,.46f,1.29f),Isles.at(0,-.43f,.02f))
    val seeds=listOf(Isles.at(2,.89f,.36f),Isles.at(2,-.22f,1.19f),Isles.at(2,-1.42f,.52f))
    val flowers=listOf(Isles.at(2,1.88f,.29f),Isles.at(2,1.36f,.02f),Isles.at(2,1.00f,.48f))
    val lookout=listOf(Isles.at(0,.58f,1.28f),Isles.at(1,-.91f,1.02f),Isles.at(2,.16f,1.18f))
    fun toy(i:Int)=toys[i]
    fun water(i:Int,p:Spot):Boolean {
        val dz=p.z-Isles.route.shore(i)
        if(dz !in 2.68f..4.81f || abs(p.x-Isles.route.center(i))>3.3f)return false
        return i==0 || Isles.onDeck(i-1,p)<0f && abs(p.x-Isles.bridge(i-1,.60f).x)>1.0f
    }
}

internal data class LifeFrame(
    val activity:OutingFrame?, val completed:Int, val pet:Float, val hop:Float, val buddyPace:Float,
    val splash:Spot?, val splashAge:Float, val following:Boolean
)
internal data class OutingFrame(val goal:Spot?,val piece:Spot?,val height:Float,val progress:Float,
    val lit:Int,val played:Int,val tally:Int,val returning:Boolean,val intro:Float,val glow:Float)

internal class IslandOuting(val i:Int,private val gentle:Boolean,private val variant:Int) {
    private var clock=0f
    private var last=-9f
    private var start=0f
    private var turn=0
    private var echo=-1
    private var active=-1
    private var lit=0
    private var order=IntArray(3)
    private var returning=false
    private var passes=0
    private var previous:Spot?=null
    var points=0;private set
    var missed=false;private set
    val done get()=if(i==1)echo==3 && elapsed>.44f else points==3 && returning && elapsed>.72f
    private val elapsed get()=(clock-start).coerceAtLeast(0f)
    private val duration get()=if(returning).77f else (if(i==0)2.32f else 2.73f)*(if(gentle)1.55f else 1f)
    private val u get()=(elapsed/duration).coerceIn(0f,1f)
    val goal:Spot? get()=when {
        i==1 || points==3 || returning->null
        i==0->IslandLife.throws[(turn+variant)%3]
        else->IslandLife.seeds[(turn+variant)%3]
    }
    val buddy get()=when(i){
        0->Isles.friend(0)
        1->if(echo in 0..2)IslandLife.chimes[active].plus(.18f,-.54f) else Isles.at(1,.72f,-.04f)
        else->(goal ?: previous ?: Isles.friend(2)).let { p->
            p.plus(if(p.x>Isles.route.center(2))-.82f else .82f,-.27f)
        }
    }
    val title get()=if(i==1 && echo>=0)"Lumi plays it back" else IslandLife.names[i]+"  "+points+"/3"
    val tip get()=when{
        i==1 && echo>=0->"Listen to your tune"
        i==1->"Play all three colors in any order"
        returning->if(i==0)"Mango’s turn!" else "A new flower!"
        missed->"Try the next gold ring"
        i==0->"Reach the ring before the ball"
        else->"Catch the seeds under the tree"
    }
    fun assistTarget():Spot? {
        if(i!=1)return goal
        val next=IslandLife.chimes.indices.firstOrNull { lit and (1 shl it)==0 }
        return next?.let { IslandLife.chimes[it] }
    }
    init {start=.50f}
    fun tick(dt:Float,pip:Spot,hit:(Spot,Int)->Unit){
        if(done)return
        clock+=dt
        if(i==1){
            if(echo>=0){
                if(echo in 0..2 && elapsed>=.48f){
                    active=order[echo++];last=clock;start=clock
                    hit(IslandLife.chimes[active],active)
                }
                return
            }
            for((k,p) in IslandLife.chimes.withIndex()){
                if(lit and (1 shl k)==0 && pip.distance(p)<.38f && clock-last>.25f){
                    active=k;lit=lit or (1 shl k)
                    order[points++]=k;last=clock
                    hit(p,k)
                    if(points==3){echo=0;start=clock+.19f}
                    break
                }
            }
            return
        }
        if(returning){
            if(elapsed>=duration){returning=false;start=clock;turn++}
            return
        }
        val p=goal ?: return
        if(u>.87f && pip.distance(p)<.53f) {
            previous=p;returning=true;missed=false
            last=clock;start=clock;points++
            hit(p,points-1)
        }else if(elapsed>duration+.41f){
            start=clock;missed=true;passes++
            if(passes%2==0)turn++
        }
    }
    fun frame():OutingFrame {
        val p=goal
        val progress=u
        val home=Isles.friend(i)
        val piece=when{
            i==1->null
            returning && i==0->previous?.mix(home,progress)
            returning->previous?.mix(IslandLife.flowers[points-1],progress)
            p==null->null
            i==0->home.mix(p,progress)
            else->p.plus(sin(progress*6.283f)*.40f*(1-progress),-.39f*(1-progress))
        }
        val height=when{
            i==1->0f
            returning && i==2->.23f+sin(progress*3.14159f)*.94f
            returning->.44f+progress*.42f+progress*(1-progress)*4.7f
            i==0->.93f-.66f*progress+progress*(1-progress)*4.55f
            else->.32f+2.21f*(1-progress)
        }
        return OutingFrame(p,piece,height,progress,lit,active,points,returning,(clock*1.9f).coerceAtMost(1f),
            (1f-(clock-last)*2.35f).coerceIn(0f,1f))
    }
}
