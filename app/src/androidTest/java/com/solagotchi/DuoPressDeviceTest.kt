package com.solagotchi

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.dp
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class DuoPressDeviceTest {
    @get:Rule val ui = createComposeRule()

    @Test fun buttonKeepsItsHitAreaThroughReleaseAndReversal() { hold(false) }
    @Test fun cardKeepsItsHitAreaThroughReleaseAndReversal() { hold(true) }

    private fun hold(card: Boolean) {
        var clicks = 0
        ui.setContent {
            if (card) DuoCard(Modifier.size(160.dp, 60.dp), click = { clicks++ }) { Label("press") }
            else DuoButton("press") { clicks++ }
        }
        ui.mainClock.autoAdvance = false
        val target = ui.onNodeWithText("press")
        val atRest = target.getUnclippedBoundsInRoot()
        val face = ui.onNodeWithText("press", useUnmergedTree = true)
        val lip = if (card) 3.dp else 4.dp
        val top = face.getUnclippedBoundsInRoot().top
        repeat(2) { pass ->
            target.performTouchInput { down(center) }
            ui.mainClock.advanceTimeBy(160)
            assertEquals(atRest, target.getUnclippedBoundsInRoot())
            if (android.animation.ValueAnimator.areAnimatorsEnabled()) {
                val travel = face.getUnclippedBoundsInRoot().top - top
                assertTrue("Pressed face should move within its lip: $travel", travel > 0.dp && travel <= lip)
            }
            target.performTouchInput { up() }
            // Interrupt the first return and let the second spring travel past zero.
            repeat(if (pass == 0) 3 else 36) {
                ui.mainClock.advanceTimeByFrame()
                assertEquals(atRest, target.getUnclippedBoundsInRoot())
                val travel = face.getUnclippedBoundsInRoot().top - top
                assertTrue("Return escaped the lip: $travel", travel >= 0.dp && travel <= lip)
            }
        }
        target.performTouchInput { down(center) }
        ui.mainClock.advanceTimeBy(100)
        target.performTouchInput { cancel() }
        ui.mainClock.autoAdvance = true
        ui.runOnIdle { assertEquals(2, clicks) }
    }

    @Test fun reducedMotionKeepsTextStillAndDisabledControlsStayInert() {
        var taps = 0
        ui.setContent {
            Column {
                Box(Modifier.size(120.dp, 56.dp)
                    .duoFace(RoundedCornerShape(16.dp),
                        DuoBlue, DuoBlueEdge, motion = false) { taps++ }) {
                    Label("More")
                }
                DuoButton("Disabled", enabled = false) { taps++ }
            }
        }
        val more = ui.onNodeWithText("More")
        val face = ui.onNodeWithText("More", useUnmergedTree = true)
        val rest = face.getUnclippedBoundsInRoot()
        more.performTouchInput { down(center) }
        ui.mainClock.advanceTimeBy(150)
        assertEquals(rest, face.getUnclippedBoundsInRoot())
        more.performTouchInput { up() }
        ui.onNodeWithText("Disabled").assertIsNotEnabled().performTouchInput { click() }
        ui.runOnIdle { assertEquals(1, taps) }
    }

    @Test fun disablingDuringAPressCancelsTheClickAndDoesNotBreakTheNextPress() {
        val enabled = mutableStateOf(true)
        var taps = 0
        ui.setContent { DuoButton("Go", enabled = enabled.value) { taps++ } }
        val button = ui.onNodeWithText("Go")
        button.performTouchInput { down(center) }
        ui.runOnIdle { enabled.value = false }
        button.assertIsNotEnabled().performTouchInput { up() }
        ui.runOnIdle {
            assertEquals(0, taps)
            enabled.value = true
        }
        button.assertIsEnabled().performClick()
        ui.runOnIdle { assertEquals(1, taps) }
    }

    @Test fun brightButtonLabelsRemainReadable() {
        for (fill in listOf(DuoGreen, DuoBlue, DuoPurple, DuoRed, DuoYellow, DuoPurpleTint, snow)) {
            val a = fill.luminance() + .05f
            val b = duoButtonInk(fill).luminance() + .05f
            assertTrue("Label on $fill", maxOf(a, b) / minOf(a, b) >= 4.5f)
        }
    }
}
