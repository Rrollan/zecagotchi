package com.solagotchi

import org.junit.Assert.*
import org.junit.Test

class ReplayMotionTest {
    private val samples = List(25) { i ->
        when (i) { 1, 2 -> 102.0; 3 -> 95.0; else -> 100.0 }
    }

    @Test fun fractionalTravelNeverInventsQuotesOrExtraHaptics() {
        var pulses = 0
        val motion = ReplayMotion(samples, autoPlay = true) { pulses++ }
        assertEquals(0, pulses)
        motion.advance(.39f)
        assertEquals(.39f, motion.cursor, .001f)
        assertEquals(100.0, motion.value, .0)
        assertEquals(Mood.BREEZE, motion.mood)
        motion.advance(.71f)
        assertEquals(102.0, motion.value, .0)
        assertEquals(2.0, motion.delta, .0001)
        assertEquals(Mood.SUN, motion.mood)
        motion.advance(1.9f)
        motion.advance(2f)
        assertEquals(1, pulses)
        motion.seek(3)
        assertEquals(Mood.RAIN, motion.mood)
        assertEquals(2, pulses)
        motion.seek(3)
        assertEquals(2, pulses)
    }

    @Test fun pauseRejectsLateFramesAndRestartReturnsToFirstQuote() {
        val motion = ReplayMotion(samples, autoPlay = true)
        motion.advance(4.25f)
        motion.pause()
        motion.advance(8f)
        assertEquals(4.25f, motion.cursor, .0f)
        motion.play()
        motion.advance(3f)
        assertEquals(4.25f, motion.cursor, .0f)
        motion.advance(25f)
        assertEquals(24, motion.index)
        assertFalse(motion.playing)
        motion.play()
        assertEquals(0, motion.index)
        assertTrue(motion.playing)
        motion.seek(-1)
        assertFalse(motion.playing)
        assertEquals(0, motion.index)
        motion.seek(100)
        assertEquals(24, motion.index)
    }

    @Test fun onlyCompletePositiveSeriesArePlayedAndFlatDataIsCalm() {
        assertFalse(emptyList<Double>().canReplay())
        assertFalse(samples.dropLast(1).canReplay())
        assertFalse((samples + 1.0).canReplay())
        assertFalse((samples.dropLast(1) + 0.0).canReplay())
        assertFalse((samples.dropLast(1) + Double.NaN).canReplay())
        val motion = ReplayMotion(List(25) { 2.0 }) { fail("Flat history must not buzz") }
        assertFalse(motion.playing)
        for (i in 0..24) {
            motion.seek(i)
            assertEquals(0.0, motion.delta, .0)
            assertEquals(Mood.BREEZE, motion.mood)
        }
    }

    @Test fun coverageOnlyIncludesCompleteCoinsAndUsesCurrentQuantities() {
        val a = Coin(SOL, "SOL", 100.0, 2.0, units = 3.0, spark = samples)
        val b = Coin(BONK, "BONK", 5.0, null, units = 2.0, spark = List(25) { 5.0 })
        val c = Coin(JUP, "JUP", 7.0, null, units = 25.0, spark = listOf(7.0))
        val report = Forecast(listOf(a, b, c))
        assertEquals(listOf(a, b), report.replayCoins)
        val motion = ReplayMotion(report.timeline())
        assertEquals(310.0, motion.value, .0)
        motion.seek(1)
        assertEquals(316.0, motion.value, .0)
        assertEquals(6.0 / 310.0 * 100, motion.delta, .0001)
    }

    @Test fun switchingOffAndroidAnimationsFreezesTheCursorInsteadOfFinishingTheDay() {
        val period = MillisPerSample * 1_000_000L
        val motion = ReplayMotion(samples, autoPlay = true)
        motion.advanceFrame(period, 2f)
        assertEquals(.5f, motion.cursor, .001f)
        motion.advanceFrame(period / 4, .5f)
        assertEquals(1f, motion.cursor, .001f)
        motion.advanceFrame(0L, 1f)
        motion.advanceFrame(-1L, 1f)
        motion.advanceFrame(period, 0f)
        assertFalse(motion.playing)
        assertEquals(1, motion.index)
        assertEquals(102.0, motion.value, 0.0)
        motion.advanceFrame(period, 1f)
        assertEquals(1, motion.index)
        motion.play()
        repeat(4) { motion.advanceFrame(period / 4, 1f) }
        assertEquals(2f, motion.cursor, .001f)
    }


    @Test fun pausePinsTheMarkerOnTheDisplayedQuoteAndRetainsTimeForResume() {
        val motion = ReplayMotion(samples, autoPlay = true)
        motion.advance(2.72f)
        assertEquals(2.72f, motion.marker, 0f)
        motion.pause()
        assertEquals(3f, motion.marker, 0f)
        assertEquals(95.0, motion.value, 0.0)
        assertEquals(2.72f, motion.cursor, 0f)
        motion.advanceFrame(Long.MAX_VALUE, 1f)
        assertEquals(3f, motion.marker, 0f)
        motion.play()
        motion.advanceFrame(MillisPerSample * 1_000_000L, 1f)
        assertEquals(3.72f, motion.marker, .0001f)
        assertEquals(100.0, motion.value, 0.0)
        motion.seek(24)
        motion.play()
        assertEquals(0f, motion.marker, 0f)
        assertEquals(samples.first(), motion.value, 0.0)
    }

    @Test fun playbackKeepsTheOriginalDayAndPulsesOnlyOnWeatherChanges() {
        val prices = MutableList(25) { 100.0 }
        prices[1] = 100.99
        prices[2] = 101.0
        prices[3] = 101.3
        prices[4] = 99.0
        prices[5] = 99.01
        var pulses = 0
        val motion = ReplayMotion(prices) { pulses++ }
        val original = prices.toList()
        prices.fill(500.0)
        val expected = listOf(Mood.BREEZE, Mood.BREEZE, Mood.SUN, Mood.SUN, Mood.RAIN, Mood.BREEZE)
        for ((i, weather) in expected.withIndex()) {
            repeat(3) { motion.seek(i) }
            assertEquals(original[i], motion.value, 0.0)
            assertEquals(weather, motion.mood)
        }
        assertEquals(3, pulses)
    }

    @Test fun frameRatesAgreeAtEveryHourlyObservationIncludingTheLastPrice() {
        for (fps in listOf(30, 60, 90, 120)) {
            val motion = ReplayMotion(samples, autoPlay = true)
            var frames = 0
            val seen = mutableSetOf(0)
            while (motion.playing && frames < 10 * fps) {
                motion.advanceFrame(1_000_000_000L / fps, 1f)
                assertEquals(samples[motion.index], motion.value, 0.0)
                seen += motion.index
                frames++
            }
            assertFalse(motion.playing)
            assertEquals((0..24).toSet(), seen)
            assertEquals(24f, motion.marker, 0f)
        }
    }
}
