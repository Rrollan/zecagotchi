package com.solagotchi

import com.funkatronics.encoders.Base58
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class PaymentMatchTest {
    private val owner="J2xccRtuG43drESLYznHhLhQkLTdfepcKYbiQ9BsJVaf"
    private val payer="GmaDrppBC7P5ARKV8g3djiwP89vz1jLK23V2GBjuAEGB"
    private val ref=Base58.encodeToString(ByteArray(32) {17})
    @Test fun solNeedsAnExactCreditAndReference() {
        val req=PayTo(owner,Currency.SOL,1_000_000L,ref)
        val credit=Base58.encodeToString(byteArrayOf(2,0,0,0,64,66,15,0,0,0,0,0))
        val fixture=JSONObject("""{
            "meta":{"err":null,"preBalances":[9000000,0,1,0],"postBalances":[7995000,1000000,1,0]},
            "transaction":{"message":{"accountKeys":["$payer","$owner","$SYSTEM_ID","$ref"],
                "instructions":[{"programIdIndex":2,"accounts":[0,1,3],"data":"$credit"}]}}}""")
        assertTrue(req.matches(fixture))
        assertFalse(req.copy(reference=payer).matches(fixture))
        assertFalse(req.copy(recipient=payer).matches(fixture))
        assertFalse(req.copy(amount=1000001).matches(fixture))
        assertFalse(req.copy(asset=Currency.USDC).matches(fixture))
        val meta=fixture.getJSONObject("meta")
        meta.getJSONArray("postBalances").put(1,0)
        assertFalse(req.matches(fixture))
        meta.getJSONArray("postBalances").put(1,1000000)
        meta.put("err","failure")
        assertFalse(req.matches(fixture))
    }

    @Test fun usdcChecksMintAccountAndBalanceDelta() {
        val req=PayTo(owner,Currency.USDC,12500000L,ref)
        val encoded=Base58.encodeToString(byteArrayOf(12,32,-68,-66,0,0,0,0,0,6))
        val source=PayWire.associated(payer)
        val dest=PayWire.associated(owner)
        val fixture=JSONObject("""{
            "meta":{"err":null,"preTokenBalances":[],"postTokenBalances":[
                {"accountIndex":2,"mint":"$USDC_MINT","owner":"$owner","uiTokenAmount":{"amount":"12500000","decimals":6}}]},
            "transaction":{"message":{
              "accountKeys":["$payer","$source","$dest","$USDC_MINT","$TOKEN_ID","$ref"],
              "instructions":[{"programIdIndex":4,"accounts":[1,3,2,0,5],"data":"$encoded"}]}}}""")
        assertTrue(req.matches(fixture))
        assertFalse(req.copy(asset=Currency.SOL).matches(fixture))
        val post=fixture.getJSONObject("meta").getJSONArray("postTokenBalances").getJSONObject(0)
        post.put("mint",BONK)
        assertFalse(req.matches(fixture))
        post.put("mint",USDC_MINT).put("owner",payer)
        assertFalse(req.matches(fixture))
        post.put("owner",owner).getJSONObject("uiTokenAmount").put("amount","12500001")
        assertFalse(req.matches(fixture))
    }
}
