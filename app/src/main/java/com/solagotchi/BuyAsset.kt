package com.solagotchi

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*
import java.math.BigDecimal
import java.math.RoundingMode

internal fun Currency.providerUrl()=when(this) {
    Currency.SOL -> "https://www.moonpay.com/buy/sol"
    Currency.USDC -> "https://www.moonpay.com/buy/usdc"
}
internal fun buyEstimate(input:String,price:Double):String? {
    if(!price.isFinite() || price<=0 || !Regex("[0-9]{1,7}(\\.[0-9]{1,2})?").matches(input))return null
    val value=input.toBigDecimalOrNull()?.takeIf{it.signum()>0}?:return null
    return value.divide(BigDecimal.valueOf(price),6,RoundingMode.DOWN).takeIf{it.signum()>0}
        ?.stripTrailingZeros()?.toPlainString()
}

@Composable internal fun BuyAsset(g:Garden,state:WalletUiState) {
    WalletBack("Buy crypto","Solana Mainnet"){g.panel="wallet"}
    val w=state.address
    if(w==null || g.owner!=w || !state.restored){Label("Choose a wallet first.");return}
    var asset by rememberSaveable {mutableStateOf(g.paymentAsset)}
    var input by rememberSaveable { mutableStateOf("50") }
    var error by remember {mutableStateOf<String?>(null)}
    var retry by remember{mutableIntStateOf(0)}
    val c=g.host
    var loading by remember {mutableStateOf(true)}
    var cached by remember {mutableStateOf(false)}
    val quote by produceState<Coin?>(null,asset,retry) {
        value=null
        loading=true
        try {
            val f=withContext(Dispatchers.IO){c.tokenQuote(asset.mint,retry>0)}
            loading=false
            cached=f.fromCache
            if(System.currentTimeMillis()-f.time in 0L..120000L)value=f.coins.firstOrNull{it.mint==asset.mint}
            delay((f.time+120000-System.currentTimeMillis()).coerceIn(0,120000))
            value=null
        }catch(e:CancellationException){throw e}catch(_:Exception){value=null;loading=false}
    }
    CurrencyBar(asset){asset=it;error=null}
    Column(Modifier.fillMaxWidth().background(WalletTint,RoundedCornerShape(22.dp)).padding(16.dp),
        horizontalAlignment=Alignment.CenterHorizontally, verticalArrangement=Arrangement.spacedBy(10.dp)){
        OutlinedTextField(input,{s->
            val raw=s.replace(',','.')
            if(Regex("[0-9]{0,7}(\\.[0-9]{0,2})?").matches(raw))input=raw
        }, Modifier.fillMaxWidth(),singleLine=true,keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Decimal),
            shape=RoundedCornerShape(17.dp),label={Text("Estimate in USD")},prefix={Text("$")})
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(7.dp)){
            for(amount in listOf("25","50","100","250"))Box(Modifier.weight(1f)
                .background(if(input==amount)Cobalt else snow,RoundedCornerShape(16.dp))
                .terraceClick(systemMotionEnabled()){input=amount;g.tickFeedback()}.heightIn(min=42.dp),
                contentAlignment=Alignment.Center){Label("$"+amount,15,900,if(input==amount)snow else Harbor)}
        }
        val rate=quote?.takeIf {it.mint==asset.mint}
        if(rate!=null){
            val estimate=buyEstimate(input,rate.price)
            Label(if(estimate!=null)"≈ $estimate $asset" else "Enter an amount",22,900,Harbor)
            Row(verticalAlignment=Alignment.CenterVertically) {
                if(cached) Label("Cached  ·  ",11,800,Soft)
            }
        }else if(loading) Label("Getting a price…",15,800,Soft)
        else Label("Refresh estimate",15,850,Cobalt,Modifier.terraceClick(false){retry++}.padding(8.dp))
    }
    Label("Receiving address",17,900,Harbor)
    AddressBlock(w,Harbor)

    Label("Choose $asset on Solana in MoonPay. Enter the amount there and paste this address. Check the network and address before paying.",15,800)
    Label("MoonPay handles checkout and sets the rate, fees and limits. Availability and ID checks vary by region.",14,750,Soft)
    error?.let{WalletError(it)}
    WalletButton("Copy address & open MoonPay",buyEstimate(input,1.0)!=null){
        g.copyText("Solana address",w)
        try{c.startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(asset.providerUrl())).addCategory(Intent.CATEGORY_BROWSABLE))}
        catch(_:android.content.ActivityNotFoundException){error="Install a browser to open MoonPay."}
    }
}
