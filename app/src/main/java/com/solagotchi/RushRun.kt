package com.solagotchi

import androidx.compose.runtime.*
import androidx.lifecycle.ViewModel
import kotlin.math.*
import kotlin.random.Random

internal const val ArcadePage = 6
internal const val RushPage = 7
internal const val RushBest = "cove_rush_meters"
internal const val RushGoal = 10
internal const val RushHorizon = 56f

internal enum class RushInput { LEFT, RIGHT, JUMP, SLIDE }
internal enum class JettyItem { COOLER, CRATE, GATE, COIN, MAGNET, SHIELD, PALM, PARASOL, POST }
internal class Buoy(val z:Float, val lane:Int, val kind:JettyItem) {
    var spent = false
    var taken = false
    var stamp = -1f
}

/** Distance drives layout and contacts. Positions stay in metres until the draw pass. */
internal class RushRun(seed:Int) {
    private val rng=Random(seed)
    val items=ArrayList<Buoy>(64)
    private var block=0
    private var lastLane=0
    private var nextZ=26f
    private var meters=0.0
    private var clock=0.0
    val distance get()=meters.toFloat()
    val time get()=clock.toFloat()
    val speed get()=min(20.0,10.5+clock*.24)
    var lane=0
        private set
    // The lane target is discrete. Displacement and lean retain velocity when
    // an opposite swipe arrives before the previous turn has settled.
    private val lateral=TerraceSpring()
    private val roll=TerraceSpring()
    private val follow=TerraceSpring()
    val x get()=lateral.value
    val bank get()=roll.value
    val cameraX get()=follow.value
    private var launch=-2f
    private var dive=-2f
    private var cutFrom=0f
    private var unfold=0f
    private var landed=-3f
    val stepPhase get()=(clock*8.2 + meters*.34).toFloat()
    val jump:Float get() {
        val phase=((time-launch)/.87f).coerceIn(0f,1f)
        val arc=4f*phase*(1f-phase)
        return if(dive>launch) cutFrom*(1f-GeckoPose.ease(0f,.16f,time-dive)) else arc
    }
    val duck:Float get()=if(launch>dive) unfold*(1f-GeckoPose.ease(0f,.14f,time-launch))
        else GeckoPose.pulse(time-dive,0f,.185f,.58f,.84f)
    val landing get()=GeckoPose.pulse(time-landed,-.054f,.035f,.061f,.205f)
    private var crossed=-1f
    var chain=0
        private set
    var surge=-10f
        private set
    var lives=3
        private set
    var coins=0
        private set
    var shield=false
        private set
    private var magnetUntil=0f
    val magnet get()=max(0f,magnetUntil-time)
    var impact=-10f
        private set
    var pickup=-10f
        private set
    var shieldHit=-10f
        private set
    val done get()=lives<=0

    init {
        for(i in 0..4) items.add(Buoy(6f+i*3.3f,0,JettyItem.COIN))
        populate()
    }

    // Each block starts with obstacles, then a trail marking the route to the next opening.
    // Even at top speed, successive rows are at least 0.94 s apart.
    private fun populate() {
        while(nextZ<distance+RushHorizon+24f) {
            val pattern=when(block) {
                0->0
                1->1
                2->2
                3->3
                else->rng.nextInt(if(block<8) 5 else 7)
            }
            val safe=when(pattern) {
                0->if(block==0)1 else if(lastLane==0)rng.nextInt(2)*2-1 else 0
                3->if(lastLane==0)-1 else 0
                else->lastLane
            }
            for(l in -1..1) {
                val what=when(pattern) {
                    0->if(l==lastLane)JettyItem.CRATE else null
                    1,5->JettyItem.COOLER
                    2,6->JettyItem.GATE
                    3->if(l!=safe)JettyItem.CRATE else null
                    else->if(l==safe)null else if(l<safe) JettyItem.COOLER else JettyItem.GATE
                }
                if(what!=null) items.add(Buoy(nextZ,l,what))
            }
            val gap=if(block<4) 23f else 19f+rng.nextInt(4)
            for(i in 1..4) {
                val prop=when {
                    i==2 && block%7==0 -> JettyItem.MAGNET
                    i==2 && block%7==3 -> JettyItem.SHIELD
                    else -> JettyItem.COIN
                }
                items.add(Buoy(nextZ+i*gap*.19f,safe,prop))
            }
            lastLane=safe
            block++
            nextZ+=gap
        }
    }

    fun handle(input:RushInput) {
        if(done) return
        when(input) {
            RushInput.LEFT,RushInput.RIGHT -> {
                val to=(lane+if(input==RushInput.RIGHT)1 else -1).coerceIn(-1,1)
                lane=to
            }
            RushInput.JUMP -> if(time-launch>=.87f || dive>launch && time-dive>=.16f) {
                unfold=duck
                launch=time
                landed=time+.87f
            }
            RushInput.SLIDE -> if(time-dive>=.84f || launch>dive) {
                cutFrom=jump
                dive=time
                if(cutFrom>0f) landed=time+.16f
            }
        }
    }

    fun advance(dt:Double) {
        if(done || dt<=0.0 || !dt.isFinite()) return
        val until=clock+dt
        while(!done && clock<until) {
            val step=min(until-clock,1.0/100)
            meters+=speed*step
            clock=min(until,clock+step)
            val dtStep=step.toFloat()
            lateral.update(lane.toFloat(),24f,dtStep)
            roll.update((lateral.speed*.132f).coerceIn(-1f,1f),23f,dtStep,.83f)
            follow.update(x,15f,dtStep)
            while(items.isNotEmpty() && items[0].z<distance-12f) items.removeAt(0)
            populate()
            var row=-1f
            var hit=false
            for(i in items.indices) {
                val item=items[i]
                if(item.spent) continue
                val dz=item.z-distance
                if(dz>2.8f) break
                val pull=magnet>0f && item.kind==JettyItem.COIN
                if(!pull && dz>0f) continue
                item.spent=true
                if(item.kind==JettyItem.CRATE || item.kind==JettyItem.COOLER || item.kind==JettyItem.GATE) row=item.z
                if(!pull && (x+.5f).let { floor(it).toInt() }!=item.lane) continue
                when(item.kind) {
                    JettyItem.COIN,JettyItem.MAGNET,JettyItem.SHIELD -> {
                        item.taken=true
                        item.stamp=time
                        pickup=time
                        when(item.kind) {
                            JettyItem.MAGNET -> magnetUntil=time+6f
                            JettyItem.SHIELD -> shield=true
                            else -> coins++
                        }
                    }
                    else -> {
                        val safe=when(item.kind) {
                            JettyItem.COOLER -> jump>.32f
                            JettyItem.GATE -> duck>.36f
                            else -> false
                        }
                        if(!safe) hit=true
                        if(!safe && time-impact>1.25f && time-shieldHit>.55f) {
                            if(shield) { shield=false; shieldHit=time }
                            else { lives--; impact=time }
                        }
                    }
                }
            }
            // Decide only after all three lanes in the row have been tested.
            if(row>crossed) {
                crossed=row
                chain=if(hit) 0 else chain+1
                if(chain>0 && chain%5==0) {
                    surge=time
                    magnetUntil=max(magnetUntil,time+6f)
                }
            }
        }
    }
}

/** Only the renderer reads revision. HUD recomposes on score or hearts, never on every frame. */
internal class RushSession:ViewModel() {
    var state by mutableStateOf(RoundState.Ready)
        private set
    var run by mutableStateOf(RushRun(0))
        private set
    var open=false
        private set
    private var revision by mutableIntStateOf(0)
    val frameId get()=revision
    val frame get():RushRun { revision;return run }
    var lives by mutableIntStateOf(3)
        private set
    var coins by mutableIntStateOf(0)
        private set
    var distance by mutableIntStateOf(0)
        private set
    var bonus by mutableIntStateOf(0)
        private set
    var shield by mutableStateOf(false)
        private set
    var streak by mutableIntStateOf(0)
        private set
    var xp by mutableIntStateOf(0)
        private set
    var best by mutableIntStateOf(0)
        private set
    var record by mutableStateOf(false)
        private set

    fun enter(previous:Int) {
        open=true
        best=previous
        reset()
        state=RoundState.Ready
    }
    private fun reset() {
        run=RushRun(Random.nextInt())
        coins=0; lives=3; distance=0; xp=0; record=false; bonus=0; shield=false; streak=0
    }
    fun start() {
        if(!open || state==RoundState.Playing) return
        if(state==RoundState.Result) reset()
        state=RoundState.Playing
    }
    fun input(direction:RushInput) {
        if(state==RoundState.Playing) { run.handle(direction); revision++ }
    }
    fun pause() { if(state==RoundState.Playing) state=RoundState.Paused }
    fun leave() { open=false; state=RoundState.Ready }
    fun step(seconds:Double):Boolean {
        if(state!=RoundState.Playing) return false
        run.advance(seconds)
        coins=run.coins; lives=run.lives; distance=run.distance.toInt()
        bonus=ceil(run.magnet).toInt(); shield=run.shield; streak=run.chain
        revision++
        if(!run.done) return false
        state=RoundState.Result
        record=distance>best
        best=max(distance,best)
        return true
    }
    fun result(before:Pet):Pet {
        if(state!=RoundState.Result || coins<RushGoal) return before
        return before.earn("play").also { xp=it.xp-before.xp }
    }
}
