package com.solagotchi

import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

class DayStoryTest {
    @Test fun checkTimesUseTheCurrentLocaleAndZoneWithoutChangingObservations() {
        val first = Instant.parse("2026-12-14T15:50:00Z").toEpochMilli()
        val last = Instant.parse("2026-12-14T16:05:00Z").toEpochMilli()
        val utc = ZoneId.of("UTC")
        val en = MarketClock(Locale.US, utc)
        val ru = MarketClock(Locale.forLanguageTag("ru-RU"), ZoneId.of("Asia/Makassar"))
        assertEquals("—", en.time(0L))
        assertEquals("16:05", en.time(last))
        assertEquals("00:05", ru.time(last))
        assertEquals("14.12 15:50 → 14.12 16:05", en.period(first, last))
        assertEquals("14.12 23:50 → 15.12 00:05", ru.period(first, last))
        assertEquals("١٤.١٢ ١٥:٥٠ → ١٤.١٢ ١٦:٠٥",
            MarketClock(Locale.forLanguageTag("ar-EG-u-nu-arab"), utc).period(first, last))
    }

    @Test fun repeatedWallClockHourShowsBothOffsets() {
        val clock = MarketClock(Locale.US, ZoneId.of("Europe/Berlin"))
        val first = Instant.parse("2026-10-25T00:55:00Z").toEpochMilli()
        val last = Instant.parse("2026-10-25T01:05:00Z").toEpochMilli()
        assertEquals("25.10 02:55 UTC+02:00 → 25.10 02:05 UTC+01:00", clock.period(first, last))
    }

    @Test fun fallingAfterPeakEvenIfDayFinishesHigher() {
        val dip=drawdown(listOf(10.0,20.0,14.0,22.0))!!
        assertEquals(1,dip.peak)
        assertEquals(2,dip.low)
        assertEquals(-30.0,dip.percent,.0001)
        assertNull(drawdown(listOf(2.0,2.0,3.0)))
        assertNull(drawdown(listOf(2.0,Double.NaN,1.0)))
    }
    @Test fun absentPricesAreNeverMadeFlatAndTransfersDoNotMoveHistory() {
        val price=Coin("a","A",1.0,-2.0,5.0)
        val report=Forecast(listOf(price,price.copy(mint="b",units=2.0)),time=90000000L)
        val data=listOf(Observation(1L,mapOf("a" to 4.0,"b" to 1.0)),Observation(89990000L,mapOf("a" to 3.0)),
            Observation(89999000L,mapOf("a" to 2.0,"b" to 1.0)))
        assertEquals(listOf(89999000L to 12.0),observedSeries(report,data))
    }
    @Test fun contributorsMatchDirectionEvenWithLargerCountermove() {
        val a=Coin("a","A",15.0,50.0)
        val b=Coin("b","B",6.0,-40.0)
        val c=Coin("c","C",7.0,-30.0)
        assertEquals(b,Forecast(listOf(a,b,c)).mover())
        assertNull(Forecast(listOf(a.copy(change=null))).mover())
    }
    @Test fun widgetCaresAboutTheDayAndNeverLeaksRainInPrivateMode() {
        val empty=emptySet<String>()
        for (hour in 0..23) for (done in listOf(empty,setOf("feed"))) {
            val expected=postcard(hour,done,false,Mood.BREEZE,true)
            for(mood in Mood.entries) assertEquals(expected,postcard(hour,done,false,mood,true))
        }
        assertEquals(Postcard.GAINS,postcard(8,empty,false,Mood.SUN,false))
        assertEquals(Postcard.FOUND,postcard(19,empty,false,Mood.CURIOUS,false))
        assertEquals(Postcard.RISE,postcard(8,empty,false,Mood.STORM,true))
        assertEquals(Postcard.SHOWER,postcard(8,empty,false,Mood.RAIN,false))
        assertEquals(Postcard.LUNCH,postcard(12,empty,false,Mood.SUN,false))
        assertEquals(Postcard.SIGNAL,postcard(19,empty,false,Mood.SUN,false))
        assertEquals(Postcard.DROWSY,postcard(23,empty,false,Mood.SUN,false))
        assertEquals(Postcard.FULL,postcard(23,setOf("feed"),false,Mood.RAIN,true))
    }
}
