package com.solagotchi

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import kotlin.math.roundToInt
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class MintPassDeviceTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var export: GraphicsLayer
    private val painted = CompletableDeferred<Unit>()
    private val visible = mutableStateOf(true)

    private fun mount(id: MintIdentity, large: Boolean, live: Boolean) {
        val pet = Pet(xp = 25)
        val art = runBlocking { preparePass(context, id, pet, live) }
        assertEquals(if (live) 3 else 1, art.frames.size)
        assertTrue(art.frames.first().let { frame ->
            (0 until frame.height step 8).any { frame.getPixel(frame.width / 2, it) ushr 24 > 0 }
        })
        ui.setContent {
            if (!visible.value) return@setContent
            val scale = if (large) 1.35f else 1f
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, scale)) {
                val layer = rememberGraphicsLayer()
                SideEffect { export = layer }
                Column(Modifier.width(360.dp).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
                    MintPass(id, pet, art, large, live, {}, Modifier.recordPass(layer, painted))
                }
            }
        }
    }

    private fun assertWhiteBorder(bitmap: Bitmap) {
        val side = bitmap.width
        assertEquals(side, bitmap.height)
        val pixels = IntArray(side * side)
        bitmap.getPixels(pixels, 0, side, 0, 0, side, side)
        val margin = side / 13
        for (y in 0 until side) for (x in 0 until side) {
            if (x < margin || x >= side - margin || y < margin || y >= side - margin)
                assertEquals(android.graphics.Color.WHITE, pixels[y * side + x])
        }
    }

    private fun image(tag: String): Bitmap {
        val bitmap = ui.onNodeWithTag(tag, useUnmergedTree = true).captureToImage().asAndroidBitmap()
        return if (bitmap.config == Bitmap.Config.HARDWARE) bitmap.copy(Bitmap.Config.ARGB_8888, false) else bitmap
    }

    @Test fun fullPassAndExportRoundTripAt360DpInRussianWithLargeType() {
        val id = requireNotNull(MintIdentity.from(SKR, "SEEKER"))
        mount(id, large = true, live = false)
        ui.onNodeWithText(id.ticker).assertIsDisplayed()
        ui.onNodeWithTag("mint-ticker", useUnmergedTree = true).assertIsDisplayed()
        ui.onNodeWithContentDescription("Подсветить пропуск").assertDoesNotExist()
        ui.onAllNodes(hasText("$", substring = true) or hasText("%", substring = true),
            useUnmergedTree = true).assertCountEquals(0)
        val layout = mutableListOf<TextLayoutResult>()
        ui.onNodeWithText(id.mint).assertIsDisplayed().performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layout) }
        val text = layout.single()
        assertFalse(text.hasVisualOverflow)
        assertEquals(id.mint.length, text.getLineEnd(text.lineCount - 1))
        assertEquals(id.mint, readMintCode(image("mint-pass")))
        ui.waitUntil(timeoutMillis = 5_000) { painted.isCompleted }
        val data = runBlocking { withContext(Dispatchers.Main) { encodePass(export, id) } }
        val file = File.createTempFile("mint-pass", ".png", context.cacheDir)
        try {
            file.writeBytes(data)
            val png = BitmapFactory.decodeFile(file.absolutePath)
            assertEquals(id.mint, readMintCode(png))
            assertEquals(id.mint, context.readPhoto(Uri.fromFile(file)))
        } finally {
            file.delete()
        }
    }

    @Test fun draggingTheFoilDoesNotTranslateOrResampleTheQr() {
        val id = requireNotNull(MintIdentity.from(JUP, "JUP"))
        ui.mainClock.autoAdvance = false
        try {
            mount(id, large = false, live = true)
            ui.mainClock.advanceTimeBy(420)
            val qr = ui.onNodeWithTag("mint-code", useUnmergedTree = true)
            val start = qr.fetchSemanticsNode().boundsInRoot
            val before = image("mint-code")
            val full = image("mint-pass")
            fun foil(frame: Bitmap): Bitmap = Bitmap.createBitmap(frame, 0, 0, frame.width, 4)
            assertTrue(kotlin.math.abs(start.width - start.height) <= 1f)
            assertEquals(id.mint, readMintCode(before))
            assertWhiteBorder(before)
            val header = ui.onNodeWithTag("mint-header", useUnmergedTree = true)
            header.performTouchInput {
                down(Offset(width * .35f, centerY))
                moveTo(Offset(width * .88f, centerY), 110)
            }
            ui.mainClock.advanceTimeBy(32)
            assertEquals(start, qr.fetchSemanticsNode().boundsInRoot)
            assertTrue(before.sameAs(image("mint-code")))
            val dragged = image("mint-pass")
            assertFalse(foil(full).sameAs(foil(dragged)))
            assertEquals(id.mint, readMintCode(dragged))
            header.performTouchInput { cancel() }
            ui.mainClock.advanceTimeBy(96)
            header.performTouchInput {
                down(Offset(width * .8f, centerY))
                moveTo(Offset(width * .15f, centerY), 100)
            }
            ui.mainClock.advanceTimeBy(48)
            assertEquals(start, qr.fetchSemanticsNode().boundsInRoot)
            assertTrue(before.sameAs(image("mint-code")))
            assertEquals(id.mint, readMintCode(image("mint-pass")))
            header.performTouchInput { up() }
            ui.mainClock.advanceTimeBy(540)
            assertTrue(before.sameAs(image("mint-code")))
            assertTrue("Foil should settle back to rest", foil(full).sameAs(foil(image("mint-pass"))))
        } finally {
            ui.runOnUiThread { visible.value = false }
            ui.mainClock.advanceTimeBy(48)
            ui.mainClock.autoAdvance = true
        }
    }

    @Test fun staticButtonsInBothLanguagesHandleCancellationAndDisabledSaveAt135Percent() {
        var busy by mutableStateOf(false)
        var ru by mutableStateOf(true)
        var saves = 0
        var closes = 0
        ui.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1.35f)) {
                Row(Modifier.width(360.dp).padding(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PassButton(if (ru) "Сохранить PNG" else "Save PNG", true, Modifier.weight(1.35f),
                        motion = false, enabled = !busy) { saves++ }
                    PassButton(if (ru) "Закрыть" else "Close", false, Modifier.weight(1f), motion = false) { closes++ }
                }
            }
        }
        val save = ui.onNodeWithTag("pass-save").assertHeightIsAtLeast(48.dp).assertHasClickAction()
        val close = ui.onNodeWithTag("pass-close").assertHeightIsAtLeast(48.dp).assertHasClickAction()
        assertTrue(save.getUnclippedBoundsInRoot().right <= close.getUnclippedBoundsInRoot().left)
        val text = ui.onNodeWithText("Сохранить PNG", useUnmergedTree = true)
        val place = text.getUnclippedBoundsInRoot()
        save.performTouchInput { down(center); advanceEventTime(160) }
        assertEquals(place, text.getUnclippedBoundsInRoot())
        save.performTouchInput { cancel() }
        ui.runOnIdle { busy = true }
        save.assertIsNotEnabled().performTouchInput { click() }
        ui.runOnIdle { assertEquals(0, saves); busy = false }
        for (russian in listOf(true, false)) {
            ui.runOnIdle { ru = russian }
            for (caption in if (russian) listOf("Сохранить PNG", "Закрыть") else listOf("Save PNG", "Close")) {
                val layout = mutableListOf<TextLayoutResult>()
                ui.onNodeWithText(caption, useUnmergedTree = true).assertIsDisplayed()
                    .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layout) }
                assertEquals(caption, 1, layout.single().lineCount)
                assertFalse(caption, layout.single().isLineEllipsized(0))
            }
            save.performClick()
            close.performClick()
        }
        ui.runOnIdle { assertEquals(2, saves); assertEquals(2, closes) }
    }
}

// Keep the full production sheet and Activity in this test. A cropped Image
// alone cannot detect a modal window clipping the lower finder pattern.
class MintPassWindowTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val store = context.prefs
    private val savedForecast = store.getString("forecast", null)
    private val savedFocus = store.getString("focus", null)

    private fun guestSol() {
        // Supply a fresh, local report so onResume takes the cache path.
        val now = System.currentTimeMillis()
        val forecast = """{"time":$now,"total":1,"coins":[{"mint":"$SOL","symbol":"SOL","price":58.06,"units":1,"spark":[]}]}"""
        store.edit().putString("focus", SOL).putString("forecast", forecast).apply()
    }

    @get:Rule(order = 0)
    val offline = object : org.junit.rules.ExternalResource() {
        override fun before() {
            check(store.getString("watch", null) == null) { "Use a guest test emulator" }
            guestSol()
        }

        override fun after() {
            // A filtered instrumentation run may stop the process immediately after this method.
            // Wait on the runner thread for the guest's original quote to reach disk first.
            check(store.edit().putString("forecast", savedForecast).putString("focus", savedFocus).commit())
            runBlocking { refreshWidget(context)?.join() }
        }
    }

    @get:Rule(order = 1) val ui = createAndroidComposeRule<MainActivity>()

    private fun useResult(mint: String) {
        // Only inject the completed lookup. The real Scout QR action chooses
        // g.share and presents TokenCard. No scan request, watch or XP change.
        ui.runOnIdle {
            val field = MainActivity::class.java.getDeclaredField("g").apply { isAccessible = true }
            val garden = field.get(ui.activity) as Garden
            assertEquals(2, garden.page)
            assertEquals(SOL, garden.report.coins.single().mint)
            garden.editMint(mint)
            garden.seen = Coin(mint, coinBook.getValue(mint).second, 1.0, null)
        }
        ui.onNodeWithText("QR").performScrollTo().performClick()
        awaitPass(mint)
    }

    private fun awaitPass(mint: String) {
        ui.waitUntil(8_000) {
            ui.onAllNodesWithTag("mint-portrait", useUnmergedTree = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        ui.onNodeWithTag("mint-header", useUnmergedTree = true).assertIsDisplayed()
        val inPass = hasAnyAncestor(hasTestTag("mint-pass"))
        ui.onNode(hasText(mint) and inPass, useUnmergedTree = true).assertIsDisplayed()
        ui.onNode(hasText(coinBook.getValue(mint).second) and inPass, useUnmergedTree = true).assertIsDisplayed()
        assertEquals(SOL, context.forecast().coins.single().mint)
        assertEquals(SOL, store.getString("focus", null))
    }

    private data class Shot(val origin: Offset, val square: Bitmap)

    private fun window(mint: String): Shot {
        ui.waitForIdle()
        val qr = ui.onNodeWithTag("mint-code", useUnmergedTree = true).fetchSemanticsNode()
        val origin = qr.positionOnScreen
        val size = qr.size
        val bitmap = checkNotNull(instrumentation.uiAutomation.takeScreenshot())
        val frame = if (bitmap.config == Bitmap.Config.HARDWARE)
            checkNotNull(bitmap.copy(Bitmap.Config.ARGB_8888, false)) else bitmap
        try {
            assertEquals("Whole window", mint, readMintCode(frame))
            assertEquals(size.width, size.height)
            val x = origin.x.roundToInt()
            val y = origin.y.roundToInt()
            assertTrue(x >= 0 && y >= 0 && x + size.width <= frame.width && y + size.height <= frame.height)
            return Shot(origin, Bitmap.createBitmap(frame, x, y, size.width, size.height))
        } finally {
            frame.recycle()
            if (bitmap !== frame) bitmap.recycle()
        }
    }

    @Test fun scoutMintSurvivesRecreationAndTheWholeWindowReadsDuringDrag() {
        val ru = context.russian
        // Home has a continuous idle clock. Only pump the frames needed to leave it.
        ui.mainClock.autoAdvance = false
        try {
            ui.mainClock.advanceTimeBy(128)
            ui.onNodeWithContentDescription(if (ru) "Сканер токена" else "Token scanner").performClick()
            ui.mainClock.advanceTimeBy(96)
        } finally {
            ui.mainClock.autoAdvance = true
        }
        for (mint in listOf(SKR, JUP)) {
            useResult(mint)
            window(mint)
            guestSol()
            ui.activityRule.scenario.recreate()
            awaitPass(mint)
            val before = window(mint)
            val header = ui.onNodeWithTag("mint-header", useUnmergedTree = true)
            header.performTouchInput {
                down(Offset(width * .38f, centerY))
                moveTo(Offset(width * .90f, centerY), 140)
            }
            try {
                val held = window(mint)
                assertEquals(before.origin, held.origin)
                assertTrue("The QR moved or the foil crossed it", before.square.sameAs(held.square))
            } finally {
                header.performTouchInput { cancel() }
            }
            ui.onNodeWithText(if (ru) "Закрыть" else "Close").performScrollTo().performClick()
            ui.waitUntil(6_000) {
                ui.onAllNodesWithTag("mint-code", useUnmergedTree = true).fetchSemanticsNodes().isEmpty()
            }
        }
    }
}
