package com.solagotchi

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs

class CatchChainTest {
    @Test fun onlyThreeCleanCatchesBuyASingleSave() {
        val chain = CatchChain()
        repeat(2) { assertTrue(chain.land(.05f)) }
        assertFalse(chain.land(CatchWidth + .001f))
        assertEquals(0, chain.charge)
        assertEquals(0, chain.streak)
        repeat(4) { assertTrue(chain.land(CatchWidth)) }
        assertTrue(chain.armed)
        assertFalse(chain.land(MagnetWidth + .01f))
        assertTrue(chain.armed)
        assertTrue(chain.land(MagnetWidth))
        assertFalse(chain.land(MagnetWidth))
        assertEquals(1,chain.saves)
        assertEquals(4,chain.best)
    }

    @Test fun magnetPreservesDropValuesAndPausesWithTheRound() {
        val session = StarSession()
        session.enter(3,null)
        session.start(null)
        val run = session.run
        run.resize(1080,1710)
        for(i in 0..3) {
            val drop = run.targets[i]
            val x = if(i!=3) drop.end else drop.end + if(drop.end>.5f) -.19f else .19f
            session.steer(x,true)
            var tick=0
            while (drop.caughtAt<0 && tick++<320) session.step(1.0/60,0f)
            assertTrue(drop.caughtAt>0)
            if(i==2) {
                assertEquals(3,session.charge)
                session.pause()
                val clock = run.elapsed
                session.step(12.0,0f)
                assertEquals(clock,run.elapsed,0f)
                session.resume()
                assertEquals(3,session.charge)
            }
            if(i!=3) assertTrue(abs(drop.y-run.crown)<.03f)
        }
        assertTrue(run.lastCatch!!.pulled)
        assertEquals(4,session.combo)
        assertEquals(run.targets.take(4).sumOf { it.points },session.score)
        assertEquals(0,session.charge)
        session.step(20.0,0f)
        session.start(null)
        assertEquals(0,session.charge)
        assertEquals(0,session.combo)
        assertEquals(0,session.run.chain.saves)
    }
}
