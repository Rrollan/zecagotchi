package com.solagotchi

import org.junit.Assert.*
import org.junit.Test

class WildGameTest {
    private fun IslandWalk.advance(t:Float){repeat((t*60).toInt()){tick(1/60f)}}
    @Test fun allThreeVoyagesPlayableAndIndependent(){
        val wins=mutableListOf<Int>()
        val g=IslandWalk(0,2,reward={i,_->wins+=i}).offshore()
        for(i in 0..2){
            g.reenter(i)
            g.viewport(if(i==0).61f else 1.83f)
            repeat(10){g.guide();g.advance(1.9f)}
            assertEquals("At $i with "+g.currentGoal+" near "+g.pip,TrailStep.DONE,g.stage)
        }
        assertEquals(listOf(0,1,2),wins)
        assertEquals(3,g.frame().built)
        assertEquals(0,g.completed)
        g.reenter(1);g.raceFriend()
        assertNotNull(g.race)
        g.leaveRace();g.cross(0);g.advance(4f)
        assertEquals(0,g.at)
        g.replay();g.advance(1.7f)
        assertEquals(TrailStep.FIND,g.stage)
        assertFalse(g.hud(0,0).button=="Hatch")
    }
    @Test fun calibratedTapsInWideAndTallViews(){
        for(aspect in listOf(.48f,.79f,1.85f)){
            val g=IslandWalk(0,2).offshore()
            g.viewport(aspect)
            val f=g.frame()
            val p=Isles.prop(0)
            g.tap(.5f+(p.x-f.camera.x)/f.width,.5f+(p.z-f.camera.z)*Isles.sinPitch/(aspect*f.width),aspect)
            g.advance(1.7f)
            assertEquals(TrailStep.FIND,g.stage)
        }
    }
    private fun solve(g:IslandWalk){
        if(g.at==1)g.jump() // Replay a sequence that began during the initial wait.
        var last=-1
        val sequence=mutableListOf<Int>()
        for(k in 0..3000){
            val a=g.wild ?: return
            val w=a.frame()
            if(w.won)return
            when(g.at){
                0->if(w.phase in .615f.. .638f && w.jumped==0f)g.jump()
                1->{
                    if(w.lit>=0 && w.lit!=last && a.detail.startsWith("Watch"))sequence+=w.lit
                    last=w.lit
                    if(a.detail.startsWith("Repeat")){
                        sequence.forEach{g.chooseFlower(it)}
                        sequence.clear();last=-1
                    }
                }
                2->g.drag(w.lane-1f,0f)
            }
            g.tick(.016f)
        }
        fail("Timed out at "+g.at)
    }
    @Test fun threeGamesAndOneHatchPerFriend(){
        for(i in 0..2){
            val g=IslandWalk(i,2).offshore()
            var calls=0;g.bond={calls++;0}
            g.playTogether()
            g.advance(3.5f)
            assertEquals(0,calls)
            solve(g)
            assertTrue(g.wild!!.egg)
            repeat(2){g.jump();g.advance(.24f)}
            assertEquals(0,calls)
            g.jump();g.advance(1f)
            assertEquals(1,calls)
            assertTrue(g.completed and (1 shl i)!=0)
            g.playTogether();solve(g)
            assertFalse(g.wild!!.egg)
            g.advance(1.2f)
            assertFalse(g.busy)
            assertEquals(2,calls)
        }
    }
    @Test fun unhatchedEggCanBeResumed(){
        val g=IslandWalk(1,2).offshore()
        g.playTogether()
        solve(g)
        assertEquals(2,g.waiting)
        g.endOuting()
        val restored=IslandWalk(1,2).offshore()
        restored.restoreEggs(g.waiting)
        restored.playTogether()
        assertTrue(restored.wild!!.egg)
        repeat(3){restored.jump()}
        restored.advance(1f)
        assertEquals(0,restored.waiting)
        assertNotNull(restored.frame().hatchling)
        restored.restoreEggs(2)
        assertEquals(0,restored.waiting)
    }
    @Test fun missAndCancelGrantNoBond(){
        for(i in 0..2){
            val g=IslandWalk(i,2).offshore()
            g.playTogether();g.advance(3.7f)
            g.chooseFlower(2)
            g.endOuting();g.advance(1.4f)
            assertEquals(0,g.completed)
            assertNull(g.frame().wild)
        }
    }
}
