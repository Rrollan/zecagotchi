package com.solagotchi

import org.junit.Assert.*
import org.junit.Test

class MintPassTest {
    @Test fun exportAcceptsOnlyTheExactMintAndNeverDerivesAFilePathFromMetadata() {
        for ((mint, details) in coinBook) {
            val token = requireNotNull(MintIdentity.from(mint, details.second))
            assertEquals(mint, token.mint)
            assertEquals(details.second, token.ticker)
            assertTrue(token.fileName.endsWith(".png"))
            assertFalse(token.fileName.contains(mint))
        }
        assertNull(MintIdentity.from("solana:$SOL?amount=9", "SOL"))
        assertNull(MintIdentity.from(" $SOL", "SOL"))
        assertNull(MintIdentity.from("not-a-token", "SOL"))
        assertEquals("SPL", MintIdentity.from(SKR, "../")?.ticker)
        val token = requireNotNull(MintIdentity.from(JUP, "../../MY TOKEN\n#99"))
        assertEquals("MYTOKEN99", token.ticker)
        assertEquals("Pip-MYTOKEN99-JUPyi.png", token.fileName)
    }

    @Test fun foilIsBoundedAtBothEdgesAndHasNoSingularity() {
        assertEquals(-1f, passLight(-30f, 400), .001f)
        assertEquals(0f, passLight(200f, 400), .001f)
        assertEquals(.5f, passLight(300f, 400), .001f)
        assertEquals(1f, passLight(500f, 400), .001f)
        assertEquals(0f, passLight(30f, 0), .001f)
        assertEquals(0f, passLight(Float.NaN, 192), .001f)
    }

    @Test fun smallPortraitRestsWithEyesOpenAtTheEndOfEveryGlance() {
        var blinks = 0
        for (glance in 0..7) {
            val first = portraitTime(glance, 0f)
            val last = portraitTime(glance, 1f)
            assertEquals(first + 1.5f, last, .0001f)
            assertEquals(last, portraitTime(glance + 1, 0f), .0001f)
            for (t in listOf(first, last)) for (side in listOf(-1f, 1f)) {
                assertEquals(0f, GeckoPose.blink(t, side), .0001f)
            }
            val samples = (0..60).map { portraitTime(glance, it / 60f) }
            assertTrue(samples.zipWithNext().all { (a, b) -> b >= a })
            if (samples.any { GeckoPose.blink(it, 1f) > .9f }) blinks++
        }
        assertEquals(3, blinks)
        assertEquals(portraitTime(0, 0f) + 12f, portraitTime(7, 1f), .0001f)
    }

    @Test fun glareDecaysSmoothlyAfterReleaseAndCannotBrightenOutsideTheCard() {
        val fade = (0..120).map { foilAfterglow(it / 120f) }
        assertEquals(1f, fade.first(), 0f)
        assertEquals(.5f, fade[60], .0001f)
        assertEquals(0f, fade.last(), 0f)
        assertTrue(fade.zipWithNext().all { (a,b) -> a >= b && b >= 0f })
        assertTrue(fade.first() - fade[1] < .0003f)
        assertTrue(fade[119] < .0003f)
        assertEquals(1f, foilAfterglow(-1f), 0f)
        assertEquals(0f, foilAfterglow(2f), 0f)
        assertEquals(0f, foilAfterglow(Float.NaN), 0f)
        assertEquals(0f, foilAfterglow(Float.POSITIVE_INFINITY), 0f)
    }
}
