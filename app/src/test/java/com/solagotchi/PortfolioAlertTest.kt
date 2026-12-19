package com.solagotchi

import org.junit.Assert.*
import org.junit.Test

class PortfolioAlertTest {
    private fun wallet(return24:Double?,quantity:Double=3.0) = Forecast(
        listOf(Coin(SOL,"SOL",63.0,return24,quantity)),wallet="owner",totalHeld=1,time=100L)
    @Test fun sendsOnceAndRearmsOnlyAfterRecovery() {
        assertEquals(DropCheck(true,true),wallet(-5.0).dropCheck(5,false,101))
        assertEquals(DropCheck(false,true),wallet(-8.5).dropCheck(5,true,101))
        assertEquals(DropCheck(false,true),wallet(-4.91).dropCheck(5,true,101))
        assertEquals(DropCheck(false,false),wallet(-4.3).dropCheck(5,true,101))
    }
    @Test fun ignoresGuestStaleAndMissingHoldings() {
        val f=wallet(-6.0)
        for(other in listOf(f.copy(wallet=null),f.copy(wallet=Basket),f.copy(wallet=SOL),
            f.copy(fromCache=true),f.copy(totalHeld=4),wallet(null))) {
            assertNull(other.dropCheck(2,false,140))
        }
        assertNull(f.dropCheck(2,false,312300))
        assertNull(f.dropCheck(0,false,140))
    }
    @Test fun spendingAloneDoesNotTriggerADrop() {
        assertFalse(wallet(0.0,.01).dropCheck(2,false,140)!!.alert)
        assertEquals(wallet(-1.0,1.0).dropCheck(2,false,140),wallet(-1.0,100.0).dropCheck(2,false,140))
    }
}
