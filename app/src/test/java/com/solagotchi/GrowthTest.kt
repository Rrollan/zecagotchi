package com.solagotchi

import org.junit.Assert.*
import org.junit.Test

class GrowthTest {
    @Test fun lifetimeMilestones(){
        for ((xp,stage) in listOf(-1 to 0,0 to 0,24 to 0,25 to 1,99 to 1,100 to 2,299 to 2,300 to 3,900 to 3)) {
            val g=Growth.at(xp)
            assertEquals(stage,g.ordinal)
            assertTrue(g.progress(xp) in 0f..1f)
            assertTrue(g.remaining(xp)>=0)
        }
        assertEquals(1,Growth.at(99).remaining(99))
        assertEquals(1f,Growth.at(300).progress(300),0f)
        assertNull(Growth.at(325).next)
    }
    @Test fun dailyResetAndDuplicateCare(){
        val baby=Pet().earn("feed")
        assertSame(baby,baby.earn("feed"))
        assertEquals(Growth.SEEKER,Growth.at(baby.earn("pat").xp))
        var p=Pet()
        for (day in 1..3) {
            p=p.copy(done=emptySet())
            for (key in quests.keys) p=p.earn(key)
            assertEquals(day*100,p.xp)
            assertEquals(Growth.at(p.xp),Growth.at(p.copy(done=emptySet()).xp))
        }
        assertEquals(Growth.GUARDIAN,Growth.at(p.xp))
    }
}
