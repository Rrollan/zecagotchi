package com.solagotchi

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class DeviceTest {
    @Test fun qrRoundTrip() {
        coinBook.keys.forEach { mint -> assertEquals(mint, readMintCode(mintCode(mint))) }
    }

    @Test fun oldQuotesCannotDriveTheIsland() = runBlocking {
        withMarketStorage {
            val sample=Forecast(listOf(Coin(ZEC,"ZEC",10.0,1.0)), time=12345)
            prefs.edit().putString("forecast",sample.encode()).apply()
            assertTrue(forecast().coins.isEmpty())
            assertNull(forecast().wallet)
        }
    }

    @Test fun eggAndCompanionSurviveReopening() = runBlocking {
        withMarketStorage {
            val (won, xp) = IslandLog().win(0, 3, "Mon")
            val editor = prefs.edit()
            won.write(editor)
            assertTrue(editor.putInt("xp", xp).commit())
            val restored = IslandLog.read(prefs)
            assertEquals(0, restored.pending)
            assertEquals(40, prefs.getInt("xp", 0))
            val hatched = restored.hatch(0)
            assertTrue(prefs.edit().also(hatched::write).commit())
            val next = IslandLog.read(prefs)
            assertEquals(0, next.companion)
            assertNull(next.pending)
            assertTrue(next.unlocked(1))
            assertEquals(0, next.win(0, 3, "Mon").second)
        }
    }

    @Test fun failedMarketRunDiscardsItsOwnState() = runBlocking {
        val interruption = IllegalStateException("Interrupted test")
        val result = runCatching {
            withMarketStorage {
                assertNotSame(InstrumentationRegistry.getInstrumentation().targetContext.prefs, prefs)
                check(prefs.edit().putString("watch", SOL).putString("focus", SKR).commit())
                assertEquals(SOL, prefs.getString("watch", null))
                throw interruption
            }
        }
        assertSame(interruption, result.exceptionOrNull())
        assertTrue(testPreferences().all.isEmpty())
    }

    private fun testPreferences(): SharedPreferences = InstrumentationRegistry.getInstrumentation()
        .targetContext.getSharedPreferences("market_network_test", Context.MODE_PRIVATE)

    // A separate store also protects the app when instrumentation is killed before finally.
    private suspend fun withMarketStorage(block: suspend Context.() -> Unit) {
        val target = InstrumentationRegistry.getInstrumentation().targetContext
        require(!target.prefs.contains("watch")) { "Use a fresh emulator without a connected portfolio." }
        val scratch = testPreferences()
        val isolated = object : ContextWrapper(target) {
            override fun getSharedPreferences(name: String?, mode: Int): SharedPreferences = scratch
        }
        check(isolated.prefs === scratch && scratch !== target.prefs)
        check(scratch.edit().clear().commit())
        try {
            isolated.block()
        } finally {
            check(scratch.edit().clear().commit())
        }
    }
}
