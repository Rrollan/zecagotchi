package com.solagotchi

import com.funkatronics.encoders.Base58
import org.json.JSONArray
import org.json.JSONObject

// For an exact request, require both the referenced transfer instruction and
// the matching net credit. A signature mentioning the reference alone is insufficient.
internal fun PayTo.matches(result:JSONObject):Boolean {
    val units=amount ?: return false
    val ref=reference ?: return false
    val meta=result.getJSONObject("meta")
    if(!meta.has("err") || !meta.isNull("err")) return false
    val msg=result.getJSONObject("transaction").getJSONObject("message")
    val keys=mutableListOf<String>()
    fun append(entries:JSONArray?) {
        if(entries!=null) repeat(entries.length()) { keys+=entries.getString(it) }
    }
    append(msg.getJSONArray("accountKeys"))
    append(meta.optJSONObject("loadedAddresses")?.optJSONArray("writable"))
    append(meta.optJSONObject("loadedAddresses")?.optJSONArray("readonly"))
    val list=msg.getJSONArray("instructions")
    val transfer=list.getJSONObject(list.length()-1)
    val program=keys[transfer.getInt("programIdIndex")]
    val ix=transfer.getJSONArray("accounts")
    fun address(i:Int)=keys[ix.getInt(i)]
    if(ix.length()<3 || address(ix.length()-1)!=ref) return false
    val encoded=transfer.getString("data")
    if(encoded.length !in 1..20) return false
    val data=Base58.decode(encoded)
    val expected=ByteArray(8) { (units ushr (8*it)).toByte() }
    if(asset==Currency.SOL) {
        if(program!=SYSTEM_ID || ix.length()!=3 || address(1)!=recipient ||
            !data.contentEquals(byteArrayOf(2,0,0,0)+expected)) return false
        val dest=ix.getInt(1)
        val pre=meta.getJSONArray("preBalances").getLong(dest)
        val post=meta.getJSONArray("postBalances").getLong(dest)
        return pre>=0 && post>pre && post-pre==units
    }
    if(program!=TOKEN_ID) return false
    val dest=when {
        ix.length()==5 && address(1)==USDC_MINT &&
            data.contentEquals(byteArrayOf(12)+expected+byteArrayOf(6)) -> ix.getInt(2)
        ix.length()==4 && data.contentEquals(byteArrayOf(3)+expected) -> ix.getInt(1)
        else -> return false
    }
    if(keys[dest]!=PayWire.associated(recipient)) return false
    fun balance(name:String):Long? {
        val balances=meta.getJSONArray(name)
        for(i in 0 until balances.length()) {
            val b=balances.getJSONObject(i)
            if(b.getInt("accountIndex")!=dest) continue
            val value=b.getJSONObject("uiTokenAmount")
            if(b.optString("mint")!=USDC_MINT || b.optString("owner")!=recipient ||
                value.optInt("decimals")!=6) return null
            return value.getString("amount").toLong()
        }
        return 0L
    }
    val pre=balance("preTokenBalances") ?: return false
    val post=balance("postTokenBalances") ?: return false
    return pre>=0 && post>pre && post-pre==units
}
