package com.solagotchi

import org.junit.Assert.*
import org.junit.Test

class ZecRequestTest {
    private val prefix="zcash:$PracticeReceiver?amount="
    private fun reject(body:String) = assertThrows(IllegalArgumentException::class.java) {
        ZecRequest.parse(prefix+body)
    }
    @Test fun exactAmountsAndUtf8() {
        for (n in listOf(1L,100000L,123456789L,2100000000000000L)) {
            val request=ZecRequest(PracticeReceiver,n,"Пип 🌴")
            assertEquals(request,ZecRequest.parse(request.uri))
        }
        assertEquals("0.00000001",ZecRequest.parse(prefix+"0.00000001").amount)
        assertEquals("1",ZecRequest.parse(prefix+"1.00000000").amount)
        assertEquals("PIP-245",ZecRequest.parse(prefix+"1&memo=UElQLTI0NQ").memo)
    }
    @Test fun rejectsAmbiguousPayments() {
        for(bad in listOf("0","0.000000001","0.","-1","1e-2","21000000.00000001","0,1",
            "1&amount=2","1&memo=QQ&memo=Qg","1&memo=_w","1&memo=Kg==","1&memo=Cg",
            "1&req-other=1","1&address.1=$PracticeReceiver","1#hidden")) reject(bad)
        assertThrows(IllegalArgumentException::class.java){ZecRequest(PracticeReceiver,1,"a".repeat(513))}
        assertThrows(IllegalArgumentException::class.java){ZecRequest(PracticeReceiver,1,"a\u202E")}
    }
    @Test fun checksNetworkAndTypo() {
        assertTrue(ZecRequest.isTestAddress(PracticeReceiver))
        assertFalse(ZecRequest.isTestAddress(PracticeReceiver.dropLast(1)+"x"))
        assertFalse(ZecRequest.isTestAddress(PracticeReceiver.replace("utest1","u1")))
        assertFalse(ZecRequest.isTestAddress("utest1"+"q".repeat(1000)))
    }
    @Test fun oneCorrectTicketEvenWhenLastDigitWraps() {
        for(code in listOf("PIP-100","PIP-999")) {
            val game=Mystery(100000,code)
            val choices=game.tickets()
            assertEquals(3,choices.distinct().size)
            assertEquals(3,choices.map {game.issue(it.uri)}.distinct().size)
            assertEquals(1,choices.count {game.issue(it.uri)==null})
            assertNotNull(game.issue("abcd"))
        }
    }
    @Test fun allPathsPlayToTheEnd() {
        assertEquals(3,book.size)
        for(item in book) {
            assertEquals(2,item.branches.size)
            for(chapter in item.branches+item.beginning) assertEquals(2,chapter.paths.distinct().size)
            assertEquals(4,item.endings.distinct().size)
        }
    }
}
