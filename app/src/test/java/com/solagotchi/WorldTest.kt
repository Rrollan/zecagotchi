package com.solagotchi

import org.junit.Assert.*
import org.junit.Test

class WorldTest {
    @Test fun percentPreservesTheDirectionOfSmallStablecoinChanges(){
        assertEquals("-0.0033%", pct(-.0033))
        assertEquals("+0.0033%", pct(.0033))
        assertEquals("0.00%", pct(-0.0))
        assertEquals("—", pct(Double.NaN))
        assertEquals("+2.45%", pct(2.45))
    }
    private fun coin(price:Double,change:Double?)=Coin(SOL,"SOL",price,change)
    @Test fun usesPreviousPricesNotCurrentWeights(){
        val up=coin(120.0,20.0)
        val down=coin(90.0,-10.0).copy(mint=BONK,symbol="BONK")
        val f=Forecast(listOf(up,down),"addr")
        assertEquals(5.0,f.change!!,0.0001)
        assertEquals(up,f.driver)
        assertEquals(210.0,f.total,0.0)
    }
    @Test fun missingHistoryDoesNotInventZero(){
        for(bad in listOf(-100.0,null)) {
            assertNull(Forecast(listOf(coin(2.0,bad))).change)
            val partial=Forecast(listOf(coin(2.0,bad),coin(5.0,7.0)))
            assertTrue(partial.partial)
            assertEquals(7.0,partial.change!!,.001)
        }
        assertEquals(Mood.NAP,Forecast().mood)
    }
    @Test fun moodPriorityAndThresholds(){
        val low=coin(45.0,2.0).copy(reserve=99999.0)
        val calm=coin(55.0,1.0)
        val f=Forecast(listOf(low,calm),"watch")
        assertEquals(Mood.STORM,f.mood)
        assertEquals(Mood.CURIOUS,f.copy(newMint=SOL).mood)
        assertEquals(Mood.SUN,f.copy(wallet=null).mood)
        assertEquals(Mood.BREEZE,Forecast(listOf(coin(3.0,-.4))).mood)
        assertEquals(Mood.RAIN,Forecast(listOf(coin(3.0,-2.0))).mood)
        assertEquals(Mood.STORM,Forecast(listOf(calm.copy(range=13.0)),"watch").mood)
    }
    @Test fun oneDailyRewardPerHabit(){
        val p=Pet().earn("feed").earn("feed").earn("unknown")
        assertEquals(15,p.xp)
        val complete=quests.keys.fold(p){a,k->a.earn(k)}
        assertEquals(100,complete.xp)
        assertEquals(2,complete.level)
        assertEquals(5,complete.done.size)
        assertEquals(0,Pet(fed=1).hearts(1000000000L))
    }
    @Test fun validatesOnlyPublicMints(){
        assertEquals(SKR,mintFrom("solana:$SKR"))
        assertEquals(JUP,mintFrom("https://solscan.io/token/$JUP"))
        coinBook.keys.forEach {assertEquals(it,mintFrom(it))}
        assertNull(mintFrom("http://test.invalid/$SKR"))
        assertNull(mintFrom("not a mint"))
        assertNull(mintFrom("1".repeat(44)))
    }
    @Test fun replayMustBeComplete(){
        val a=coin(10.0,1.0).copy(spark=List(25){10.0},units=3.0)
        val b=coin(2.0,1.0).copy(spark=List(25){2.0})
        assertEquals(32.0,Forecast(listOf(a,b)).timeline().first(),0.0)
        val some=Forecast(listOf(a,b.copy(spark=emptyList())))
        assertEquals(1,some.replayCoins.size)
        assertEquals(30.0,some.timeline().first(),0.0)
        assertTrue(Forecast(listOf(a.copy(spark=emptyList()))).timeline().isEmpty())
    }
}
