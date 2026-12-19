package com.solagotchi

import org.junit.Assert.*
import org.junit.Test
class IslandLogTest {
    @Test fun unlockRewardsAndRest(){
        var state=IslandLog()
        assertFalse(state.unlocked(1))
        assertTrue(runCatching{ state.equip(1) }.isFailure)
        for(i in 0..2){
            assertEquals(i,state.next)
            assertTrue(state.unlocked(i))
            assertFalse(state.unlocked(i+1))
            val (win,xp)=state.win(i,2,"Tue")
            assertEquals(if(i==0)35 else 25,xp)
            assertEquals(i,win.pending)
            assertFalse(win.unlocked(i+1))
            state=win.hatch(i)
            assertTrue(runCatching{state.hatch(i)}.isFailure)
            assertEquals(i,state.companion)
            assertEquals(i+1,state.count)
        }
        assertEquals(6,state.total)
        assertEquals(-1,state.equip(-1).companion)
        assertEquals(0,state.equip(0).companion)
    }

    @Test fun replayKeepsBestAndPaysOnlyImprovement(){
        val original=IslandLog().win(0,2,"Wed").first.hatch(0)
        assertEquals(original to 0,original.win(0,1,"Wed"))
        assertEquals(5,original.win(0,3,"Wed").second)
        val (tomorrow,reward)=original.win(0,3,"Thu")
        assertEquals(15,reward)
        assertEquals(0,tomorrow.win(0,3,"Thu").second)
        assertEquals(3,tomorrow.stars[0])
        assertTrue(runCatching{original.win(2,1,"Wed")}.isFailure)
        assertTrue(runCatching{original.win(0,4,"Wed")}.isFailure)
    }

    @Test fun eachWaveVisitsEveryPoolAndAlwaysMoves(){
        repeat(25){seed->
            val wave=(0..89).map{shellAt(seed,it)}
            assertTrue(wave.zipWithNext().none{it.first==it.second})
            assertTrue(wave.chunked(9).all{it.distinct().size==9})
        }
    }

    @Test fun reefHasExactlySixPairsPerBoard(){
        repeat(128){seed->
            val deck=reefDeck(seed)
            assertEquals(deck,reefDeck(seed))
            assertEquals((0..5).associateWith{2},deck.groupingBy{it}.eachCount())
        }
    }

    @Test fun everyEchoCanBeSeenAndEveryBeamCanBeCaught(){
        for(r in 0..2){
            repeat(100){seed->
                val seq=islandPattern(seed,r)
                assertEquals(r+3,seq.size)
                assertTrue(seq.all{ it in 0..3 })
                assertTrue(seq.zipWithNext().none{ it.first==it.second })
            }
            assertTrue((0..250).any{lightHit(it/60f,r,0)})
            assertTrue((0..250).any{!lightHit(it/60f,r,5)})
        }
        assertEquals(listOf(3,2,2,1), (0..3).map(::islandStars))
    }
}
