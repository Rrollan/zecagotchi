package com.solagotchi

import org.junit.Assert.*
import org.junit.Test

class TickerTest {
    @Test fun plotBoundsIncludePaddingAndClampBeyondTheEdge() {
        assertEquals(0f, sampleAt(-1f, 264f, 24, 12f), .0001f)
        assertEquals(0f, sampleAt(12f, 264f, 24, 12f), .0001f)
        assertEquals(12f, sampleAt(132f, 264f, 24, 12f), .0001f)
        assertEquals(23.2f, sampleAt(244f, 264f, 24, 12f), .0001f)
        assertEquals(0f, sampleAt(30f, Float.NaN, 24, 12f), .0001f)
        val cursor = ScrubCursor()
        cursor.track(10.25f)
        assertEquals(10.25f, cursor.at(10f), 0f)
        cursor.reset()
        assertEquals(10f, cursor.at(10f), 0f)
        assertEquals(24f, sampleAt(252f, 264f, 24, 12f), .0001f)
        assertEquals(24f, sampleAt(900f, 264f, 24, 12f), .0001f)
        assertEquals(0f, sampleAt(Float.NaN, 0f, -1, 12f), .0001f)
        assertEquals(0f, sampleAt(72f, 12f, 24, 12f), .0001f)
    }

    @Test fun returnsAreRelativeToFirstUnitQuoteNotHoldingOrApiChange() {
        val token = Coin(SOL, "SOL", 2.0, -3.5, units = 12.0, spark = listOf(1.0, 1.25, 2.0))
        val history = token.tickerHistory(false)
        assertEquals(24.0, token.value, .0)
        assertEquals(-3.5, token.change!!, .0)
        assertEquals(25.0, changeSince(history.first(), history[1])!!, .0001)
        assertEquals(100.0, changeSince(history.first(), history.last())!!, .0001)
        assertEquals(0.0, changeSince(3.0, 3.0)!!, .0)
        assertNull(changeSince(0.0, 5.0))
        assertNull(changeSince(Double.MIN_VALUE, Double.MAX_VALUE))
        assertNull(changeSince(1.0, Double.NaN))
    }

    @Test fun hiddenAndInvalidDataNeverExposeAnInteractiveLine() {
        val coin = Coin(SOL, "SOL", 10.0, null, spark = listOf(10.0, 10.0))
        assertEquals(coin.spark, coin.tickerHistory(false))
        assertTrue(coin.tickerHistory(true).isEmpty())
        listOf(emptyList(), listOf(1.0), listOf(0.0, 2.0), listOf(Double.NaN, 1.0)).forEach {
            assertTrue(coin.copy(spark = it).tickerHistory(false).isEmpty())
        }
    }

    @Test fun smallQuotesAndPositionsDoNotLoseRelevantPrecision() {
        assertEquals("$1.00", unitQuote(1.0))
        assertEquals("$0.999932", unitQuote(.9999321))
        assertEquals("$0.0172223", unitQuote(.0172223))
        assertEquals("$0.00001234", unitQuote(.00001234))
        assertEquals("$57.74", unitQuote(57.74321))
        assertEquals("<1%", portfolioWeight(.01, 120.0))
        assertEquals("30%", portfolioWeight(3.0, 10.0))
        assertNull(portfolioWeight(3.0, 0.0))
    }

    @Test fun sourceAndUnitsFollowTheMintAndNeverImplyAWatchBalance() {
        val sol = Coin(SOL, "SOL", 87.0, .3, units = 4.000000001)
        val bonk = Coin(BONK, "BONK", .00001, .8, units = 300.0)
        val watch = Forecast(listOf(sol))
        assertEquals("Цена SOL · USD", watch.marketTitle(SOL, true))
        assertEquals("BONK price · USD", Forecast(listOf(bonk)).marketTitle(BONK, false))
        assertEquals("Цена JUP · USD", Forecast().marketTitle(JUP, true))
        assertNull(watch.solQuantity())
        val portfolio = Forecast(listOf(bonk, sol), wallet = "wallet")
        assertEquals("4.000000001 SOL", portfolio.solQuantity())
        assertEquals("Мой кошелёк", portfolio.marketTitle(BONK, true))
        assertNull(portfolio.copy(coins = listOf(bonk)).solQuantity())
        assertNull(portfolio.copy(coins = listOf(sol.copy(units = Double.NaN))).solQuantity())
    }

    @Test fun unpricedHoldingsAreIndependentFromHistoryAndDoNotApplyToAWatch() {
        val coins = listOf(Coin(SOL, "SOL", 20.0, 2.0, spark = List(25) { 20.0 }),
            Coin(JUP, "JUP", 1.0, -1.0))
        val subset = Forecast(coins, wallet = SOL, totalHeld = 5)
        assertTrue(subset.hasUnpricedAssets)
        assertFalse(subset.partial)
        assertEquals(1, subset.replayCoins.size)
        assertEquals("Оценено 2 из 5", subset.pricedCaption(true))
        assertEquals("Priced 2 of 5", subset.pricedCaption(false))
        assertTrue(subset.copy(wallet = "account").hasUnpricedAssets)
        val historyGap = subset.copy(totalHeld = 2, coins = coins.map { it.copy(change = null) })
        assertFalse(historyGap.hasUnpricedAssets)
        assertTrue(historyGap.partial)
        assertFalse(subset.copy(wallet = null).hasUnpricedAssets)
        assertFalse(subset.copy(coins = emptyList()).hasUnpricedAssets)
        assertFalse(subset.copy(totalHeld = 0).hasUnpricedAssets)
    }

    @Test fun fullMarketFitsFiveSourcesOnCommonPhonesAtBothTextScales() {
        for (dp in listOf(360f, 384f, 393f, 411f, 412f, 432f)) {
            for (font in listOf(1f, 1.35f)) {
                assertEquals(5, sourceColumns(dp - 32f, font))
            }
        }
    }

    @Test fun missingFlatAndInvalidChangesNeverClaimACoinRose() {
        for (delta in listOf(null, Double.NaN, Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY, 0.0)) {
            assertEquals(QuoteDirection.NEUTRAL, quoteDirection(delta))
        }
        assertEquals(QuoteDirection.DOWN, quoteDirection(-.00001))
        assertEquals(QuoteDirection.UP, quoteDirection(.00001))
    }
}
