package com.solagotchi

import org.junit.Assert.*
import org.junit.Test
import java.io.IOException

class MarketSnapshotTest {
    private val json = """[{"id":"solana","current_price":92},{"id":"jupiter-exchange-solana","current_price":0.42}]"""

    @Test fun switchingSourceOfflineNeverRestampsThePrice() {
        val cache = selectPrices(json,1_000L,false,31_875L,{ error("Unexpected request") },
            { _,_ -> fail("Unexpected write") })
        assertTrue(cache.fromCache)
        assertEquals(1_000L,cache.timestamp)
        assertEquals(.42, cache.coins.single { it.mint == JUP }.price,.00001)
        for (reply in listOf<()->String>({ throw IOException() },{ "[]" },{ "[{}]" })) {
            val offline = selectPrices(json,1_000L,true,80_000L,reply,
                { _,_ -> fail("A failed refresh cannot replace valid quotes") })
            assertEquals(cache,offline)
        }
        var savedAt = 0L
        val live = selectPrices(json,1_000L,true,82_000L,{ json },{ _,at -> savedAt=at })
        assertFalse(live.fromCache)
        assertEquals(82_000L, savedAt)
        assertEquals(savedAt, live.timestamp)
    }

    @Test fun invalidLocalDataDoesNotBecomeAFreshQuote() {
        for (value in listOf(null, "bad", "[{}]")) {
            val failure = runCatching {
                selectPrices(value,10L,true,100L,{ throw IOException() },{ _,_ -> fail() })
            }
            assertTrue(failure.exceptionOrNull() is IOException)
        }
    }
}
