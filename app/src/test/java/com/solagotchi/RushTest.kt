package com.solagotchi

import org.junit.Test
import org.junit.Assert.*
import kotlin.math.*

class RushTest {
    @Test fun unsteeredRunEndsAndRestartsWithoutReplacingStarRecord() {
        val s=RushSession()
        s.enter(0)
        s.start()
        s.step(1.0)
        s.pause()
        s.step(12.0)
        assertEquals(10,s.distance)
        s.start()
        assertTrue(s.step(20.0))
        assertFalse(s.step(20.0))
        assertEquals(0,s.lives)
        assertTrue(s.record)
        val p=Pet(high=20)
        assertSame(p,s.result(p))
        val high=s.best
        s.start()
        assertEquals(3,s.lives)
        assertEquals(high,s.best)
        assertEquals(0,s.coins)
    }

    private fun play(s:RushSession, hz:Int, seconds:Int) {
        val run=s.run
        var last=-1f
        repeat(hz*seconds) {
            val row=run.items.firstOrNull { !it.spent && it.kind.ordinal<=2 }
            if(row!=null && row.z!=last && row.z-run.distance<run.speed*.44) {
                last=row.z
                val obstacles=run.items.filter { it.z==row.z }
                val opening=(-1..1).filter { l-> obstacles.none { it.lane==l } }
                if(opening.isEmpty()) run.handle(if(row.kind==JettyItem.COOLER) RushInput.JUMP else RushInput.SLIDE)
                else {
                    val route=run.items.first { it.z>row.z }.lane
                    assertTrue(route in opening)
                    while(run.lane!=route) run.handle(if(run.lane<route) RushInput.RIGHT else RushInput.LEFT)
                }
            }
            s.step(1.0/hz)
            assertTrue(run.items.size<64)
        }
    }

    @Test fun everyRowIsPassableAtSpeedAndRewardsOnlyOnceAcrossBothGames() {
        for(hz in listOf(30,60,120)) repeat(8) {
            val s=RushSession()
            s.enter(0)
            s.start()
            play(s,hz,78)
            assertEquals(3,s.lives)
            assertTrue(s.coins>100)
            assertTrue(s.run.chain>5)
            assertTrue(s.run.surge>0f)
            assertEquals(-10f,s.run.shieldHit,.001f)
            assertTrue(s.shield)
            assertTrue(s.step(120.0))
            val p=s.result(Pet(high=16))
            assertEquals(25,p.xp)
            assertEquals(16,p.high)
            assertSame(p,s.result(p))
            assertSame(p,p.earn("play"))
        }
    }
    @Test fun slideCancelsJumpAndSwipesCannotLeavePier() {
        val run=RushRun(123)
        repeat(9){run.handle(RushInput.LEFT)}
        run.advance(.30)
        assertEquals(-1f,run.x,.01f)
        run.handle(RushInput.JUMP)
        run.advance(.33)
        assertTrue(run.jump>.9f)
        val before = run.jump
        run.handle(RushInput.SLIDE)
        assertEquals(before,run.jump,0f)
        run.advance(.08)
        assertTrue(run.jump in 0.01f..before)
        run.advance(.12)
        assertEquals(0f,run.jump,0f)
        assertEquals(1f,run.duck,0f)
        run.advance(.8)
        assertTrue(run.coins==0)
    }

    @Test fun magnetCollectsAcrossTracksAndShieldBreaksBeforeAHeart() {
        val r=RushRun(644)
        r.advance(1.5)
        r.handle(RushInput.RIGHT)
        while(r.distance<36f) r.advance(.01)
        assertTrue(r.magnet>5f)
        val bag=r.coins
        r.handle(RushInput.LEFT)
        while(r.distance<44f) r.advance(.01)
        assertTrue(r.coins>bag)
        while(r.distance<104f) r.advance(.01)
        assertTrue(r.shield)
        val before=r.lives
        when (r.items.first { it.z==118f }.lane) {
            -1 -> r.handle(RushInput.LEFT)
            1 -> r.handle(RushInput.RIGHT)
        }
        while(r.distance<119f) r.advance(.01)
        assertFalse(r.shield)
        assertEquals(before,r.lives)
    }
}
