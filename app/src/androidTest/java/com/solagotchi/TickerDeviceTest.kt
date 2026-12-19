package com.solagotchi

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class TickerDeviceTest {
    @get:Rule val ui = createComposeRule()
    private val token = Coin(SOL, "SOL", 2.0, -3.5, units = 12.0, spark = listOf(1.0, 1.25, 2.0))

    @Test fun compactHeaderUnfoldsAndStepsWithoutMovingTheApiQuote() {
        var buzzes = 0
        var inspected = false
        ui.setContent {
            var expanded by remember { mutableStateOf(false) }
            Column(Modifier.width(328.dp).verticalScroll(rememberScrollState())) {
                TickerCard(token, 24.0, expanded, false, false, { expanded = !expanded },
                    { buzzes++ }, { inspected = true })
            }
        }
        ui.onNodeWithText("SOL").performClick()
        val chart = ui.onNodeWithContentDescription("SOL unit price")
        chart.performSemanticsAction(SemanticsActions.SetProgress) { it(1f) }
        chart.performSemanticsAction(SemanticsActions.SetProgress) { it(1f) }
        ui.onNodeWithText("$1.25").assertExists()
        ui.onNodeWithText("+25.00%").assertExists()
        ui.onNodeWithText("-3.50% · 24h").assertExists()
        ui.onNodeWithText("Current position · $24.00").assertExists()
        ui.runOnIdle { assertEquals(1, buzzes) }
        chart.performTouchInput { swipeRight() }
        ui.onNodeWithText("$2.00").assertExists()
        ui.onNodeWithContentDescription("Next point").assertIsNotEnabled()
        ui.onNodeWithText("Inspect SOL").performScrollTo().performClick()
        ui.runOnIdle { assertTrue(inspected) }
        ui.onNodeWithText("SOL").performScrollTo().performClick()
        chart.assertDoesNotExist()
    }

    @Test fun verticalDragScrollsAndPrivacyRemovesAmountsFromSemantics() {
        val hidden = mutableStateOf(false)
        var pulses = 0
        val scroll = androidx.compose.foundation.ScrollState(0)
        ui.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1.35f)) {
                Column(Modifier.size(328.dp, 365.dp).verticalScroll(scroll)) {
                    TickerCard(token, 24.0, true, hidden.value, true, {}, { pulses++ }, {})
                    Spacer(Modifier.height(450.dp))
                }
            }
        }
        val chart = ui.onNodeWithContentDescription("Цена SOL за единицу")
        chart.performTouchInput { swipeUp() }
        ui.runOnIdle {
            assertTrue(scroll.value > 0)
            assertEquals(0, pulses)
            hidden.value = true
        }
        chart.assertDoesNotExist()
        ui.onNodeWithText("Суммы скрыты").assertExists()
        ui.onAllNodes(hasText("$", substring = true), useUnmergedTree = true).assertCountEquals(0)
        ui.onAllNodes(hasText("%", substring = true), useUnmergedTree = true).assertCountEquals(0)
        ui.onNodeWithText("Проверить SOL").performScrollTo().assertIsDisplayed()
    }

    @Test fun missingHistoryKeepsInspectAndOmitsTheScrubber() {
        ui.setContent {
            TickerCard(token.copy(spark = emptyList()), null, true, false, false, {}, {}, {})
        }
        ui.onNodeWithText("No price history available").assertExists()
        ui.onNodeWithContentDescription("SOL unit price").assertDoesNotExist()
        ui.onNodeWithText("Inspect SOL").assertExists()
    }

    @Test fun marketLabelsFitAt360DpAndLargeText() {
        ui.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1.35f)) {
                Column(Modifier.width(328.dp).verticalScroll(rememberScrollState())) {
                    MarketSources(null, SOL, true, {}, {})
                    Box(Modifier.padding(horizontal = 15.dp)) { MarketQuote("$118,226.35", .47, true, "Портфель") }
                }
            }
        }
        for (label in listOf("SOL", "BONK", "JUP", "SKR", "Мои", "$118,226.35", "Портфель · +0.47% · 24 ч")) {
            val results = mutableListOf<TextLayoutResult>()
            ui.onNodeWithText(label, useUnmergedTree = true)
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
            val layout = results.single()
            assertEquals(label, 1, layout.lineCount)
            val details = "$label ${layout.size} ${layout.getLineLeft(0)}..${layout.getLineRight(0)}, " +
                "bottom ${layout.getLineBottom(0)} width overflow ${layout.didOverflowWidth}, height overflow ${layout.didOverflowHeight}"
            // The semantic paragraph can be wider than the measured glyphs in a FlowRow.
            // Check the rendered line itself, including the last character and its bounds.
            assertFalse(details, layout.isLineEllipsized(0))
            assertEquals(details, label.length, layout.getLineEnd(0, visibleEnd = true))
            assertTrue(details, layout.getLineLeft(0) >= -1 && layout.getLineRight(0) <= layout.size.width + 1)
        }
    }

    @Test fun moodRulesAreOptionalAndPreviewIsReachableWithTalkBack() {
        var requested = false
        ui.setContent {
            Column(Modifier.width(328.dp).verticalScroll(rememberScrollState())) {
                MoodGuide(true) { requested = true }
            }
        }
        val button = ui.onNodeWithText("Правила прогноза")
        val preview = ui.onNodeWithText("Примерить погоду")
        button.assert(hasStateDescription("Свёрнуто")).performClick()
        button.assert(hasStateDescription("Развёрнуто"))
        preview.performScrollTo().performClick()
        ui.runOnIdle { assertTrue(requested) }
        button.performScrollTo().performClick()
        preview.assertDoesNotExist()
    }

    @Test fun disclosureCanReverseMidTransitionWithoutLosingHeaderOrPointActions() {
        ui.mainClock.autoAdvance = false
        ui.setContent {
            var expanded by remember { mutableStateOf(false) }
            Column(Modifier.width(328.dp).verticalScroll(rememberScrollState())) {
                TickerCard(token, null, expanded, false, false, { expanded = !expanded }, {}, {})
            }
        }
        val header = ui.onNodeWithText("SOL")
        val start = header.getUnclippedBoundsInRoot()
        repeat(3) {
            header.performClick()
            ui.mainClock.advanceTimeBy(100)
            assertEquals(start, header.getUnclippedBoundsInRoot())
        }
        ui.mainClock.advanceTimeBy(500)
        ui.mainClock.autoAdvance = true
        ui.onNodeWithContentDescription("SOL unit price").assertExists()
        ui.onNodeWithContentDescription("Previous point").performClick()
        ui.onNodeWithText("$1.25").assertExists()
    }

    @Test fun subSampleDragUpdatesOnlyTheMarkerAndCancellationRestoresAnObservation() {
        val cursor = ScrubCursor()
        val samples = token.spark
        var step = 0
        var pulses = 0
        ui.setContent {
            SampleGraph(samples, { cursor.at(step.toFloat()) }, Green,
                Modifier.size(280.dp, 128.dp).scrubSamples(2, 0, "Test plot", "", thumb = cursor,
                    onSelect = { if (it != step) { step = it; pulses++ } }))
        }
        val plot = ui.onNodeWithContentDescription("Test plot")
        plot.performTouchInput {
            down(center)
            moveTo(center.copy(x = center.x * 1.25f))
        }
        ui.runOnIdle {
            assertEquals(1, step)
            assertTrue(cursor.at(1f) in 1.2f..1.4f)
            assertEquals(1, pulses)
        }
        plot.performTouchInput {
            moveTo(center.copy(x = center.x * 1.32f))
            cancel()
        }
        ui.runOnIdle {
            assertEquals(1, pulses)
            assertEquals(1f, cursor.at(1f), .001f)
        }
    }

    @Test fun aPortfolioShowsNativeUnitsSeparatelyAndHidesBothAmountsTogether() {
        val hidden = mutableStateOf(false)
        val portfolio = Forecast(listOf(token, Coin(BONK, "BONK", 1.0, 0.0, units = 4.0)), wallet = SOL)
        ui.setContent {
            Column(Modifier.width(328.dp)) {
                MarketAmounts(portfolio, hidden.value, true)
            }
        }
        ui.onNodeWithText("Стоимость портфеля · USD").assertExists()
        ui.onNodeWithText("$28.00").assertExists()
        ui.onNodeWithText("12 SOL").assertExists()
        ui.onNodeWithText("Портфель · ", substring = true).assertExists()
        ui.runOnIdle { hidden.value = true }
        ui.onNodeWithText("Суммы скрыты").assertExists()
        ui.onAllNodes(hasText("SOL", substring = true), useUnmergedTree = true).assertCountEquals(0)
        ui.onAllNodes(hasText("$", substring = true), useUnmergedTree = true).assertCountEquals(0)
        ui.onAllNodes(hasText("%", substring = true), useUnmergedTree = true).assertCountEquals(0)
    }

    @Test fun twoOfFivePricesWithBothHistoriesStayNextToTheSubtotalAt360Dp() {
        // Two current quotes, two 24-hour changes, only one complete series for replay.
        val other = Coin(JUP, "JUP", 10.0, 0.0, units = 11855.3)
        val summary = Forecast(listOf(token.copy(spark = List(25) { 2.0 }), other),
            wallet = SOL, totalHeld = 5)
        val ru = mutableStateOf(true)
        val hidden = mutableStateOf(false)
        ui.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1.35f)) {
                Column(Modifier.width(360.dp).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
                    Panel(Modifier.fillMaxWidth()) {
                        Column(Modifier.fillMaxWidth().padding(horizontal = 15.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            MarketAmounts(summary, hidden.value, ru.value)
                        }
                    }
                }
            }
        }
        fun check(title: String, priced: String, history: String) {
            val value = money(summary.total)
            val total = ui.onNode(hasText(title) and hasText(value) and hasText(priced))
            total.assertIsDisplayed()
            ui.onNode(hasText(history) and hasText(pct(summary.change))).assertIsDisplayed()
            for (text in listOf(title, value, priced, history, pct(summary.change))) {
                val lines = mutableListOf<TextLayoutResult>()
                ui.onNodeWithText(text, useUnmergedTree = true)
                    .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(lines) }
                val paragraph = lines.single()
                assertEquals(text, text.length, paragraph.getLineEnd(paragraph.lineCount - 1, visibleEnd = true))
                for (line in 0 until paragraph.lineCount) {
                    assertFalse(text, paragraph.isLineEllipsized(line))
                    assertTrue(text, paragraph.getLineRight(line) <= paragraph.size.width + 1)
                }
            }
            val amount = ui.onNodeWithText(value, useUnmergedTree = true).getUnclippedBoundsInRoot()
            val count = ui.onNodeWithText(priced, useUnmergedTree = true).getUnclippedBoundsInRoot()
            assertTrue("The count must be beside or immediately below the value", count.top <= amount.bottom + 12.dp)
        }
        check("Стоимость оценённых активов · USD", "Оценено 2 из 5", "История за 24 ч · 2 из 2")
        ui.onNodeWithText("Стоимость портфеля · USD").assertDoesNotExist()
        ui.runOnIdle { ru.value = false }
        check("Value of priced assets · USD", "Priced 2 of 5", "24h history · 2 of 2")
        ui.onNodeWithText("Portfolio value · USD").assertDoesNotExist()
        ui.runOnIdle { hidden.value = true }
        ui.onNodeWithText("Values hidden").assertIsDisplayed()
        for (text in listOf("2", "5", "%", "$", "SOL", "Priced", "history")) {
            ui.onAllNodes(hasText(text, substring = true) or hasContentDescription(text, substring = true),
                useUnmergedTree = true).assertCountEquals(0)
        }
        ui.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.StateDescription),
            useUnmergedTree = true).assertCountEquals(0)
    }

    @Test fun repricingAndHistoricalGapsChangeOnlyTheRelevantLabels() {
        val report = mutableStateOf(Forecast(listOf(token, Coin(JUP, "JUP", 1.0, null)),
            wallet = "account", totalHeld = 5))
        ui.setContent {
            Column(Modifier.width(298.dp).verticalScroll(rememberScrollState())) {
                MarketAmounts(report.value, hidden = false, ru = false)
            }
        }
        ui.onNodeWithText("Priced 2 of 5").assertIsDisplayed()
        ui.onNode(hasText("24h history · 1 of 2") and hasText("-3.50%")).assertIsDisplayed()
        ui.runOnIdle { report.value = report.value.copy(totalHeld = 2) }
        ui.onNodeWithText("Priced 2 of 5").assertDoesNotExist()
        ui.onNodeWithText("Portfolio value · USD").assertIsDisplayed()
        ui.onNodeWithText("24h history · 1 of 2").assertIsDisplayed()
        ui.runOnIdle { report.value = report.value.copy(coins = listOf(token.copy(change = null))) }
        ui.onNodeWithText("Priced 1 of 2").assertIsDisplayed()
        ui.onNodeWithText("24h history · 0 of 1").assertIsDisplayed()
        ui.onAllNodes(hasText("%", substring = true)).assertCountEquals(0)
        ui.runOnIdle { report.value = report.value.copy(coins = emptyList()) }
        ui.onAllNodes(hasText("$", substring = true)).assertCountEquals(0)
        ui.onAllNodes(hasText("Priced", substring = true)).assertCountEquals(0)
    }

    @Test fun fiveTactileTabsKeepTheirHitAreasAndSelectionInBothLanguagesAt135Percent() {
        val ru = mutableStateOf(false)
        var selections = 0
        ui.setContent {
            var wallet by remember { mutableStateOf<String?>(null) }
            var focus by remember { mutableStateOf(SOL) }
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1.35f)) {
                Box(Modifier.width(360.dp).padding(horizontal = 16.dp)) {
                    MarketSources(wallet, focus, ru.value,
                        { focus = it; wallet = null; selections++ },
                        { wallet = "wallet"; selections++ })
                }
            }
        }
        val start = ui.onNodeWithText("SOL").assertIsSelected().getUnclippedBoundsInRoot()
        for (mine in listOf("Mine", "Мои")) {
            ui.runOnIdle { ru.value = mine == "Мои" }
            for (name in listOf("BONK", "JUP", "SKR", mine, "SOL")) {
                val tab = ui.onNodeWithText(name)
                tab.assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp)
                assertEquals(start.top, tab.getUnclippedBoundsInRoot().top)
                val layouts = mutableListOf<TextLayoutResult>()
                ui.onNodeWithText(name, useUnmergedTree = true)
                    .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
                val line = layouts.single()
                assertEquals(name, 1, line.lineCount)
                assertFalse(name, line.isLineEllipsized(0))
                assertTrue(name, line.getLineLeft(0) >= -1f && line.getLineRight(0) <= line.size.width + 1)
                tab.performClick().assertIsSelected()
                ui.onAllNodes(isSelected()).assertCountEquals(1)
            }
        }
        ui.runOnIdle { assertEquals(10, selections) }
    }

    @Test fun replayPressCanBeCancelledWithoutMovingTheHitTargetOrStartingPlayback() {
        Stage.resources = InstrumentationRegistry.getInstrumentation().targetContext.resources
        var plays = 0
        ui.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1.35f)) {
                Box(Modifier.width(328.dp)) {
                    ReplayButton(Pet(hat = 2), Mood.SUN, true) { plays++ }
                }
            }
        }
        val banner = ui.onNodeWithText("Погода за день")
        val bounds = banner.getUnclippedBoundsInRoot()
        banner.performTouchInput { down(center) }
        ui.mainClock.advanceTimeBy(130)
        assertEquals(bounds, banner.getUnclippedBoundsInRoot())
        banner.performTouchInput { cancel() }
        ui.runOnIdle { assertEquals(0, plays) }
        banner.performTouchInput { click() }
        ui.runOnIdle { assertEquals(1, plays) }
    }

    @Test fun hidingAnOpenTickerRemovesTheScrubberAndItsReadoutDuringTheTransition() {
        val hidden = mutableStateOf(false)
        ui.setContent {
            var open by remember { mutableStateOf(false) }
            Column(Modifier.width(328.dp).verticalScroll(rememberScrollState())) {
                TickerCard(token, 24.0, open, hidden.value, false, { open = !open }, {}, {})
            }
        }
        ui.mainClock.autoAdvance = false
        ui.onNodeWithText("SOL").performClick()
        ui.mainClock.advanceTimeBy(125)
        ui.runOnIdle { hidden.value = true }
        ui.mainClock.advanceTimeByFrame()
        ui.onAllNodes(hasText("$", substring = true) or hasText("%", substring = true),
            useUnmergedTree = true).assertCountEquals(0)
        ui.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress),
            useUnmergedTree = true).assertCountEquals(0)
        ui.mainClock.autoAdvance = true
        ui.onNodeWithText("Values hidden").assertExists()
        ui.onNodeWithText("Inspect SOL").assertHasClickAction()
    }
}
