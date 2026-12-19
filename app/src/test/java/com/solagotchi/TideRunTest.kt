package com.solagotchi

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class TideRunTest {
    @Test fun catchAcrossFrameRatesAndHatchOnlyOnce(){
        for(fps in listOf(20,30,60,120)){
            val events=mutableListOf<TideEvent>()
            val g=TideRun(0,fps,false){event,_->events.add(event)}
            g.start()
            repeat(8*fps){g.tick(1f/fps)}
            assertEquals(TideMode.READY,g.mode)
            assertEquals(0,g.missed)
            repeat(20*fps) {
                g.finger(g.target,.6f,true)
                g.tick(1f/fps)
            }
            assertEquals(6,g.score)
            assertEquals(0,g.missed)
            assertEquals(TideMode.WON,g.mode)
            g.finish(true)
            repeat(9){g.tick(.08f);g.tick(.08f);g.tapEgg()}
            assertEquals(1,events.count{it==TideEvent.WON})
            assertEquals(1,events.count{it==TideEvent.HATCH})
            assertEquals(TideMode.FRIEND,g.mode)
        }
    }
    @Test fun listenAndReplayDoNotGiveAwayPoints(){
        val g=TideRun(1,158,false)
        g.start()
        repeat(3){
            val phrase=g.path
            for(n in phrase)g.key(n)
            assertEquals(it,g.score)
            repeat(370){g.tick(.02f)}
            g.key((phrase[0]+1)%4)
            assertTrue(g.watching)
            assertEquals(phrase,g.path)
            repeat(370){g.tick(.02f)}
            g.repeatTune()
            repeat(370){g.tick(.02f)}
            for(n in phrase)g.key(n)
        }
        assertEquals(TideMode.WON,g.mode)
        assertEquals(3,g.score)
        assertEquals(3,g.missed)
    }
    @Test fun flightCanBeSteeredAndDoesNotDriftWhilePaused(){
        val g=TideRun(2,3,false)
        g.start()
        g.finger(.2f,.2f,true)
        repeat(12){g.tick(.02f)}
        assertTrue(g.y<.46f)
        g.pause()
        val still=g.pose()
        repeat(150){g.tick(.02f)}
        assertEquals(still,g.pose())
        g.resume()
        g.finger(.3f,.3f,true)
        repeat(1900){
            if(g.y>g.target)g.finger(.3f,.3f,true) else g.release()
            g.tick(.02f)
        }
        assertEquals(5,g.score)
        assertEquals(TideMode.WON,g.mode)
    }
    @Test fun slowerModeWaitsForAim(){
        for(i in listOf(0,2)) {
            val g=TideRun(i,19,true)
            g.start()
            g.finger(.85f,.685f,true)
            repeat(180){g.tick(.06f)}
            assertEquals(0,g.missed)
            assertEquals(0,g.score)
            repeat(390){
                g.finger(g.target,g.target,true)
                g.tick(.02f)
            }
            assertEquals(g.goal,g.score)
        }
    }
}
