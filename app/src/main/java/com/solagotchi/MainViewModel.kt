package com.solagotchi

import android.app.Application
import androidx.lifecycle.withResumed
import androidx.activity.ComponentActivity
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewModelScope
import com.funkatronics.encoders.Base58
import com.solanamobile.seekerconnect.DappIdentity
import com.solanamobile.seekerconnect.SeekerConnect
import com.solanamobile.seekerconnect.SeekerConnectConfig
import com.solanamobile.seekerconnect.SeekerConnectException
import com.solanamobile.seekerconnect.android.MwaSeekerLink
import com.solanamobile.seekerconnect.android.SharedPreferencesAuthorizationCache
import com.solanamobile.seekerconnect.compose.SeekerConnectDialogState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.*
import androidx.compose.runtime.mutableStateOf

data class WalletUiState(
    val address: String? = null,
    val isLoading: Boolean = false,
    val message: String? = null,
    val restored: Boolean = false,
    val deviceWallets: List<String> = emptyList(),
    val local: Boolean = false,
    val external: String? = null,
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    internal val transfers = PayReceipt(application,viewModelScope)
    val dialogs = SeekerConnectDialogState()

    // Our market host also serves the release certificate under /.well-known/assetlinks.json.
    private val seekerConnect = SeekerConnect(
        SeekerConnectConfig(
            identity = DappIdentity("Solagotchi", "https://solagotchi-pip.vercel.app", "pip.png"),
            chain = "solana:mainnet",
        ),
        MwaSeekerLink(application),
        SharedPreferencesAuthorizationCache(application),
        dialogs,
    )

    private val _uiState = MutableStateFlow(WalletUiState())
    val uiState: StateFlow<WalletUiState> = _uiState.asStateFlow()

    internal val pockets=PocketStore(application)
    private val app=application
    internal val challenge=mutableStateOf<LocalChallenge?>(null)
    private var demo=app.prefs.getBoolean("wallet.demo",false)
    private fun externalAddress()=seekerConnect.authorization.value?.accounts?.firstOrNull()?.address
    private fun publishExternal(address:String?) {
        _uiState.update { it.copy(external=address,address=if(it.local || demo) it.address else address) }
    }
    init {
        uiState.onEach { if(it.restored) transfers.attach(it.address) }.launchIn(viewModelScope)
        seekerConnect.authorization.onEach { publishExternal(it?.accounts?.firstOrNull()?.address) }.launchIn(viewModelScope)
        viewModelScope.launch {
            val wallets=withContext(Dispatchers.IO){pockets.all()}
            val saved=app.prefs.getString("local.active",null)?.takeIf {it in wallets}
            try { seekerConnect.restore() }
            catch(e:CancellationException){throw e}
            catch(_:Exception){ if(saved==null)_uiState.update { it.copy(message="Reconnect to refresh your wallet.") } }
            finally {
                val other=externalAddress()
                _uiState.update { it.copy(restored=true,deviceWallets=wallets,address=if(demo)null else saved?:other,local=saved!=null,external=other) }
            }
        }
    }
    private fun choose(local:String?,wallets:List<String> = uiState.value.deviceWallets) {
        require(local==null || local in wallets)
        val external=externalAddress()
        lastReview=null
        demo=false
        app.prefs.edit().putBoolean("wallet.demo",false).putString("local.active",local).apply()
        _uiState.update { it.copy(address=local?:external,local=local!=null,external=external,deviceWallets=wallets,message=null) }
    }
    internal fun useDemo(){
        if(!uiState.value.restored || uiState.value.isLoading)return
        demo=true
        lastReview=null
        app.prefs.edit().putBoolean("wallet.demo",true).remove("local.active").apply()
        _uiState.update {it.copy(address=null,local=false,message=null)}
    }
    internal fun activate(w:String?) {
        if(uiState.value.restored && !uiState.value.isLoading) choose(w)
    }
    internal suspend fun addLocal(file:ByteArray,password:ByteArray) {
        val w=PocketArchive.address(file)
        ensurePay(!uiState.value.isLoading && uiState.value.restored,"Finish the current request first.")
        val refreshed=withContext(Dispatchers.IO){
            PocketArchive.unlocked(file,w,password){}
            pockets.install(file)
            pockets.all()
        }
        choose(w,refreshed)
    }
    internal suspend fun removeLocal(w:String,password:ByteArray) {
        ensurePay(!uiState.value.isLoading && uiState.value.local && uiState.value.address==w &&
            transfers.last.value?.state!="Pending","Finish the pending transfer first.")
        val refreshed=withContext(Dispatchers.IO) {
            PocketArchive.unlocked(pockets.data(w),w,password){}
            pockets.remove(w)
            pockets.all()
        }
        app.prefs.edit().remove("name.$w").apply()
        choose(null,refreshed)
    }
    fun connect(host: ComponentActivity) = host.lifecycleScope.launch {
        perform {
            if(externalAddress()==null)seekerConnect.connect(host)
            ensurePay(externalAddress()!=null,"No account selected.")
            choose(null)
            null
        }
    }

    private fun selected(w:String,local:Boolean):Boolean {
        val s=uiState.value
        return s.restored && s.local==local && s.address==w && (if(local) w in s.deviceWallets else externalAddress()==w)
    }
    // A signing request is tied to the visible activity and a single immutable payload.
    // Neither an approval nor an unlocked wallet is carried across activities.
    private suspend fun requestLocal(w:String,data:ByteArray,title:String,summary:String,quote:PayQuote?=null):ByteArray {
        val q=LocalChallenge(w,title,summary,data.copyOf(),quote)
        check(challenge.value==null)
        challenge.value=q
        try {
            val sig=q.result.await()
            ensurePay(selected(w,true) && data.contentEquals(q.payload),"Account changed. Review again.")
            return sig
        } finally {
            q.result.cancel()
            if(challenge.value===q)challenge.value=null
        }
    }
    internal suspend fun confirm(host:ComponentActivity,q:LocalChallenge,pass:ByteArray?) {
        ensurePay(challenge.value===q && selected(q.address,true),"Review this request again.")
        if(q.quote?.current()==false) {q.abort("Review expired. Nothing sent.");return}
        val signature=when {
            pass!=null -> withContext(Dispatchers.IO){
                PocketArchive.unlocked(pockets.data(q.address),q.address,pass){PocketArchive.sign(it,q.address,q.payload)}
            }
            android.os.Build.VERSION.SDK_INT>=30 -> DeviceSeal.sign(host,q.address,q.title,q.address.short(),q.payload)
            else -> throw PaymentProblem("Use your wallet password.")
        }
        if(pass==null) kotlinx.coroutines.withTimeoutOrNull(2500L){host.lifecycle.withResumed { true }}
        ensurePay(challenge.value===q && selected(q.address,true) && host.lifecycle.currentState.isAtLeast(
            androidx.lifecycle.Lifecycle.State.RESUMED),"Return to the app to sign.")
        if(q.quote?.current()==false) q.abort("Review expired. Nothing sent.")
        else q.result.complete(signature)
    }

    fun signMessage(host: ComponentActivity, petName: String) = host.lifecycleScope.launch {
        perform {
            val address = checkNotNull(_uiState.value.address)
            val message = "Solagotchi: bond with $petName on this device. No transaction or payment.\nWallet: $address\nNonce: ${java.util.UUID.randomUUID()}"
            val bytes = message.encodeToByteArray()
            val local=uiState.value.local
            val payload=if(local) requestLocal(address,bytes,"Unlock DJ headphones",message)
                else seekerConnect.signMessages(host,listOf(address),listOf(bytes)).single()
            // Seeker Connect 0.2 returns the original message followed by a signature.
            val signature = if (payload.size == 64) payload else {
                check(payload.size == bytes.size + 64 && payload.copyOf(bytes.size).contentEquals(bytes))
                payload.copyOfRange(bytes.size, payload.size)
            }
            check(signature.size == 64 && org.bouncycastle.math.ec.rfc8032.Ed25519.verify(
                signature, 0, Base58.decode(address), 0, bytes, 0, bytes.size
            ))
            check(selected(address,local))
            host.prefs.edit().putString("bond", address).apply()
            "Verified · ${Base58.encodeToString(signature).short()}"
        }
    }

    // Keep the exact reviewed transaction across rotation only. Never restore
    // approval after process death and never sign from an activity lifecycle callback.
    internal var lastReview: PayQuote? = null
        private set

    internal fun approve(host: ComponentActivity, quote: PayQuote) = host.lifecycleScope.launch {
        perform {
            val local=uiState.value.local
            fun authorized()=selected(quote.sender,local)
            ensurePay(authorized() && quote.current() && transfers.last.value?.state != "Pending",
                "Account or quote changed. Please review again.")
            lastReview = quote
            val signed=if(local) {
                val amount=quote.to.asset.format(quote.amount)+" "+quote.to.asset.name
                val sig=requestLocal(quote.sender,quote.message,"Send "+amount,quote.to.recipient,quote)
                byteArrayOf(1)+sig+quote.message
            } else seekerConnect.signTransactions(host,listOf(PayWire.unsigned(quote.message))).single()
            // Once approved, survive rotation while persisting the receipt and submitting once.
            viewModelScope.async { transfers.send(quote,signed,::authorized) }.await()
            null
        }
    }

    internal fun clearNotice() {
        if(!uiState.value.isLoading) _uiState.update { it.copy(message=null) }
    }

    fun disconnect() = viewModelScope.launch {
        perform {
            lastReview=null
            if(externalAddress()!=null)seekerConnect.disconnect()
            choose(null)
            getApplication<Application>().prefs.edit().remove("bond").apply()
            null
        }
    }

    private suspend fun perform(action: suspend () -> String?) {
        if (_uiState.value.isLoading || !_uiState.value.restored) return
        _uiState.update { it.copy(isLoading = true, message = null) }
        try {
            val message = action()
            _uiState.update { it.copy(message = message) }
        } catch (e: PaymentProblem) {
            _uiState.update { it.copy(message=e.message) }
        } catch (e: SeekerConnectException) {
            val reason = e.code.toString().uppercase()
            val notice = when {
                "CANCEL" in reason || "DECLIN" in reason || "REJECT" in reason -> "Request cancelled. You can try again."
                "NO_WALLET" in reason || "NOT_FOUND" in reason -> "Install a Solana Mobile wallet on this phone, then try again."
                "TIMEOUT" in reason -> "Wallet timed out. Reopen your wallet and retry."
                else -> "Wallet request failed. Open your Solana wallet and try again."
            }
            _uiState.update { it.copy(message = notice) }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            _uiState.update { it.copy(message = "Wallet verification failed. Please retry.") }
        } finally {
            _uiState.update { it.copy(isLoading = false) }
        }
    }
}


internal class LocalChallenge(val address:String,val title:String,val summary:String,val payload:ByteArray,val quote:PayQuote?) {
    val result=CompletableDeferred<ByteArray>()
    fun abort(reason:String="Cancelled. Nothing signed.") {
        result.completeExceptionally(PaymentProblem(reason))
    }
}
