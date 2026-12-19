package com.solagotchi

import com.funkatronics.encoders.Base58
import org.json.JSONArray
import org.json.JSONObject
import java.util.Base64
import kotlinx.coroutines.ensureActive
import kotlin.coroutines.coroutineContext

internal const val TOKEN_2022="TokenzQdBNbLqP5VEhdkAS6EPFLC1PHnBqCXEpPxuEb"
internal const val SEEKER_GROUP="GT22s89nU4iWFkNXj1Bw6uYhJJWDRPpShHt4Bk8f99Te"

// Token-2022 mint TLV. Both pointers must identify the official group, as in
// @solana-mobile/skr-genesis-token. Never infer membership from names or SKR.
internal fun genesisMint(bytes:ByteArray,mint:String):Boolean {
    if(bytes.size<166 || bytes[165].toInt()!=1)return false
    fun u16(at:Int)=(bytes[at].toInt() and 255) or ((bytes[at+1].toInt() and 255) shl 8)
    fun key(at:Int)=Base58.encodeToString(bytes.copyOfRange(at,at+32))
    var ptr=false
    var member=false
    var at=166
    while(at+4<=bytes.size) {
        val tag=u16(at)
        if(tag==0)break
        val n=u16(at+2)
        at+=4
        if(at+n>bytes.size)return false
        when(tag) {
            18 -> { if(ptr || n!=64 || key(at+32)!=SEEKER_GROUP)return false;ptr=true }
            23 -> { if(member || n!=72 || key(at)!=mint || key(at+32)!=SEEKER_GROUP)return false;member=true }
        }
        at+=n
    }
    return ptr && member
}

internal suspend fun seekerMint(candidates:List<String>):String? {
    for(batch in candidates.distinct().chunked(75)) {
        coroutineContext.ensureActive()
        val accounts=rpc("getMultipleAccounts",JSONArray().put(JSONArray(batch))
            .put(JSONObject().put("encoding","base64").put("commitment","confirmed"))).getJSONArray("value")
        check(accounts.length()==batch.size)
        batch.forEachIndexed {i,mint->
            val item=accounts.optJSONObject(i)
            if(item!=null && item.optString("owner")==TOKEN_2022 &&
                genesisMint(Base64.getDecoder().decode(item.getJSONArray("data").getString(0)),mint))return mint
        }
    }
    return null
}
