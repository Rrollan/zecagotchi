package com.solagotchi

import org.junit.Assert.*
import org.junit.Test

class PortfolioTest {
    private val sol = Coin(SOL, "SOL", 50.0, 25.0, 3.0, spark = List(24) { 40.0 } + 50.0)
    private val jup = Coin(JUP, "JUP", 2.0, -50.0, 100.0, spark = List(24) { 4.0 } + 2.0)
    private val f = Forecast(listOf(sol, jup), "owner", 2, time = 90000000L)

    @Test fun allHoldingsContributeAndPricesAreNotAddedAsIfOneOfEach() {
        val chart = f.portfolioChart(emptyList())
        assertFalse(chart.observed)
        assertEquals(520.0, chart.prices.first(), .0001)
        assertEquals(350.0, chart.prices.last(), .0001)
        assertEquals("JUP" to -200.0, f.impactAt(24))
        assertTrue(f.change!! < 0 && sol.change!! > 0)
    }

    @Test fun neverLabelTheSolLineAsTheWalletWhenJupHistoryIsMissing() {
        val partial = f.copy(coins = listOf(sol, jup.copy(spark = emptyList())))
        assertTrue(partial.portfolioChart(emptyList()).prices.isEmpty())
        val measured = partial.portfolioChart(listOf(TotalAt(f.time - 480000, 355.0), TotalAt(f.time, 350.0)))
        assertTrue(measured.observed)
        assertEquals(listOf(355.0, 350.0), measured.prices)
        assertTrue(f.copy(totalHeld = 3).portfolioChart(emptyList()).prices.isEmpty())
    }

    @Test fun fullDayOfWalletObservationsTakesPriorityAndRetainsActualChangesInHoldings() {
        val chart = f.portfolioChart(listOf(TotalAt(f.time - 86400000, 105.0), TotalAt(f.time, 350.0)))
        assertTrue(chart.observed)
        assertEquals(105.0, chart.prices.first(), .001)
        assertEquals(f.time, chart.times.last())
    }

    @Test fun demonstrationNeverPresentsASingleTokenAsThePortfolio() {
        assertTrue(samplePortfolio(listOf(sol), 123L, false).coins.isEmpty())
        val demo = samplePortfolio(coinBook.entries.map { Coin(it.key, it.value.second, 2.0, 0.0, spark = List(25) { 2.0 }) }, 456L, true)
        assertTrue(demo.demo && demo.fromCache)
        assertEquals(5, demo.coins.size)
        assertEquals(demo.total, demo.portfolioChart(emptyList()).prices.last(), 0.0)
    }

    @Test fun holdingsAfterThe25thMintArePricedExactlyOnce() = kotlinx.coroutines.runBlocking {
        val ids = List(63) { "token-$it" }
        val requests = mutableListOf<Int>()
        val coins = tokenBatches(ids + ids.first(), false) { page ->
            requests.add(page.size)
            page.map { Coin(it, it, 1.0, 0.0) } + Coin("unexpected", "other", 60.0, 0.0)
        }
        assertEquals(listOf(25, 25, 13), requests)
        assertEquals(ids, coins.map { it.mint })
    }

    @Test fun oneUnavailableBatchCannotEraseKnownQuotesOrInventAZero() = kotlinx.coroutines.runBlocking {
        val coins = tokenBatches(List(61) { "token-$it" }, true) { page ->
            if (page.first() == "token-25") throw MarketResponse(502)
            page.map { Coin(it, it, 1.0, 0.0) }
        }
        val report = Forecast(coins, "owner", 61)
        assertEquals(36.0, report.total, 0.0)
        assertTrue(report.hasUnpricedAssets)
        assertTrue(report.portfolioChart(emptyList()).prices.isEmpty())
    }

    @Test fun rateLimitStopsFurtherLookupsAndKeepsValidPositions() = kotlinx.coroutines.runBlocking {
        var calls = 0
        val result = tokenBatches(List(100) { "asset-$it" }, false) { page ->
            calls++
            if (calls == 2) throw MarketResponse(429)
            listOf(Coin(page.first(), "A", 1.0, null))
        }
        assertEquals(2, calls)
        assertEquals(1, result.size)
    }
}

class PipIllustrationsTest {
    @org.junit.Test fun privacyAndTwoWidgetSizes() {
        for(m in Mood.entries) {
            org.junit.Assert.assertEquals(Postcard.FULL,widgetScene(Postcard.FULL,m,true,false))
            org.junit.Assert.assertEquals(Postcard.FULL,widgetScene(Postcard.FULL,m,false,true))
        }
        org.junit.Assert.assertEquals(Postcard.GAINS,widgetScene(Postcard.FULL,Mood.SUN,false,false))
        org.junit.Assert.assertEquals(Postcard.SHOWER,widgetScene(Postcard.FULL,Mood.RAIN,false,false))
    }
    @org.junit.Test fun rewardAndVisibility() {
        val done=setOf("feed","read","scan")
        org.junit.Assert.assertEquals(Postcard.TREASURE,postcard(10,done,false,Mood.BREEZE,false))
        org.junit.Assert.assertEquals(Postcard.FULL,postcard(10,done,true,Mood.SUN,false))
        org.junit.Assert.assertEquals(Postcard.SHOWER,postcard(11,done,false,Mood.RAIN,false))
        for (hour in 0..23) for (tasks in listOf(emptySet(),setOf("feed"),done)) {
            val base=postcard(hour,tasks,false,Mood.BREEZE,true)
            for(m in Mood.entries) org.junit.Assert.assertEquals(base,postcard(hour,tasks,false,m,true))
        }
        org.junit.Assert.assertEquals((0..8).toSet(),Postcard.entries.map{it.tile}.toSet())
    }
}
