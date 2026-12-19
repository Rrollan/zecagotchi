package com.solagotchi

import com.funkatronics.encoders.Base58
import org.bouncycastle.math.ec.rfc8032.Ed25519
import org.junit.Assert.*
import org.junit.Test

class PayWireTest {
    private val payer = "GmaDrppBC7P5ARKV8g3djiwP89vz1jLK23V2GBjuAEGB"
    private val address = "J2xccRtuG43drESLYznHhLhQkLTdfepcKYbiQ9BsJVaf"
    private val reference = Base58.encodeToString(ByteArray(32){23})
    private fun reject(block:()->Unit) = assertThrows(PaymentProblem::class.java) { block() }
    @Test fun amountsAreExact() {
        assertEquals(1L,Currency.SOL.units("0.000000001"))
        assertEquals(1234567L,Currency.USDC.units("1.234567"))
        assertEquals("0.000001",Currency.USDC.format(1))
        listOf("0","-1","1e4","1.0000001","1,1","0.","999999999999999999999999999","NaN","").forEach {
            reject { Currency.USDC.units(it) }
        }
    }
    @Test fun requestRoundTrips() {
        for(asset in Currency.entries) for(amount in listOf(null,123L)) {
            val q = PayTo(address,asset,amount,reference)
            assertEquals(q, PayWire.read(q.uri()))
        }
        assertEquals(Currency.USDC,PayWire.read(address,Currency.USDC).asset)
        assertEquals(Currency.SOL,PayWire.read("solana:$address",Currency.USDC).asset)
    }
    @Test fun noTransactionsOrAmbiguousRequests() {
        listOf("solana:https://example.org","https://example.org",USDC_MINT,SYSTEM_ID,"$address/abc",
            "solana:$address?amount=1&amount=2","solana:$address?spl-token=$JUP",
            "solana:$address?amount=3&memo=a","solana:$address?reference=foo","solana:$address?cluster=devnet",
            "solana:$address?amount=0","solana:$address?amount=12%20").forEach {
                reject { PayWire.read(it) }
            }
        reject { PayWire.message(payer,PayTo(payer,Currency.SOL,1),reference,false) }
        reject { PayWire.message(payer,PayTo(address,Currency.SOL,1,payer),reference,false) }
    }
    @Test fun associatedAccountsMatchSolders() {
        assertEquals("7woc3ajaGMMXczFYjxon4aQoHH3j126fMUR9c58eHRsK",PayWire.associated(payer))
        assertEquals("7RP22uEk2BNSbZaQDPAXEqFzcqgoo7qiDiM3VwpgwXc1",PayWire.associated(address))
    }
    @Test fun binaryTransfersAndWalletBinding() {
        val localHash=System.getenv("LOCAL_TEST_BLOCKHASH") ?: SYSTEM_ID
        for(i in 0..2) {
            val to=PayTo(address,if(i==0)Currency.SOL else Currency.USDC,2321456L,reference)
            val message=PayWire.message(payer,to,localHash,i==1)
            val tx=PayWire.unsigned(message)
            // Public deterministic test vector only. Never used by the application.
            Ed25519.sign(ByteArray(32){7},0,message,0,message.size,tx,1)
            assertNotNull(PayWire.signature(tx,message,payer))
            reject { PayWire.signature(tx,message,address) }
            reject { PayWire.signature(tx,message.copyOf(message.size-1),payer) }
            if(localHash!=SYSTEM_ID) println("LOCAL_LEDGER_$i="+java.util.Base64.getEncoder().encodeToString(tx))
            tx[1]=(tx[1]+1).toByte()
            reject { PayWire.signature(tx,message,payer) }
        }
    }
    @Test fun impactRejectsStaleOrIncorrectPortfolio() {
        val q=PayQuote(payer,PayTo(address,Currency.USDC,2_000_000L),byteArrayOf(),5000,0,1_000_000_000L,10_000_000L,1,0,false)
        val f=Forecast(listOf(Coin(SOL,"SOL",100.0,2.0),Coin(USDC_MINT,"USDC",1.0,0.0,10.0)),payer,2,time=10L)
        val change=q.impact(f,20,false)!!
        assertEquals(107.9995,change.after,0.000001)
        assertEquals(8/107.9995,change.nextShare,0.000001)
        assertNull(q.impact(f,20,true))
        assertNull(q.impact(f,400000,false))
        assertNull(q.impact(f.copy(totalHeld=3),20,false))
        assertNull(q.impact(f.copy(wallet=address),20,false))
        assertNull(q.copy(tokens=9L).impact(f,20,false))
    }
}
