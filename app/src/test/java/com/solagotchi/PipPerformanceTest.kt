package com.solagotchi

import kotlin.math.abs
import org.junit.Assert.*
import org.junit.Test

class PipPerformanceTest {
    private val neutral=LimePose(4.25f,Mood.BREEZE,Move.IDLE,0f,0f,0f,.42f)
    private fun at(s:LimePose)=Acting().apply { pose(s) }

    @Test fun zonesFollowGrowthAndTurn() {
        for(age in Growth.entries) for(w in listOf(300f,360f,412f)) {
            val room=w*.8f
            val span=terraceSpan(w,room,age.shape,0)*bodyScale(age.shape)
            fun hit(x:Float,h:Float,angle:Float=0f)=
                pipContact(w*.445f+span*x,room-h*span,w*.89f,room,age.shape,angle)
            // Pick points in each silhouette from the sole, in unscaled studio widths.
            // A single linear estimate puts the hatchling’s old pin at the snout.
            val badge=floatArrayOf(.216f,.306f,.373f,.419f)[age.ordinal]
            val nose=floatArrayOf(.412f,.512f,.576f,.618f)[age.ordinal]
            assertEquals(PipContact.BADGE,hit(-.022f,badge))
            assertEquals(PipContact.NOSE,hit(.06f,nose))
            assertEquals(PipContact.TAIL,hit(.27f,.31f))
            assertEquals(PipContact.BODY,hit(.27f,.31f,78f))
            assertEquals(PipContact.BODY,hit(-.08f,.77f))
        }
    }
    @Test fun tapReactionsAreDistinctAndFinishAtRest() {
        val rest=at(neutral)
        val poses=(0..4).map { i ->
            val s=neutral.copy(action=Move.HEART,phase=.45f,variant=i)
            val end=at(s.copy(phase=1f))
            assertEquals(rest.squat,end.squat,.001f)
            assertEquals(rest.left.y,end.left.y,.001f)
            val mid=at(s)
            listOf(mid.left.y,mid.right.y,mid.tilt,mid.grin,mid.shine)
        }
        assertEquals(5,poses.distinct().size)
    }
    @Test fun interruptBlendsFromLastPoseNotFromGreeting() {
        val rig=Performance()
        val wave=neutral.copy(action=Move.HEART,phase=.37f)
        val y=rig.at(wave).left.y
        val tail=neutral.copy(time=4.26f,action=Move.TAIL,phase=.01f)
        assertEquals(y,rig.at(tail).left.y,.001f)
        val after=tail.copy(time=4.48f,phase=.25f)
        assertEquals(at(after).left.y,rig.at(after).left.y,.001f)
    }
    @Test fun expressionLimitsAndNoClockSeam() {
        for(move in Move.entries) for(mood in Mood.entries) for(i in 0..120) {
            val a=at(neutral.copy(action=move,mood=mood,phase=i/120f,time=i*.05f))
            assertTrue(a.grin in 0f..1f && a.lidL in 0f..1f && a.lidR in 0f..1f)
            assertTrue(a.left.x.isFinite() && a.right.y.isFinite() && a.curl.isFinite())
        }
        val a=at(neutral.copy(time=37.999f))
        val b=at(neutral.copy(time=38f))
        assertTrue(abs(a.left.y-b.left.y)<.01f && abs(a.face-b.face)<.1f)
    }
    @Test fun chartAndSleepAffectDifferentChannels() {
        val up=at(neutral.copy(focus=1f,watch=1f))
        val down=at(neutral.copy(focus=1f,watch=-1f))
        assertTrue(up.grin>down.grin && down.chin>up.chin)
        // The portfolio chart is above the actor in the new home layout.
        assertTrue(up.gazeY > .10f && down.gazeY > .10f)
        val nap=at(neutral.copy(action=Move.SLEEP,phase=.5f))
        assertTrue(nap.asleep==1f && nap.lidL==1f && nap.lidR==1f)
    }
}
