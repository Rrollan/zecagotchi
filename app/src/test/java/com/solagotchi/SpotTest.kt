package com.solagotchi

import com.funkatronics.encoders.Base58
import org.junit.Assert.*
import org.junit.Test

class SpotTest {
    private val sample=Forecast(listOf(Coin(SOL,"SOL",50.0,-5.0,3.0)), "wallet",1,time=1000L)
    private val rule=WatchRule(SOL,-5)
    @Test fun watchEdgesAndRearm(){
        assertEquals(rule,WatchRule.parse(rule.wire()))
        assertNull(WatchRule.parse("bad|0"))
        assertEquals(DropCheck(true,true),sample.tokenCheck(rule,false,1001))
        assertEquals(DropCheck(false,true),sample.tokenCheck(rule,true,1001))
        assertEquals(DropCheck(false,false),sample.tokenCheck(rule.copy(move=5),true,1001))
        val rising=sample.copy(coins=listOf(sample.coins.first().copy(change=5.1)))
        assertEquals(DropCheck(true,true),rising.tokenCheck(rule.copy(move=5),false,1001))
        assertNull(sample.tokenCheck(rule,false,301001))
        assertNull(sample.copy(fromCache=true).tokenCheck(rule,false,1001))
        assertNull(sample.tokenCheck(WatchRule(SKR,5),false,1001))
    }
    @Test fun pricesAreDistinctFromQtyChanges(){
        val now=sample.copy(time=2000L,coins=listOf(Coin(SOL,"SOL",45.0,-8.0,4.0)))
        val result=compareWallet(sample,now)!!
        assertEquals(-15.0,result.priceEffect,0.0)
        assertEquals(45.0,result.unitsEffect,0.0)
        assertEquals(30.0,result.net,0.0)
        assertEquals(result,WalletSplit.load(result.save()))
        assertNull(compareWallet(sample,now.copy(wallet="other")))
        assertNull(compareWallet(sample,now.copy(totalHeld=2)))
        assertNull(compareWallet(sample,now.copy(coins=emptyList(),totalHeld=0)))
        assertNull(compareWallet(sample,now.copy(fromCache=true)))
    }
    @Test fun rejectUnknownLookalikesWithoutFlaggingExactMatches(){
        val a="J2xccRtuG43drESLYznHhLhQkLTdfepcKYbiQ9BsJVaf"
        assertNull(addressTwin(a,listOf(a)))
        assertEquals(a,addressTwin(a.replace('d','F'),listOf(a)))
        assertEquals(a,addressTwin(a.take(4)+"v".repeat(36)+a.takeLast(4),listOf(a)))
        assertNull(addressTwin(SKR,listOf(a)))
    }
    @Test fun genesisRequiresBothPointersAndSelfMint(){
        val group=Base58.decode(SEEKER_GROUP)
        val record=ByteArray(166).apply{this[165]=1}+
            byteArrayOf(18,0,64,0)+ByteArray(32)+group+byteArrayOf(23,0,72,0)+Base58.decode(SOL)+group+ByteArray(8)
        assertTrue(genesisMint(record,SOL))
        assertFalse(genesisMint(record,SKR))
        for(i in listOf(165,166,202,234,270))assertFalse(genesisMint(record.copyOf().apply{this[i]=0},SOL))
        assertFalse(genesisMint(record.copyOf(record.size-1),SOL))
    }
}
