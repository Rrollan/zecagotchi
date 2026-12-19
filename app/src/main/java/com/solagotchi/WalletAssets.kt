package com.solagotchi

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import java.math.BigDecimal

@Composable internal fun AddressBlock(address:String,color:Color){
    Text(address.chunked((address.length+1)/2).joinToString("\n"),
        Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription=address },
        textAlign=TextAlign.Center,fontFamily=FontFamily.Monospace,fontWeight=FontWeight.Bold,
        fontSize=15.sp,lineHeight=21.sp,color=color)
}

@Composable internal fun WalletAssets(g:Garden,state:WalletUiState) {
    val w=state.address ?: return
    WalletBack("Assets",w.short()+"  ·  Solana"){g.panel="wallet"}
    val f=g.walletReport
    if(g.owner!=w || f.wallet!=w)return
    var limit by remember(w){mutableIntStateOf(12)}
    if(g.walletLoading) LinearProgressIndicator(Modifier.fillMaxWidth(),color=Cobalt)
    if(g.walletError || f.fromCache || f.time==0L && !g.walletLoading)
        WalletLine("Refresh balances",if(f.time==0L)"Check your connection" else "Showing saved balances","Activity",Butter,Harbor){g.refreshWallet()}
    if(f.time>0L && f.totalHeld==0){
        Column(Modifier.fillMaxWidth().background(WalletTint,RoundedCornerShape(24.dp)).padding(20.dp),
            horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(8.dp)){
            Still(g.p,103,Mood.SUN)
            Label("Your wallet is empty",20,900,Harbor,center=true)
            Label("Receive or buy SOL to get started.",15,800,Soft,center=true)
        }
        WalletButton("Receive SOL"){g.paymentAsset=Currency.SOL;g.panel="pay-receive"}
        Key("Buy SOL",Lilac,Modifier.fillMaxWidth()){g.paymentAsset=Currency.SOL;g.panel="wallet-buy"}
        return
    }
    if(f.coins.isNotEmpty()){
        WalletLine("View portfolio","Allocation and 24h impact","assets",Matcha,Harbor){g.openDetail();g.panel=""}
        Column{
            val coins=if(g.hidden)f.coins.sortedBy{it.symbol} else f.coins
            coins.take(limit).forEach{ c->
                key(c.mint){AssetLine(c,f.total,false,g.hidden,false){g.overview();g.share=c;g.panel="holding"}}
            }
        }
    }
    if(f.unpriced.isNotEmpty() && limit>f.coins.size) {
        Label("No USD price",19,900,Harbor)
        Label("Excluded from the total. Tap a token to inspect its mint.",14,800,Soft)
        Column{
            f.unpriced.entries.take(limit-f.coins.size).forEach{(mint,qty)->
                val name=coinBook[mint]?.second ?: mint.short()
                val units=if(g.hidden)"••••" else BigDecimal.valueOf(qty).stripTrailingZeros().toPlainString()+" units"
                WalletLine(name,units,"assets"){g.panel="";g.page=2;g.scan(mint)}
            }
        }
    }
    if(limit<f.unpriced.size+f.coins.size)Key("Show more",Lilac,Modifier.fillMaxWidth()){limit+=12}
    if(f.time>0L && !g.walletError && !f.fromCache){
        Key("Refresh balances",Lilac,Modifier.fillMaxWidth()){if(!g.walletLoading)g.refreshWallet()}
    }
}
