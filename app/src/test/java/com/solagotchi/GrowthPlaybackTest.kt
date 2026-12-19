package com.solagotchi

import org.junit.Assert.*
import org.junit.Test

class GrowthPlaybackTest {
    @Test fun playbackVisitsEveryAgeOnceAndStopsAtGuardian() {
        for (fps in listOf(24,30,60,90,120)) {
            val states=mutableListOf<Growth>()
            val film=GrowthPlayback(Growth.SCOUT,true)
            repeat(fps*10) {
                if(states.lastOrNull()!=film.stage) states.add(film.stage)
                val last=film.shape
                film.advance(1f/fps)
                assertTrue(film.shape in last..1f)
                assertTrue(film.shape-last<.075f)
            }
            assertEquals(Growth.entries,states)
            assertEquals(1f,film.shape,0f)
            assertFalse(film.playing)
            film.toggle()
            assertTrue(film.playing)
            assertEquals(0f,film.shape,0f)
        }
    }
    @Test fun pauseAndManualSelectionPreserveContinuity() {
        val f=GrowthPlayback(Growth.SCOUT,true)
        repeat(95) { f.advance(1/60f) }
        f.toggle()
        val frame=f.shape
        val clock=f.time
        f.advance(1f)
        assertEquals(frame,f.shape,0f)
        assertEquals(clock,f.time,0f)
        f.toggle()
        f.advance(.03f)
        assertTrue(f.shape>frame)
        f.select(Growth.GUARDIAN)
        repeat(23){f.advance(1/60f)}
        val intermediate=f.shape
        f.select(Growth.HATCHLING)
        assertEquals(intermediate,f.shape,0f)
        repeat(80){f.advance(1/60f)}
        assertEquals(Growth.HATCHLING,f.stage)
        assertEquals(0f,f.shape,0f)
        assertFalse(f.playing)
    }
    @Test fun reducedMotionNeverAutoplays() {
        val f=GrowthPlayback(Growth.SCOUT,false)
        for(age in Growth.entries){
            f.select(age)
            f.toggle()
            f.advance(1f)
            assertEquals(age,f.stage)
            assertEquals(0f,f.time,0f)
            assertEquals(-1f,f.phase,0f)
        }
    }
    @Test fun earlyExitSnapsToAwardedAge() {
        val scene=SceneMotion()
        scene.showGrowth(Growth.SEEKER,Growth.SCOUT,.31f)
        assertTrue(scene.growth in .43f.. .73f)
        scene.endGrowth()
        assertEquals(Growth.SCOUT.shape,scene.growth,0f)
        assertEquals(-1f,scene.bloom,0f)
        assertEquals(0f,scene.hop,0f)
    }
}
