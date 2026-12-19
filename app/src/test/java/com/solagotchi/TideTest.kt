package com.solagotchi

import org.junit.Assert.*
import org.junit.Test

class TideTest {
    private val quote=Coin(SKR,"SKR",0.031,-1.1,reserve=310000.0)
    @Test fun fallbackHasPriceButNoPoolData() {
        val c=scanQuote(SKR,{throw MarketResponse(429)}){listOf(quote)}!!
        assertTrue(c.marketScan)
        assertNull(c.reserve)
        assertEquals(quote.price,c.price,0.0)
        assertSame(quote,scanQuote(SKR,{quote}){ error("unnecessary request") })
    }
    @Test(expected=MarketResponse::class) fun noFallbackForUnknownMint() {
        scanQuote("another",{throw MarketResponse(429)}){ error("incorrect fallback") }
    }
    @Test fun confirmedEmptyWalletIsDifferentFromMissingPrices() {
        val report=Forecast(wallet="user",time=123)
        fun label(f:Forecast)=terraceQuote(f,null,false,false).value
        assertEquals(money(0.0),label(report))
        assertEquals("—",label(report.copy(totalHeld=1)))
        assertEquals("—",label(report.copy(time=0)))
        assertEquals("—",label(report.copy(wallet=Basket)))
    }
    @Test fun contributionUsesUnitsAndTheSameIntervalForEveryAsset() {
        val a=quote.copy(units=3000.0,spark=List(25){if(it==6)0.024 else 0.031})
        val b=Coin(SOL,"SOL",110.0,-10.0,spark=List(25){if(it==6)100.0 else 110.0})
        val f=Forecast(listOf(a,b),"wallet",2)
        val dip=Slide(4,6,-1.0)
        assertEquals("SKR",f.dipDriver(dip)?.first)
        assertEquals(-21.0,f.dipDriver(dip)!!.second,0.00001)
        assertNull(f.copy(totalHeld=3).dipDriver(dip))
        assertNull(f.copy(coins=listOf(quote,b)).dipDriver(dip))
        assertNull(f.dipDriver(dip.copy(low=25)))
    }
}
