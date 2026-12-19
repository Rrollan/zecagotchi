package com.solagotchi

import org.junit.Assert.*
import org.junit.Test

class StarRoundTest {
    private val now = 8_000_000L
    private fun report(samples: List<Double>): Forecast =
        Forecast(listOf(Coin(SOL, "SOL", samples.last(), null, spark = samples)), time = now)

    private val rising = report(List(25) { 100.0 + it })
    private val falling = report(List(25) { 100.0 - it })

    @Test fun onlyACompleteRecentVisibleHistoryCanSteerTheGame() {
        val fresh = StarWind.read(rising, now, false)!!
        assertEquals(25, fresh.heights.size)
        assertEquals(0f, fresh.heights.first(), 0f)
        assertEquals(1f, fresh.heights.last(), 0f)
        val coin = rising.coins.first()
        val other = coin.copy(mint = JUP, symbol = "JUP", units = 3.0,
            spark = falling.coins.first().spark)
        val whole = rising.copy(coins = listOf(coin, other))
        assertTrue(StarWind.read(whole, now, false)!!.direction(8) < 0)
        val wallet = whole.copy(wallet = SOL, totalHeld = 2, coins = listOf(coin, other.copy(reserve = 1.0)))
        assertTrue(StarWind.read(wallet, now, false)!!.direction(8) < 0)
        assertNull(StarWind.read(wallet.copy(totalHeld = 3), now, false))
        assertNull(StarWind.read(whole, now, true))
        assertNull(StarWind.read(whole.copy(fromCache = true), now, false))
        assertNull(StarWind.read(whole, now + 3_600_001, false))
        assertNull(StarWind.read(whole, now - 1, false))
        assertNull(StarWind.read(Forecast(time = now), now, false))
        for (bad in listOf(
            other.copy(units = Double.NaN), other.copy(spark = emptyList()),
            other.copy(spark = List(24) { 10.0 }), other.copy(spark = List(25) { Double.NaN }),
            other.copy(spark = List(25) { -1.0 }), other.copy(units = Double.MAX_VALUE),
            other.copy(price = Double.NaN), other.copy(mint = "untracked")
        )) assertNull(StarWind.read(whole.copy(coins = listOf(coin, bad)), now, false))
    }

    @Test fun largestAbsoluteHourOfEachSixWinsTheCrystalRegardlessOfDirection() {
        val indices = listOf(3, 9, 16, 20)
        val values = MutableList(25) { 300.0 }
        for (h in 0..23) values[h + 1] = values[h] * when (h) {
            3, 16 -> 1.2
            9, 20 -> .8
            else -> 1.0
        }
        val wind = StarWind.read(report(values), now, false)!!
        val play = StarRound(wind, 42)
        assertEquals(indices, play.targets.filter { it.bonus }.map { it.hour })
        assertTrue(play.targets[3].end > play.targets[3].start)
        assertTrue(play.targets[9].end < play.targets[9].start)
        assertEquals(0f, wind.direction(4), 0f)
        val flat = StarWind.read(report(List(25) { 1.0 }), now, false)!!
        assertTrue(flat.heights.all { it == .5f })
        assertEquals(4, (0..23).count { flat.bonus(it) })
    }

    @Test fun eachSequenceHasEqualPotentialAndNoImpossibleLanding() {
        for (wind in listOf(null, StarWind.read(rising, now, false), StarWind.read(falling, now, false))) {
            repeat(200) { seed ->
                val round = StarRound(wind, seed)
                assertEquals(24, round.targets.size)
                assertEquals(32, round.targets.sumOf { it.points })
                assertEquals(.5f, round.targets.first().end, .0001f)
                var previous = .5f
                for (target in round.targets) {
                    assertTrue(target.start in StarMin..StarMax)
                    assertTrue(target.end in StarMin..StarMax)
                    assertTrue(kotlin.math.abs(previous - target.end) < .451f)
                    assertTrue(target.launch + target.duration < StarSeconds)
                    previous = target.end
                }
            }
        }
    }

    @Test fun noNewTargetInstancesAndTheSameScoreAcrossDifferentRefreshRates() {
        fun track(hz: Int): Int {
            val round = StarRound(null, 15)
            val references = round.flying
            val hit = mutableSetOf<Drop>()
            val dt = 1.0 / hz
            var total = 0
            while (!round.done) {
                total += round.advance(dt, 0f)
                assertSame(references, round.flying)
                assertTrue(round.flying.size <= 4)
                for (target in round.flying) assertSame(round.targets[target.hour], target)
                round.lastCatch?.let { hit.add(it) }
            }
            assertEquals(0, round.seconds)
            assertTrue(round.flying.isEmpty())
            assertEquals(total, hit.sumOf { it.points })
            assertEquals(total, round.score)
            assertEquals(0, round.advance(2.0, .25f))
            assertEquals(total, round.score)
            return total
        }
        val reference = track(60)
        assertTrue(reference > 0)
        for (hz in listOf(5, 30, 90, 120, 144)) assertEquals(reference, track(hz))
    }

    @Test fun touchesOverrideTiltAndANewGestureCanInterruptTheLastOne() {
        val round = StarRound(null, 18)
        round.steer(-1f, true)
        round.advance(.8, 1f)
        assertEquals(StarMin, round.player, 0f)
        round.release()
        round.advance(.25, 1f)
        assertEquals(StarMin, round.player, 0f)
        round.advance(.45, 1f)
        assertTrue(round.player > StarMin)
        round.steer(1.8f, true)
        round.steer(Float.NaN, true)
        round.advance(.08, Float.NaN)
        assertEquals(StarMax, round.player, 0f)
        round.resize(2400, 1080)
        assertTrue(round.contact in .7f.. .73f)
        round.resize(1080, 1920)
        assertTrue(round.contact in .77f.. .86f)
        round.advance(Double.NaN, 0f)
        assertFalse(round.done)
    }

    @Test fun returningFromPauseAndOverlappingFrameWindowsCannotPayTwice() {
        val session = StarSession()
        session.enter(3, null)
        session.start(null)
        val model = session.run
        session.step(.9, 0f)
        session.pause()
        session.step(25.0, 1f)
        assertEquals(.9f, model.elapsed, .001f)
        assertSame(model, session.run)
        val original = Pet(xp = 10, high = 2)
        assertSame(original, session.result(original))
        session.resume()
        while (session.state == RoundState.Playing) {
            model.flying.firstOrNull()?.let { session.steer(it.x, true) }
            session.step(.09, 0f)
        }
        assertEquals(32, session.score)
        assertEquals(24, session.run.best)
        val saved = session.result(original)
        assertTrue(session.record)
        assertEquals(35, saved.xp)
        assertEquals(32, saved.high)
        assertTrue("play" in saved.done)
        session.step(1.0, 0f)
        assertSame(saved, session.result(saved))
        assertEquals(0, session.earned)
        assertEquals(3, session.leave())
        assertFalse(session.open)
    }

    @Test fun eachLaunchMarksTheRealHourAndOnlyAPublicCoinHasATicker() {
        val public = StarWind.read(rising, now, false)!!
        assertEquals("SOL", public.ticker)
        val single = rising.coins.single()
        val wallet = rising.copy(wallet = JUP, totalHeld = 1)
        assertNull(StarWind.read(wallet, now, false)!!.ticker)
        assertNull(StarWind.read(rising.copy(coins = listOf(single, single)), now, false)!!.ticker)
        assertEquals("SOL", StarWind.read(rising.copy(coins = listOf(single.copy(symbol = JUP))),
            now, false)!!.ticker)
        val round = StarRound(public, 314)
        assertEquals(0, round.launchedHour)
        for (target in round.targets) {
            round.advance(target.launch.toDouble() - round.elapsed + .001, 0f)
            assertEquals(target.hour, round.launchedHour)
            assertEquals(target.end > target.start, public.direction(round.launchedHour) > 0f)
        }
        round.advance(20.0, 0f)
        assertEquals(StarHours - 1, round.launchedHour)
    }
}
