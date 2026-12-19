package com.solagotchi

import org.junit.Assert.*
import org.junit.Test

class ZecDeviceTest {
    @Test fun zcashTicketsRoundTripThroughAndroidQr() {
        for(request in Mystery(120000,"PIP-199").tickets()+ZecRequest(PracticeReceiver,1,"Pip ✨")) {
            val qr=paymentQr(request.uri)
            try { assertEquals(request,ZecRequest.parse(readMintCode(qr))) } finally { qr.recycle() }
        }
    }
}
