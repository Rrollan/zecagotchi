package com.solagotchi

import android.os.SystemClock
import com.funkatronics.encoders.Base58
import java.util.Base64
import org.json.JSONArray
import org.json.JSONObject

internal data class PayQuote(
    val sender: String, val to: PayTo, val message: ByteArray, val fee: Long, val rent: Long,
    val sol: Long, val tokens: Long, val validThrough: Long, val createdAt: Long, val newWallet:Boolean
) {
    val amount get() = checkNotNull(to.amount)
    val debit get() = fee + rent + if (to.asset == Currency.SOL) amount else 0L
    val remaining get() = if (to.asset == Currency.SOL) sol - debit else tokens - amount
    fun current() = SystemClock.elapsedRealtime() - createdAt in 0L..40_000L
}

internal data class ChainEntry(val signature: String, val state: String, val timestamp: Long)

internal object PayRpc {
    private const val ENDPOINT = "https://api.mainnet-beta.solana.com"
    private fun config() = JSONObject().put("commitment","confirmed")
    private fun call(method: String, vararg args: Any): Any {
        val body = JSONObject().put("jsonrpc","2.0").put("id",1).put("method",method)
            .put("params",JSONArray(args.toList()))
        val response = JSONObject(request(ENDPOINT,body.toString()))
        ensurePay(!response.has("error") && !response.isNull("result"),
            "Solana couldn’t complete the check. Please retry.")
        return response.get("result")
    }
    private fun result(method:String,vararg args:Any) = call(method,*args) as JSONObject
    private fun encode(data:ByteArray):String = Base64.getEncoder().encodeToString(data)

    private fun systemAccount(a:JSONObject?) {
        ensurePay(a == null || (a.optString("owner")==SYSTEM_ID && !a.optBoolean("executable") &&
            a.optLong("space",-1)==0L), "Use a regular Solana wallet address. Program accounts aren’t supported.")
    }
    private fun tokenBalance(a:JSONObject,owner:String):Long {
        val token = a.getJSONObject("data").getJSONObject("parsed").getJSONObject("info")
        val amount = token.getJSONObject("tokenAmount")
        ensurePay(a.getString("owner")==TOKEN_ID && token.getString("mint")==USDC_MINT &&
            token.getString("owner")==owner && token.getString("state")=="initialized" &&
            amount.getInt("decimals")==Currency.USDC.scale, "Check the USDC token account.")
        return amount.getString("amount").toLong()
    }

    // Portfolio quantities can include wrapped SOL and non-associated accounts.
    // Only offer amount shortcuts for the precise accounts used by quote().
    fun spendable(owner:String):Map<Currency,Long>{
        PayWire.wallet(owner)
        val keys=listOf(owner,PayWire.associated(owner))
        val rows=result("getMultipleAccounts",JSONArray(keys),config().put("encoding","jsonParsed")).getJSONArray("value")
        check(rows.length()==2)
        val native=rows.optJSONObject(0)
        systemAccount(native)
        val lamports=native?.getLong("lamports") ?: 0L
        val usdc=rows.optJSONObject(1)?.let {tokenBalance(it,owner)} ?: 0L
        require(lamports>=0L && usdc>=0L)
        return mapOf(Currency.SOL to lamports,Currency.USDC to usdc)
    }

    // This call and every RPC method run on Dispatchers.IO. Always re-read chain
    // balances for a quote even if the market tab has a fresh valuation.
    fun quote(sender:String, to:PayTo):PayQuote {
        PayWire.wallet(sender)
        PayWire.wallet(to.recipient)
        ensurePay(sender!=to.recipient, "Choose a different wallet.")
        val raw = to.amount ?: throw PaymentProblem("Enter an amount.")
        ensurePay(raw>0, "Invalid amount.")
        val spl = to.asset == Currency.USDC
        val keys = mutableListOf(sender, to.recipient)
        if (spl) keys.addAll(listOf(PayWire.associated(sender),PayWire.associated(to.recipient)))
        val info = result("getMultipleAccounts",JSONArray(keys),config().put("encoding","jsonParsed"))
        val accounts = info.getJSONArray("value")
        ensurePay(accounts.length() == keys.size, "Couldn’t check the destination.")
        val source = accounts.optJSONObject(0)
        val dest = accounts.optJSONObject(1)
        systemAccount(source)
        systemAccount(dest)
        val balance = source?.getLong("lamports") ?: 0L
        ensurePay(balance>0, "Receive SOL first. Every transfer needs SOL for the network fee.")
        val slot = info.getJSONObject("context").getLong("slot")
        val create = spl && accounts.isNull(3)
        var tokens = 0L
        if (spl) {
            tokens = accounts.optJSONObject(2)?.let { tokenBalance(it,sender) } ?: 0
            ensurePay(tokens>=raw, "Not enough USDC in your associated account.")
            if (!create) tokenBalance(accounts.getJSONObject(3),to.recipient)
        } else {
            ensurePay(balance>=raw,"Not enough SOL for this transfer.")
            if (dest==null) {
                val min = (call("getMinimumBalanceForRentExemption",0,config()) as Number).toLong()
                ensurePay(raw>=min, "A new wallet needs at least " + Currency.SOL.format(min) + " SOL.")
            }
        }
        val rent = if(create) (call("getMinimumBalanceForRentExemption",165,config()) as Number).toLong() else 0L
        val start = SystemClock.elapsedRealtime()
        val hash = result("getLatestBlockhash",config().put("minContextSlot",slot)).getJSONObject("value")
        val data = PayWire.message(sender,to,hash.getString("blockhash"),create)
        val fee = result("getFeeForMessage",encode(data),config().put("minContextSlot",slot)).getLong("value")
        ensurePay(fee>=0 && rent>=0 && fee<=balance && rent<=balance-fee &&
            (spl || raw<=balance-fee-rent), "Leave enough SOL for the fee and account setup.")
        val simulation = result("simulateTransaction",encode(PayWire.unsigned(data)),
            config().put("sigVerify",false).put("encoding","base64").put("minContextSlot",slot))
            .getJSONObject("value")
        ensurePay(simulation.has("err") && simulation.isNull("err"),"Simulation failed. Check the amount and leave enough SOL for rent.")
        return PayQuote(sender,to,data,fee,rent,balance,tokens,hash.getLong("lastValidBlockHeight"),start,dest==null)
    }

    fun broadcast(data:ByteArray, expected:String) {
        val signature = call("sendTransaction",encode(data), JSONObject().put("encoding","base64")
            .put("skipPreflight",false).put("preflightCommitment","confirmed").put("maxRetries",3))
        ensurePay(signature == expected, "Check the transaction in Explorer.")
    }
    private fun state(record: JSONObject) = when {
        !record.has("err") -> "Pending"
        !record.isNull("err") -> "Failed"
        record.optString("confirmationStatus") in listOf("confirmed","finalized") -> "Confirmed"
        else -> "Pending"
    }

    fun status(signature: String, validThrough: Long): String {
        val result = result("getSignatureStatuses", JSONArray().put(signature),
            JSONObject().put("searchTransactionHistory",true)).getJSONArray("value")
        ensurePay(result.length()==1,"Status unavailable.")
        val record = result.optJSONObject(0)
        if (record!=null) return state(record)
        val finalized = (call("getBlockHeight",JSONObject().put("commitment","finalized")) as Number).toLong()
        return if(finalized>validThrough) "Not found" else "Pending"
    }

    fun received(request:PayTo):String? {
        val ref=checkNotNull(request.reference)
        PayWire.key(ref)
        val candidates=signatures(ref,5).filter { it.state=="Confirmed" }
        for(entry in candidates) {
            val tx=result("getTransaction",entry.signature,
                config().put("encoding","json").put("maxSupportedTransactionVersion",0))
            val id=tx.getJSONObject("transaction").getJSONArray("signatures").getString(0)
            if(id==entry.signature && request.matches(tx)) return id
        }
        return null
    }

    fun history(owner:String):List<ChainEntry> {
        PayWire.wallet(owner)
        return signatures(owner,8)
    }

    private fun signatures(owner:String,limit:Int):List<ChainEntry> {
        val rows = call("getSignaturesForAddress",owner,config().put("limit",limit)) as JSONArray
        return List(rows.length()) { i ->
            val row = rows.getJSONObject(i)
            val sig = row.getString("signature")
            ensurePay(sig.length in 64..88 && Base58.decode(sig).size==64,"Invalid transaction ID.")
            ChainEntry(sig,state(row),row.optLong("blockTime",0))
        }
    }
}
