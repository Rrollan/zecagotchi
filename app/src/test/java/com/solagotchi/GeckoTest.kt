package com.solagotchi

import org.junit.Assert.*
import org.junit.Test

class GeckoTest {
    @Test fun biteTracksTheSnackAndReleases(){
        assertEquals(0f,GeckoPose.reach(.2f),.001f)
        assertEquals(1f,GeckoPose.reach(.35f),.001f)
        assertEquals(0f,GeckoPose.reach(.5f),.001f)
        for(i in 0..100)assertTrue(GeckoPose.reach(i*.01f) in 0f..1f)
    }
    @Test fun blinkIsBoundedAndSpinIsSeamless(){
        for(i in 0..1200)for(s in listOf(-1f,1f))assertTrue(GeckoPose.blink(i*.01f,s) in 0f..1f)
        assertEquals(0f,GeckoPose.blink(.5f,1f),.001f)
        assertEquals(1f,GeckoPose.blink(2.106f,1f),.001f)
        assertEquals(0f,GeckoPose.spin(0f),.001f)
        assertEquals(360f,GeckoPose.spin(1f),.001f)
    }
}
