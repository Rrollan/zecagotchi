package com.solagotchi

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.*
import org.junit.Test

class DailyPackTest {
    @Test fun growthHistoryFollowsLifetimeXpWithoutChangingThePetOrUnlockingFuturePhotos() {
        val checkpoints = listOf(
            Triple(0, Growth.HATCHLING, 25), Triple(24, Growth.HATCHLING, 1),
            Triple(25, Growth.SEEKER, 75), Triple(99, Growth.SEEKER, 1),
            Triple(100, Growth.SCOUT, 200), Triple(299, Growth.SCOUT, 1),
            Triple(300, Growth.GUARDIAN, null), Triple(325, Growth.GUARDIAN, null)
        )
        for ((xp, expected, left) in checkpoints) {
            val pet = Pet(skin = 1, hat = 1, xp = xp, done = setOf("pat", "feed"))
            val album = GrowthHistory(pet)
            assertEquals(expected, album.current)
            assertEquals(left, album.remaining)
            assertEquals(left == null, album.progress == null)
            assertEquals(if (left == null) "Все этапы открыты" else "Ещё $left XP", album.caption(true))
            assertEquals(if (left == null) "All stages unlocked" else "$left XP to go", album.caption(false))
            for (stage in Growth.entries) {
                val memory = album.portrait(stage)
                if (stage <= expected) assertEquals(pet.copy(xp = stage.xp), memory)
                else assertNull(memory)
            }
            assertEquals(xp, pet.xp)
            assertEquals(2, dailyCount(pet.done))
            val tomorrow = GrowthHistory(pet.copy(done = emptySet()))
            assertEquals(album.current, tomorrow.current)
            assertEquals(album.progress, tomorrow.progress)
            assertEquals(album.remaining, tomorrow.remaining)
        }
    }

    @Test fun everyIllustrationArrivesBeforeTheFirstRepeat() {
        val records = linkedSetOf<String>()
        repeat(6) { day ->
            val book = DropAlbum(records)
            val next = book.draw(day.toLong()) { it - 1 }
            assertFalse(next.repeat)
            assertEquals(0, book.count(next.edition))
            assertEquals(next, DropReceipt.decode(next.encode()))
            records += next.encode()
            val restored = DropAlbum(records)
            assertEquals(day + 1, restored.collected)
            assertEquals(next, restored.draw(day.toLong()) { error("A retry cannot roll again") })
        }
        val extra = DropAlbum(records).draw(8) { 0 }
        assertTrue(extra.repeat)
        records += extra.encode()
        val full = DropAlbum(records)
        assertEquals(6, full.collected)
        assertEquals(2, full.count(extra.edition))
        assertEquals(extra, full[8])
        assertNull(full[7])
    }

    @Test fun validDatesAndKnownQuestIdsAreTheOnlySourceOfEligibility() {
        assertEquals(0, dailyCount(setOf("open", "bonus", "demo")))
        assertEquals(2, dailyCount(setOf("feed", "pat", "bonus")))
        assertEquals(3, dailyCount(setOf("feed", "pat", "read")))
        for (entry in listOf("", "1", "1/MINT", "2/MANGO/x", "3/MISSING/0", "today/SAKURA/1", "${Long.MAX_VALUE}/MINT/1")) {
            assertNull(DropReceipt.decode(entry))
        }
        val a = DropReceipt(9L, Edition.MANGO, false)
        val b = DropReceipt(10L, Edition.SAKURA, false)
        val book = DropAlbum(setOf(a.encode(), b.encode(), "invalid"))
        assertEquals(a, book[9])
        assertEquals(b, book[10])
        assertEquals(2, book.collected)
    }

    @Test fun tierWeightsOnlyAffectTheRemainingPool() {
        val book = DropAlbum()
        val tickets = Edition.entries.sumOf { it.foil.weight }
        val rolls = (0 until tickets).map { draw -> book.draw(123L) { draw }.edition }
        for (e in Edition.entries) {
            assertEquals(e.foil.weight, rolls.count { it == e })
        }
        val existing = DropAlbum(setOf(DropReceipt(123L, Edition.MINT, false).encode()))
        val second = existing.draw(124) {
            assertEquals(tickets - Edition.MINT.foil.weight, it)
            0
        }
        assertNotEquals(Edition.MINT, second.edition)
    }

    @Test fun interruptedTearCannotClaimEvenPastTheThreshold() {
        assertFalse(canConfirmPull(.6499f, TearThreshold, false))
        assertTrue(canConfirmPull(.65f, TearThreshold, false))
        assertFalse(canConfirmPull(1f, TearThreshold, true))
        assertFalse(canConfirmPull(Float.NaN, TearThreshold, false))
        assertEquals(.5f, tearProgress(0f, 39f, 100f), .0001f)
        assertEquals(.7f, tearProgress(.2f, 39f, 100f), .0001f)
        assertEquals(0f, tearProgress(.2f, -100f, 100f), .0f)
        assertEquals(1f, tearProgress(0f, 400f, 100f), .0f)
        assertEquals(0f, tearProgress(0f, 40f, 0f), .0f)
    }

    @Test fun foilReachesItsFrameWithoutFrameRateDependentSteps() {
        val start = Offset(20f, 40f)
        val control = Offset(35f, -120f)
        val end = Offset(70f, 80f)
        assertEquals(start, foilFlight(-.1f, start, control, end))
        assertEquals(end, foilFlight(1.1f, start, control, end))
        assertEquals(Offset(40f, -30f), foilFlight(.5f, start, control, end))
        assertEquals(foilFlight(15f / 30, start, control, end), foilFlight(60f / 120, start, control, end))
    }

    @Test fun slowFramesStillVisitTheTearTurnAndFoilBeforeTheGlint() {
        // One frame stalls for longer than the entire normal reveal.
        var elapsed = 0f
        val times = buildList {
            repeat(30) {
                val next = revealStep(elapsed, if (it == 2) 1_600f else 98f, 1f)
                assertTrue(next >= elapsed)
                add(next)
                elapsed = next
            }
        }
        assertTrue(times.any { it in 42f..110f })
        assertTrue(times.count { it in 176f..365f } >= 2)
        assertTrue(times.count { it in 415f..596f } >= 2)
        assertTrue(times.any { it in 650f..885f })
        assertEquals(RevealDuration.toFloat(), times.last())
    }

    @Test fun ordinaryFramesKeepTheDurationAndDisabledMotionIsImmediate() {
        var elapsed = 0f
        repeat(60) { elapsed = revealStep(elapsed, 1000f / 60f, 1f) }
        assertEquals(1000f, elapsed, .01f)
        assertEquals(25f, revealStep(15f, 20f, 2f), .001f)
        assertEquals(15f, revealStep(15f, -5f, 1f), .001f)
        assertEquals(15f, revealStep(15f, Float.NaN, 1f), .001f)
        assertEquals(RevealDuration.toFloat(), revealStep(43f, 0f, 0f))
        assertEquals(RevealDuration.toFloat(), revealStep(1208f, 16f, .5f))
    }

    @Test fun giftSegmentsStopAtThreeWhileTheChecklistCanKeepGrowing() {
        assertEquals(0, giftSegments(-1))
        assertEquals(0, giftSegments(0))
        assertEquals(2, giftSegments(dailyCount(setOf("feed", "pat", "other"))))
        assertEquals(3, giftSegments(dailyCount(setOf("feed", "pat", "read"))))
        assertEquals(3, giftSegments(dailyCount(quests.keys)))
        assertTrue(quests.size > DropGoal)
    }

    @Test fun foilJetsHaveABoundedArcAndUseTimeIndependentOfTheFrameRate() {
        val start = Offset(10f, 120f)
        val velocity = Offset(-20f, -100f)
        val gravity = 100f
        fun at(time: Float) = confettiPoint(time, start, velocity, gravity)
        assertEquals(start, at(-1f))
        assertEquals(start, at(Float.NaN))
        assertEquals(Offset(0f, 95f), at(.5f))
        assertEquals(Offset(-10f, 120f), at(2f))
        assertEquals(at(12f / 30f), at(48f / 120f))
        assertEquals(listOf(6, 9, 12), Foil.entries.map { it.confettiPairs() })
    }
}
