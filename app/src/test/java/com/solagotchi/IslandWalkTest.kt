package com.solagotchi

import org.junit.Assert.*
import org.junit.Test

class IslandWalkTest {
    private fun IslandWalk.advance(n:Int=110){repeat(n){tick(.019f)}}
    private fun IslandWalk.tapDeck(u:Float,aspect:Float){
        viewport(aspect,6.15f)
        val f=frame()
        val p=Passage.point(outer,u)
        val up=(f.camera.z-p.z)*Isles.sinPitch+Passage.height(u)*Isles.cosPitch
        tap(.5f+(p.x-f.camera.x)/f.width,.5f-up/(aspect*f.width),aspect)
    }
    private fun IslandWalk.walkAcross():IslandWalk {
        repeat(230){
            val before=frame()
            tick(.017f)
            val arrived=takeArrival()
            if(arrived!=null){
                assertNull(takeArrival())
                val after=arrived.frame()
                assertTrue(kotlin.math.abs((before.pip.z-before.camera.z)-(after.pip.z-after.camera.z))<.08f)
                assertEquals(before.camera.x,after.camera.x,.075f)
                assertEquals(before.width,after.width,.03f)
                arrived.advance(65)
                return arrived
            }
            if(crossing){
                assertTrue(hud(null,0).crossing)
                assertEquals(Passage.point(outer,frame().deck),pip)
            }
        }
        error("No landing from $at at $pip")
    }
    @Test fun beaconAndCoralShareOnePathInBothViews(){
        for(aspect in listOf(.62f,2.1f)){
            val home=IslandWalk(2,2)
            val sea=IslandWalk(0,2).offshore()
            home.connect(sea)
            home.attach(2,null,7)
            sea.restoreGardens(2)
            sea.restoreEggs(1)
            assertEquals("Hatch",home.hud(2,0).button)
            assertEquals("Cross",home.hud(null,0).button)
            assertEquals("Walk to Coral Keys",home.hud(null,0).title)
            home.tapDeck(.32f,aspect)
            assertSame(sea,home.walkAcross())
            assertEquals(0,sea.at)
            assertEquals(Isles.rest[0],sea.pip)
            assertEquals(1,sea.waiting)
            assertEquals(2,sea.completed)
            sea.tapDeck(.69f,aspect)
            assertSame(home,sea.walkAcross())
            assertEquals(2,home.at)
            assertTrue(home.finished(2))
            assertEquals(Isles.rest[2],home.pip)
        }
    }
    @Test fun continuousJoystickAndTurningBackOnTheBridge(){
        val home=IslandWalk(2,2)
        val sea=IslandWalk(0,2).offshore()
        home.connect(sea)
        repeat(70){home.drag(0f,-1f);home.tick(.016f)}
        assertTrue(home.crossing)
        home.drag(0f,1f);home.release()
        home.advance()
        assertFalse(home.crossing)
        assertNull(home.takeArrival())
        assertEquals(Isles.rest[2],home.pip)
        home.cross(3)
        assertSame(sea,home.walkAcross())
        sea.cross(-1)
        assertSame(home,sea.walkAcross())
    }
    @Test fun lockedBeaconAndMinigamesCannotBeBypassed(){
        val home=IslandWalk(0,1)
        val sea=IslandWalk(0,2).offshore()
        home.connect(sea)
        assertFalse(sea.frame().passage)
        sea.cross(-1);sea.advance(180)
        assertNull(sea.takeArrival())
        home.attach(2,null,7)
        home.reenter(2)
        home.playTogether()
        home.cross(3)
        home.advance(90)
        assertTrue(home.busy)
        assertFalse(home.crossing)
        home.endOuting()
        home.raceFriend()
        home.cross(3)
        assertNotNull(home.race)
    }
    @Test fun sixIslandsOnFootWithoutOpeningTheMap(){
        val home=IslandWalk(0,2)
        val sea=IslandWalk(0,2).offshore()
        home.connect(sea)
        var g=home
        for(i in listOf(1,2,3,4,5,4,3,2,1,0)){
            val local=if(g.outer)i-3 else i
            g.cross(local)
            if(local !in 0..2)g=g.walkAcross() else g.advance(220)
            assertEquals(i,if(g.outer)g.at+3 else g.at)
            assertTrue("at landing $i",g.pip.distance(Isles.rest[g.at])<.075f)
        }
    }
    @Test fun enterEachHabitatAndFinishItsTask(){
        val earned=mutableListOf<Int>()
        val g=IslandWalk(0,2,reward={i,_->earned+=i})
        for(i in 0..2){
            if(i!=0){g.cross(i);g.advance(210)}
            assertEquals("bridge",i,g.at)
            assertEquals(TrailStep.START,g.stage)
            repeat(7){g.guide();g.advance()}
            assertEquals("area $i at "+g.pip+" goal "+g.currentGoal,TrailStep.DONE,g.stage)
        }
        assertEquals(listOf(0,1,2),earned)
        g.cross(0);g.advance(390);assertEquals(0,g.at)
    }
    @Test fun noShortcutThroughLockedBridgeOrOcean(){
        val g=IslandWalk(0,0)
        g.cross(1);g.advance()
        for(i in 0..16){
            g.drag(kotlin.math.sin(i*1f),kotlin.math.cos(i*1f))
            repeat(90){g.tick(.026f);assertTrue(Isles.valid(g.pip,0))}
        }
        g.stop();val p=g.pip;g.advance();assertEquals(p,g.pip)
        assertEquals(0,g.at)
    }
    @Test fun pathsToAllLandmarksStayOnGround(){
        val nav=IslandPaths(2)
        var source=Isles.rest[0]
        for(i in 0..2)for(target in Isles.items(i)+listOf(Isles.prop(i),Isles.friend(i),Isles.rest[i])){
            assertTrue("offshore $target",Isles.valid(target,2))
            val steps=nav.path(source,target)
            assertTrue("no route $source -> $target",steps.isNotEmpty())
            for(q in steps){assertTrue(nav.clear(source,q));source=q}
            assertTrue(source.distance(target)<.1f)
        }
    }
    @Test fun sparksNeedHeightAndPausingCancelsTravel(){
        val g=IslandWalk(2,2)
        g.guide();g.advance();g.go(Isles.sparks[0]);g.advance()
        assertEquals(0,g.count)
        g.jump();g.advance(20);assertEquals(1,g.count)
        g.cross(1);g.advance(19);g.stop();val p=g.pip;g.advance();assertEquals(p,g.pip)
    }
    private fun IslandWalk.touch(p:Spot,up:Float,aspect:Float=1.82f) {
        val f=frame()
        tap(.5f+(p.x-f.camera.x)/f.width,
            .5f+((p.z-f.camera.z)*Isles.sinPitch-up*Isles.cosPitch)/(f.width*aspect),aspect)
    }
    @Test fun projectedTouchesPlayAllThreeTrails(){
        for(i in 0..2){
            var prizes=0
            val g=IslandWalk(i,2,reward={_,_->prizes++})
            g.touch(Isles.prop(i),if(i==1).42f else .08f)
            g.advance()
            assertEquals(TrailStep.FIND,g.stage)
            repeat(Isles.items(i).size){
                g.touch(g.currentGoal!!,if(i==2).76f else .23f)
                g.advance()
            }
            assertEquals(TrailStep.DELIVER,g.stage)
            g.touch(g.currentGoal!!,if(i==2).10f else .4f)
            g.advance()
            assertEquals(TrailStep.DONE,g.stage)
            assertEquals(1,prizes)
        }
    }
    @Test fun racesUseEveryGateInBothDirectionsAndCanBeLost(){
        for(i in 0..2){
            var wins=0
            val g=IslandWalk(i,2)
            g.attach(2,null,7)
            g.podium={where,cs->assertEquals(i,where);assertTrue(cs>250);wins++}
            repeat(2){
                g.raceFriend()
                val r=g.race!!
                repeat(8){j->
                    g.touch(r.goal,.07f)
                    repeat(240){
                        if(r.passed==j && !r.finished){
                            g.tick(.017f)
                            assertTrue("rival off shore $i",Isles.sand(i,r.rival))
                            assertTrue("Pip off shore $i",Isles.sand(i,g.pip))
                        }
                    }
                    assertEquals("gate $i $j",j+1,r.passed)
                }
                assertNull(g.race)
            }
            g.raceFriend()
            g.advance(1200)
            assertNull(g.race);assertEquals(2,wins);assertEquals(TrailStep.DONE,g.stage)
        }
    }
    @Test fun manualSteeringInterruptsAutopilotAndRaceExitKeepsProgress(){
        val g=IslandWalk(0,0)
        g.guide();g.tick(.06f)
        g.drag(.55f,.2f);g.tick(.08f)
        assertFalse(g.moving)
        g.stop();g.attach(1,null,1);g.raceFriend()
        assertNotNull(g.race)
        g.leaveRace();g.cross(1);g.advance(220)
        assertNull(g.race);assertEquals(1,g.at)
        g.cross(0);g.advance(220)
        assertEquals(TrailStep.DONE,g.stage)
    }
}
