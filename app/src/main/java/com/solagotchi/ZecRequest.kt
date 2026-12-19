package com.solagotchi

import java.math.BigDecimal
import java.util.Base64

/** Strict single-recipient testnet subset. Check the envelope here. The external wallet
 * decodes receivers, checks consensus validity and always asks for user approval. */
internal data class ZecRequest(val address:String, val zats:Long, val memo:String="") {
    val amount:String get() = BigDecimal.valueOf(zats,8).stripTrailingZeros().toPlainString()
    val uri:String get() = "zcash:$address?amount=$amount" + if(memo.isEmpty()) "" else
        "&memo=" + Base64.getUrlEncoder().withoutPadding().encodeToString(memo.toByteArray())

    init {
        require(isTestAddress(address)) { "Scan a shielded testnet address (utest1 or ztestsapling1)." }
        require(zats in 1..2100000000000000L) { "The amount is outside the allowed range." }
        require(memo.toByteArray().size<=512 && memo.none { it.isISOControl() || Character.getType(it)==Character.FORMAT.toInt() }) {
            "Use plain text up to 512 bytes."
        }
    }
    companion object {
        private const val digits = "qpzry9x8gf2tvdw0s3jn54khce6mua7l"
        private val gen=intArrayOf(0x3b6a57b2,0x26508e6d,0x1ea119fa,0x3d4233dd,0x2a1462b3)
        fun isTestAddress(s:String):Boolean {
            val hrp=s.substringBefore('1')
            if (hrp=="utest") { if(s.length !in 110..800) return false }
            else if(hrp!="ztestsapling" || s.length!=88) return false
            var chk=1
            fun step(v:Int){
                val top=chk ushr 25
                chk=((chk and 0x1ffffff) shl 5) xor v
                for(i in 0..4) if(top and (1 shl i)!=0) chk=chk xor gen[i]
            }
            hrp.forEach{step(it.code shr 5)}; step(0); hrp.forEach{step(it.code and 31)}
            for(c in s.drop(hrp.length+1)){
                val v=digits.indexOf(c)
                if(v<0)return false
                step(v)
            }
            return chk==if(hrp=="utest") 0x2bc830a3 else 1
        }
        fun parse(raw:String):ZecRequest {
            val s=raw.trim()
            require(s.length<=1800 && s.startsWith("zcash:") && '?' in s) { "Expected a Zcash payment request with an amount." }
            val args=mutableMapOf<String,String>()
            for(pair in s.substringAfter('?').split('&')){
                val k=pair.substringBefore('=')
                require('=' in pair && k in setOf("amount","memo") && k !in args) { "Use one recipient, one amount and an optional memo." }
                args[k]=pair.substringAfter('=')
            }
            val amount=args["amount"].orEmpty()
            require(amount.matches(Regex("[0-9]{1,8}([.][0-9]{1,8})?"))) { "Check the amount and use up to 8 decimal places." }
            val memo=args["memo"]?.let { v ->
                val bytes=runCatching { Base64.getUrlDecoder().decode(v) }.getOrNull()
                require(bytes!=null && Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)==v) { "Invalid memo encoding." }
                val text=bytes.toString(Charsets.UTF_8)
                require(text.toByteArray().contentEquals(bytes)) { "Only text memos are supported." }
                text
            }.orEmpty()
            return ZecRequest(s.substringBefore('?').removePrefix("zcash:"),BigDecimal(amount).movePointRight(8).longValueExact(),memo)
        }
    }
}

// Public test fixture from zecrocks/zecd. Lessons never initiate payments.
internal const val PracticeReceiver="utest12r53eljnr7kev8ychw3ahzjgm6fwxm7fd8vfay7hn9uylj05x0pxxhze800h9dcgyr8hkc7kz3s2crnrhjcy2p90yfce2vl8mq667zw0"
internal data class Mystery(val price:Long, val code:String) {
    fun issue(uri:String):String? {
        val q=runCatching { ZecRequest.parse(uri) }.getOrNull() ?: return "The network or checksum is wrong. Pip only uses testnet."
        return when {
            q.address!=PracticeReceiver -> "The recipient changed. Compare the complete address."
            q.zats!=price -> "The price changed. A QR code can ask for a different amount."
            q.memo!=code -> "That memo belongs to another order. Check the code on the ticket."
            else -> null
        }
    }
    fun tickets()=listOf(ZecRequest(PracticeReceiver,price,code),ZecRequest(PracticeReceiver,price*10,code),ZecRequest(PracticeReceiver,price,code.dropLast(1)+(code.last().digitToInt()+1)%10)).shuffled()
}
