package com.solagotchi

import org.junit.Assert.*
import org.junit.Test

class PortfolioTraceTest {
    @Test fun theLineVisitsEveryQuoteAndNeverInventsNewExtremes() {
        val values = listOf(24.0, 25.0, 27.0, 26.0, 21.0, 21.0, 21.001, 25.0)
        val route = ValueCurve(values)
        assertEquals(2, route.high)
        values.indices.forEach { i ->
            assertEquals((27.0 - values[i]).toFloat() / 6f, route.height(i.toFloat()), .00001f)
        }
        for (i in 1..values.lastIndex) {
            val a = route.height(i - 1f)
            val b = route.height(i.toFloat())
            for (t in 1..100) {
                val sample = route.height(i - 1f + t / 100f)
                assertTrue(sample >= minOf(a, b) - 1e-6f && sample <= maxOf(a, b) + 1e-6f)
            }
        }
    }

    @Test fun flatMarketAndBoundaryDragsStayFinite() {
        val curve = ValueCurve(List(25) { 1.0 })
        for (i in -5..55) assertEquals(.5f, curve.height(i * .5f), 0f)
    }
}
