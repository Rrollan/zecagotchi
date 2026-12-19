package com.solagotchi

import org.junit.Assert.*
import org.junit.Test

class LiftTest {
    @Test fun onlyAnIntentionalReleaseCanStartApproval() {
        assertTrue(liftAccepted(.68f,true,true))
        assertFalse(liftAccepted(.679f,true,true))
        assertFalse(liftAccepted(1f,false,true))
        assertFalse(liftAccepted(1f,true,false))
        assertFalse(liftAccepted(Float.NaN,true,true))
    }

    @Test fun ignoresDownwardAndSidewaysMotion() {
        assertEquals(0f,liftValue(-40f,0f,100f),0f)
        assertEquals(0f,liftValue(125f,-89f,100f),0f)
        assertEquals(0f,liftValue(90f,0f,0f),0f)
        assertEquals(.7f,liftValue(70f,12f,100f),.0001f)
        assertEquals(1f,liftValue(150f,0f,100f),0f)
    }

    @Test fun editingPreservesExactTokenUnits() {
        fun input(keys:String,asset:Currency)=keys.fold("") { old,k->appendDigit(old,k.toString(),asset) }
        assertEquals("0.000001",input("..0000018",Currency.USDC))
        assertEquals("0.000000001",input("000.0000000019",Currency.SOL))
        assertEquals(1L,Currency.SOL.units(input(".000000001",Currency.SOL)))
        assertEquals("12",input("0012",Currency.SOL))
        assertEquals("0.",appendDigit("0.2","erase",Currency.SOL))
        assertEquals("",appendDigit("","erase",Currency.USDC))
        assertEquals("0",input("0e-",Currency.USDC))
    }
}
