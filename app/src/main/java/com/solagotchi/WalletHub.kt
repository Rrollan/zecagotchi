package com.solagotchi

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.*

internal val Matcha=Color(0xffbdff67)
internal val Harbor=Color(0xff201b47)
internal val WalletTint=Color(0xfff1effc)
internal val Peacock=Color(0xff006d62)
internal fun Garden.pocketName(w:String,local:Boolean)=
    prefs.getString("name.$w",null) ?: if(local) "Pip wallet" else "Connected wallet"

@Composable internal fun WalletError(message:String){
    Label(message,15,850,Color(0xff9e193a),Modifier.fillMaxWidth()
        .background(Color(0xffffe9ef),RoundedCornerShape(17.dp))
        .padding(13.dp).semantics{liveRegion=LiveRegionMode.Polite})
}

@Composable internal fun WalletBack(title:String,subtitle:String="",back:()->Unit) {
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,
        horizontalArrangement=Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(48.dp).clip(CircleShape).background(WalletTint)
            .terraceClick(systemMotionEnabled(),"Back",click=back),contentAlignment=Alignment.Center) {
            Symbol(TerraceIcon.NEXT,19,Cobalt,90f)
        }
        Column(Modifier.weight(1f)) {
            Label(title,23,900,Harbor)
            if(subtitle.isNotEmpty())Label(subtitle,14,800,Soft)
        }
        ZecCoin()
    }
}

@Composable internal fun WalletButton(title:String,enabled:Boolean=true,action:()->Unit) {
    DuoButton(title,DuoPurple,DuoPurpleEdge,snow,Modifier.fillMaxWidth(),size=17,enabled=enabled,action=action)
}

// All paths share the same round end caps and 24-unit grid.
@Composable private fun Mark(mark:String,tint:Color,side:Int=23) {
    Canvas(Modifier.size(side.dp)){
        val s=size.width/24f
        fun pt(x:Int,y:Int)=Offset(x*s,y*s)
        fun stroke(ax:Int,ay:Int,bx:Int,by:Int) = drawLine(tint,pt(ax,ay),pt(bx,by),2.6f*s,StrokeCap.Round)
        fun rect(x:Int,y:Int,w:Int,h:Int)=drawRoundRect(tint,pt(x,y),Size(s*w,s*h),CornerRadius(s*2.6f),style=Stroke(s*2.15f))
        when(mark){
            "Send","Receive"->rotate(if(mark=="Receive")180f else 0f){
                stroke(5,19,19,5);stroke(6,5,19,5);stroke(19,5,19,18)
            }
            "Buy"->{rect(2,5,20,15);stroke(3,10,21,10);stroke(6,15,10,15)}
            "Activity"->{drawCircle(tint,9*s,center,style=Stroke(2.35f*s));stroke(12,7,12,12);stroke(12,12,16,14)}
            "plus"->{stroke(12,4,12,20);stroke(4,12,20,12)}
            "copy"->{rect(8,8,13,13);stroke(3,15,3,4);stroke(3,4,15,4)}
            "file"->{rect(5,2,14,20);stroke(9,9,15,9);stroke(9,14,13,14)}
            "check"->{stroke(4,12,10,18);stroke(10,18,20,6)}
            "lock"->{rect(4,10,16,11);drawArc(tint,180f,180f,false,pt(7,2),Size(10*s,15*s),style=Stroke(2.25f*s));stroke(12,14,12,16)}
            "link"->{rect(2,8,12,8);rect(10,8,12,8)}
            else->{rect(2,5,20,15);stroke(8,15,8,16);stroke(12,12,12,16);stroke(16,9,16,16)}
        }
    }
}
@Composable internal fun WalletLine(title:String,sub:String,icon:String,fill:Color=WalletTint,accent:Color=Cobalt,
    active:Boolean=false,enabled:Boolean=true,onClick:()->Unit){
    Row(Modifier.fillMaxWidth().heightIn(min=59.dp).clip(RoundedCornerShape(17.dp))
        .terraceClick(systemMotionEnabled(),enabled=enabled,click=onClick).padding(vertical=6.dp,horizontal=2.dp),
        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(11.dp)) {
        Box(Modifier.size(44.dp).background(fill,RoundedCornerShape(15.dp)),contentAlignment=Alignment.Center){Mark(icon,accent)}
        Column(Modifier.weight(1f)) {
            Label(title,17,900,Harbor)
            if(sub.isNotBlank())Label(sub,14,750,Soft)
        }
        if(active)Mark("check",Peacock) else Symbol(TerraceIcon.NEXT,18,Soft,-90f)
    }
}

@Composable private fun Banner(g:Garden,owner:String?,state:WalletUiState){
    val report=g.walletReport
    val linked=owner!=null && g.owner==owner
    val unavailable=!linked || report.time==0L || report.totalHeld>0 && report.coins.isEmpty()
    val large=LocalDensity.current.fontScale>1.22f
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp))
        .background(Brush.linearGradient(listOf(Harbor,Color(0xff44329c))))) {
        Canvas(Modifier.matchParentSize()){
            val w=size.width
            val p=Offset(.89f*w,size.height*.7f)
            drawCircle(Color(0xff6446dc),.34f*w,p)
            drawCircle(Color(0xff9d7bff),.25f*w,p)
            drawCircle(Color(0xffffd469),.18f*w,p)
            for(i in 0..2){
                val a=Offset(w*(.59f+i*.17f),size.height*listOf(.34f,.14f,.25f)[i])
                val r=(if(i==1)6 else 3).dp.toPx()
                drawLine(snow,a-Offset(r,0f),a+Offset(r,0f),1.8.dp.toPx(),StrokeCap.Round)
                drawLine(snow,a-Offset(0f,r),a+Offset(0f,r),1.8.dp.toPx(),StrokeCap.Round)
            }
        }
        if(!large) Box(Modifier.align(Alignment.BottomEnd).offset(x=4.dp,y=8.dp)){
            Still(g.p,if(owner==null)115 else 100,Mood.SUN)
        }
        Column(Modifier.fillMaxWidth(if(large)1f else .69f).padding(start=18.dp,top=18.dp,bottom=18.dp),
            verticalArrangement=Arrangement.spacedBy(4.dp)){
            if(owner==null){
                Label("Solana  ·  Mainnet",14,850,Matcha)
                Label("Your wallet",26,900,snow)
                Label("Check your assets and pay with SOL or USDC.",15,750,snow)
            }else{
                Label(if(report.hasUnpricedAssets)"Priced assets" else "Wallet balance",14,850,Matcha)
                val amount=when{g.hidden->"••••••";unavailable->"—";else->money(report.total)}
                Label(amount,if(amount.length>11)21 else 29,900,snow)
                Row(Modifier.clip(RoundedCornerShape(10.dp)).background(snow.copy(.15f))
                    .terraceClick(systemMotionEnabled(),"Copy address"){ g.copyText("Solana address",owner) }
                    .padding(horizontal=11.dp,vertical=8.dp),verticalAlignment=Alignment.CenterVertically,
                    horizontalArrangement=Arrangement.spacedBy(7.dp)){
                    Label(owner.short(),15,850,snow);Mark("copy",snow,16)
                }
            }
        }
    }
}

@Composable internal fun QuickActions(g:Garden,pending:Boolean=false,asset:Currency=Currency.SOL,
    ready:()->Unit={}) {
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(3.dp)){
        listOf("Send","Receive","Buy","Activity").forEachIndexed { index,name->
            val motion=systemMotionEnabled()
            Column(Modifier.weight(1f).clip(RoundedCornerShape(19.dp))
                .terraceClick(motion){
                    ready();g.buzz();g.paymentAsset=asset
                    g.panel=when(index){0->if(pending)"pay-activity" else "pay-send"
                        1->"pay-receive";2->"wallet-buy";else->"pay-activity"}
                }.padding(vertical=5.dp),horizontalAlignment=Alignment.CenterHorizontally,
                verticalArrangement=Arrangement.spacedBy(5.dp)) {
                val fill=listOf(DuoPurple,Matcha,Color(0xffb4edff),WalletTint)[index]
                Box(Modifier.size(53.dp).background(fill,CircleShape),contentAlignment=Alignment.Center) {
                    Mark(name,if(index==0)snow else Harbor,25)
                }
                Label(if(index==0&&pending)"Pending" else name,14,900,Harbor,center=true)
            }
        }
    }
}

@Composable internal fun Wallet(g:Garden,vm:MainViewModel,state:WalletUiState){
    val busy=state.isLoading || !state.restored
    val owner=state.address
    val report=g.walletReport
    val receipt by vm.transfers.last.collectAsStateWithLifecycle()
    val pending=receipt?.let{it.owner==owner && it.state=="Pending"}==true
    val motion=systemMotionEnabled()
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
        if(owner==null){
            ZecCoin()
            Label("Wallets",23,900,Harbor,Modifier.weight(1f).padding(start=10.dp))
        } else Row(Modifier.weight(1f).clip(RoundedCornerShape(16.dp))
            .terraceClick(motion,enabled=!busy){g.panel="wallet-list"},verticalAlignment=Alignment.CenterVertically) {
            ZecCoin()
            Column(Modifier.padding(horizontal=10.dp).weight(1f,false)){
                Label(g.pocketName(owner,state.local),19,900,Ink,lines=1)
                Label(if(state.local)"On this device · Solana" else "External · Solana",13,800,Soft)
            }
            Symbol(TerraceIcon.NEXT,16,Cobalt)
        }
        Box(Modifier.size(48.dp).clip(CircleShape).terraceClick(motion,"Close"){g.panel=""},contentAlignment=Alignment.Center){
            Symbol(TerraceIcon.NEXT,18,Soft)
        }
    }
    if(busy)LinearProgressIndicator(Modifier.fillMaxWidth(),color=Cobalt)
    state.message?.takeUnless{it.startsWith("Verified")}?.let{WalletError(it)}
    Banner(g,owner,state)
    if(owner==null) {
        WalletButton(if(busy)"Connecting…" else if(state.external!=null)"Use connected wallet" else "Connect wallet",!busy){g.buzz();vm.connect(g.host)}
        Label(state.external?.let { "Connected  ·  "+it.short() } ?: "Use Phantom or another Solana wallet.",14,750,Soft,Modifier.fillMaxWidth(),center=true)
        Column {
            if(state.deviceWallets.isNotEmpty() || state.external!=null)
                WalletLine("Manage wallets","Choose a saved address or disconnect","lock",enabled=!busy){g.panel="wallet-list"}
            WalletLine("Create wallet","New address with an encrypted backup","plus",Matcha,Harbor,enabled=!busy){g.panel="vault-new"}
            WalletLine("Restore wallet","Open a Solagotchi backup","file",enabled=!busy){g.panel="vault-restore"}
        }
        if(!busy)PracticeLink(g)
    } else if(g.owner==owner) {
        val empty=report.time>0 && report.totalHeld==0
        if(!busy) QuickActions(g,pending){vm.clearNotice()}
        if(busy)Label(if(state.local)"Waiting for your approval…" else "Approve in your wallet to continue.",15,800,Soft)
        when{
            g.walletError || report.fromCache->WalletLine("Refresh balances",if(g.walletError)"Last update failed. Tap to retry." else "Showing a saved quote.","Activity",Butter,Harbor){g.refreshWallet()}
            g.walletLoading && report.time==0L ->Label("Checking Solana…",15,800,Soft)
            empty ->Label("Receive or buy SOL to cover network fees.",15,800,Soft)
            report.totalHeld>report.coins.size-> Label("Priced "+report.coins.size+" of "+report.totalHeld+" holdings",15,800,Soft)
        }
        if(pending)Label("Transfer pending. Open Activity for updates.",15,800,Soft)
        val verified=g.prefs.getString("bond",null)==owner
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(21.dp)).background(WalletTint)
            .terraceClick(motion,enabled=!busy){
                if(verified){g.save(g.p.copy(hat=4));g.panel="";g.page=0}
                else vm.signMessage(g.host,g.p.name)
            }.padding(12.dp),verticalAlignment=Alignment.CenterVertically){
            Still(g.p.copy(hat=4),52,Mood.SUN)
            Column(Modifier.weight(1f).padding(start=9.dp)){
                Label(if(verified)"DJ headphones unlocked" else "Unlock DJ headphones",16,900)
                if(!verified)Label("Optional signature · No fee",13,800,Soft)
                Label(if(verified)"Wear DJ headphones" else "Sign message",15,900,Cobalt)
            }
            Symbol(TerraceIcon.NEXT,17,Cobalt,-90f)
        }
        Column{
            WalletLine("Assets","Balances and token details","assets",Color(0xffb4edff),Harbor){g.panel="wallet-assets"}
            WalletLine("Manage wallets","Switch accounts or add a wallet","lock",enabled=!busy){g.panel="wallet-list"}
        }

    }
}

@Composable internal fun WalletList(g:Garden,vm:MainViewModel,state:WalletUiState) {
    val busy=state.isLoading || !state.restored
    var connecting by remember {mutableStateOf(false)}
    LaunchedEffect(state.external,state.isLoading) {
        if(connecting && !busy) {
            if(state.external!=null && !state.local)g.panel="wallet"
            connecting=false
        }
    }
    WalletBack("Wallets","Solana Mainnet"){g.panel="wallet"}
    state.message?.takeUnless{it.startsWith("Verified")}?.let{ WalletError(it) }
    if(state.external!=null || state.deviceWallets.isNotEmpty()){
        Column {
            fun select(w:String?) {vm.activate(w);g.buzz();g.panel="wallet"}
            state.external?.let { w->WalletLine(g.pocketName(w,false),"External · "+w.short(),"link",
                active=!state.local,enabled=!busy){select(null)} }
            state.deviceWallets.forEach {w->
                WalletLine(g.pocketName(w,true),"On device · "+w.short(),"lock",Color(0xffdeffc6),Peacock,
                    active=state.address==w && state.local,enabled=!busy){select(w)}
            }
        }
    }
    if(state.address!=null) {
        WalletLine("Account settings","Name, address"+ if(state.local)" and recovery" else " and connection","assets",enabled=!busy){g.panel="wallet-details"}
    }
    HorizontalDivider(color=DuoBorder)
    Column {
        if(state.external==null) WalletLine("Connect wallet","Phantom or another Solana wallet","link",enabled=!busy){
            connecting=true;vm.connect(g.host)
        }
        WalletLine("Create wallet","Set up another address","plus",Matcha,Harbor,enabled=!busy){g.panel="vault-new"}
        WalletLine("Restore wallet","Use a Solagotchi backup","file",enabled=!busy){g.panel="vault-restore"}
    }
    if(state.address!=null && !busy)Key("Return to demo",Lilac,Modifier.fillMaxWidth()){vm.useDemo();g.panel=""}
}

@Composable internal fun WalletDetails(g:Garden,vm:MainViewModel,state:WalletUiState){
    WalletBack("Account settings",if(state.local)"On this device" else "External wallet"){g.panel="wallet-list"}
    val w=state.address?:return
    var title by remember(w){mutableStateOf(g.pocketName(w,state.local))}
    val receipt by vm.transfers.last.collectAsStateWithLifecycle()
    var revision by remember{mutableIntStateOf(0)}
    OutlinedTextField(title,{title=it.filterNot(Char::isISOControl).take(22)},Modifier.fillMaxWidth(),singleLine=true,
        label={Text("Wallet name")},shape=RoundedCornerShape(18.dp))
    if(title.isNotBlank() && title.trim()!=g.pocketName(w,state.local))
        WalletButton("Save name"){g.prefs.edit().putString("name.$w",title.trim()).apply();g.buzz();g.panel="wallet-list"}
    AddressBlock(w,Harbor)
    Key("Copy address",Lilac,Modifier.fillMaxWidth()){g.copyText("Solana address",w)}
    if(state.local){
        WalletLine("Save another backup","Keep the file separate from your password","file"){g.panel="vault-copy"}
        if(DeviceSeal.available(g.host)){
            val enabled=remember(revision){DeviceSeal.enabled(g.host,w)}
            WalletLine(if(enabled)"Turn off device unlock" else "Use device unlock",
                if(enabled)"Require your password for every signature" else "Confirm with biometrics or screen lock",
                "lock",active=enabled){
                if(enabled) {DeviceSeal.disable(g.host,w);revision++;g.buzz()} else g.panel="vault-enable"
            }
        }
        if(receipt?.state!="Pending") Label("Remove from this device",16,900,Red,Modifier
            .terraceClick(systemMotionEnabled()){g.panel="vault-remove"}.padding(vertical=14.dp))
    }else{
        Label("Manage recovery and security in your connected wallet.",15,800,Soft)
        Key("Disconnect",Lilac,Modifier.fillMaxWidth()){vm.disconnect();g.panel="wallet"}
    }
}
