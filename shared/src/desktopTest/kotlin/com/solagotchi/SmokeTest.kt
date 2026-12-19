package com.solagotchi

import org.junit.Test

class SmokeTest {
    @Test fun playWithoutAndroid() {
        var log=IslandLog()
        val g=IslandWalk(0,0,reward={i,_ ->log=log.win(i,1,"today").first})
        repeat(3){i->
            if(i!=0){g.cross(i);repeat(240){g.tick(.02f)}}
            check(g.at==i)
            repeat(7){g.guide();repeat(110){g.tick(.02f)}}
            check(log.pending==i)
            log=log.hatch(i)
            g.attach(log.count,null,log.hatched)
        }
        check(log.count==3)
    }
}
