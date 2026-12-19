package com.solagotchi

import android.app.Application
import com.funkatronics.encoders.Base58
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal data class Receipt(val owner:String, val signature:String, val height:Long, val state:String="Pending")

// Keep only the public transaction ID and the last valid block height per connected
// account. Never persist signed bytes. A lost RPC reply must not trigger a second send.
internal class PayReceipt(private val app:Application, private val scope:CoroutineScope) {
    private val prefs = app.getSharedPreferences("transfer_status",0)
    private val _last = MutableStateFlow<Receipt?>(null)
    val last = _last.asStateFlow()
    private var tracking: Job? = null
    private var active: String? = null

    private fun read(owner:String):Receipt? {
        val values = prefs.getString(owner,null)?.split(':') ?: return null
        if(values.size!=3 || values[0].length !in 64..88 || runCatching {
            Base58.decode(values[0]).size==64 }.getOrDefault(false).not()) return null
        return Receipt(owner,values[0],values[1].toLongOrNull() ?: return null,values[2])
    }
    private fun save(receipt:Receipt) = prefs.edit().putString(receipt.owner,
        receipt.signature + ":" + receipt.height + ":" + receipt.state).commit()

    fun attach(owner:String?) {
        if(owner == active) return
        active = owner
        tracking?.cancel()
        _last.value=owner?.let(::read)
        if(last.value?.state=="Pending") checkStatus()
    }

    suspend fun send(quote:PayQuote, signed:ByteArray, authorized:()->Boolean) {
        val sig = PayWire.signature(signed,quote.message,quote.sender)
        ensurePay(quote.current(),"Review expired. Nothing sent. Check the transfer again.")
        val receipt=Receipt(quote.sender,sig,quote.validThrough)
        ensurePay(active==receipt.owner && authorized() && _last.value?.state!="Pending",
            "The account changed or a transfer is pending.")
        withContext(Dispatchers.IO) {
            ensurePay(save(receipt),"Couldn’t save the receipt. Nothing sent.")
        }
        // The account can change while committing local state.
        if(active!=receipt.owner || !authorized() || !quote.current()) {
            prefs.edit().remove(receipt.owner).apply()
            throw PaymentProblem("Review expired or account changed. Nothing sent.")
        }
        _last.value=receipt
        try {
            withContext(Dispatchers.IO) { PayRpc.broadcast(signed,sig) }
        } catch(e: CancellationException) { throw e }
          catch(_:Exception) { /* A timeout is not proof of failure. Resolve by signature. */ }
        finally { if(active==receipt.owner) checkStatus() }
    }

    fun checkStatus() {
        val receipt = last.value ?: return
        if (tracking?.isActive == true || receipt.state!="Pending") return
        tracking = scope.launch {
            repeat(18) {
                val state = try {
                    withContext(Dispatchers.IO) { PayRpc.status(receipt.signature,receipt.height) }
                } catch(e:CancellationException) { throw e }
                  catch(_:Exception) { "Pending" }
                if(last.value!=receipt || active!=receipt.owner) return@launch
                if(state!="Pending") {
                    val resolved=receipt.copy(state=state)
                    prefs.edit().putString(receipt.owner,
                        resolved.signature + ":" + resolved.height + ":" + state).apply()
                    _last.value=resolved
                    return@launch
                }
                delay(if(it<4) 2000 else 8500)
            }
        }
    }
}
