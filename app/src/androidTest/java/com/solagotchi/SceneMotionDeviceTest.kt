package com.solagotchi

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.graphics.createBitmap
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.isActive
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import kotlin.math.abs

class SceneMotionDeviceTest {
    @get:Rule val ui = createComposeRule()
    private val plot = listOf(100.0, 97.0, 104.0, 99.0, 100.5)

    @Test fun tailReactsOnlyToADirectTapBelowTheHead() {
        val scene = SceneMotion()
        val moves = mutableListOf<Move>()
        ui.setContent {
            Box(Modifier.size(300.dp).pipTouch(scene, false, "Pip", true) { moves.add(it) })
        }
        val pet = ui.onNodeWithTag("pip-stage")
        pet.performTouchInput { click(Offset(width * .83f, height * .6f)) }
        pet.performTouchInput { click(Offset(width * .83f, height * .2f)) }
        pet.performTouchInput { click(center) }
        ui.runOnIdle { assertEquals(listOf(Move.TAIL, Move.HEART, Move.HEART), moves) }
    }

    @Test fun cancellingTheChartLeavesTheNextTurnToTheActorAt360Dp() {
        val scene = SceneMotion()
        val reactions = mutableListOf<Move>()
        val positions = mutableListOf<Int>()
        ui.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1.35f)) {
                Column(Modifier.width(360.dp)) {
                    Box(Modifier.fillMaxWidth().height(267.dp).pipTouch(scene, false, "Pip", true) {
                        reactions.add(it)
                    })
                    var selected by remember { mutableIntStateOf(plot.lastIndex) }
                    TerracePlot(plot, selected, "Час $selected", true, Modifier.fillMaxWidth().height(76.dp)) {
                        selected = it
                        positions.add(it)
                    }
                }
            }
        }
        val chart = ui.onNodeWithContentDescription("Котировки за день")
        chart.performTouchInput {
            down(centerRight - Offset(42f, 0f))
            moveTo(center)
            moveTo(centerLeft + Offset(42f, 0f))
            cancel()
        }
        ui.runOnIdle {
            assertTrue(positions.isNotEmpty())
            assertTrue(reactions.isEmpty())
            assertFalse(scene.pointer)
            scene.step(.1f, 0f, 0f)
            assertEquals(0f, scene.yaw, .0001f)
        }
        chart.performSemanticsAction(SemanticsActions.SetProgress) { it(1f) }
        val count = positions.size
        val actor = ui.onNodeWithTag("pip-stage")
        actor.performTouchInput {
            down(center)
            moveTo(centerRight - Offset(40f, 0f))
        }
        ui.runOnIdle {
            scene.step(.06f, 0f, 0f)
            assertTrue(scene.yaw > 45f)
            assertTrue(scene.pointer)
            assertEquals(listOf(Move.SCRATCH), reactions)
            assertEquals(count, positions.size)
        }
        actor.performTouchInput { cancel() }
        ui.runOnIdle {
            repeat(110) { scene.step(.016f, 0f, 0f) }
            assertFalse(scene.pointer)
            assertTrue(abs(scene.yaw) < .02f)
        }
        actor.performTouchInput { swipeLeft(durationMillis = 140) }
        actor.performTouchInput { swipeRight(durationMillis = 140) }
        ui.runOnIdle { assertEquals(3, reactions.count { it == Move.SCRATCH }) }
    }

    @Test fun upwardFlickOnTheShorePerformsOneJumpAndReleasesThePointer() {
        val scene = SceneMotion()
        val moves = mutableListOf<Move>()
        ui.setContent {
            Box(Modifier.size(300.dp).pipTouch(scene, false, "Pip", true, launch = true) { moves.add(it) })
        }
        val actor = ui.onNodeWithTag("pip-stage")
        actor.performTouchInput { swipeUp(durationMillis = 175) }
        ui.runOnIdle {
            assertEquals(listOf(Move.SPIN), moves)
            assertFalse(scene.pointer)
        }
    }

    @Test fun aLongPressNeverFiresAPatAndVerticalScrollingNeverTurnsPip() {
        val scene = SceneMotion()
        val scroll = androidx.compose.foundation.ScrollState(0)
        val reactions = mutableListOf<Move>()
        ui.setContent {
            Column(Modifier.size(352.dp, 438.dp).verticalScroll(scroll)) {
                Box(Modifier.size(340.dp, 320.dp).pipTouch(scene, false, "Pip", false) { reactions.add(it) })
                Spacer(Modifier.height(580.dp))
            }
        }
        val actor = ui.onNodeWithContentDescription("Pet Pip")
        actor.performTouchInput { longClick(durationMillis = 830L) }
        ui.runOnIdle { assertEquals(listOf(Move.SLEEP), reactions) }
        actor.performClick()
        actor.performTouchInput { swipeUp() }
        ui.runOnIdle {
            assertTrue(scroll.value > 0)
            assertFalse(scene.pointer)
            assertEquals(listOf(Move.SLEEP, Move.HEART), reactions)
        }
    }

    @Test fun turntableAndHeadwearFitOnTheTerraceAtAllAges() = runBlocking {
        Stage.resources = InstrumentationRegistry.getInstrumentation().targetContext.resources
        val side = 320
        val bitmap = createBitmap(side, side)
        val pixels = IntArray(side * side)
        val width = 360f
        val room = 284f
        for (age in Growth.entries) for (hat in listOf(0, 1, 2, 3, 4)) {
            val pet = Pet(xp = age.xp, hat = hat)
            val span = terraceSpan(width, room, age.shape, hat)
            for (angle in listOf(0f, 90f, 180f, -90f)) {
                Stage.frame(bitmap, pet, Mood.BREEZE, .68f, turn = angle)
                assertFalse(Stage.fallback)
                bitmap.getPixels(pixels, 0, side, 0, 0, side, side)
                var left = side
                var right = 0
                var foot = 0
                var top = side
                for (i in pixels.indices) {
                    if ((pixels[i] ushr 24) < 110) continue
                    val x = i % side
                    val y = i / side
                    left = minOf(left, x)
                    right = maxOf(right, x)
                    top = minOf(top, y)
                    foot = maxOf(foot, y)
                }
                val pose = "$age hat $hat at $angle bounds $left,$top..$right,$foot"
                assertTrue(pose, width / 2 + span * (left.toFloat() / side - .5f) > 0f)
                assertTrue(pose, width / 2 + span * (right.toFloat() / side - .5f) < width)
                assertTrue(pose, top > 0)
                assertTrue(pose, abs(foot.toFloat() / side - Sole) < .024f)
            }
        }
    }

    @Test fun spinningMeshClearsTheQuoteAndTheNavigationInEveryOutfit() = runBlocking {
        Stage.resources = InstrumentationRegistry.getInstrumentation().targetContext.resources
        val side = 288
        val bitmap = createBitmap(side, side)
        val pixels = IntArray(side * side)
        val failures = mutableListOf<String>()
        for (age in Growth.entries) for (hat in 0..4) {
            val actor = Pet(xp = age.xp, hat = hat)
            for (phase in listOf(.22f, .37f, .45f, .61f, .74f)) {
                Stage.frame(bitmap, actor, Mood.BREEZE, .68f + phase * 1.12f, Move.SPIN, phase)
                assertFalse(Stage.fallback)
                bitmap.getPixels(pixels, 0, side, 0, 0, side, side)
                val top = pixels.indexOfFirst { it ushr 24 > 155 } / side
                val bottom = pixels.indexOfLast { it ushr 24 > 155 } / side
                assertTrue("$age hat $hat phase $phase bounds $top..$bottom", top > 0 && bottom < side - 1)
                val hop = sceneLift(Move.SPIN, phase)
                val height = headroom(age.shape, hat)
                for (room in listOf(211f, 285f, 358f)) {
                    val span = terraceSpan(360f, room, age.shape, hat)
                    val lift = span * hop * availableJump(room, span, height)
                    val mesh = span * (1f - hop * JumpDepth)
                    val above = room - lift - mesh * (Sole - top.toFloat() / side)
                    val below = lift + mesh * (Sole - bottom.toFloat() / side)
                    if (above < -1f || below < -4f) {
                        failures.add("$age hat $hat at $phase room $room top $above bottom $below")
                    }
                }
            }
        }
        assertTrue(failures.take(10).joinToString("\n"), failures.isEmpty())
    }

    @Test fun coveringTheSceneOrPausingStopsFramesAndClearsPendingGestures() {
        val scene = SceneMotion()
        val actions = TerraceActions()
        val owner = object : LifecycleOwner {
            override val lifecycle = LifecycleRegistry(this)
        }
        var visible by mutableStateOf(true)
        var motion by mutableStateOf(true)
        ui.mainClock.autoAdvance = false
        ui.runOnUiThread { owner.lifecycle.currentState = Lifecycle.State.RESUMED }
        ui.setContent {
            CompositionLocalProvider(LocalLifecycleOwner provides owner) {
                SceneClock(scene, visible, motion, actions = actions) {
                    if (!motion) {
                        scene.still(.4f, false)
                        kotlinx.coroutines.awaitCancellation()
                    }
                    while (isActive) withFrameNanos { scene.step(.016f, 0f, .4f) }
                }
            }
        }
        fun advance() = ui.mainClock.advanceTimeBy(128)
        advance()
        ui.runOnIdle {
            assertTrue(scene.time > .68f)
            actions.activate(TerraceItem.PLAY, scene.time, true) { fail("Navigation under sheet") }
            scene.touch(1f)
            scene.drag(.8f, .42f)
            visible = false
        }
        advance()
        val covered = ui.runOnIdle {
            assertFalse(scene.pointer)
            assertFalse(actions.animated)
            assertEquals(0f, scene.yaw, 0f)
            scene.time
        }
        advance()
        ui.runOnIdle {
            assertEquals(covered, scene.time, 0f)
            visible = true
        }
        advance()
        val paused = ui.runOnIdle {
            assertTrue(scene.time > covered)
            owner.lifecycle.currentState = Lifecycle.State.STARTED
            scene.time
        }
        advance()
        ui.runOnIdle {
            assertEquals(paused, scene.time, 0f)
            motion = false
            owner.lifecycle.currentState = Lifecycle.State.RESUMED
        }
        advance()
        val still = ui.runOnIdle { scene.stillRevision }
        advance()
        ui.runOnIdle {
            assertTrue(still > 0)
            assertEquals(still, scene.stillRevision)
            assertEquals(.68f, scene.time, 0f)
            owner.lifecycle.currentState = Lifecycle.State.DESTROYED
        }
    }

    @Test fun aSecondPointerCancelsThePatAndTheNextDragCanChangeDirectionInFlight() {
        val scene = SceneMotion()
        val moves = mutableListOf<Move>()
        ui.setContent {
            Box(Modifier.size(300.dp).pipTouch(scene, false, "Pip", true) { moves.add(it) })
        }
        val pet = ui.onNodeWithTag("pip-stage")
        pet.performTouchInput {
            down(0, center)
            down(1, center + Offset(55f, 0f))
            up(1)
            up(0)
        }
        ui.runOnIdle {
            assertFalse(scene.pointer)
            assertTrue(moves.isEmpty())
        }
        pet.performTouchInput { down(center); moveTo(centerRight - Offset(42f, 0f)) }
        ui.runOnIdle {
            scene.step(.055f, 0f, 0f)
            assertTrue(scene.yaw > 65f)
        }
        pet.performTouchInput { moveTo(centerLeft + Offset(42f, 0f)) }
        ui.runOnIdle {
            scene.step(.075f, 0f, 0f)
            assertTrue(scene.yaw < -65f)
        }
        pet.performTouchInput { up() }
        ui.runOnIdle {
            assertEquals(listOf(Move.SCRATCH), moves)
            assertFalse(scene.pointer)
        }
    }

    @Test fun reactionInksAndGroundContactSurviveActualCanvasTransforms() {
        val surface = createBitmap(360, 800)
        val canvas = Canvas(surface.asImageBitmap())
        val scope = CanvasDrawScope()
        val pixels = IntArray(surface.width * surface.height)
        fun paint(block: DrawScope.() -> Unit) {
            surface.eraseColor(0)
            scope.draw(Density(1f), LayoutDirection.Ltr, canvas, Size(360f, 800f), block = block)
            surface.getPixels(pixels, 0, 360, 0, 0, 360, 800)
        }
        val shapes = SceneShapes()
        val scene = SceneMotion()
        scene.observe(0, Move.IDLE, Mood.BREEZE)
        for (move in listOf(Move.HEART, Move.TAIL, Move.SPIN, Move.WIN)) {
            scene.observe(move.ordinal + 1, move, Mood.BREEZE)
            scene.step(.31f * actionDuration(move), 0f, 0f)
            paint { burst(scene, shapes, 180f, 464f, 298f) }
            val ink = if (move == Move.HEART) DuoRed else DuoYellow
            assertTrue(move.name, pixels.count { it == ink.toArgb() } > 20)
            if (move != Move.TAIL) assertTrue(pixels.any { it == DuoGreen.toArgb() })
        }
        var previousWidth = 0
        for (scale in listOf(.73f, 1f, 1.115f)) {
            paint { contactShadow(180f, 464f, 300f, scale) }
            val top = pixels.indexOfFirst { it ushr 24 > 2 } / 360
            val bottom = pixels.indexOfLast { it ushr 24 > 2 } / 360
            assertEquals(464f, (top + bottom + 1) / 2f, .51f)
            val width = pixels.slice(464 * 360 until 465 * 360).count { it ushr 24 > 2 }
            assertTrue(width > previousWidth)
            previousWidth = width
        }
        for (mood in listOf(Mood.SUN, Mood.RAIN, Mood.STORM)) {
            paint { skyParticles(mood, 3.7f, 0f, true) }
            assertTrue(pixels.all { it == 0 })
            paint { skyParticles(mood, 3.7f, 1f, true) }
            assertTrue(pixels.count { it ushr 24 > 12 } > 80)
        }
    }
}
