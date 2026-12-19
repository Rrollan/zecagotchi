package com.solagotchi

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.*
import org.junit.Test

class SnackBurstTest {
    @Test fun trajectoryAndReactionUseOneClockForAllRefreshRates() {
        assertEquals(.665f, SnackArrival, .00001f)
        val origin = Offset(60f, 656f)
        val tip = Offset(193f, 347f)
        assertEquals(origin, sliceFlight(origin, tip, 0f, 144f))
        assertEquals(tip, sliceFlight(origin, tip, 1f, 144f))
        val travel = (0..20).map { sliceFlight(origin, tip, it / 20f, 144f) }
        assertTrue(travel.zipWithNext().all { it.second.x > it.first.x })
        assertTrue(travel.zipWithNext().map { it.second.y - it.first.y }.zipWithNext().all { it.second > it.first })
        assertEquals(0f, juiceHop(.68f), .0001f)
        assertEquals(1f, juiceHop(.34f), .0001f)
        assertEquals(.22f, juiceHop(.84f), .0001f)
        for (rate in listOf(24, 30, 60, 90, 120)) {
            val scene = SceneMotion()
            scene.observe(0, Move.IDLE, Mood.BREEZE)
            scene.observe(1, Move.EAT, Mood.BREEZE)
            while (scene.feedingTime < SnackArrival) scene.step(1f / rate, 0f, 0f)
            assertEquals(TongueStrike, scene.phase, 1f / (rate * SupperSeconds))
            assertTrue(GeckoPose.reach(scene.phase) > .965f)
            scene.observe(2, Move.HEART, Mood.BREEZE)
            assertFalse(scene.eating)
        }
    }

    @Test fun repeatedReleaseDispatchesOneFeedPerFlightAndOneDailyReward() {
        val actions = TerraceActions()
        var pet = Pet()
        var count = 0
        repeat(6) { i ->
            actions.activate(TerraceItem.FEED, 2f + i * .09f, true) {
                assertEquals(TerraceItem.FEED, it)
                pet = pet.earn("feed")
                count++
            }
        }
        assertEquals(1, count)
        actions.activate(TerraceItem.FEED, 3f, true) { count++; pet = pet.earn("feed") }
        assertEquals(2, count)
        assertEquals(15, pet.xp)
        assertEquals(25, pet.earn("pat").xp)
    }

    @Test fun pendingRoutesAreReplaceableAndCannotFireAfterCancellation() {
        val actions = TerraceActions()
        val visits = mutableListOf<TerraceItem>()
        val dispatch: (TerraceItem) -> Unit = { visits.add(it) }
        actions.activate(TerraceItem.PLAY, 0f, true, dispatch)
        actions.advance(.1f, dispatch)
        assertTrue(actions.progress(.1f) in .38f.. .41f)
        actions.activate(TerraceItem.DROPS, .11f, true, dispatch)
        actions.advance(.35f, dispatch)
        assertTrue(visits.isEmpty())
        repeat(4) { actions.advance(.42f, dispatch) }
        assertEquals(listOf(TerraceItem.DROPS), visits)
        actions.activate(TerraceItem.PLAY, .5f, true, dispatch)
        actions.cancel()
        actions.advance(4f, dispatch)
        assertEquals(listOf(TerraceItem.DROPS), visits)
        actions.activate(TerraceItem.PLAY, 4f, false, dispatch)
        assertEquals(listOf(TerraceItem.DROPS, TerraceItem.PLAY), visits)
        assertNull(actions.pending)
    }

    @Test fun marketPrivacyAndThreeDifferentCoverageSets() {
        val sol = Coin(SOL, "SOL", 2.0, 4.0, 12.0, spark = List(25) { 2.0 })
        val coin = Coin(JUP, "JUP", 3.0, null, 4.0)
        val report = Forecast(listOf(sol, coin), wallet = SOL, totalHeld = 5)
        val quote = terraceQuote(report, SOL, false, true)
        assertEquals("Пример из сети", quote.source)
        assertEquals("$36.00", quote.value)
        assertEquals("12 SOL", quote.units)
        assertEquals("Оценено 2 из 5", quote.coverage)
        assertEquals("История 1/2 · 24 ч", quote.daily)
        assertEquals(24.0, report.timeline().last(), 0.0)
        val private = terraceQuote(report, SOL, true, true)
        assertNull(private.units)
        assertNull(private.coverage)
        assertNull(private.daily)
        assertFalse(private.value.any(Char::isDigit))
        assertEquals("—", terraceQuote(Forecast(), SOL, false, false).value)
        val watched = terraceQuote(Forecast(listOf(sol)), SOL, false, false)
        assertEquals("SOL price · USD", watched.source)
        assertEquals("$2.00", watched.value)
        assertNull(watched.units)
    }

    @Test fun scrubWeatherFollowsRealSamplesAndReturnsToTheLiveMood() {
        val report = Forecast(newMint = JUP)
        val values = listOf(100.0, 97.0, 105.0, 100.0)
        assertEquals(Mood.RAIN, selectedWeather(report, values, 1))
        assertEquals(Mood.SUN, selectedWeather(report, values, 2))
        assertEquals(Mood.CURIOUS, selectedWeather(report, values, 3))
        assertEquals(Mood.CURIOUS, selectedWeather(report, emptyList(), -1))
    }

    @Test fun interruptSettlesFromTheCurrentHeightAndKeepsTheFeedLock() {
        val actions = TerraceActions()
        val visits = mutableListOf<TerraceItem>()
        val dispatch: (TerraceItem) -> Unit = { visits.add(it) }
        actions.activate(TerraceItem.FEED, 1f, true, dispatch)
        actions.activate(TerraceItem.PLAY, 1.08f, true, dispatch)
        val peak = actions.openness(TerraceItem.PLAY, 1.19f)
        assertTrue(peak > .9f)
        actions.interrupt(1.19f)
        assertNull(actions.pending)
        assertEquals(peak, actions.openness(TerraceItem.PLAY, 1.19f), .00001f)
        assertEquals(peak / 2f, actions.openness(TerraceItem.PLAY, 1.28f), .001f)
        actions.cancel()
        actions.activate(TerraceItem.FEED, 1.25f, true, dispatch)
        actions.advance(1.4f, dispatch)
        assertFalse(actions.animated)
        assertEquals(listOf(TerraceItem.FEED), visits)
        actions.stop()
        actions.activate(TerraceItem.FEED, .68f, true, dispatch)
        assertEquals(2, visits.size)
    }

    @Test fun threeWedgesMeetAtTheMuzzleDuringTheSameFlash() {
        val start = Offset(78f, 645f)
        val foot = Offset(180f, 435f)
        for (age in Growth.entries) {
            val catch = citrusCatch(foot, 356f, age.shape)
            assertTrue(catch.x in 186f..221f && catch.y in 244f..305f)
            val centers = (0..2).map { index ->
                val arrival = SnackArrival + .006f * index
                assertTrue(arrival - SnackArrival < 1f / 60f)
                assertEquals(1f, citrusProgress(arrival, index), .00001f)
                assertEquals(start, citrusPoint(start, catch, citrusProgress(0f, index), index, 4f))
                assertEquals(catch, citrusPoint(start, catch, citrusProgress(arrival, index), index, 4f))
                assertEquals(1f, biteFlash(arrival), .00001f)
                citrusPoint(start, catch, .5f, index, 4f)
            }
            assertTrue(centers[1].x < centers[0].x && centers[0].x < centers[2].x)
            assertTrue(centers.all { it.y < (start.y + catch.y) / 2f })
        }
        assertEquals(0f, biteFlash(SnackArrival - .04f), .00001f)
        assertEquals(0f, biteFlash(SnackArrival + .27f), .00001f)
        for (fps in listOf(30, 60, 90, 120)) {
            val frames = (0..fps).map { biteFlash(it.toFloat() / fps) }
            assertTrue(frames.all { it in 0f..1f })
            assertEquals(1f, frames.max(), .00001f)
        }
    }

    @Test fun changingTheActiveQuestDoesNotTeleportFoodOrRearmTheFlight() {
        val actions = TerraceActions()
        val first = Offset(57f, 671f)
        val next = Offset(278f, 612f)
        var feeds = 0
        val feed = { at: Float -> actions.activate(TerraceItem.FEED, at, true) { feeds++ } }
        actions.origin = first
        feed(1f)
        actions.origin = next
        assertEquals(first, actions.launch)
        assertEquals(1f, actions.snackAlpha(1.19f), .00001f)
        actions.interrupt(1.19f)
        assertEquals(1f, actions.snackAlpha(1.19f), .00001f)
        actions.interrupt(1.22f)
        assertEquals(.5f, actions.snackAlpha(1.2375f), .0001f)
        assertEquals(0f, actions.snackAlpha(1.29f), .00001f)
        feed(1.42f)
        assertEquals(1, feeds)
        assertEquals(first, actions.launch)
        feed(1.81f)
        assertEquals(2, feeds)
        assertEquals(next, actions.launch)
        assertEquals(1f, actions.snackAlpha(1.81f), .00001f)
        actions.stop()
        assertEquals(Offset.Zero, actions.launch)
        actions.activate(TerraceItem.FEED, .68f, false) { feeds++ }
        assertEquals(3, feeds)
        assertEquals(Offset.Zero, actions.launch)
        assertFalse(actions.animated)
    }

    @Test fun sleepingPipDoesNotAskForMarketAttentionUntilAwake() {
        val scene = SceneMotion()
        scene.observe(0, Move.IDLE, Mood.RAIN)
        scene.observe(1, Move.SLEEP, Mood.RAIN)
        scene.step(2.4f, 0f, 0f)
        assertEquals("Zzz…", pipReply(null, scene.action))
        assertEquals("Yum!", pipReply("Yum!", scene.action))
        scene.step(1.7f, 0f, 0f)
        assertNull(pipReply(null, scene.action))
        scene.observe(2, Move.SLEEP, Mood.RAIN)
        scene.interrupt(false)
        assertNull(pipReply(null, scene.action))
    }
}
