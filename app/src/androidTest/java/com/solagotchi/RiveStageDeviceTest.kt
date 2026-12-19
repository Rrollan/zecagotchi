package com.solagotchi

import android.graphics.Color
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.core.graphics.createBitmap
import androidx.core.graphics.get
import androidx.test.platform.app.InstrumentationRegistry
import app.rive.GetBitmapFun
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.delay
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class RiveStageDeviceTest {
    @get:Rule val ui = createComposeRule()

    @Test fun loadingBothFilesPreservesTheScreenAndAnInFlightPress() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val live = mutableStateOf(false)
        val ready = AtomicBoolean()
        var mounts = 0
        var presses = 0
        ui.setContent {
            RiveStage(live.value) {
                CoveControls(false) {
                    val loaded = LocalPipRive.current != null && LocalControls.current != null
                    SideEffect { ready.set(loaded) }
                    DisposableEffect(Unit) {
                        mounts++
                        onDispose {}
                    }
                    Box(Modifier.size(56.dp).testTag("launcher").clickable { presses++ })
                }
            }
        }
        val control = ui.onNodeWithTag("launcher")
        control.performTouchInput { down(center) }
        ui.runOnIdle { live.value = true }
        if (context.canPlayPip()) ui.waitUntil(12_000) { ready.get() }
        control.performTouchInput { up() }
        ui.runOnIdle {
            assertEquals(1, mounts)
            assertEquals(1, presses)
            live.value = false
        }
        ui.runOnIdle {
            assertEquals(1, mounts)
            assertFalse(ready.get())
        }
    }

    @Test fun clearBuffersAndSparseNoiseCannotRetireThePortrait() {
        val bitmap = createBitmap(32, 32)
        try {
            assertFalse(bitmap.hasPipPixels())
            bitmap.eraseColor(Color.BLACK)
            assertFalse(bitmap.hasPipPixels())
            bitmap.eraseColor(Color.TRANSPARENT)
            android.graphics.Canvas(bitmap).drawRect(8f, 8f, 11f, 11f,
                android.graphics.Paint().apply { color = Color.GREEN })
            assertFalse(bitmap.hasPipPixels())
            bitmap.eraseColor(Color.MAGENTA)
            assertTrue(bitmap.hasPipPixels())
        } finally {
            bitmap.recycle()
        }
    }

    @Test fun portraitStaysMountedUntilTheNativeViewCanReplaceIt() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val live = mutableStateOf(false)
        ui.mainClock.autoAdvance = false
        try {
            ui.setContent {
                Box(Modifier.size(172.dp)) {
                    RiveStage(live.value) {
                        RivePip(pet = Pet(), mood = Mood.BREEZE, age = .5f, motion = live.value,
                            turn = { 0f }, look = { 0f },
                            modifier = Modifier.size(172.dp).testTag("native")) {
                            Box(Modifier.size(172.dp).testTag("portrait"))
                        }
                    }
                }
            }
            ui.mainClock.advanceTimeByFrame()
            ui.onNodeWithTag("portrait").assertExists()
            ui.runOnIdle { live.value = true }
            if (context.canPlayPip()) {
                ui.waitUntil(12_000) {
                    ui.mainClock.advanceTimeByFrame()
                    val fallback = ui.onAllNodesWithTag("portrait").fetchSemanticsNodes().isNotEmpty()
                    val native = ui.onAllNodesWithTag("native").fetchSemanticsNodes().isNotEmpty()
                    assertTrue("Neither layer is present", fallback || native)
                    native && !fallback
                }
            }
            ui.runOnIdle { live.value = false }
            ui.mainClock.advanceTimeBy(64)
            ui.onNodeWithTag("portrait").assertExists()
            ui.onNodeWithTag("native").assertDoesNotExist()
        } finally {
            ui.mainClock.autoAdvance = true
        }
    }
}

/** Check the composited Android window, including TextureView. A mounted view can still be clear. */
class PipFirstFrameDeviceTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    private fun checkPip(label: String) {
        ui.waitForIdle()
        // Capture the app window (PixelCopy), not the system launch overlay. This includes
        // the composed TextureView. Never wait for a color match or skip a blank app frame.
        val frame = ui.onRoot().captureToImage().asAndroidBitmap()
        try {
            val w = frame.width
            val h = frame.height
            val step = (w / 180).coerceAtLeast(1)
            var lime = 0
            var scarf = 0
            var samples = 0
            // Exclude the avatar, buttons and portfolio. A shadow or the beach alone cannot pass.
            for (y in h * 21 / 100 until h * 52 / 100 step step) {
                for (x in w / 4 until w * 3 / 4 step step) {
                    val pixel = frame[x, y]
                    val r = Color.red(pixel)
                    val g = Color.green(pixel)
                    val b = Color.blue(pixel)
                    if (g > 130 && r in 60..239 && g > r && b < 95) lime++
                    if (r > 174 && g < 122 && b < 115) scarf++
                    samples++
                }
            }
            assertTrue("$label, lime $lime, scarf $scarf, samples $samples",
                lime in (samples / 42)..(samples * 3 / 5) && scarf > samples / 500)
        } finally {
            frame.recycle()
        }
    }

    @Test fun delayedPixelsKeepPipOnTheBeachBeforeAndAfterOneScannerTap() {
        val context = instrumentation.targetContext
        val captures = AtomicInteger()
        val surfaces = AtomicInteger()
        val starts = AtomicInteger()
        lateinit var garden: Garden
        ui.mainClock.autoAdvance = false
        try {
            ui.runOnUiThread {
                val activity = ui.activity
                garden = Garden(activity).apply { p = p.copy(skin = 0, hat = 0, night = false) }
                activity.setContent {
                    val native = LocalPipRenderer.current
                    val delayed: PipRenderer = remember(native) {
                        { file, instance, modifier, playing, available ->
                            var attach by remember(instance) { mutableStateOf(false) }
                            val current = remember(instance) { AtomicReference<GetBitmapFun?>() }
                            LaunchedEffect(instance) {
                                surfaces.incrementAndGet()
                                // Announce a valid but fully transparent surface one second early.
                                available {
                                    current.get()?.invoke()?.also {
                                        if (it.hasPipPixels()) captures.incrementAndGet()
                                    } ?: createBitmap(24, 24)
                                }
                                delay(1_000)
                                attach = true
                            }
                            if (attach) native(file, instance, modifier, playing) {
                                current.set(it)
                                starts.incrementAndGet()
                            }
                        }
                    }
                    CompositionLocalProvider(LocalPipRenderer provides delayed) { App(garden) }
                }
            }

            repeat(2) { trip ->
                ui.mainClock.advanceTimeBy(80)
                checkPip("entry $trip")
                if (context.canPlayPip()) {
                    ui.waitUntil(12_000) {
                        ui.mainClock.advanceTimeByFrame()
                        surfaces.get() > trip
                    }
                    ui.mainClock.advanceTimeBy(360)
                    checkPip("360 ms $trip")
                    ui.mainClock.advanceTimeBy(560)
                    assertEquals("The surface must still be clear", trip, starts.get())
                    checkPip("920 ms $trip")
                    val before = captures.get()
                    ui.waitUntil(12_000) {
                        ui.mainClock.advanceTimeByFrame()
                        captures.get() > before
                    }
                    ui.mainClock.advanceTimeBy(400)
                    checkPip("live $trip")
                }
                if (trip == 0) {
                    ui.onNodeWithContentDescription(if (garden.ru) "Сканер токена" else "Token scanner")
                        .performClick()
                    ui.mainClock.advanceTimeBy(96)
                    ui.runOnIdle { assertEquals(2, garden.page) }
                    ui.runOnUiThread { ui.activity.onBackPressedDispatcher.onBackPressed() }
                    ui.mainClock.advanceTimeBy(64)
                    ui.runOnIdle { assertEquals(0, garden.page) }
                }
            }
        } finally {
            ui.mainClock.autoAdvance = true
        }
    }
}
