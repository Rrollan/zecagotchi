package com.solagotchi

import org.junit.Assert.*
import org.junit.Test

class IslandLifeTest {
    private fun IslandWalk.advance(t:Float) = repeat((t*60).toInt()){tick(1f/60)}
    private fun IslandWalk.touch(p:Spot,h:Float=0f,hold:Boolean=false){
        val f=frame()
        val x=.5f+(p.x-f.camera.x)/f.width
        val y=.5f+((p.z-f.camera.z)*Isles.sinPitch-h*Isles.cosPitch)/(f.width*1.82f)
        if(hold)assertTrue(petAt(x,y,1.82f)) else tap(x,y,1.82f)
    }
    @Test fun allPropsStartAndCanFinishWithoutCompletingTheMainQuest(){
        for(i in 0..2)for(gentle in listOf(true,false)){
            val g=IslandWalk(i,2,gentle)
            var wins=0
            g.bond={assertEquals(i,it);wins++;5}
            g.touch(IslandLife.toy(i),IslandLife.toyHeight[i])
            assertNotNull("Missing outing $i",g.outing)
            repeat(3){j->
                val target=if(i==1)IslandLife.chimes[listOf(1,0,2)[j]] else g.outing!!.goal!!
                g.touch(target,if(i==1).34f else .06f)
                repeat(360){if(g.outing?.points==j)g.tick(1f/60)}
                assertEquals("Point $i $j at "+g.pip,j+1,g.outing?.points)
                if(i!=1)g.advance(.81f)
            }
            g.advance(3f)
            assertEquals(1,wins);assertNull(g.outing)
            assertEquals(TrailStep.START,g.stage)
            assertEquals(1 shl i,g.completed)
        }
    }
    @Test fun echoAnswersInTheOrderPlayed(){
        val g=IslandWalk(1,2)
        val melody=mutableListOf<Int>()
        g.sound={s,n->if(s==TrailSound.PICK)melody.add(n)}
        g.playTogether()
        for(i in listOf(2,0,1)){
            g.touch(IslandLife.chimes[i],.3f)
            g.advance(1.7f)
        }
        g.advance(3f)
        assertEquals(listOf(2,0,1,2,0,1),melody)
    }
    @Test fun skippingAnActivityPreservesTheTrailAndUnlocksNothing(){
        val g=IslandWalk(0,0)
        g.guide();g.advance(1.7f)
        g.guide();g.advance(1.7f)
        assertEquals(1,g.count)
        g.playTogether();g.advance(4f)
        assertTrue(g.outing!!.missed)
        g.endOuting()
        assertEquals(1,g.count)
        assertEquals(TrailStep.FIND,g.stage)
        assertEquals(0,g.completed)
        g.cross(1);g.advance(3f);assertEquals(0,g.at)
    }
    @Test fun waterAndPettingAreLocalAndDoNotPullPipAway(){
        val g=IslandWalk(0,2)
        val p=g.pip
        g.touch(Isles.at(0,.5f,3.5f))
        assertNotNull(g.frame().life.splash)
        g.advance(.5f)
        g.touch(g.frame().npc,.4f,true)
        assertTrue(g.frame().life.pet>0)
        assertEquals(p,g.pip)
        g.cross(1);g.advance(4f)
        assertNull(g.frame().life.splash);assertFalse(g.frame().life.following)
    }
}
