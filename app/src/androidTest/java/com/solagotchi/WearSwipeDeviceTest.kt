package com.solagotchi

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*

class WearSwipeDeviceTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val prefs = context.getSharedPreferences("wardrobe_device_test", Context.MODE_PRIVATE)

    @Before fun prepare() {
        Stage.resources = context.resources
        assertTrue(prefs.edit().clear().putInt("xp", 24).putInt("hat", 0).putString("name", "Pip")
            .putLong("fed", 119).putStringSet("done", setOf("feed")).commit())
    }

    @After fun clean() { prefs.edit().clear().commit() }

    @Test fun rechecksBothEntitlementsAndWritesOnlyCosmeticsExactlyOnce() = runBlocking {
        var wallet = WalletUiState("active")
        var source = "active"
        val store = WearStore(prefs, { wallet }, { source })
        val style = Look(4, 4)
        val before = prefs.all.toMap()
        assertTrue(store.wear(style) is WearResult.Locked)
        assertTrue(store.wear(Look(3, 0)) is WearResult.Locked)
        assertTrue(store.wear(Look(0, 1)) is WearResult.Locked)
        assertEquals(before, prefs.all)
        assertTrue(prefs.edit().putString("watch", "active").putString("bond", "active")
            .putBoolean("skr", true).commit())
        assertTrue(store.access(wallet, source).allows(style))

        source = "another"
        assertTrue(store.wear(style) is WearResult.Locked)
        source = "active"
        wallet = WalletUiState()
        assertTrue(store.wear(style) is WearResult.Locked)
        wallet = WalletUiState("active")
        assertTrue(prefs.edit().remove("bond").commit())
        assertTrue(store.wear(style) is WearResult.Locked)
        assertTrue(prefs.edit().putString("bond", "active").putLong("fed", 240)
            .putInt("xp", 25).putStringSet("done", setOf("feed", "pat")).commit())
        val latest = prefs.all.toMap()
        val results = List(10) { async(Dispatchers.Default) { store.wear(style) } }.awaitAll()
        assertEquals(1, results.count { it == WearResult.Worn(true) })
        assertEquals(9, results.count { it == WearResult.Worn(false) })
        assertEquals(latest + mapOf("skin" to 4, "hat" to 4), prefs.all)
    }

    @Test fun aFailedDiskWriteRestoresMissingAndExistingKeys() = runBlocking {
        val initial = prefs.all.toMap()
        val failing = object : SharedPreferences by prefs {
            override fun edit(): SharedPreferences.Editor {
                val target = prefs.edit()
                return object : SharedPreferences.Editor by target {
                    override fun putInt(key: String?, value: Int): SharedPreferences.Editor {
                        target.putInt(key, value)
                        return this
                    }
                    override fun commit(): Boolean { target.commit(); return false }
                }
            }
        }
        val store = WearStore(failing, { WalletUiState() }, { null })
        assertEquals(WearResult.Failed, store.wear(Look(1, 2)))
        assertEquals(initial, prefs.all)
    }

    @Test fun thumbRejectsShortPullsCancellationAndTapsAwayFromTheHandle() {
        var confirmed = 0
        var pulses = 0
        ui.setContent {
            Box(Modifier.width(320.dp)) {
                WearSwipe(Look(1, 0), false, false, false, true, { pulses++ }, { confirmed++ })
            }
        }
        val slider = ui.onNodeWithTag("wear-swipe")
        slider.performTouchInput {
            click(center)
            swipe(Offset(centerX, centerY), centerRight, 280)
            down(Offset(centerY, centerY))
            moveTo(Offset(centerY + (width - height) * .74f, centerY))
            up()
        }
        ui.runOnIdle { assertEquals(0, confirmed); assertEquals(0, pulses) }
        slider.performTouchInput {
            down(Offset(centerY, centerY))
            moveTo(Offset(width - centerY, centerY))
            cancel()
        }
        ui.runOnIdle { assertEquals(0, confirmed); assertEquals(1, pulses) }
        slider.performTouchInput {
            down(Offset(centerY, centerY))
            moveTo(Offset(width - centerY, centerY))
            moveTo(center)
            moveTo(Offset(centerY + (width - height) * .82f, centerY))
            up()
        }
        ui.runOnIdle { assertEquals(1, confirmed); assertEquals(2, pulses) }
    }

    @Test fun restrictedSelectionAndRestorationArePreviewOnlyAndCancelDiscardsIt() {
        val pet = Pet(xp = 24, done = setOf("feed"))
        var closed = 0
        val state = StateRestorationTester(ui)
        state.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1.35f)) {
                Column(Modifier.width(320.dp).verticalScroll(rememberScrollState())) {
                    WardrobeEditor(pet, WearAccess(24, false, false), true, false,
                        rememberCoroutineScope(), {}, { 0f }, { closed++ }) { error("Must stay a preview") }
                }
            }
        }
        ui.onNodeWithTag("coat-4").performScrollTo().performClick()
        ui.onNodeWithTag("hat-4").performScrollTo().performClick()
        ui.onNodeWithText("Только примерка").assertExists()
        ui.onNodeWithTag("wear-swipe").assertDoesNotExist()
        state.emulateSavedInstanceStateRestore()
        ui.onNodeWithTag("coat-4").assertIsSelected()
        ui.onNodeWithTag("hat-4").assertIsSelected()
        ui.onNodeWithContentDescription("Повернуть вправо").performScrollTo().performClick()
        ui.onNodeWithContentDescription("Примерка · Ночь · Диджей").performClick()
        ui.onNodeWithText("Сбросить").performScrollTo().performClick()
        ui.onNodeWithTag("coat-0").assertIsSelected()
        ui.onNodeWithTag("coat-1").performScrollTo().performClick()
        ui.onNodeWithText("Отмена").performScrollTo().performClick()
        ui.runOnIdle {
            assertEquals(1, closed)
            assertEquals(Look(0, 0), Look.from(pet))
        }
    }

    @Test fun rapidTapsShareOneWriteAndSuccessRequiresTheCompletedSave() {
        val gate = CompletableDeferred<Unit>()
        var writes = 0
        var equipped by mutableStateOf(Pet(xp = 30))
        ui.setContent {
            Column(Modifier.width(320.dp).verticalScroll(rememberScrollState())) {
                WardrobeEditor(equipped, WearAccess(30, false, false), false, false,
                    rememberCoroutineScope(), {}, { 0f }, {}) { look ->
                    writes++
                    gate.await()
                    equipped = look.preview(equipped)
                    WearResult.Worn(true)
                }
            }
        }
        ui.onNodeWithTag("coat-3").performScrollTo().performClick()
        ui.onNodeWithTag("hat-2").performScrollTo().performClick()
        ui.onNodeWithText("Wear").performScrollTo().performTouchInput { doubleClick() }
        ui.onNodeWithTag("wear-swipe").assertDoesNotExist()
        ui.onNodeWithTag("wear-status").assertIsNotEnabled().assert(hasStateDescription("Saving…"))
        ui.runOnIdle {
            assertEquals(1, writes)
            assertEquals(Look(0, 0), Look.from(equipped))
            gate.complete(Unit)
        }
        ui.onNodeWithTag("wear-status").assertIsNotEnabled().assert(hasStateDescription("Look saved"))
        ui.onNodeWithText("Done").assertHasClickAction()
        assertEquals(Look(3, 2), Look.from(equipped))
        assertEquals(1, writes)
    }

    @Test fun accessCanBeLostAtCommitAndRegainedWhileTheSheetIsOpen() {
        var access by mutableStateOf(WearAccess(0, skr = true, dj = false))
        var calls = 0
        ui.setContent {
            Column(Modifier.width(320.dp).verticalScroll(rememberScrollState())) {
                WardrobeEditor(Pet(), access, false, false, rememberCoroutineScope(), {}, { 0f }, {}) {
                    calls++
                    WearResult.Locked(WearAccess(0, skr = false, dj = false))
                }
            }
        }
        ui.onNodeWithTag("coat-4").performScrollTo().performClick()
        ui.onNodeWithText("Wear").performScrollTo().performClick()
        ui.onNodeWithText("Preview only").assertExists()
        ui.onNodeWithTag("wear-swipe").assertDoesNotExist()
        ui.runOnIdle { access = WearAccess(75, false, false) }
        ui.onNodeWithText("Wear").assertHasClickAction()
        assertEquals(1, calls)
    }

    @Test fun secondFingerCancelsAfterThresholdAndAnAccessibleClickStillWorks() {
        var writes = 0
        ui.setContent {
            WearSwipe(Look(1, 0), true, false, false, false, {}, { writes++ })
        }
        val slider = ui.onNodeWithTag("wear-swipe")
        slider.performTouchInput {
            down(0, Offset(centerY, centerY))
            moveTo(0, Offset(width - centerY, centerY))
            down(1, center)
            up(1)
            up(0)
        }
        assertEquals(0, writes)
        slider.performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        assertEquals(1, writes)
    }

    @Test fun everyTryOnHasADistinctFrameWithoutAlteringTheSource() = runBlocking {
        val pet = Pet(xp = 25)
        val frame = Bitmap.createBitmap(336, 336, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(frame.width * frame.height)
        val signatures = mutableSetOf<Int>()
        for (index in 0..29) {
            val preview = Look.restore(index).preview(pet)
            Stage.frame(frame, preview, Mood.BREEZE, .74f)
            assertFalse(Stage.fallback)
            frame.getPixels(pixels, 0, frame.width, 0, 0, frame.width, frame.height)
            assertTrue(signatures.add(pixels.contentHashCode()))
        }
        assertEquals(30, signatures.size)
        assertEquals(Look(0, 0), Look.from(pet))
    }

    @Test fun aSingleAccessibleConfirmationAt360DpAnd135PercentInBothLanguages() {
        var ru by mutableStateOf(true)
        var motion by mutableStateOf(true)
        ui.mainClock.autoAdvance = false
        ui.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1.35f)) {
                Column(Modifier.width(360.dp).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
                    WardrobeEditor(Pet(), WearAccess(25, false, false), ru, motion,
                        rememberCoroutineScope(), {}, { 0f }, {}) { error("Switching language must not save") }
                }
            }
        }
        ui.mainClock.advanceTimeBy(100)
        ui.onNodeWithTag("coat-1").performClick()
        for (russian in listOf(true, false)) {
            val label = if (russian) "Надеть" else "Wear"
            val description = if (russian) "Надеть выбранный образ" else "Wear this look"
            ui.runOnIdle { ru = russian; motion = true }
            ui.mainClock.advanceTimeBy(220)
            ui.onAllNodesWithTag("wear-swipe").assertCountEquals(1)
            ui.onNodeWithContentDescription(description).assertHasClickAction().assertIsEnabled()
            ui.onNodeWithText(label).assertDoesNotExist()
            ui.onNodeWithText(if (russian) "Отмена" else "Cancel").assertHasClickAction()
            ui.runOnIdle { motion = false }
            ui.mainClock.advanceTimeBy(100)
            ui.onNodeWithTag("wear-swipe").assertDoesNotExist()
            ui.onNodeWithContentDescription(description).assertDoesNotExist()
            ui.onAllNodesWithText(label).assertCountEquals(1)
            ui.onNodeWithText(label).assertHasClickAction()
        }
        ui.runOnIdle { motion = true }
        ui.onNodeWithTag("hat-4").performClick()
        ui.mainClock.advanceTimeBy(200)
        ui.onNodeWithText("Preview only").assertExists()
        ui.onNodeWithText("Wear").assertDoesNotExist()
        ui.onNodeWithTag("wear-swipe").assertDoesNotExist()
    }

    @Test fun fourRapidStepsReachTheBackAndDraggingDismissesTheHintAcrossRestoration() {
        val restore = StateRestorationTester(ui)
        ui.mainClock.autoAdvance = false
        restore.setContent {
            Column(Modifier.width(360.dp).verticalScroll(rememberScrollState())) {
                WardrobeEditor(Pet(), WearAccess(0, false, false), false, true,
                    rememberCoroutineScope(), {}, { 0f }, {}) { error("Turning is preview only") }
            }
        }
        ui.mainClock.advanceTimeBy(120)
        val model = ui.onNodeWithContentDescription("Preview · Mint · Bare")
        ui.onNodeWithText("360°").assertExists()
        model.assert(hasStateDescription("Front"))
        repeat(4) {
            ui.onNodeWithContentDescription("Turn right").performClick()
            ui.mainClock.advanceTimeBy(50)
        }
        ui.mainClock.advanceTimeBy(740)
        model.assert(hasStateDescription("Back"))
        ui.onNodeWithText("360°").assertDoesNotExist()
        restore.emulateSavedInstanceStateRestore()
        ui.mainClock.advanceTimeBy(150)
        model.assert(hasStateDescription("Back"))
        ui.onNodeWithText("360°").assertDoesNotExist()
        repeat(4) { ui.onNodeWithContentDescription("Turn left").performClick() }
        ui.mainClock.advanceTimeBy(740)
        model.assert(hasStateDescription("Front"))
        model.performTouchInput {
            down(center)
            moveTo(Offset(width * .88f, centerY), 80L)
        }
        ui.mainClock.advanceTimeBy(64)
        model.assert(!hasStateDescription("Front"))
        model.performTouchInput { cancel() }
        model.performClick()
        ui.mainClock.advanceTimeBy(660)
        model.assert(hasStateDescription("Front"))
    }

    @Test fun crossingTheThresholdReversesBeforeReleaseAndSuccessWaitsForDisk() {
        var saving by mutableStateOf(false)
        var worn by mutableStateOf(false)
        var calls = 0
        var buzzes = 0
        ui.mainClock.autoAdvance = false
        ui.setContent {
            WearSwipe(Look(2, 1), true, saving, worn, true, { buzzes++ }) {
                calls++
                saving = true
            }
        }
        ui.mainClock.advanceTimeBy(100)
        val slider = ui.onNodeWithTag("wear-swipe")
        slider.performTouchInput {
            down(Offset(centerY, centerY))
            moveTo(Offset(centerY + (width - height) * .78f, centerY))
        }
        ui.mainClock.advanceTimeBy(210)
        slider.assert(hasStateDescription("Отпусти"))
        assertEquals(0, calls)
        slider.performTouchInput { moveTo(center) }
        ui.mainClock.advanceTimeBy(140)
        slider.assert(hasStateDescription("Сдвинь вправо"))
        assertEquals(0, calls)
        slider.performTouchInput {
            moveTo(Offset(width - centerY, centerY))
            up()
        }
        ui.mainClock.advanceTimeBy(390)
        assertEquals(1, buzzes)
        assertEquals(1, calls)
        slider.assert(hasStateDescription("Сохраняем…")).assertIsNotEnabled()
        ui.runOnIdle { saving = false; worn = true }
        ui.mainClock.advanceTimeBy(420)
        slider.assert(hasStateDescription("Надето")).assertIsNotEnabled()
    }
}
