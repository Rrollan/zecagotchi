package com.solagotchi

import org.junit.Assert.*
import org.junit.Test

class TodayTest {
    @Test fun threeDistinctActionsAlwaysRevealTheGift() {
        for (bits in 0 until (1 shl quests.size)) {
            val done = quests.keys.filterIndexed { i, _ -> bits and (1 shl i) != 0 }.toSet()
            assertEquals(done.size >= DropGoal, nextStep(done, false, true) == "drop")
            assertNotEquals("drop", nextStep(done, true, true))
            assertFalse(nextStep(done, true, true) in done)
        }
    }
    @Test fun noMarketDataDoesNotSuggestReadingAnEmptyForecast() {
        val done = setOf("feed", "pat")
        assertEquals("play", nextStep(done, false, false))
        assertEquals("read", nextStep(done, false, true))
        assertEquals("care", nextStep(quests.keys, true, true))
    }
    @Test fun expressionsAndContactHaveStableBindings() {
        assertEquals(1f, Move.EAT.expressionId())
        assertEquals(2f, Move.TAIL.expressionId())
        assertEquals(4f, Move.SLEEP.expressionId())
        assertEquals(6, Mood.entries.map { it.expressionId() }.distinct().size)
        assertTrue(cheekySide(330f, 390f, 0f) < cheekySide(330f, 390f, 1f))
    }
}
