package com.solagotchi

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs

class SceneMotionTest {
    @Test fun positionAndVelocityAgreeAtDifferentRenderCadences() {
        val reference = TerraceSpring(91f)
        reference.update(-58f, 10.5f, .5f)
        for (rate in listOf(24, 30, 60, 90, 120)) {
            val simulated = TerraceSpring(91f)
            repeat(rate / 2) { simulated.update(-58f, 10.5f, 1f / rate) }
            assertEquals(reference.value, simulated.value, .0001f)
            assertEquals(reference.speed, simulated.speed, .001f)
        }
        reference.update(140f, 1f, Float.NaN)
        assertTrue(reference.value.isFinite())
    }

    @Test fun fingerOverridesTiltAtTheCenterAndReleaseDampsTheTurn() {
        val scene = SceneMotion()
        scene.observe(0, Move.IDLE, Mood.BREEZE)
        repeat(90) { scene.step(1f / 60, -1f, 0f) }
        assertTrue(scene.look < -.74f)
        scene.touch(0f)
        repeat(20) { scene.step(1f / 60, -1f, 0f) }
        assertEquals(0f, scene.look, .001f)
        scene.drag(1f, .55f)
        repeat(16) { scene.step(1f / 60, -1f, 0f) }
        assertTrue(scene.look > .99f && scene.yaw in 180f..182f)
        assertTrue(abs(scene.sway) < .05f)
        scene.release()
        val released = scene.yaw
        repeat(10) { scene.step(1f / 60, 0f, 0f) }
        assertTrue(scene.yaw in 1f..released)
        assertTrue(abs(scene.look) < .5f)
        repeat(100) { scene.step(1f / 60, Float.NaN, 0f) }
        assertEquals(0f, scene.look, .001f)
        assertEquals(0f, scene.yaw, .001f)
        assertFalse(scene.pointer)
    }

    @Test fun closetRetainsTheAngleAndInterruptedHomeDoesNotReplayAnOldAction() {
        val scene = SceneMotion()
        scene.observe(4, Move.WIN, Mood.BREEZE)
        assertEquals(Move.IDLE, scene.action)
        scene.touch(0f)
        scene.drag(1f, 1f, keep = true)
        scene.release(keep = true)
        repeat(30) { scene.step(.04f, 0f, 0f) }
        assertEquals(365f, scene.yaw, .005f)
        scene.interrupt(keep = true)
        assertEquals(365f, scene.yaw, .005f)

        val home = SceneMotion()
        home.observe(4, Move.EAT, Mood.BREEZE)
        home.observe(5, Move.SPIN, Mood.BREEZE)
        home.step(.39f, 0f, .42f)
        assertTrue(home.shadowScale < 1f)
        assertTrue(home.growth in .01f.. .419f)
        home.observe(6, Move.HEART, Mood.RAIN)
        assertEquals(0f, home.phase, .001f)
        assertEquals(0f, home.blend, .001f)
        home.step(.39f, 0f, .42f)
        assertEquals(1f, home.blend, .001f)
        home.interrupt(false)
        home.observe(6, Move.HEART, Mood.RAIN)
        assertEquals(Move.IDLE, home.action)
        assertEquals(0f, home.yaw, .001f)
    }

    @Test fun jumpTouchesDownBeforeTheShadowSpreads() {
        for (move in listOf(Move.HEART, Move.SPIN, Move.WIN, Move.SCRATCH)) {
            assertEquals(0f, sceneLift(move, 0f), 0f)
            assertTrue(sceneLift(move, .46f) > 0f)
            assertEquals(0f, sceneLift(move, .84f), 0f)
            assertTrue(landing(move, .84f) > 0f)
            assertEquals(0f, landing(move, 1f), 0f)
        }
    }

    @Test fun commonPhoneAspectRatiosCoverTheWindowWithTheRugCentered() {
        val image = Size(887f, 1774f)
        for (view in listOf(Size(360f, 780f), Size(360f, 800f), Size(384f, 832f),
            Size(393f, 873f), Size(412f, 915f), Size(432f, 960f))) {
            val cut = TerraceCrop.cover(view, image)
            assertTrue(cut.left <= .001f && cut.top <= .001f)
            assertTrue(cut.width >= view.width - .01f && cut.height >= view.height - .01f)
            assertEquals(.5f, cut.width / cut.height, .0001f)
            assertEquals(view.width / 2, cut.left + cut.width * MatX, .01f)
            assertEquals(view.height * MatY, cut.top + cut.height * MatY, .01f)
            val room = view.height * .35f
            var prior = 0f
            for (age in Growth.entries) {
                val height = terraceSpan(view.width, room, age.shape, 0) * headroom(age.shape,0)
                assertTrue("$age at $view", height > prior && height <= room && height >= room * .82f)
                prior = height
                assertTrue(terraceSpan(view.width, room, age.shape, 3) < terraceSpan(view.width, room, age.shape, 0))
            }
        }
    }

    @Test fun verticalScrollNeverStartsATurn() {
        assertFalse(horizontalMotion(Offset(2f, -1f), 8f))
        assertFalse(horizontalMotion(Offset(15f, -42f), 8f))
        assertTrue(horizontalMotion(Offset(-15f, -3f), 8f))
        assertEquals(0f, lookAt(0f, 0f), 0f)
        assertEquals(0f, lookAt(180f, 360f), 0f)
        assertEquals(1f, lookAt(452f, 360f), 0f)
    }

    @Test fun chartChangesStanceWithoutTurningOrInterferingWithTheNextGesture() {
        val scene = SceneMotion()
        scene.inspect(.4)
        repeat(7) { scene.step(.016f, 0f, 0f) }
        assertTrue(scene.rise > .01f)
        scene.inspect(-2.0)
        repeat(12) { scene.step(.016f, 0f, 0f) }
        assertTrue(scene.rise in .005f.. .01f)
        assertEquals(0f, scene.look, .0001f)
        assertEquals(0f, scene.yaw, .0001f)
        scene.touch(.5f)
        scene.drag(.9f, .21f)
        repeat(6) { scene.step(.016f, 0f, 0f) }
        assertTrue(scene.yaw > 60f)
        scene.release()
        repeat(40) { scene.step(.016f, 0f, 0f) }
        assertFalse(scene.inspecting)
        assertEquals(0f, scene.rise, .0001f)
    }

    @Test fun aStaticAccessibleTurnPersistsUntilTheNextCommand() {
        val scene = SceneMotion()
        for (angle in listOf(65f, -65f, 0f)) {
            scene.turnOnce(angle)
            scene.still(0f, false)
            assertEquals(angle, scene.yaw, .0001f)
        }
        scene.turnOnce(65f)
        scene.interrupt(keep = false)
        scene.still(.42f, false)
        assertEquals(0f, scene.yaw, .0001f)
        scene.turnOnce(65f, keep = true)
        repeat(50) { scene.step(.016f, 0f, .42f) }
        assertEquals(65f, scene.yaw, .0001f)
    }

    @Test fun tallestJumpPreservesHeaderClearanceInEveryOutfit() {
        for (age in Growth.entries) for (hat in 0..4) for (room in listOf(210f, 275f, 348f)) {
            val span = terraceSpan(360f, room, age.shape, hat)
            val height = headroom(age.shape, hat)
            val allowance = availableJump(room, span, height)
            assertTrue(allowance > .44f)
            for (i in 0..100) {
                val hop = sceneLift(Move.SPIN, i * .01f)
                val rise = hop * allowance
                val projected = span * (height * (1f - hop * JumpDepth) + rise)
                assertTrue("$age cap $hat · $projected vs $room", projected < room)
            }
        }
    }

    @Test fun springRingAndSpeedMatchAcrossCadencesAndInvalidInputDoesNotPoisonThem() {
        val reference = TerraceSpring(-40f)
        reference.update(65f, 13f, .5f, .76f)
        assertTrue(reference.value > 65f)
        for (fps in listOf(24, 30, 60, 90, 120)) {
            val spring = TerraceSpring(-40f)
            repeat(fps / 2) { spring.update(65f, 13f, 1f / fps, .76f) }
            assertEquals(reference.value, spring.value, .0001f)
            assertEquals(reference.speed, spring.speed, .001f)
            val angle = spring.value
            val speed = spring.speed
            spring.update(0f, Float.NaN, .016f)
            spring.update(0f, 13f, .016f, Float.NaN)
            spring.update(0f, 13f, .016f, 0f)
            spring.update(Float.POSITIVE_INFINITY, 13f, .016f)
            assertEquals(angle, spring.value, 0f)
            assertEquals(speed, spring.speed, 0f)
        }
    }

    @Test fun fingerReleaseMakesOneSmallReturnAndCanBeInterruptedWithoutASnap() {
        val scene = SceneMotion()
        scene.touch(.9f)
        scene.drag(.9f, .25f)
        repeat(15) { scene.step(1f / 60, -.9f, 0f) }
        val peak = scene.yaw
        assertEquals(.9f, scene.look, .002f)
        scene.release()
        assertEquals(peak, scene.yaw, 0f)
        var low = 0f
        repeat(46) {
            scene.step(1f / 60, 0f, 0f)
            low = minOf(low, scene.yaw)
        }
        assertTrue(low in -4f..-1f)
        assertTrue(abs(scene.yaw) < .1f)

        scene.touch(1f)
        scene.drag(1f, .45f)
        scene.step(.022f, 0f, 0f)
        scene.release()
        scene.step(.016f, 0f, 0f)
        val midway = scene.yaw
        scene.touch(-1f)
        scene.drag(-1f, -.42f)
        assertEquals(midway, scene.yaw, 0f)
        repeat(7) { scene.step(.016f, 1f, 0f) }
        assertTrue(scene.yaw < -50f)
        assertTrue(scene.look in -1f..-.9f)
    }

    @Test fun steeringFollowsTravelEvenAgainstTiltAndRestsAtTheBoundaryAndAfterPause() {
        for (fps in listOf(30, 60, 90, 120)) {
            val scene = SceneMotion()
            val dt = 1f / fps
            scene.step(dt, -1f, 0f, .5f)
            assertEquals(0f, scene.lean, 0f)
            repeat(fps / 2) { scene.step(dt, -1f, 0f, .5f + .76f * (it + 1) / fps) }
            assertTrue(scene.lean in 5.7f..6.5f)
            assertTrue(scene.look in .58f.. .76f && scene.yaw > 13f)
            repeat(fps) { scene.step(dt, 1f, 0f, .88f) }
            assertEquals(0f, scene.lean, .001f)
            assertEquals(0f, scene.yaw, .001f)
            repeat(fps / 2) { scene.step(dt, 1f, 0f, .88f - (it + 1f) / fps) }
            assertTrue(scene.lean in -6.5f..-6f && scene.yaw < -13f && scene.look < -.6f)
            scene.interrupt(false)
            scene.step(dt, 1f, 0f, .86f)
            assertEquals(0f, scene.lean, 0f)
            assertEquals(0f, scene.yaw, 0f)
            scene.step(dt, 1f, 0f, .64f)
            assertTrue(scene.lean < 0f)
            scene.still(0f, false)
            assertEquals(0f, scene.lean, 0f)
            assertEquals(0f, scene.yaw, 0f)
        }
    }

    @Test fun shadowNeverExpandsBeforeContactOrStaysWideAfterInterrupt() {
        for (move in listOf(Move.WIN, Move.SPIN, Move.HEART)) {
            val scene = SceneMotion()
            scene.observe(0, Move.IDLE, Mood.BREEZE)
            scene.observe(1, move, Mood.BREEZE)
            val dt = actionDuration(move) / 200f
            var minimum = 1f
            repeat(162) {
                scene.step(dt, 0f, 0f)
                minimum = minOf(minimum, scene.shadowScale)
                assertTrue(scene.shadowScale in .70f..1f)
                assertEquals(0f, scene.impact, 0f)
            }
            assertTrue(minimum < .93f)
            repeat(8) { scene.step(dt, 0f, 0f) }
            assertEquals(0f, scene.hop, 0f)
            assertTrue(scene.shadowScale in 1.05f..1.12f)
            scene.interrupt(false)
            assertEquals(1f, scene.shadowScale, 0f)
        }
    }
}
