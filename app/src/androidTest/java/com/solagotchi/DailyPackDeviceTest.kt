package com.solagotchi

import android.content.Context
import android.content.SharedPreferences
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*

class DailyPackDeviceTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val prefs = context.getSharedPreferences("drop_device_test", Context.MODE_PRIVATE)

    @Before fun prepare() {
        Stage.resources = context.resources
        assertTrue(prefs.edit().clear().putInt("xp", 45).putString("name", "Pip").commit())
    }

    @After fun clean() { prefs.edit().clear().commit() }

    @Test fun demoIsReadOnlyAndConcurrentClaimsPersistOneCardPerLocalDay() = runBlocking {
        val initial = prefs.all.toMap()
        var day = 100L
        var quests = setOf("feed", "pat", "unknown")
        var rolls = 0
        fun store() = DropStore(prefs, { quests }, { day }) { rolls++; 0 }
        val preview = store().claim(day, true) as DropResult.Ready
        assertFalse(preview.fresh)
        assertEquals(0, preview.album.collected)
        assertEquals(DropResult.NotReady, store().claim(day))
        assertEquals(initial, prefs.all)
        quests += "read"
        val calls = List(12) { async(Dispatchers.Default) { store().claim(day) as DropResult.Ready } }.awaitAll()
        assertEquals(1, rolls)
        assertEquals(1, calls.count { it.fresh })
        assertEquals(1, calls.map { it.receipt }.toSet().size)
        assertEquals(calls.first().receipt, store().load()[day])
        day++
        assertEquals(DropResult.NewDay, store().claim(100))
        assertTrue((store().claim(day) as DropResult.Ready).fresh)
        day--
        quests = emptySet()
        assertFalse((store().claim(day) as DropResult.Ready).fresh)
        assertEquals(2, store().load().collected)
        assertEquals(2, rolls)
        assertTrue(AlbumKey.startsWith("pip_drop_"))
        assertEquals(initial, prefs.all - AlbumKey)
    }

    @Test fun midnightDuringDrawAndDiskFailureNeverReportSuccess() = runBlocking {
        var today = 800L
        val done = setOf("read", "feed", "pat")
        val store = DropStore(prefs, { done }, { today }) { today++; 1 }
        assertEquals(DropResult.NewDay, store.claim(today))
        assertFalse(prefs.contains(AlbumKey))

        val failing = object : SharedPreferences by prefs {
            override fun edit(): SharedPreferences.Editor {
                val delegate = prefs.edit()
                return object : SharedPreferences.Editor by delegate {
                    override fun putStringSet(key: String?, values: MutableSet<String>?): SharedPreferences.Editor {
                        delegate.putStringSet(key, values)
                        return this
                    }
                    override fun commit(): Boolean { delegate.commit(); return false }
                }
            }
        }
        val failed = DropStore(failing, { done }, { today }).claim(today)
        assertEquals(DropResult.Failed, failed)
        assertNull(store.load()[today])
        assertFalse(prefs.contains(AlbumKey))
    }

    @Test fun unreadableLedgerIsPreservedInsteadOfAwardingAnotherCard() = runBlocking {
        assertTrue(prefs.edit().putString(AlbumKey, "unrecognized format").commit())
        val store = DropStore(prefs, { setOf("feed", "pat", "read") }, { 32 })
        assertFalse(store.load().readable)
        assertEquals(DropResult.Failed, store.claim(32))
        assertEquals("unrecognized format", prefs.getString(AlbumKey, null))
    }

    @Test fun springCancelsAndThresholdOnlyPulsesOncePerGesture() {
        val seam = CollectionPull()
        var pulses = 0
        var openings = 0
        ui.setContent {
            Box(Modifier.size(288.dp, 95.dp).testTag("tear")
                .tearEdge(seam, true, { pulses++ }, { openings++ }))
        }
        val edge = ui.onNodeWithTag("tear")
        edge.performTouchInput {
            down(Offset(.1f * width, centerY))
            moveTo(Offset(.36f * width, centerY))
            up()
        }
        ui.runOnIdle {
            assertEquals(0f, seam.progress, 0f)
            assertEquals(0, pulses)
            assertEquals(0, openings)
        }
        edge.performTouchInput {
            down(Offset(.09f * width, centerY))
            moveTo(Offset(.87f * width, centerY))
            cancel()
        }
        ui.runOnIdle {
            assertEquals(0f, seam.progress, 0f)
            assertEquals(1, pulses)
            assertEquals(0, openings)
        }
        edge.performTouchInput {
            down(Offset(.1f * width, centerY))
            moveTo(Offset(.83f * width, centerY))
            moveTo(Offset(.27f * width, centerY))
            moveTo(Offset(.76f * width, centerY))
            up()
        }
        ui.runOnIdle {
            assertEquals(2, pulses)
            assertEquals(1, openings)
        }
    }

    @Test fun doubleTapWaitsForPersistenceAndRestorationOnlyReadsTheReceipt() {
        val state = StateRestorationTester(ui)
        val book = mutableStateOf(DropAlbum())
        val proceed = CompletableDeferred<Unit>()
        var writes = 0
        state.setContent {
            DailyPack(Pet(), false, 19L, book.value, false, null, { 0f }, {}, { day, demo ->
                assertFalse(demo)
                writes++
                proceed.await()
                val claim = DropReceipt(day, Edition.SAKURA, false)
                book.value = DropAlbum(setOf(claim.encode()))
                DropResult.Ready(claim, book.value, true)
            }, {})
        }
        ui.onNodeWithText("Open").performTouchInput { doubleClick() }
        ui.onNodeWithText("Saving the card…").assertExists()
        ui.onNodeWithText("Sakura").assertDoesNotExist()
        ui.runOnIdle { assertEquals(1, writes); proceed.complete(Unit) }
        ui.onNodeWithText("Sakura").assertExists()
        ui.waitUntil(5_000) {
            ui.onAllNodesWithText("1 / 6").fetchSemanticsNodes().size == 1
        }
        ui.onNodeWithText("1 / 6").assertIsDisplayed()
        state.emulateSavedInstanceStateRestore()
        ui.onNodeWithText("In your collection").assertExists()
        ui.onNodeWithText("Open").assertDoesNotExist()
        assertEquals(1, writes)
    }

    @Test fun leavingDuringRevealDoesNotResumeTheAnimationOrWriteTwice() {
        var calls = 0
        ui.setContent {
            DailyPack(Pet(), true, 88L, DropAlbum(), true, null, { 0f }, {}, { day, sample ->
                calls++
                assertTrue(sample)
                DropResult.Ready(DropReceipt(day, Edition.TIDE, false), DropAlbum(), false)
            }, {})
        }
        ui.mainClock.autoAdvance = false
        ui.onNodeWithText("Открыть").performClick()
        ui.mainClock.advanceTimeBy(220L)
        ui.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        ui.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        ui.mainClock.autoAdvance = true
        ui.onNodeWithText("Волна").assertExists()
        ui.onNodeWithText("0 / 6").assertExists()
        ui.onNodeWithText("Пропустить").assertDoesNotExist()
        ui.onNodeWithText("Готово").assertHasClickAction()
        assertEquals(1, calls)
    }

    @Test fun englishEditionsHaveSixDistinctPrintsAndFitSmallScreens() {
        val selected = mutableStateOf(Edition.MINT)
        val prints = mutableSetOf<Int>()
        ui.setContent {
            val edition = selected.value
            key(edition) {
                CollectionCard(edition, Pet(), false, { 1f }, { Offset.Zero },
                    Modifier.size(222.dp, 315.dp))
            }
        }
        for (edition in Edition.entries) {
            ui.runOnIdle { selected.value = edition }
            ui.waitUntil(8000) {
                ui.onAllNodesWithTag("pack-portrait", useUnmergedTree = true).fetchSemanticsNodes().size == 1
            }
            ui.onNodeWithText(edition.title(false)).assertIsDisplayed()
            ui.onNodeWithText(edition.foil.title(false)).assertIsDisplayed()
            val portrait = ui.onNodeWithTag("pack-portrait",useUnmergedTree=true).captureToImage().asAndroidBitmap()
            // Sample only the printed illustration. The rarity and frame must not affect uniqueness.
            val pixels = IntArray(64) { i ->
                portrait.getPixel((i%8+1)*portrait.width/9,(i/8+1)*portrait.height/9)
            }
            assertTrue(prints.add(pixels.contentHashCode()))
            if (InstrumentationRegistry.getArguments().getString("dailyArt") == "yes") {
                val image = ui.onNodeWithTag("collection-art",useUnmergedTree=true).captureToImage().asAndroidBitmap()
                context.openFileOutput("english-${edition.name}.png", Context.MODE_PRIVATE).use {
                    image.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
                }
            }
        }
    }

    @Test fun allCardFacesKeepTheirNamesAndRarityAtLargeType() {
        val selected = mutableStateOf(Edition.MINT)
        val ages = listOf(0, 25, 100, 300, 0, 300)
        val current = mutableStateOf(0)
        ui.setContent {
            val edition = selected.value
            key(edition, current.value) {
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1.35f)) {
                    CollectionCard(edition, Pet(xp = ages[current.value]), true, { 1f }, { Offset.Zero },
                        Modifier.size(245.dp, 347.dp))
                }
            }
        }
        for (edition in Edition.entries) {
            ui.runOnIdle { selected.value = edition; current.value = edition.ordinal }
            ui.waitUntil(5000) {
                ui.onAllNodesWithTag("pack-portrait", useUnmergedTree = true).fetchSemanticsNodes().size == 1
            }
            val art = ui.onNodeWithTag("collection-art", useUnmergedTree = true)
            val bounds = art.fetchSemanticsNode().boundsInRoot
            for (word in listOf(edition.title(true), edition.foil.title(true))) {
                val label = ui.onNodeWithText(word)
                val box = label.fetchSemanticsNode().boundsInRoot
                assertTrue("$word outside card", bounds.contains(box.center))
                val lines = mutableListOf<TextLayoutResult>()
                label.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(lines) }
                val layout = lines.single()
                // A centered paragraph can span the card. Check the glyph run itself.
                assertEquals(1, layout.lineCount)
                assertFalse(layout.isLineEllipsized(0))
                assertEquals(word.length, layout.getLineEnd(0, visibleEnd = true))
                assertTrue("$word clipped", layout.getLineRight(0) - layout.getLineLeft(0) <= box.width + 1f)
                assertTrue(box.left >= bounds.left && box.right <= bounds.right && box.bottom <= bounds.bottom)
            }
            if (InstrumentationRegistry.getArguments().getString("dailyArt") == "yes") {
                val image = art.captureToImage().asAndroidBitmap()
                context.openFileOutput("daily-${edition.name}.png", Context.MODE_PRIVATE).use {
                    image.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
                }
            }
        }
    }

    @Test fun aFailureNeverShowsSuccessAndTheNextPressCanRetry() {
        var attempts = 0
        ui.setContent {
            DailyPack(Pet(), false, 7, DropAlbum(), false, null, { 0f }, {}, { day, _ ->
                attempts++
                if (attempts == 1) DropResult.Failed
                else {
                    val entry = DropReceipt(day, Edition.MANGO, false)
                    DropResult.Ready(entry, DropAlbum(setOf(entry.encode())), true)
                }
            }, {})
        }
        ui.onNodeWithText("Open").performClick()
        val failure = "Couldn’t save the card. Try again."
        val success = "In your collection"
        ui.onNodeWithText(failure).assertIsDisplayed()
        ui.onNodeWithText("Mango").assertDoesNotExist()
        ui.onNodeWithText(success).assertDoesNotExist()
        ui.runOnIdle { assertEquals(1, attempts) }

        ui.onNodeWithText("Open").performClick()
        // Compose may be idle while the GL worker is still preparing the portrait.
        // The final caption appears only after the turn finishes, also with motion off.
        ui.waitUntil(5_000) {
            ui.onAllNodesWithText(success).fetchSemanticsNodes().size == 1
        }
        ui.onNodeWithText(success).assertIsDisplayed()
        ui.onNodeWithText("Mango").assertIsDisplayed()
        ui.onNodeWithText("Done").assertIsDisplayed().assertHasClickAction()
        ui.onNodeWithText("Skip").assertDoesNotExist()
        ui.onNodeWithText(failure).assertDoesNotExist()
        ui.runOnIdle { assertEquals(2, attempts) }
    }

    @Test fun rewardHasAPortraitDuringTheTurnAndSkipDoesNotIssueAnotherReceipt() {
        var claims = 0
        ui.setContent {
            DailyPack(Pet(xp = 25), false, 31L, DropAlbum(), false, null, { 0f }, {}, { day, _ ->
                claims++
                val saved = DropReceipt(day, Edition.MANGO, false)
                DropResult.Ready(saved, DropAlbum(setOf(saved.encode())), true)
            }, {})
        }
        ui.waitForIdle()
        if (android.animation.ValueAnimator.areAnimatorsEnabled()) {
            ui.mainClock.autoAdvance = false
            ui.onNodeWithTag("pack-seam").performSemanticsAction(SemanticsActions.OnClick)
            ui.mainClock.advanceTimeBy(32L)
            ui.onNodeWithText("Opening…").assertExists()
            val portrait = hasTestTag("pack-portrait") and hasAnyAncestor(hasTestTag("collection-art"))
            ui.waitUntil(5_000) {
                ui.mainClock.advanceTimeByFrame()
                ui.onAllNodes(portrait, useUnmergedTree = true).fetchSemanticsNodes().size == 1
            }
            ui.mainClock.advanceTimeBy(325)
            ui.onNode(portrait, useUnmergedTree = true).assertIsDisplayed()
            ui.onNodeWithText("Opening…").assertIsDisplayed()
            ui.onNodeWithText("Skip").performClick()
            ui.mainClock.autoAdvance = true
        } else {
            ui.onNodeWithText("Open").performClick()
        }
        ui.onNodeWithText("Mango").assertIsDisplayed()
        ui.onNodeWithText("Done").assertHasClickAction()
        ui.onNodeWithText("Skip").assertDoesNotExist()
        assertEquals(1, claims)
    }

    @Test fun phoneGiftKeepsOneActionAtTheGoalAndWhenReopeningACollectedCard() {
        val ru = mutableStateOf(true)
        val count = mutableStateOf(0)
        val collected = mutableStateOf<Edition?>(null)
        var taps = 0
        ui.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1.35f)) {
                Column(Modifier.width(328.dp)) {
                    DropBanner(Pet(), count.value, collected.value, true, ru.value, false) { taps++ }
                }
            }
        }
        for (russian in listOf(true, false)) {
            ui.runOnIdle {
                ru.value = russian
                count.value = 0
                collected.value = null
            }
            for (step in listOf(0, 2, 3, 5)) {
                ui.runOnIdle { count.value = step }
                val total = "${minOf(3, step)}/3"
                val banner = ui.onNodeWithText(total).assertIsDisplayed()
                val action = if (russian) "Открыть" else "Open"
                if (step < 3) {
                    banner.assertHasNoClickAction()
                    ui.onNodeWithText(action).assertDoesNotExist()
                } else {
                    banner.assertHasClickAction().assert(hasText(action))
                    ui.onAllNodes(hasClickAction()).assertCountEquals(1)
                    banner.performTouchInput { down(center); cancel() }
                    if (step == 3) banner.performClick()
                }
            }
            ui.runOnIdle { collected.value = Edition.MIDNIGHT }
            ui.onNodeWithText("3/3").assertDoesNotExist()
            ui.onNodeWithText(if (russian) "Посмотреть" else "View card").assertIsDisplayed().performClick()
            ui.onAllNodes(hasClickAction()).assertCountEquals(1)
        }
        ui.runOnIdle { assertEquals(4, taps) }
    }

    @Test fun previewButtonAndRestoringTheResultNeverSaveAReceipt() {
        val before = prefs.all.toMap()
        val store = DropStore(prefs, { quests.keys }, { 81L }) { error("Preview must not roll") }
        val restoration = StateRestorationTester(ui)
        var requests = 0
        restoration.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1.35f)) {
                DailyPack(Pet(), true, 81L, DropAlbum(), true, null, { 0f }, {}, { day, demo ->
                    requests++
                    check(demo)
                    store.claim(day, demo)
                }, {})
            }
        }
        ui.onNodeWithText("Без награды").assertIsDisplayed()
        ui.onNodeWithText("Открыть").assertHasClickAction().performClick()
        ui.waitUntil(10_000) {
            ui.onAllNodesWithText("Готово").fetchSemanticsNodes().size == 1
        }
        ui.onNodeWithText("Волна").assertIsDisplayed()
        restoration.emulateSavedInstanceStateRestore()
        ui.onNodeWithText("Готово").assertIsDisplayed()
        ui.onNodeWithText("0 / 6").assertIsDisplayed()
        ui.onNodeWithText("Открыть").assertDoesNotExist()
        ui.runOnIdle { assertEquals(1, requests) }
        assertEquals(before, prefs.all)
    }

    @Test fun questExposesEitherTheXpRewardOrTheCompletedStateInBothLanguages() {
        val done = mutableStateOf(false)
        val ru = mutableStateOf(true)
        var launched = 0
        ui.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1.35f)) {
                Box(Modifier.width(328.dp)) {
                    QuestRow(if (ru.value) "Погладить или встряхнуть" else "Pet or shake", "heart",
                        DuoRedTint, done.value, 10, ru.value, true) { launched++ }
                }
            }
        }
        for (russian in listOf(true, false)) {
            ui.runOnIdle {
                ru.value = russian
                done.value = false
            }
            val quest = ui.onNodeWithText(if (russian) "Погладить или встряхнуть" else "Pet or shake")
            quest.assert(hasText("+10 XP")).assertHasClickAction()
                .assert(hasStateDescription(if (russian) "Осталось выполнить" else "To do"))
                .performClick()
            ui.runOnIdle { done.value = true }
            ui.onNodeWithText("+10 XP").assertDoesNotExist()
            quest.assert(hasStateDescription(if (russian) "Выполнено" else "Complete"))
                .assertHeightIsAtLeast(48.dp)
        }
        ui.runOnIdle { assertEquals(2, launched) }
    }
}

class GrowthAlbumDeviceTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()

    @Before fun prepare() {
        Stage.resources = InstrumentationRegistry.getInstrumentation().targetContext.resources
    }

    @Composable
    private fun CompactPage(pet: Pet, ru: Boolean, motion: Boolean, tick: () -> Unit) {
        CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1.35f)) {
            // 360 dp window minus the same horizontal insets as StandardPage.
            Column(Modifier.width(328.dp).verticalScroll(rememberScrollState())) {
                GrowthAlbum(pet, ru, motion, tick)
            }
        }
    }

    @Test fun cancelledCoverDoesNotOpenAndRestoringAnOpenTimelineDoesNotActAgain() {
        val restore = StateRestorationTester(ui)
        var count = 0
        restore.setContent { CompactPage(Pet(), false, true) { count++ } }
        val cover = ui.onNode(hasText("Growth album") and hasClickAction())
        cover.assert(hasStateDescription("Collapsed"))
            .assert(hasText("Hatchling")).assert(hasText("25 XP to go"))
        cover.performTouchInput { down(center); advanceEventTime(140); cancel() }
        cover.assert(hasStateDescription("Collapsed"))
        ui.onNodeWithText("Feed and pet Pip").assertDoesNotExist()
        ui.runOnIdle { assertEquals(0, count) }
        cover.performTouchInput { click() }
        cover.assert(hasStateDescription("Expanded"))
        ui.onNodeWithText("Feed and pet Pip").assertIsDisplayed()
        restore.emulateSavedInstanceStateRestore()
        cover.assert(hasStateDescription("Expanded"))
        ui.onNodeWithText("Current").assert(hasText("Hatchling"))
        ui.runOnIdle { assertEquals(1, count) }
    }

    @Test fun feedFromWidgetUpdatesAnOpenTimelineAndMemoryIsReadOnly() {
        val first = Pet().earn("pat")
        val pet = mutableStateOf(first)
        ui.setContent { CompactPage(pet.value, true, false) {} }
        val cover = ui.onNode(hasText("Альбом роста") and hasClickAction())
        cover.assert(hasText("Малыш")).assert(hasText("Ещё 15 XP")).performClick()
        ui.onNodeWithText("Сейчас").assert(hasText("Малыш"))
        ui.onNodeWithText("Накорми и погладь").assertDoesNotExist()
        // MainActivity.onResume replaces Garden.p after the widget has saved the pet.
        ui.runOnIdle { pet.value = first.earn("feed").earn("feed") }
        cover.assert(hasStateDescription("Развёрнуто")).assert(hasText("Искатель")).assert(hasText("Ещё 75 XP"))
        ui.onNodeWithText("Сейчас").assert(hasText("Искатель"))
        ui.onNodeWithText("Следопыт").assertHasNoClickAction()
        ui.onNodeWithText("Хранитель").assertHasNoClickAction()
        ui.onNodeWithText("Малыш").assertHasClickAction().performClick()
        ui.onNode(hasStateDescription("Воспоминание открыто")).assert(hasText("Малыш"))
        cover.assert(hasText("Искатель")).assert(hasText("Ещё 75 XP"))
        ui.runOnIdle {
            assertEquals(25, pet.value.xp)
            assertEquals(setOf("pat", "feed"), pet.value.done)
            assertEquals(2, dailyCount(pet.value.done))
            assertTrue(dailyCount(pet.value.done) < DropGoal)
            pet.value = pet.value.copy(xp = 100)
        }
        ui.onNodeWithText("Сейчас").assert(hasText("Следопыт"))
        ui.onNode(hasStateDescription("Воспоминание открыто")).assertDoesNotExist()
        ui.runOnIdle { pet.value = pet.value.copy(done = emptySet()) }
        cover.assert(hasText("Следопыт")).assert(hasText("Ещё 200 XP"))
    }

    @Test fun allStagesFitBothLanguagesAtLargeTypeAndGuardianHasNoRemainingXp() {
        val russian = mutableStateOf(true)
        ui.setContent { CompactPage(Pet(xp = 325), russian.value, false) {} }
        ui.onNodeWithText("Альбом роста").performClick()
        for (ru in listOf(true, false)) {
            ui.runOnIdle { russian.value = ru }
            val complete = if (ru) "Все этапы открыты" else "All stages unlocked"
            val album = ui.onNodeWithText(complete)
            album.assertHasClickAction().assert(hasText(Growth.GUARDIAN.title(ru)))
            ui.onNodeWithText(if (ru) "Ещё 0 XP" else "0 XP to go").assertDoesNotExist()
            for (word in Growth.entries.map { it.title(ru) } + complete) {
                val labels = ui.onAllNodesWithText(word, useUnmergedTree = true)
                val count = labels.fetchSemanticsNodes().size
                assertTrue(word, count > 0)
                repeat(count) {
                    val lines = mutableListOf<TextLayoutResult>()
                    labels[it].performSemanticsAction(SemanticsActions.GetTextLayoutResult) { action -> action(lines) }
                    val layout = lines.single()
                    // The semantic paragraph can be wider than its ink. Measure the actual
                    // line, including its last visible character and both edges.
                    val details = "$word ${layout.size} ${layout.getLineLeft(0)}..${layout.getLineRight(0)} " +
                        "bottom ${layout.getLineBottom(0)}, overflow ${layout.didOverflowWidth}/${layout.didOverflowHeight}"
                    assertEquals(details, 1, layout.lineCount)
                    assertFalse(details, layout.isLineEllipsized(0))
                    assertEquals(details, word.length, layout.getLineEnd(0, visibleEnd = true))
                    assertTrue(details, layout.getLineLeft(0) >= -1 && layout.getLineRight(0) <= layout.size.width + 1)
                    assertTrue(details, layout.getLineBottom(0) <= layout.size.height + 1)
                }
            }
        }
    }

    @Test fun everyMilestoneExposesOnlyEarlierMemoriesAt135Percent() {
        val pet = mutableStateOf(Pet())
        val ru = mutableStateOf(true)
        ui.setContent { CompactPage(pet.value, ru.value, motion = false) {} }
        ui.onNodeWithText("Альбом роста").performClick()
        for (russian in listOf(true, false)) {
            for (stage in Growth.entries) {
                ui.runOnIdle {
                    ru.value = russian
                    pet.value = Pet(xp = stage.xp)
                }
                ui.onNodeWithText(if (russian) "Сейчас" else "Current")
                    .assert(hasText(stage.title(russian))).assertHasNoClickAction()
                val inspect = if (russian) "Смотреть" else "View"
                ui.onAllNodesWithText(inspect).assertCountEquals(stage.ordinal)
                val locked = if (russian) "Впереди" else "Locked"
                ui.onAllNodesWithText(locked).assertCountEquals(Growth.entries.lastIndex - stage.ordinal)
                if (stage.ordinal > 0) {
                    val first = ui.onAllNodesWithText(inspect)[0]
                    first.performScrollTo().performClick()
                    ui.onNodeWithText(if (russian) "Свернуть" else "Close").performClick()
                    ui.runOnIdle { assertEquals(stage.xp, pet.value.xp) }
                }
            }
        }
    }

    @Test fun collectionKeepsLockedTiersReadOnlyAndCountsDuplicateIllustrations() {
        val ru = mutableStateOf(true)
        val selected = mutableListOf<Edition>()
        val book = DropAlbum(setOf(DropReceipt(1, Edition.TIDE, false).encode(),
            DropReceipt(2, Edition.TIDE, true).encode()))
        ui.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1.35f)) {
                Column(Modifier.width(328.dp).verticalScroll(rememberScrollState())) {
                    CollectionGrid(book, Pet(), ru.value) { selected += it }
                }
            }
        }
        for (russian in listOf(true, false)) {
            ui.runOnIdle { ru.value = russian }
            ui.onAllNodes(hasClickAction()).assertCountEquals(1)
            for (edition in Edition.entries) {
                if (edition == Edition.TIDE) {
                    ui.onNodeWithText(edition.title(russian) + " ×2").performScrollTo()
                        .assert(hasStateDescription(if (russian) "В альбоме · 2" else "Collected · 2"))
                        .performClick()
                } else {
                    ui.onNodeWithText(edition.title(russian))
                        .assert(hasText(edition.foil.title(russian))).assertHasNoClickAction()
                        .assert(hasStateDescription(if (russian) "Пока нет" else "Not collected"))
                }
            }
        }
        ui.runOnIdle { assertEquals(listOf(Edition.TIDE, Edition.TIDE), selected) }
    }
}
