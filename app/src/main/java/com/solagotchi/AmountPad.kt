package com.solagotchi

import android.content.ClipboardManager
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*

internal fun balancePart(available:Long,percent:Int):Long {
    require(available>=0L && percent in listOf(25,50,75))
    return (available/100)*percent + ((available%100)*percent)/100
}

@Composable private fun Spendable(g:Garden,asset:Currency,checking:Boolean,set:(String)->Unit) {
    val owner=g.owner ?: return
    val balances by produceState<Map<Currency,Long>?>(null,owner) {
        try {
            value=withContext(Dispatchers.IO){PayRpc.spendable(owner)}
            delay(60_000)
            value=null
        } catch(e:CancellationException){throw e}
          catch(_:Exception){value=null}
    }
    val funds=balances?.get(asset) ?: return
    val sol=balances?.get(Currency.SOL) ?: return
    Label("Available  "+asset.format(funds)+" "+asset.name,14,800,GlowIce,Modifier.padding(top=6.dp),center=true)
    if(sol==0L) {
        Label("Receive SOL first for network fees.",14,800,GlowLime,center=true)
    } else if(funds>0L) Row(horizontalArrangement=Arrangement.spacedBy(9.dp)){
        for(percent in listOf(25,50,75)){
            val amount=balancePart(funds,percent)
            if(amount>0L)Box(Modifier.padding(top=5.dp).clip(CircleShape).background(snow.copy(.13f))
                .terraceClick(systemMotionEnabled(),enabled=!checking) {set(asset.format(amount));g.tickFeedback()}
                .size(70.dp,42.dp),contentAlignment=Alignment.Center) {Label("$percent%",15,900,snow)}
        }
    }
}

internal fun appendDigit(value:String,button:String,asset:Currency):String {
    if(button=="erase")return value.dropLast(1)
    if(button==".")return if('.' in value)value else value.ifEmpty{"0"}+"."
    if(button.length!=1 || button[0] !in '0'..'9')return value
    if(value.substringAfter('.',"").length>=asset.scale || value.length>=19)return value
    return if(value=="0")button else value+button
}

@Composable internal fun CoveButton(title:String,enabled:Boolean,action:()->Unit) {
    Box(Modifier.fillMaxWidth().padding(vertical=5.dp).heightIn(min=58.dp)
        .clip(CircleShape).background(if(enabled)snow else snow.copy(.15f))
        .terraceClick(systemMotionEnabled(),enabled=enabled,click=action).padding(horizontal=14.dp,vertical=8.dp),
        contentAlignment=Alignment.Center) {
        Label(title,18,900,if(enabled)GlowInk else GlowIce,center=true)
    }
}

@Composable internal fun WarningText(message:String){
    Label(message,15,850,Color(0xffffe1ac),Modifier.fillMaxWidth().padding(vertical=6.dp)
        .semantics {liveRegion=LiveRegionMode.Polite},center=true)
}

@Composable internal fun AmountPad(
    g:Garden, raw:String, asset:Currency, digits:String, usd:Double?, checking:Boolean,error:String?,
    update:(String)->Unit,switch:(Currency)->Unit,set:(String)->Unit,scan:()->Unit,check:()->Unit
) {
    val motion=systemMotionEnabled()
    val focus=LocalFocusManager.current
    val ime=WindowInsets.ime.getBottom(LocalDensity.current)>0
    val link=raw.startsWith("solana:",true)
    val parsed=remember(raw,asset){runCatching{PayWire.read(raw,asset)}.getOrNull()}
    val fixed=link && parsed?.amount!=null
    val valid=remember(asset,digits){runCatching{asset.units(digits)}.isSuccess}
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val h=maxHeight
        val compact=h<600.dp
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).heightIn(min=h)
            .padding(bottom=12.dp),horizontalAlignment=Alignment.CenterHorizontally) {
            Spacer(Modifier.height(12.dp))
            RecipientField(raw,parsed,checking,{ if(link && it.isEmpty())set("");update(it) },scan)
            if(ime) {
                if(error!=null)WarningText(error)
                Spacer(Modifier.height(18.dp))
                CoveButton("Done",true){focus.clearFocus()}
                return@Column
            }
            if(raw.isEmpty() && !checking)SavedRecipients(g,update)
            Spacer(Modifier.weight(.9f))
            Spacer(Modifier.height(if(compact)12.dp else 22.dp))
            if(!link)Row(Modifier.background(Color(0x52090633),CircleShape).padding(4.dp),
                horizontalArrangement=Arrangement.spacedBy(3.dp)) {
                Currency.entries.forEach { c->
                    val selected=c==asset
                    Row(Modifier.clip(CircleShape).background(if(selected)snow else Color.Transparent)
                        .semantics {this.selected=selected}
                        .terraceClick(motion,enabled=!checking){if(!selected){g.buzz();switch(c)}}
                        .padding(horizontal=16.dp).heightIn(min=44.dp),
                        horizontalArrangement=Arrangement.spacedBy(7.dp),verticalAlignment=Alignment.CenterVertically) {
                        if(c==Currency.SOL)ZecCoin() else Box(Modifier.size(20.dp).background(Color(0xff207ee7),CircleShape),
                            contentAlignment=Alignment.Center){Label("$",14,900,snow)}
                        Label(c.name,15,900,if(selected)GlowInk else snow)
                    }
                }
            } else Label("Solana Pay",16,900,GlowLime)
            Spacer(Modifier.height(13.dp))
            HeroAmount(digits.ifEmpty{"0"},asset,usd)
            if(!g.hidden && !link)Spendable(g,asset,checking,set)
            Spacer(Modifier.weight(1.25f))
            if(error!=null) WarningText(error)
            if(!fixed && !checking) {
                for(row in listOf(listOf("1","2","3"),listOf("4","5","6"),listOf("7","8","9"),listOf(".","0","erase"))){
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                        row.forEach {digit->
                            Box(Modifier.weight(1f).heightIn(min=(h*.087f).coerceIn(49.dp,71.dp))
                                .clip(RoundedCornerShape(22.dp)).clickable(role=Role.Button) {
                                    g.tickFeedback();focus.clearFocus()
                                    set(appendDigit(digits,digit,asset))
                                },contentAlignment=Alignment.Center) {
                                if(digit=="erase") Canvas(Modifier.size(28.dp).semantics { contentDescription="Delete digit" }) {
                                    val w=size.width/28
                                    drawPath(Path().apply {
                                        moveTo(2*w,14*w);lineTo(9*w,5*w);lineTo(25*w,5*w)
                                        lineTo(25*w,23*w);lineTo(9*w,23*w);close()
                                    },snow,style=androidx.compose.ui.graphics.drawscope.Stroke(2*w,join=StrokeJoin.Round))
                                    for(i in listOf(-1,1))drawLine(snow,center+androidx.compose.ui.geometry.Offset(2f+i*3.5f,-3.5f)*w,
                                        center+androidx.compose.ui.geometry.Offset(2f-i*3.5f,3.5f)*w,2*w,StrokeCap.Round)
                                } else Label(digit,29,850,snow)
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            CoveButton(if(checking)"Checking transfer…" else "Review transfer",!checking && parsed!=null && valid,check)
        }
    }
}

// Two valid wallet addresses can share an entire 43-character prefix.
// Keep the editor mounted until the user explicitly finishes the entry.
@Composable internal fun RecipientField(
    raw:String,parsed:PayTo?,checking:Boolean,update:(String)->Unit,scan:()->Unit
) {
    val context=LocalContext.current
    val focus=LocalFocusManager.current
    val motion=systemMotionEnabled()
    val link=raw.startsWith("solana:",true)
    var pasteError by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp))
        .background(Color(0x281f1862)).border(1.dp,snow.copy(.30f),RoundedCornerShape(24.dp))
        .padding(start=15.dp,end=5.dp,top=5.dp,bottom=5.dp),verticalAlignment=Alignment.CenterVertically){
        Label("To",16,800,GlowIce)
        Spacer(Modifier.width(10.dp))
        if(!editing && (link || parsed!=null)) {
            Label(parsed?.recipient?.short() ?: "Invalid request",17,850,snow,Modifier.weight(1f),lines=1)
            Label("Change",15,900,GlowLime,Modifier.terraceClick(motion,enabled=!checking){
                update("")
            }.padding(13.dp))
        } else {
            BasicTextField(raw,{pasteError=false;if(it.length<=768)update(it)},Modifier.weight(1f).onFocusChanged {editing=it.isFocused}
                .semantics{contentDescription="Wallet address or Solana Pay link"},enabled=!checking,singleLine=true,
                keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Ascii,imeAction=ImeAction.Done),
                keyboardActions=KeyboardActions(onDone={focus.clearFocus()}),
                textStyle=TextStyle(color=snow,fontSize=16.sp,fontWeight=FontWeight.SemiBold),
                cursorBrush=SolidColor(GlowLime),decorationBox={input->
                    Box {if(raw.isEmpty())Label("Wallet address",16,800,GlowIce,lines=1);input()}
                })
            Label(if(raw.isEmpty())"Paste" else "Clear",15,900,GlowLime,
                Modifier.terraceClick(motion,enabled=!checking){
                    if(raw.isNotEmpty()){update("");pasteError=false}
                    else {
                        val clip=context.getSystemService(ClipboardManager::class.java).primaryClip
                        val text=clip?.getItemAt(0)?.text?.toString()?.trim().orEmpty()
                        pasteError=text.isEmpty() || text.length>768
                        if(!pasteError){update(text);focus.clearFocus()}
                    }
                }.padding(horizontal=10.dp,vertical=14.dp))
            Box(Modifier.size(46.dp).clip(CircleShape).background(snow.copy(.15f))
                .semantics {contentDescription="Scan payment QR"}.terraceClick(motion,enabled=!checking,click=scan),
                contentAlignment=Alignment.Center) {Symbol(TerraceIcon.SCAN,23,snow)}
        }
    }
    if(pasteError) WarningText("Copy a wallet address first.")
    if(!editing && link && parsed==null) WarningText("Unsupported request. Ask for a SOL or USDC transfer QR.")
    if(raw.isNotEmpty() && !link && parsed==null && !editing) WarningText("Check the Solana wallet address.")
}
