package com.solagotchi

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.*
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val grape=Color(0xff5431cc)
private val plum=Color(0xff241851)
private val mintLight=Color(0xffbcff68)
private val alertRed=Color(0xffaf2348)

@Composable internal fun PaymentSheet(g:Garden,vm:MainViewModel,state:WalletUiState,last:Receipt?) {
    val owner=state.address
    val page=g.panel
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
        Box(Modifier.size(48.dp).clip(CircleShape).background(Color(0xffece6ff))
            .semantics { contentDescription="Back to wallet" }.terraceClick(systemMotionEnabled()){g.panel="wallet"},
            contentAlignment=Alignment.Center) { Symbol(TerraceIcon.NEXT,18,grape,90f) }
        Column(Modifier.weight(1f).padding(horizontal=12.dp)) {
            Label(when(page) { "pay-receive"->"Receive"; else->"Activity" },24,900)
            Label("Solana Mainnet  ·  "+owner?.short().orEmpty(),14,800,Soft)
        }
        ZecCoin()
    }
    if(!state.restored || owner==null || owner!=g.owner) {
        Label("Reconnect your wallet to continue.",16,800,Soft)
        return
    }
    key(owner,page) {
        val receipt=last?.takeIf { it.owner==owner }
        when(page) {
            "pay-receive"-> Receive(g,owner)
            "pay-activity"-> ActivityList(g,vm,owner,receipt)
        }
    }
}

@Composable internal fun CurrencyBar(selected:Currency,onChange:(Currency)->Unit) {
    Row(Modifier.fillMaxWidth().background(Color(0xffece7fa),RoundedCornerShape(20.dp)).padding(4.dp),
        horizontalArrangement=Arrangement.spacedBy(4.dp)) {
        Currency.entries.forEach { asset ->
            val active=selected==asset
            Row(Modifier.weight(1f).heightIn(min=48.dp).clip(RoundedCornerShape(16.dp))
                .background(if(active) snow else Color.Transparent).semantics { this.selected=active }
                .terraceClick(systemMotionEnabled()) { onChange(asset) },
                horizontalArrangement=Arrangement.Center,verticalAlignment=Alignment.CenterVertically) {
                if(asset==Currency.SOL)ZecCoin() else Box(Modifier.size(21.dp).background(Color(0xff207ee2),CircleShape),contentAlignment=Alignment.Center){Label("$",15,900,snow)}
                Label(asset.name,17,900,if(active) Ink else Soft,Modifier.padding(start=8.dp))
            }
        }
    }
}

@Composable private fun Amount(value:String,asset:Currency,optional:Boolean=false,change:(String)->Unit) {
    OutlinedTextField(value,{ if(it.length<=32)change(it.replace(',','.')) },Modifier.fillMaxWidth(),
        keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Decimal),singleLine=true,
        label={Label(if(optional)"Amount (optional)" else "Amount",14,800,Soft)},
        suffix={Label(asset.name,16,900,grape)},shape=RoundedCornerShape(18.dp),
        textStyle=LocalTextStyle.current.copy(color=Ink,fontSize=22.sp))
}

@Composable private fun Note(text:String) {
    Label(text,15,850,alertRed,Modifier.fillMaxWidth().background(Color(0xffffedf0),RoundedCornerShape(16.dp))
        .padding(13.dp).semantics { liveRegion=LiveRegionMode.Polite })
}

internal fun Garden.copyText(label:String,value:String) {
    host.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(label,value))
    if(android.os.Build.VERSION.SDK_INT<33) Toast.makeText(host,"Copied",Toast.LENGTH_SHORT).show()
    buzz()
}

@Composable private fun Receive(g:Garden,owner:String) {
    var asset by rememberSaveable { mutableStateOf(g.paymentAsset) }
    var text by rememberSaveable { mutableStateOf("") }
    CurrencyBar(asset){ if(it!=asset){asset=it;text=""} }
    val ref=rememberSaveable(owner,asset,text) {
        if(text.isBlank()) "" else com.funkatronics.encoders.Base58.encodeToString(
            ByteArray(32).also { java.security.SecureRandom().nextBytes(it) })
    }
    val payment=remember(owner,asset,text,ref) {
        try {
            PayWire.wallet(owner)
            PayTo(owner,asset,if(text.isBlank()) null else asset.units(text),ref.takeIf { it.isNotEmpty() })
        } catch(_:PaymentProblem) { null }
    }
    val request=payment?.uri()
    if(request!=null) key(request) {
        val bitmap by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null,request) {
            value=withContext(Dispatchers.Default){paymentQr(request).asImageBitmap()}
        }
        Column(Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(grape,plum)),RoundedCornerShape(27.dp))
            .padding(16.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(10.dp)) {
            Label(if(text.isBlank()) "Receive $asset" else asset.format(asset.units(text))+" $asset",
                22,900,mintLight,center=true)
            Box(Modifier.size(204.dp).clip(RoundedCornerShape(18.dp)).background(snow).padding(3.dp),contentAlignment=Alignment.Center) {
                bitmap?.let { Image(it,"Solana Pay QR for $asset",Modifier.fillMaxSize(),filterQuality=FilterQuality.None) }
            }
            AddressBlock(owner,snow)
        }
    } else Note("Enter a valid amount or leave the field blank.")
    Amount(text,asset,true){text=it}
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(10.dp)) {
        Key("Copy address",Lilac,Modifier.weight(1f)) { g.copyText("Solana address",owner) }
        if(request!=null) Key("Share request",Cobalt,Modifier.weight(1f)) {
            g.host.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                type="text/plain"; putExtra(Intent.EXTRA_TEXT,request)
            },"Share Solana Pay request"))
        }
    }
    if(payment?.amount!=null) key(payment) { CheckRequest(g,payment) }

}

@Composable private fun CheckRequest(g:Garden,payment:PayTo) {
    val scope=rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var match by remember { mutableStateOf<String?>(null) }
    val sig=match
    if(sig==null) {
        Key(if(busy)"Checking…" else "Check payment",snow,Modifier.fillMaxWidth()) {
            if(!busy) {
                busy=true
                scope.launch {
                    try {
                        match=withContext(Dispatchers.IO) { PayRpc.received(payment) }
                        if(match!=null) { g.buzz();g.refreshWallet() }
                        else status="No matching payment yet. Check your wallet before requesting again."
                    } catch(e:CancellationException) { throw e }
                    catch(_:Exception) { status="Couldn’t check Solana. Verify in your wallet." }
                    finally { busy=false }
                }
            }
        }
        Label(status ?: "Keep this QR open to check the payment.",14,800,Soft,
            Modifier.semantics {liveRegion=LiveRegionMode.Polite})
    } else {
        Key("Received · View in Explorer",mintLight,Modifier.fillMaxWidth()) { g.explore(sig) }
    }
}

internal fun Garden.explore(signature:String) {
    try { host.startActivity(Intent(Intent.ACTION_VIEW,Uri.parse("https://explorer.solana.com/tx/$signature"))) }
    catch(_:android.content.ActivityNotFoundException) {copyText("Signature",signature)}
}

@Composable private fun ReceiptCard(g:Garden,vm:MainViewModel,r:Receipt) {
    val done=r.state=="Confirmed"
    Column(Modifier.fillMaxWidth().background(if(done) Color(0xffe1f9cb) else Color(0xffeeeaff),RoundedCornerShape(24.dp))
        .padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment=Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Label("Last transfer",14,800,Soft)
                Label(r.state,24,900,Ink,Modifier.semantics {liveRegion=LiveRegionMode.Polite})
            }
            Still(g.p,80,if(done)Mood.SUN else Mood.CURIOUS)
        }
        Label(when(r.state) {
            "Confirmed" -> "Confirmed on Solana."
            "Failed" -> "The transfer failed. A network fee may still apply."
            "Not found" -> "The blockhash expired. Check Explorer and your balance before retrying."
            else -> "Waiting for confirmation. Don’t send again."
        },15,800,Ink)
        Label(r.signature.short(),14,850,Soft)
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            Key("Explorer",Cobalt,Modifier.weight(1f)) { g.explore(r.signature) }
            if(r.state=="Pending") Key("Check status",snow,Modifier.weight(1f)) { vm.transfers.checkStatus() }
            else Key("Copy ID",snow,Modifier.weight(1f)) { g.copyText("Signature",r.signature) }
        }
    }
}

@Composable private fun ActivityList(g:Garden,vm:MainViewModel,owner:String,r:Receipt?) {
    var revision by remember { mutableIntStateOf(0) }
    var history by remember { mutableStateOf<List<ChainEntry>?>(null) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(owner,revision,r?.state) {
        failed=false
        history=null
        try { history=withContext(Dispatchers.IO) { PayRpc.history(owner) } }
        catch(e:CancellationException) { throw e }
        catch(_:Exception) { failed=true }
    }
    if(r!=null) ReceiptCard(g,vm,r)
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
        Label("Wallet transactions",18,900,Ink,Modifier.weight(1f))
        Label("Refresh",15,900,grape,Modifier.terraceClick(systemMotionEnabled()) {
            revision++
            vm.transfers.checkStatus()
        }.padding(vertical=14.dp))
    }
    when {
        failed -> Note("Activity unavailable. Try again shortly.")
        history==null -> LinearProgressIndicator(Modifier.fillMaxWidth(),color=grape)
        history.isNullOrEmpty() -> Label("No transactions for this wallet yet.",16,800,Soft)
        else -> {
            val format=remember { DateTimeFormatter.ofPattern("MMM d, HH:mm",Locale.US).withZone(ZoneId.systemDefault()) }
            history.orEmpty().forEach { entry ->
                Row(Modifier.fillMaxWidth().background(snow,RoundedCornerShape(18.dp))
                    .terraceClick(systemMotionEnabled(),"View in Solana Explorer"){g.explore(entry.signature)}
                    .padding(14.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(9.dp)) {
                    Column(Modifier.weight(1f)) {
                        Label(entry.signature.short(),16,900)
                        if(entry.timestamp>0) Label(format.format(Instant.ofEpochSecond(entry.timestamp)),14,800,Soft)
                    }
                    Label(entry.state,15,900,if(entry.state=="Failed") alertRed else grape)
                    Symbol(TerraceIcon.NEXT,16,grape,-90f)
                }
            }
            Label("Latest wallet address activity. Token account history may differ.",14,800,Soft)
        }
    }
}
