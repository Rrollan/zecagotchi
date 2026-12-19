package com.solagotchi

import org.junit.Assert.*
import org.junit.Test

class WidgetLayoutTest {
    private val current = 1_799_000_000_000L
    private val coin = Coin(SOL, "SOL", 100.0, 1.2, spark = List(25) { 76.0 + it })
    private val report = Forecast(listOf(coin), totalHeld = 1, time = current)

    @Test fun responsiveSizesChooseLayoutsIndependently() {
        assertTrue(compactGarden(152,160,1f))
        assertFalse(compactGarden(320,160,1f))
        assertTrue(compactGarden(320,130,1.55f))
        assertTrue(compactGarden(320,91,1f))
    }

    @Test fun tinyMovePreservesItsDirectionWithoutExposingAPrivateQuote() {
        for (ru in listOf(false, true)) {
            val suffix = if (ru) "24 ч" else "24h"
            val cases = listOf(
                -.0033 to if (ru) "−0,0033%" else "−0.0033%",
                .0033 to if (ru) "+0,0033%" else "+0.0033%",
                -1e-6 to if (ru) "↓ <0,01%" else "↓ <0.01%",
                1e-6 to if (ru) "↑ <0,01%" else "↑ <0.01%",
                0.0 to "0%",
                -1.25 to if (ru) "−1,25%" else "−1.25%"
            )
            for ((move, text) in cases) {
                val forecast = report.copy(coins = listOf(coin.copy(price = 58.06, change = move)))
                val visible = widgetQuote(forecast, false, ru, current)
                assertEquals("$text $suffix  ·  " + timeText(current), visible.detail)
                val hidden = widgetQuote(forecast, true, ru, current)
                assertEquals(if (ru) "Суммы скрыты" else "Values hidden", hidden.detail)
                assertEquals("••••", hidden.value)
                assertTrue(hidden.graph.isEmpty())
            }
            val unknown = report.copy(coins = listOf(coin.copy(price = 58.06, change = null)))
            val detail = widgetQuote(unknown, false, ru, current).detail
            assertEquals((if (ru) "Нет 24 ч" else "No 24h") + "  ·  " + timeText(current), detail)
            assertNull(widgetPercent(Double.NaN, ru))
            assertNull(widgetPercent(Double.POSITIVE_INFINITY, ru))
            assertEquals("0%", widgetPercent(-0.0, ru))
        }
    }

    @Test fun privacyDropsTheSeriesCountsAndBothSources() {
        val mixed = report.copy(wallet="wallet", totalHeld=4,
            coins=listOf(coin,Coin("other","ABC",1.0,null)))
        val privateView = widgetQuote(mixed, true, false, current)
        assertEquals("••••",privateView.value)
        assertEquals("Values hidden",privateView.detail)
        assertTrue(privateView.graph.isEmpty())
        assertFalse(privateView.spotSource || privateView.terminal)
        val normal = widgetQuote(mixed,false,false,current)
        assertTrue(normal.detail.contains("1/4"))
        assertTrue(normal.spotSource && normal.terminal)
        assertTrue(normal.graph.isEmpty())
    }

    @Test fun aCachedQuoteKeepsItsTimestampAndNoDataNeverShowsAFakeZero() {
        val cached = widgetQuote(report.copy(fromCache=true),false,false,current+15_000L)
        assertTrue(cached.detail.endsWith("Cached "+timeText(current)))
        assertEquals(coin.spark,cached.graph)
        assertTrue(widgetQuote(report,false,true,current+3_700_000L).detail.contains("Кэш"))
        assertEquals("Нет цены",widgetQuote(Forecast(),false,true,current).value)
        assertEquals("No price",widgetQuote(Forecast(),false,false,current).value)
    }
}
