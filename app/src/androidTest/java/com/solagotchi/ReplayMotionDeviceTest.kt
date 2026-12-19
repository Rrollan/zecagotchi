package com.solagotchi

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class ReplayMotionDeviceTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private val samples = List(25) { 100.0 + it }

    @Test fun leavingForegroundAndDisablingMotionBothPausePlayback() {
        val motion = ReplayMotion(samples)
        val enabled = mutableStateOf(true)
        ui.mainClock.autoAdvance = false
        ui.setContent { ReplayClock(motion, enabled.value) }
        ui.runOnUiThread { motion.play() }
        ui.mainClock.advanceTimeBy(720)
        ui.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        val paused = motion.cursor
        assertTrue(paused > 0f && paused < motion.last)
        assertFalse(motion.playing)
        ui.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        ui.mainClock.advanceTimeBy(700)
        assertEquals(paused, motion.cursor, 0f)
        ui.runOnUiThread { motion.play(); enabled.value = false }
        ui.mainClock.advanceTimeBy(80)
        assertFalse(motion.playing)
    }

    @Test fun touchPausesAndStepButtonsClampBothEnds() {
        val motion = ReplayMotion(samples, autoPlay = true)
        ui.setContent {
            Column(Modifier.width(320.dp)) {
                SampleGraph(samples, { motion.cursor }, Green,
                    Modifier.fillMaxWidth().height(106.dp).scrubSamples(
                        24, motion.index, "Chart", money(motion.value), motion::pause, motion::seek
                    ))
                SampleSteps(motion.index, 24, false, motion::seek)
            }
        }
        val chart = ui.onNodeWithContentDescription("Chart")
        chart.performTouchInput { down(center) }
        ui.runOnIdle { assertFalse(motion.playing) }
        chart.performTouchInput { up() }
        ui.onNodeWithText("Sample 13 of 24").assertExists()
        ui.onNodeWithContentDescription("Next point").performClick()
        ui.onNodeWithText("Sample 14 of 24").assertExists()
        chart.performTouchInput { swipeLeft() }
        ui.onNodeWithContentDescription("Previous point").assertIsNotEnabled()
        chart.performTouchInput { swipeRight() }
        ui.onNodeWithContentDescription("Next point").assertIsNotEnabled()
        ui.onNodeWithText("Latest quote").assertExists()
    }

    @Test fun manualModeRestoresOnlyTheSelectedObservationAndHidesSemanticsImmediately() {
        val restore = StateRestorationTester(ui)
        val report = Forecast(
            listOf(Coin(SOL, "SOL", 124.0, 1.0, units = 2.0, spark = samples),
                Coin(JUP, "JUP", 1.0, 1.0)), wallet = SOL, totalHeld = 2, time = 1
        )
        val hidden = mutableStateOf(false)
        var pulses = 0
        var dismissed = false
        restore.setContent {
            Column(Modifier.width(320.dp).verticalScroll(rememberScrollState())) {
                ReplayBody(report, hidden.value, false, false, { pulses++ }, { dismissed = true }) {}
            }
        }
        ui.onNodeWithText("Play").assertDoesNotExist()
        ui.onNodeWithText("Showing 1 of 2 priced tokens with complete history.").assertExists()
        val chart = ui.onNodeWithContentDescription("Day chart")
        chart.performSemanticsAction(SemanticsActions.SetProgress) { it(12f) }
        ui.onNodeWithText("$224.00").assertExists()
        restore.emulateSavedInstanceStateRestore()
        ui.onNodeWithText("Sample 13 of 24").assertExists()
        ui.onNodeWithText("$224.00").assertExists()
        ui.runOnIdle { assertEquals(1, pulses); hidden.value = true }
        ui.onNodeWithText("Values hidden").assertExists()
        chart.assertDoesNotExist()
        ui.onAllNodes(hasText("$", substring = true), useUnmergedTree = true).assertCountEquals(0)
        ui.onAllNodes(hasText("%", substring = true), useUnmergedTree = true).assertCountEquals(0)
        ui.onNodeWithText("Close").performClick()
        ui.runOnIdle { assertTrue(dismissed) }
    }

    @Test fun incompleteDayCannotStartAReplayOrConstructTheScene() {
        ui.setContent {
            Column {
                ReplayBody(Forecast(), false, true, true, {}, {}) { fail("No samples to render") }
            }
        }
        ui.onNodeWithText("Пока нет данных за полный день.").assertExists()
        ui.onNodeWithContentDescription("График за день").assertDoesNotExist()
        ui.onNodeWithText("Закрыть").assertHasClickAction()
    }

    @Test fun theReplaySubsetAndPricedSubtotalRemainDistinctAndBothDisappearWhenPrivate() {
        val report = Forecast(listOf(
            Coin(SOL, "SOL", 124.0, 1.0, units = 2.0, spark = samples),
            Coin(JUP, "JUP", 1.0, 1.0)), wallet = SOL, totalHeld = 5)
        val hidden = mutableStateOf(false)
        ui.setContent {
            Column(Modifier.width(320.dp).verticalScroll(rememberScrollState())) {
                ReplayBody(report, hidden.value, true, false, {}, {}) {}
            }
        }
        ui.onNodeWithText("Оценено 2 из 5").assertIsDisplayed()
        ui.onNodeWithText("На графике 1 из 2 оценённых активов").assertIsDisplayed()
        ui.onNodeWithText("$200.00").assertIsDisplayed()
        ui.runOnIdle { hidden.value = true }
        ui.onNodeWithText("Суммы скрыты").assertIsDisplayed()
        ui.onAllNodes(hasText("из", substring = true) or hasText("$", substring = true),
            useUnmergedTree = true).assertCountEquals(0)
    }

    @Test fun touchingTheRealSheetPausesUntilExplicitPlayAndReplayStartsAtTheFirstSample() {
        val report = Forecast(listOf(Coin(SOL, "SOL", 124.0, 1.0, spark = samples)))
        val enabled = mutableStateOf(true)
        var pulses = 0
        ui.mainClock.autoAdvance = false
        ui.setContent {
            Column(Modifier.width(360.dp).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
                ReplayBody(report, false, false, enabled.value, { pulses++ }, {}) {}
            }
        }
        try {
            ui.mainClock.advanceTimeBy(800)
            ui.onNodeWithText("Pause").assertIsDisplayed()
            val day = ui.onNodeWithContentDescription("Day chart")
            day.performTouchInput { down(center) }
            ui.mainClock.advanceTimeByFrame()
            ui.mainClock.advanceTimeBy(80)
            ui.onNodeWithText("Play").assertIsDisplayed()
            val selected = day.fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo].current
            ui.mainClock.advanceTimeBy(900)
            assertEquals(selected, day.fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo].current, 0f)
            day.performTouchInput { up() }
            ui.mainClock.advanceTimeBy(120)
            ui.onNodeWithText("Sample 13 of 24").assertExists()
            ui.onNodeWithText("$112.00").assertExists()
            day.performSemanticsAction(SemanticsActions.SetProgress) { it(24f) }
            ui.mainClock.advanceTimeBy(80)
            ui.onNodeWithText("Latest quote").assertExists()
            ui.onNodeWithText("Replay").performClick()
            ui.mainClock.advanceTimeBy(80)
            ui.onNodeWithText("Sample 1 of 24").assertExists()
            ui.onNodeWithText("$100.00").assertExists()
            ui.onNodeWithText("Pause").assertIsDisplayed()
            ui.runOnUiThread { enabled.value = false }
            ui.mainClock.advanceTimeBy(840)
            ui.onNodeWithTag("replay-action").assertDoesNotExist()
            ui.onNodeWithText("Sample 1 of 24").assertExists()
            ui.runOnIdle { assertEquals(2, pulses) }
        } finally {
            ui.mainClock.autoAdvance = true
        }
    }

    @Test fun everyPointOfAFlatDayStaysCalmAndQuietInManualMode() {
        val report = Forecast(listOf(Coin(BONK, "BONK", .000021, 0.0, spark = List(25) { .000021 })))
        ui.setContent {
            Column(Modifier.width(360.dp).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
                ReplayBody(report, false, true, false, { fail("No haptic on a flat day") }, {}) { mood ->
                    assertEquals(Mood.BREEZE, mood)
                }
            }
        }
        ui.onNodeWithTag("replay-action").assertDoesNotExist()
        val day = ui.onNodeWithContentDescription("График за день")
        for (index in 0..24) {
            day.performSemanticsAction(SemanticsActions.SetProgress) { it(index.toFloat()) }
            assertEquals(index.toFloat(), day.fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo].current, 0f)
        }
        ui.onNodeWithText("Штиль").assertExists()
        ui.onNodeWithText("0.00%").assertExists()
        ui.onNodeWithText("Последняя цена").assertExists()
        ui.onNodeWithText(unitQuote(.000021)).assertExists()
    }

    @Test fun priceAndWeatherCanChangeAt135PercentWithoutMovingTheChart() {
        val prices = List(25) { if (it == 1) .000021 else if (it == 2) .000019 else .00002 }
        val report = Forecast(listOf(Coin(BONK, "BONK", .00002, 0.0, spark = prices)), time = 1, fromCache = true)
        val russian = mutableStateOf(true)
        val opened = mutableListOf<String>()
        val handler = object : UriHandler {
            override fun openUri(uri: String) { opened.add(uri) }
        }
        var closes = 0
        ui.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1.35f),
                LocalUriHandler provides handler) {
                Column(Modifier.width(360.dp).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
                    ReplayBody(report, false, russian.value, false, {}, { closes++ }) {
                        Spacer(Modifier.fillMaxWidth().height(174.dp))
                    }
                }
            }
        }
        for (ru in listOf(true, false)) {
            ui.runOnIdle { russian.value = ru }
            val chart = ui.onNodeWithContentDescription(if (ru) "График за день" else "Day chart")
            chart.performScrollTo()
            val bounds = chart.getUnclippedBoundsInRoot()
            for ((i, weather) in (if (ru) listOf("Штиль", "Солнечно", "Дождь") else listOf("Calm", "Sunny", "Rain")).withIndex()) {
                chart.performSemanticsAction(SemanticsActions.SetProgress) { it(i.toFloat()) }
                ui.onNodeWithText(weather).assertExists()
                ui.onNodeWithText(unitQuote(prices[i])).assertExists()
                assertEquals(weather, bounds, chart.getUnclippedBoundsInRoot())
            }
            val done = ui.onNodeWithText(if (ru) "Готово" else "Done")
            done.performScrollTo().assertIsDisplayed().assertHeightIsAtLeast(48.dp)
            for (text in listOf(if (ru) "Готово" else "Done")) {
                val layouts = mutableListOf<TextLayoutResult>()
                ui.onNodeWithText(text, useUnmergedTree = true)
                    .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
                val label = layouts.single()
                assertEquals(text, text.length, label.getLineEnd(label.lineCount - 1, visibleEnd = true))
                assertFalse(text, label.isLineEllipsized(label.lineCount - 1))
            }
            done.performClick()
        }
        ui.runOnIdle {
            assertTrue(opened.isEmpty())
            assertEquals(2, closes)
        }
    }
}
