package com.solagotchi

import android.graphics.Color
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.dp
import org.junit.Rule
import androidx.core.graphics.createBitmap
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class SnackBurstDeviceTest {
    @get:Rule val ui = createComposeRule()

    @Test fun sliceArrivalMeetsRenderedTongueAtEachAge() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        Stage.resources = context.resources
        val side = 560
        val bitmap = createBitmap(side, side)
        val sample = IntArray(side * side)
        for (age in Growth.entries) for (look in floatArrayOf(-.18f, 0f, .3f)) {
            val t = 1.345f
            val yaw = look * -22f
            val pet = Pet(xp = age.xp)
            Stage.frame(bitmap, pet, Mood.BREEZE, t, Move.EAT, TongueStrike, look, yaw)
            assertFalse("The static fallback cannot verify the tongue", Stage.fallback)
            val uv = tongueTip(t, look, yaw, age.shape, TongueStrike)
            val x = (uv.x * side).roundToInt()
            val y = (uv.y * side).roundToInt()
            bitmap.getPixels(sample, 0, side, 0, 0, side, side)
            val hit = (-6..6).any { dy -> (-6..6).any { dx ->
                val pixel = sample[(y + dy) * side + x + dx]
                val red = Color.red(pixel)
                val green = Color.green(pixel)
                val blue = Color.blue(pixel)
                Color.alpha(pixel) > 220 && red > 160 && red - green > 55 && blue > green + 5
            } }
            if (InstrumentationRegistry.getArguments().getString("ricePose") == "yes" && look == 0f) {
                context.openFileOutput("eat-${age.ordinal}.png", 0).use {
                    bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
                }
            }
            assertTrue("$age, yaw $yaw, expected a pink tip at ($x, $y), got ${Integer.toHexString(bitmap.getPixel(x,y))}", hit)
        }
    }

    @Test fun cancelledPressNeverDispatchesAndAccessibleButtonsWorkWithMotionOff() {
        val scene = SceneMotion()
        val actions = TerraceActions()
        val calls = mutableListOf<TerraceItem>()
        ui.setContent {
            Row(Modifier.size(360.dp, 122.dp)) {
                for (item in TerraceItem.entries) {
                    TerraceObject(item, null, scene, actions, false, true, 15,
                        Modifier.weight(1f).fillMaxHeight()) {
                        actions.activate(item, scene.time, false) { calls.add(it) }
                    }
                }
            }
        }
        for (item in TerraceItem.entries) {
            val target = ui.onNodeWithText(item.title(true)).assertHasClickAction()
            target.assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
            target.performTouchInput { down(center); advanceEventTime(88); cancel() }
            ui.runOnIdle { assertFalse(item in calls) }
            target.performClick()
            ui.runOnIdle { assertEquals(item, calls.last()) }
        }
        assertEquals(TerraceItem.entries, calls)
    }

    @Test fun controlAtlasesAndStaticPosesHaveTheSameResolution() {
        val art = TerraceArt.load(InstrumentationRegistry.getInstrumentation().targetContext.resources)
        assertEquals(1080, art.floor.width)
        assertEquals(2400, art.floor.height)
        assertEquals(TerraceItem.entries.size, art.objects.size)
        val res = InstrumentationRegistry.getInstrumentation().targetContext.resources
        for (id in listOf(R.drawable.cove_feed, R.drawable.cove_play, R.drawable.cove_drops)) {
            val atlas = android.graphics.BitmapFactory.decodeResource(res, id)
            assertEquals(4 * 192, atlas.width)
            assertEquals(atlas.width, atlas.height)
            for (i in 0..15) {
                val x = i % 4 * 192
                val y = i / 4 * 192
                assertTrue("Frame $i is empty", (36..156 step 12).any {
                    Color.alpha(atlas.getPixel(x + it, y + 104)) > 200
                })
            }
        }
        for (item in art.objects) {
            assertEquals(192, item.width)
            assertEquals(item.width, item.height)
        }
    }

    @Test fun islandEggUsesTheCorrectMilestone() {
        val won=IslandLog().win(0,3,"Mon").first
        assertEquals(0,won.pending)
        assertEquals(1,won.hatch(0).next)
        assertFalse(won.unlocked(2))
    }

    @Test fun aNewContactCancelsThePreviousRouteBeforeFingerUp() {
        val scene = SceneMotion()
        val actions = TerraceActions()
        val visits = mutableListOf<TerraceItem>()
        val dispatch: (TerraceItem) -> Unit = { visits.add(it) }
        ui.setContent {
            Row(Modifier.size(360.dp, 122.dp).interruptRoute(actions, scene)) {
                for (item in TerraceItem.entries) {
                    TerraceObject(item, null, scene, actions, true, false, 15,
                        Modifier.weight(1f).fillMaxHeight()) {
                        actions.activate(item, scene.time, true, dispatch)
                    }
                }
            }
        }
        ui.onNodeWithText("Play").performTouchInput { click() }
        ui.runOnIdle {
            assertEquals(TerraceItem.PLAY, actions.pending)
            scene.step(.13f, 0f, 0f)
        }
        val drops = ui.onNodeWithText("Drops")
        drops.performTouchInput { down(center) }
        ui.runOnIdle {
            assertNull(actions.pending)
            assertTrue(actions.openness(TerraceItem.PLAY, scene.time) > .96f)
            scene.step(.4f, 0f, 0f)
            actions.advance(scene.time, dispatch)
            assertTrue(visits.isEmpty())
        }
        drops.performTouchInput { up() }
        ui.runOnIdle {
            scene.step(.4f, 0f, 0f)
            actions.advance(scene.time, dispatch)
            assertEquals(listOf(TerraceItem.DROPS), visits)
        }
    }

    private fun assertFits(text: String) {
        val results = mutableListOf<TextLayoutResult>()
        ui.onNodeWithText(text, useUnmergedTree = true).assertIsDisplayed()
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
        val result = results.single()
        // A wrap-content label can inherit the width of the entire row in its MultiParagraph.
        // Check the visible glyphs, allowing one physical pixel for rounding.
        val end = result.lineCount - 1
        assertEquals(text, text.length, result.getLineEnd(end, visibleEnd = true))
        assertTrue(text, result.getLineBottom(end) <= result.size.height + 1)
        for (line in 0..end) {
            val left = result.getLineLeft(line)
            val right = result.getLineRight(line)
            val details = "$text ${result.size} $left..$right"
            assertFalse(details, result.isLineEllipsized(line))
            assertTrue(details, left >= -1f && right <= result.multiParagraph.width + 1f)
            assertTrue(details, right - left <= result.size.width + 1f)
        }
    }

    @Test fun navigationKeepsFourFixedTargetsThroughCancelsAndReversalsInBothLanguages() {
        var chosen by mutableIntStateOf(0)
        var ru by mutableStateOf(true)
        var motion by mutableStateOf(true)
        val visits = mutableListOf<Int>()
        ui.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1.35f)) {
                NavigationStrip(ru, night = ru, motion, dense = true, chosen, Modifier.size(360.dp, 60.dp)) {
                    chosen = it
                    visits.add(it)
                }
            }
        }
        val targets = (0..3).map { index ->
            ui.onNodeWithTag("home-tab-$index").assertHasClickAction()
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))
                .assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp)
        }
        targets.first().assertIsSelected()
        val bounds = targets.map { it.fetchSemanticsNode().boundsInRoot }
        assertTrue(bounds.zipWithNext().all { (a, b) -> a.right <= b.left })
        listOf("Дом", "Рынок", "Стиль", "Задания").forEach(::assertFits)
        targets[2].performTouchInput { down(center); advanceEventTime(80); cancel() }
        ui.runOnIdle { assertTrue(visits.isEmpty()) }
        ui.mainClock.autoAdvance = false
        try {
            for (index in listOf(3, 1, 0)) {
                targets[index].performTouchInput { click() }
                ui.mainClock.advanceTimeBy(48)
                targets[index].assertIsSelected()
                assertEquals(bounds, targets.map { it.fetchSemanticsNode().boundsInRoot })
            }
        } finally {
            ui.mainClock.autoAdvance = true
        }
        ui.runOnIdle { ru = false; motion = false }
        listOf("Home", "Market", "Closet", "Quests").forEach(::assertFits)
        targets[2].performClick()
        targets[2].assertIsSelected()
        targets[0].assertIsNotSelected()
        ui.runOnIdle { assertEquals(listOf(3, 1, 0, 2), visits) }
    }

    @Test fun guardianBadgeAndNewSpeechStayReadableAt135PercentWithoutMotion() {
        var message by mutableStateOf("Что потянуло вниз?")
        var night by mutableStateOf(true)
        var taps = 0
        ui.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1.35f)) {
                Column(Modifier.width(328.dp)) {
                    HomeXp(Growth.GUARDIAN.xp, night, compact = true, motion = false) { taps++ }
                    PipSpeech(message, night, motion = false, size = 14)
                }
            }
        }
        val badge = ui.onNodeWithTag("home-xp").assertHasClickAction()
            .assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp)
        val caption = ui.onNodeWithTag("pip-speech")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
        assertTrue(badge.fetchSemanticsNode().boundsInRoot.bottom <= caption.fetchSemanticsNode().boundsInRoot.top)
        assertFits("300 XP")
        assertFits(message)
        badge.performTouchInput { down(center); cancel() }
        ui.runOnIdle {
            assertEquals(0, taps)
            night = false
            message = "Who led the way?"
        }
        assertFits(message)
        ui.onNodeWithText("Что потянуло вниз?").assertDoesNotExist()
        badge.performClick()
        ui.runOnIdle { assertEquals(1, taps) }
    }

    @Test fun newContactFadesTheActiveSnackWithoutScoringTwice() {
        val scene = SceneMotion()
        val actions = TerraceActions()
        var fed = 0
        val eat = { actions.activate(TerraceItem.FEED, scene.time, true) { fed++ } }
        ui.setContent {
            Box(Modifier.size(360.dp, 520.dp).interruptRoute(actions, scene)) {
                FlyingSlices(scene, actions, 240f, 0, Modifier.matchParentSize())
                TerraceObject(TerraceItem.FEED, null, scene, actions, true, false, 15,
                    Modifier.size(120.dp, 110.dp), eat)
            }
        }
        val button = ui.onNodeWithText("Feed")
        button.performClick()
        ui.runOnIdle {
            assertEquals(1, fed)
            assertNotEquals(Offset.Zero, actions.launch)
            scene.observe(0, Move.IDLE, Mood.BREEZE)
            scene.observe(1, Move.EAT, Mood.BREEZE)
            repeat(6) { scene.step(.05f, 0f, 0f) }
        }
        button.performTouchInput { down(center) }
        ui.runOnIdle {
            assertEquals(1f, actions.snackAlpha(scene.time), .00001f)
            repeat(3) { scene.step(.04f, 0f, 0f) }
            assertEquals(0f, actions.snackAlpha(scene.time), .00001f)
        }
        button.performTouchInput { up() }
        ui.runOnIdle { assertEquals(1, fed) }
    }
}
