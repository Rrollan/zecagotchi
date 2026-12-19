package com.solagotchi

import org.junit.Assert.assertEquals
import org.junit.Test

class TransferQrTest {
    @Test fun solAndUsdcRoundTripOnDevice() {
        val owner="J2xccRtuG43drESLYznHhLhQkLTdfepcKYbiQ9BsJVaf"
        for(asset in Currency.entries) for(units in listOf(null,1L,12_500_000L)) {
            val request=PayTo(owner,asset,units)
            assertEquals(request,PayWire.read(readMintCode(paymentQr(request.uri()))))
        }
    }
}
