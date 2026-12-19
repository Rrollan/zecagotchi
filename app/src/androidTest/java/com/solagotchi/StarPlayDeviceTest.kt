package com.solagotchi

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class StarPlayDeviceTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val quest get() = "Play a game"
    private fun game() = ui.runOnUiThread { ViewModelProvider(ui.activity)[StarSession::class.java] }
    private fun pump(ms: Long = 128) = ui.mainClock.advanceTimeBy(ms)

    private fun launch(runner: Boolean = false) {
        check(!context.prefs.contains("watch")) { "Use a guest test emulator" }
        // The animated home never idles on some Rive builds. Let it draw and
        // receive focus, then send one real tap to the tab, not a text child.
        ui.mainClock.autoAdvance = false
        val tab = ui.onNodeWithTag("home-tab-3")
        var id = -1
        var frames = 0
        ui.waitUntil(8_000) {
            ui.mainClock.advanceTimeByFrame()
            val current = ui.onAllNodesWithTag("home-tab-3").fetchSemanticsNodes().singleOrNull()?.id
            if (current == null || current != id || !ui.runOnUiThread { ui.activity.hasWindowFocus() }) {
                frames = 0
                id = current ?: -1
            } else frames++
            frames >= 12 && tab.isDisplayed()
        }
        tab.performTouchInput { click(center) }
        ui.waitUntil(8_000) {
            ui.mainClock.advanceTimeByFrame()
            ui.onAllNodes(hasTestTag("home-tab-3") and isSelected()).fetchSemanticsNodes().isNotEmpty() &&
                ui.onAllNodesWithText(quest).fetchSemanticsNodes().size == 1
        }
        // The quest can fall below the fold at 135%.
        ui.mainClock.autoAdvance = true
        ui.onNodeWithText(quest).performScrollTo().assertIsDisplayed()
        ui.mainClock.autoAdvance = false
        ui.onNodeWithText(quest).performClick()
        pump(384)
        if (runner) {
            ui.onNodeWithTag("arcade-rush").performScrollTo().performClick()
            pump(480)
            ui.onNodeWithTag("rush-start").assertIsDisplayed().performClick()
            pump(300)
            return
        }
        ui.onNodeWithTag("arcade-star").performScrollTo().performClick()
        pump(384)
        ui.onNodeWithTag("star-start").assertIsDisplayed().performClick()
        pump(320)
        assertEquals(RoundState.Playing, game().state)
    }

    @Test fun pausingAndRecreatingKeepPipAndTheSame24TargetsWithoutProgressWrites() {
        val before = context.pet()
        try {
            launch()
            val session = game()
            val field = ui.onNodeWithTag("star-field")
            field.performTouchInput {
                down(center)
                moveTo(Offset(width * .78f, centerY), 95)
                cancel()
            }
            pump(64)
            val run = session.run
            assertEquals(.78f, run.player, .01f)
            val end = if (context.russian) "Вправо" else "Move right"
            ui.onNodeWithContentDescription(end).performClick()
            pump(32)
            assertEquals(StarMax, run.player, .01f)
            pump(1_400)
            ui.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
            val clock = run.elapsed
            val score = run.score
            val player = run.player
            assertEquals(RoundState.Paused, session.state)
            pump(1_440)
            ui.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
            ui.activityRule.scenario.recreate()
            pump(640)
            assertSame(session, game())
            assertSame(run, game().run)
            assertEquals(clock, run.elapsed, 0f)
            assertEquals(score, run.score)
            assertEquals(player, run.player, 0f)
            ui.onNodeWithTag("star-start").assertIsDisplayed().performClick()
            pump(400)
            assertTrue(run.elapsed > clock)
            ui.onNodeWithTag("star-pause").performClick()
            pump()
            ui.onNodeWithTag("star-leave").performClick()
            pump(440)
            ui.onNodeWithTag("arcade-back").performClick()
            pump(400)
            ui.onNodeWithText(quest).assertExists()
            assertFalse(session.open)
            assertEquals(before, context.pet())
        } finally {
            ui.mainClock.autoAdvance = true
        }
    }

    @Test fun backPausesBeforeLeavingAndTheHelpSheetCannotResumeTheClock() {
        try {
            launch()
            val session = game()
            ui.runOnUiThread { ui.activity.onBackPressedDispatcher.onBackPressed() }
            pump()
            assertEquals(RoundState.Paused, session.state)
            val elapsed = session.run.elapsed
            // The modal is hosted in another Android window. Let Compose wait for
            // its first layout and animation while the game itself is paused.
            ui.mainClock.autoAdvance = true
            ui.onNodeWithTag("star-help").performClick()
            val heading = ui.onNodeWithText(if (context.russian) "Как ловить звёзды" else "How to catch stars")
            ui.waitUntil(5_000) { heading.isDisplayed() }
            heading.assertIsDisplayed()
            ui.onNodeWithText(if (context.russian) "Понятно" else "Got it").performScrollTo().performClick()
            ui.waitUntil(5_000) { !heading.isDisplayed() }
            ui.waitForIdle()
            assertEquals(elapsed, session.run.elapsed, 0f)
            ui.runOnUiThread { ui.activity.onBackPressedDispatcher.onBackPressed() }
            pump(512)
            assertFalse(session.open)
            ui.onNodeWithTag("arcade-back").performClick()
            pump(400)
            ui.onNodeWithText(quest).assertExists()
        } finally {
            ui.mainClock.autoAdvance = true
        }
    }

    @Test fun sustainedArrowPressTravelsFurtherThanASingleTapAndStopsOnRelease() {
        try {
            launch()
            val session = game()
            val direction=ui.onNodeWithContentDescription("Move left")
            direction.performTouchInput { down(center) }
            pump(548)
            val held=session.run.player
            assertTrue(held < .27f)
            direction.performTouchInput { up() }
            pump(135)
            assertEquals(held, session.run.player, .021f)
            ui.onNodeWithTag("star-pause").performClick()
            pump()
            ui.onNodeWithTag("star-leave").performClick()
            pump(424)
            ui.onNodeWithTag("arcade-back").performClick()
            pump(400)
            ui.onNodeWithText(quest).assertExists()
        } finally {
            ui.mainClock.autoAdvance=true
        }
    }

    @Test fun runnerSwipesAndPausesAcrossRecreationWithoutPayingForAnAbandonedRun() {
        val before = context.pet()
        try {
            launch(runner = true)
            val session = ui.runOnUiThread { ViewModelProvider(ui.activity)[RushSession::class.java] }
            assertEquals(RoundState.Playing, session.state)
            val field = ui.onNodeWithTag("rush-field")
            field.performTouchInput { swipe(center, Offset(width * .86f, centerY), 128) }
            pump(260)
            assertEquals(1, session.run.lane)
            field.performTouchInput { swipe(center, Offset(centerX, height * .22f), 128) }
            pump(230)
            assertTrue(session.run.jump > .45f)
            field.performTouchInput { swipe(center, Offset(centerX, height * .80f), 128) }
            pump(200)
            assertTrue(session.run.duck > .6f)
            ui.onNodeWithTag("rush-pause").performClick()
            pump()
            val distance = session.run.distance
            ui.activityRule.scenario.recreate()
            pump(650)
            assertEquals(RoundState.Paused, session.state)
            assertEquals(distance, session.run.distance, 0f)
            ui.onNodeWithTag("rush-start").performClick()
            pump(320)
            assertTrue(session.run.distance > distance)
            ui.onNodeWithTag("rush-pause").performClick()
            pump()
            ui.onNodeWithTag("rush-leave").performClick()
            pump(400)
            ui.onNodeWithTag("arcade-star").assertExists()
            assertEquals(before, context.pet())
        } finally {
            ui.mainClock.autoAdvance = true
        }
    }
    @Test fun runnerBackPausesBeforeClosingAndRemembersTheOrigin() {
        try {
            launch(runner = true)
            val run = ui.runOnUiThread { ViewModelProvider(ui.activity)[RushSession::class.java] }
            fun back() {
                ui.runOnUiThread { ui.activity.onBackPressedDispatcher.onBackPressed() }
                pump(400)
            }
            back()
            assertEquals(RoundState.Paused, run.state)
            back()
            ui.onNodeWithTag("arcade-back").assertIsDisplayed()
            back()
            ui.onNodeWithText(quest).assertExists()
        } finally {
            ui.mainClock.autoAdvance = true
        }
    }

}
