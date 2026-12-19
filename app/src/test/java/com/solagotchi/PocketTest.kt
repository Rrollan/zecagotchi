package com.solagotchi

import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class PocketTest {
    private fun password()="test only mock password".encodeToByteArray()
    private val other="J2xccRtuG43drESLYznHhLhQkLTdfepcKYbiQ9BsJVaf"

    @Test fun createReadAndSignBothCurrenciesOffline(){
        val pw=password()
        val file=PocketArchive.newWallet(pw)
        assertTrue(pw.all{it==0.toByte()})
        val restored=PocketArchive.read(file.inputStream())
        val w=PocketArchive.address(restored)
        assertNotEquals(w,PocketArchive.address(PocketArchive.newWallet(password())))
        val typed=password()
        var used:ByteArray?=null
        PocketArchive.unlocked(restored,w,typed){seed->
            used=seed
            for(asset in Currency.entries){
                val tx=PayWire.message(w,PayTo(other,asset,asset.units("0.1")),SOL,asset==Currency.USDC)
                val signed=byteArrayOf(1)+PocketArchive.sign(seed,w,tx)+tx
                assertTrue(PayWire.signature(signed,tx,w).isNotEmpty())
                assertThrows(PaymentProblem::class.java){PayWire.signature(signed,tx+1,w)}
                assertThrows(PaymentProblem::class.java){PayWire.signature(signed,tx,other)}
            }
        }
        assertTrue(typed.all{it==0.toByte()})
        assertTrue(checkNotNull(used).all{it==0.toByte()})
    }

    @Test fun invalidBackupNeverOpensASigner(){
        val file=PocketArchive.newWallet(password())
        val w=PocketArchive.address(file)
        fun mustFail(f:ByteArray=file,p:ByteArray=password(),owner:String=w){
            assertThrows(Exception::class.java){PocketArchive.unlocked(f,owner,p){fail("Unlocked")}}
            assertTrue(p.all{it==0.toByte()})
        }
        mustFail(p="not the test password".encodeToByteArray())
        mustFail(owner=other)
        for(offset in listOf(0,40,56,68,file.lastIndex)){
            mustFail(file.copyOf().also{it[offset]=it[offset].inc()})
        }
        for(bad in listOf(file.dropLast(1).toByteArray(),file+0,byteArrayOf())){
            assertThrows(IllegalArgumentException::class.java){PocketArchive.read(bad.inputStream())}
        }
    }

    @Test fun priceRecoverySkipsRateLimitsAndWarmRefresh()=runBlocking{
        val waits=mutableListOf<Long>()
        var loads=0
        val result=retryColdQuotes(true,{waits.add(it)}) {
            if(++loads==1)throw IOException()
            if(loads==2)throw MarketResponse(503)
            "ok"
        }
        assertEquals("ok",result)
        assertEquals(listOf(1100L,2800L),waits)
        for(cold in listOf(true,false)){
            var count=0
            runCatching{ retryColdQuotes(cold,{fail("Unexpected retry")}){count++;throw MarketResponse(if(cold)429 else 500)} }
            assertEquals(1,count)
        }
        var attempts=0
        runCatching { retryColdQuotes(true,{}){attempts++;throw IOException()} }
        assertEquals(3,attempts)
    }

    @Test fun estimateIsIndicativeAndUrlDoesNotCarryData(){
        assertEquals("0.333333",buyEstimate("25",75.0))
        assertEquals("10",buyEstimate("10.00",1.0))
        for(v in listOf("0","-50",".2","1e7","1.009","10000000")) assertNull(buyEstimate(v,1.0))
        assertNull(buyEstimate("25",Double.NaN))
        assertNull(buyEstimate("25",0.0))
        assertEquals("https://www.moonpay.com/buy/sol",Currency.SOL.providerUrl())
        assertEquals("https://www.moonpay.com/buy/usdc",Currency.USDC.providerUrl())
    }

    @Test fun amountShortcutsRoundDownAndDoNotOverflow() {
        for(value in listOf(0L,1L,5L,1000000L,Long.MAX_VALUE)){
            for(p in listOf(25,50,75)){
                val expected=(value.toBigInteger()*p.toBigInteger()/100.toBigInteger()).longValueExact()
                assertEquals(expected,balancePart(value,p))
            }
        }
        assertThrows(IllegalArgumentException::class.java){balancePart(100L,100)}
    }

    @Test fun restoredWalletLedgerFixtures(){
        // Only run in the offline LiteSVM harness. The key, password and backup stay in RAM.
        val hash=System.getenv("LOCAL_TEST_BLOCKHASH") ?: return
        val file=PocketArchive.newWallet(password())
        val owner=PocketArchive.address(file)
        val backup=PocketArchive.read(file.inputStream())
        PocketArchive.unlocked(backup,owner,password()){seed->
            for (i in 0..2) {
                val to=PayTo(other,if(i==0) Currency.SOL else Currency.USDC,2321456L)
                val msg=PayWire.message(owner,to,hash,i==1)
                val tx=byteArrayOf(1)+PocketArchive.sign(seed,owner,msg)+msg
                PayWire.signature(tx,msg,owner)
                println("LOCAL_LEDGER_$i="+java.util.Base64.getEncoder().encodeToString(tx))
            }
        }
    }
}
