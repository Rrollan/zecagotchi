package com.solagotchi

import android.nfc.NdefMessage
import android.nfc.NdefRecord
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test

class ScoutTagTest {
    private fun roundTrip(record: NdefRecord): String? {
        val bytes = NdefMessage(arrayOf(record)).toByteArray()
        return NdefMessage(bytes).records.first().scoutValue()
    }
    private fun text(bytes: ByteArray) =
        NdefRecord(NdefRecord.TNF_WELL_KNOWN, NdefRecord.RTD_TEXT, null, bytes)

    @Test fun textUriAndPlainTextCarryOnlyTheMintToLookup() {
        val utf16 = byteArrayOf(0x82.toByte()) + "ru".toByteArray() + JUP.toByteArray(Charsets.UTF_16)
        assertEquals(JUP, roundTrip(text(utf16)))
        assertEquals(SKR, roundTrip(NdefRecord.createTextRecord("en", SKR)))
        assertEquals(JUP, roundTrip(NdefRecord.createMime("text/plain", JUP.toByteArray())))
        val uri = roundTrip(NdefRecord.createUri("https://solscan.io/token/$SKR?source=nfc"))
        assertEquals(SKR, mintFrom(requireNotNull(uri)))
        val other = roundTrip(NdefRecord.createUri("https://example.invalid/$SKR"))
        assertNull(mintFrom(requireNotNull(other)))
    }

    @Test fun noAddressIsReadFromTruncatedTextOrBinaryData() {
        for (invalid in listOf(byteArrayOf(), byteArrayOf(63, 1), byteArrayOf(-128, 2),
            byteArrayOf(64) + SKR.toByteArray())) {
            assertNull(roundTrip(text(invalid)))
        }
        assertNull(roundTrip(NdefRecord.createMime("image/png", SKR.toByteArray())))
    }
}

class ScoutDeviceTest {
    @get:Rule val ui = createComposeRule()

    private val skr = Coin(SKR, "SKR", .00845678, null, reserve = null)
    private var input by mutableStateOf("")
    private var step by mutableStateOf<ScoutStep>(ScoutStep.Idle)
    private var russian by mutableStateOf(true)
    private val calls = mutableListOf<String>()

    @Before fun prepare() {
        Stage.resources = InstrumentationRegistry.getInstrumentation().targetContext.resources
        val actions = ScoutActions(
            camera = { calls += "camera" }, gallery = { calls += "gallery" },
            nfc = { calls += "nfc"; step = ScoutStep.Listening() },
            edit = { input = it; step = ScoutStep.Idle },
            inspect = { calls += it; input = it; step = ScoutStep.Searching },
            watch = { calls += "watch ${it.mint}" }, pass = { calls += "pass ${it.mint}" },
            open = { calls += it })
        ui.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1.35f)) {
                Column(Modifier.width(328.dp).verticalScroll(rememberScrollState())) {
                    ScoutPage(Pet(), russian, input, step, motion = false, actions)
                }
            }
        }
    }

    private fun oneLine(text: String) {
        val node = ui.onNodeWithText(text, useUnmergedTree = true)
        val results = mutableListOf<TextLayoutResult>()
        node.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
        val layout = results.single()
        assertEquals(text, 1, layout.lineCount)
        assertFalse(text, layout.isLineEllipsized(0))
        assertEquals(text, text.length, layout.getLineEnd(0, visibleEnd = true))
        // Centered paragraphs can have a non-zero origin in Compose's text semantics.
        val width = layout.getLineRight(0) - layout.getLineLeft(0)
        assertTrue("$text width $width in ${layout.size}", width <= layout.size.width + 1)
        val label = node.fetchSemanticsNode().boundsInRoot
        val target = ui.onNodeWithText(text).fetchSemanticsNode().boundsInRoot
        assertTrue("$text outside button", label.left >= target.left && label.right <= target.right)
    }

    @Test fun compactPhoneHasDistinctSingleLineActionsAndCancelledPressDoesNothing() {
        for (ru in listOf(true, false)) {
            ui.runOnIdle { russian = ru }
            val buttons = if (ru) listOf("Скан QR", "Галерея", "Метка NFC", "Проверить", "SKR", "JUP")
                else listOf("Scan QR", "Photos", "NFC tag", "Inspect", "SKR", "JUP")
            for (label in buttons) {
                oneLine(label)
                ui.onNodeWithText(label).assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp)
            }
        }
        ui.onNodeWithText("Inspect").assertIsNotEnabled()
        ui.onNodeWithText("SKR").performTouchInput { down(center); advanceEventTime(100); cancel() }
        ui.runOnIdle { assertTrue(calls.isEmpty()) }
        ui.onNodeWithText("Scan QR").performClick()
        ui.onNodeWithText("Photos").performClick()
        ui.onNodeWithText("NFC tag").performClick()
        ui.onNodeWithText("Stop").assertHasClickAction()
        ui.runOnIdle { assertEquals(listOf("camera", "gallery", "nfc"), calls) }
    }

    @Test fun inspectedAddressAndRescanToolsFitWithoutChangingTheValue() {
        for (ru in listOf(true, false)) {
            ui.runOnIdle {
                input = SKR
                step = ScoutStep.Result(skr)
                russian = ru
            }
            val tools = if (ru) listOf("Камера", "Фото", "NFC", "Следить", "QR")
                else listOf("Scan QR", "Photos", "NFC", "Watch", "QR")
            tools.forEach { oneLine(it) }
            val lines = mutableListOf<TextLayoutResult>()
            ui.onNode(hasSetTextAction()).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(lines) }
            assertEquals(2, lines.single().lineCount)
            ui.runOnIdle { assertEquals(SKR, input) }
            ui.onNodeWithText("QR").performScrollTo().performClick()
            ui.runOnIdle { assertEquals("pass $SKR", calls.last()) }
        }
    }

    @Test fun sourceFailureAndEditCannotExposeOldActionsAndQrNeverSelectsWatch() {
        ui.onNodeWithText("SKR").performClick()
        ui.onNodeWithText("Отмена").assertHasClickAction()
        ui.onNodeWithText("QR").assertDoesNotExist()
        ui.runOnIdle { step = ScoutStep.Result(skr) }
        ui.onNodeWithText("Нет данных о ликвидности.").assertExists()
        ui.onNodeWithText("Пул · 24 ч", substring = true).assertDoesNotExist()
        ui.onNodeWithText("QR").performScrollTo().performClick()
        ui.runOnIdle {
            assertEquals(listOf(SKR, "pass $SKR"), calls)
            step = ScoutStep.Problem(ScoutProblem.NFC_MISSING)
        }
        ui.onNodeWithText(ScoutProblem.NFC_MISSING.text(true)).assertExists()
        ui.onNodeWithText("Следить").assertDoesNotExist()
        ui.onNodeWithText("QR").assertDoesNotExist()
        ui.onNodeWithContentDescription("Очистить адрес").performScrollTo().performClick()
        ui.onNodeWithText(ScoutProblem.NFC_MISSING.text(true)).assertDoesNotExist()
        ui.onNodeWithText("Проверить").assertIsNotEnabled()
    }

    @Test fun keyboardSearchUsesOnlyCurrentTextAndNamedRetryKeepsIt() {
        ui.runOnIdle { russian = false }
        val field = ui.onNode(hasSetTextAction())
        field.performTextInput(JUP)
        field.performImeAction()
        ui.runOnIdle {
            assertEquals(listOf(JUP), calls)
            step = ScoutStep.Problem(ScoutProblem.MARKET)
        }
        ui.onNodeWithText("Retry").performClick()
        ui.runOnIdle {
            assertEquals(listOf(JUP, JUP), calls)
            step = ScoutStep.Result(Coin(JUP, "JUP", .42, -.0033, reserve = 600.0))
        }
        ui.onNodeWithText("Pool · 24h  -0.0033%").assertExists()
        ui.onNodeWithText("Low reserves.", substring = true).assertExists()
        ui.onNodeWithText("Open pools  ↗").assertDoesNotExist()
        field.performScrollTo().performTextClearance()
        ui.onNodeWithText("Watch").assertDoesNotExist()
    }
}
