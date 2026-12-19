package com.solagotchi

import android.content.ActivityNotFoundException
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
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
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import com.journeyapps.barcodescanner.*
import kotlinx.coroutines.*
import java.util.Locale
import kotlin.math.*

@Composable internal fun CoveTransfer(g:Garden,vm:MainViewModel,state:WalletUiState,receipt:Receipt?,practice:Boolean) {
    val owner=state.address
    val motion=systemMotionEnabled()
    val host=g.host
    val view=LocalView.current
    DisposableEffect(view) {
        val controller=WindowCompat.getInsetsController(host.window,view)
        val status=controller.isAppearanceLightStatusBars
        val navigation=controller.isAppearanceLightNavigationBars
        controller.isAppearanceLightStatusBars=false
        controller.isAppearanceLightNavigationBars=false
        onDispose {
            controller.isAppearanceLightStatusBars=status
            controller.isAppearanceLightNavigationBars=navigation
        }
    }
    if(!practice && (!state.restored || owner==null || owner!=g.owner)){
        BackHandler {g.panel="wallet"}
        Box(Modifier.fillMaxSize().background(GlowInk),contentAlignment=Alignment.Center) {
            if(!state.restored) Label("Restoring wallet…",17,850,snow)
            else Label("Return to wallet",17,900,GlowLime,Modifier.clickable {g.panel="wallet"}.padding(20.dp))
        }
        return
    }
    key(practice,owner) {
        TransferFlow(g,vm,state,receipt?.takeIf { !practice && it.owner==owner },practice,motion)
    }
}

@Composable private fun TransferFlow(g:Garden,vm:MainViewModel,state:WalletUiState,
    receipt:Receipt?,practice:Boolean,motion:Boolean) {
    val owner=state.address
    val clock=rememberCoveTime(motion)
    val scope=rememberCoroutineScope()
    val keyboard=LocalSoftwareKeyboardController.current
    val focus=LocalFocusManager.current
    val view=LocalView.current
    val drag=remember { mutableFloatStateOf(0f) }
    var address by rememberSaveable { mutableStateOf("") }
    var denomination by rememberSaveable { mutableStateOf(if(practice) Currency.SOL else g.paymentAsset) }
    var digits by rememberSaveable { mutableStateOf(if(practice)"0.25" else "") }
    var notice by remember { mutableStateOf<String?>(null) }
    var checking by remember { mutableStateOf(false) }
    var review by remember { mutableStateOf<PayQuote?>(null) }
    var rehearsal by remember { mutableStateOf(false) }
    var completed by remember { mutableStateOf(false) }
    var launching by remember { mutableStateOf(false) }
    var expanded by remember { mutableStateOf(false) }
    var started by rememberSaveable { mutableStateOf(false) }
    val previous by rememberSaveable { mutableStateOf(receipt?.signature.orEmpty()) }
    var tracking by rememberSaveable { mutableStateOf(receipt?.takeIf { it.state=="Pending" }?.signature) }
    LaunchedEffect(receipt) { if(receipt?.state=="Pending") tracking=receipt.signature }
    val result=receipt?.takeIf { it.state=="Pending" || it.signature==tracking || (started && it.signature!=previous) }
    val quote=review ?: vm.lastReview?.takeIf { !practice && started && it.sender==owner }
    val phase=when {
        completed || result?.state=="Confirmed" -> SendPhase.Done
        result?.state=="Pending" || rehearsal -> SendPhase.Pending
        result!=null -> SendPhase.Failed
        launching -> SendPhase.Launch
        state.isLoading && !practice -> SendPhase.Wallet
        checking -> SendPhase.Check
        (quote!=null && !practice) || practice -> SendPhase.Review
        else -> SendPhase.Edit
    }
    val finishing=phase==SendPhase.Done || phase==SendPhase.Failed || phase==SendPhase.Pending
    val waiting=phase==SendPhase.Launch || phase==SendPhase.Wallet
    val asset=quote?.to?.asset ?: denomination
    val amount=if(quote!=null) asset.format(quote.amount) else digits
    val report=g.walletReport
    val usd=report.coins.firstOrNull{it.mint==asset.mint}?.price?.takeIf {
        !g.hidden && !report.fromCache && System.currentTimeMillis()-report.time in 0L..300000L &&
            (if(practice) report.demo else report.wallet==owner)
    }
    val impact=remember(quote,report,g.hidden) { quote?.impact(report,System.currentTimeMillis(),g.hidden) }
    var expired by remember(quote) { mutableStateOf(quote!=null && !quote.current()) }
    LaunchedEffect(quote) {
        if(quote!=null){
            delay((quote.createdAt+40001-SystemClock.elapsedRealtime()).coerceAtLeast(0))
            expired=true
        }
    }
    LaunchedEffect(phase){
        if(phase!=SendPhase.Review && !waiting && !rehearsal) drag.floatValue=0f
        if(phase==SendPhase.Done)g.buzz()
    }
    LaunchedEffect(owner) {
        if(!practice && (report.fromCache || System.currentTimeMillis()-report.time !in 0L..60_000L)) g.refreshWallet()
    }
    fun back() {
        when {
            waiting || rehearsal -> Unit
            finishing -> {g.panel=""}
            phase==SendPhase.Review && !practice -> {
                started=false;review=null;expanded=false;notice=null;vm.clearNotice()
            }
            else -> g.panel="wallet"
        }
    }
    BackHandler {back()}
    fun updateAddress(input:String) {
        address=input.trim()
        notice=null
        vm.clearNotice()
        if(address.startsWith("solana:",true)){
            digits=""
            try {
                val req=PayWire.read(address)
                denomination=req.asset
                digits=req.amount?.let{req.asset.format(it)}.orEmpty()
            } catch(e:PaymentProblem) {notice=e.message}
        }
    }
    val gallery=rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri->
        if(uri!=null) scope.launch {
            try {updateAddress(withContext(Dispatchers.IO){g.host.readPhoto(uri)})}
            catch(e:CancellationException){throw e}
            catch(_:Exception){notice="Couldn’t read this QR. Try a clearer photo."}
        }
    }
    val scanner=rememberLauncherForActivityResult(ScanContract()) { r->
        when {
            r.originalIntent?.getBooleanExtra(PickSavedCode,false)==true ->
                try {gallery.launch("image/*")} catch(_:ActivityNotFoundException){notice="Photo picker unavailable."}
            r.originalIntent?.getBooleanExtra(com.google.zxing.client.android.Intents.Scan.MISSING_CAMERA_PERMISSION,false)==true ->
                notice="Camera access is off. Paste the address instead."
            else -> r.contents?.let(::updateAddress)
        }
    }
    fun scan(){
        focus.clearFocus()
        try {scanner.launch(ScanOptions().setDesiredBarcodeFormats(ScanOptions.QR_CODE)
            .setBeepEnabled(false).setOrientationLocked(false).setCaptureActivity(Scanner::class.java)
            .addExtra("payment_qr",true).setPrompt("Scan a Solana wallet or payment request"))}
        catch(_:ActivityNotFoundException){notice="Camera unavailable. Paste a wallet address."}
    }
    fun check() {
        if(checking || practice || owner==null || state.isLoading) return
        keyboard?.hide()
        focus.clearFocus()
        vm.clearNotice()
        notice=null
        review=null
        started=false
        expanded=false
        checking=true
        scope.launch {
            try {
                val to=PayWire.read(address,denomination)
                val ready=to.copy(amount=to.amount ?: to.asset.units(digits))
                review=withContext(Dispatchers.IO){PayRpc.quote(owner,ready)}
            } catch(e:CancellationException){throw e}
              catch(e:PaymentProblem){notice=e.message}
              catch(_:Exception){notice="Can’t reach Solana. Try again."}
            finally {checking=false}
        }
    }
    fun lift() {
        if(phase!=SendPhase.Review || launching || expired || rehearsal) return
        launching=true
        g.buzz()
        scope.launch {
            try {
                if(motion) delay(320)
                if(!view.hasWindowFocus() || !g.host.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))return@launch
                if(practice) {
                    rehearsal=true
                    delay(if(motion)1200 else 300)
                    completed=true
                    rehearsal=false
                } else if(quote!=null && quote.current() && quote.sender==owner) {
                    started=true
                    vm.approve(g.host,quote)
                } else expired=true
            } finally {launching=false;drag.floatValue=0f}
        }
    }

    val demo=if(practice)"Demo · No funds" else "Solana · "+owner?.short().orEmpty()
    Box(Modifier.fillMaxSize()) {
        CoveLight(phase,clock,drag,motion)
        Column(Modifier.safeDrawingPadding().widthIn(max=510.dp).fillMaxSize().align(Alignment.TopCenter)
            .padding(horizontal=21.dp)) {
            Row(Modifier.fillMaxWidth().heightIn(min=58.dp),verticalAlignment=Alignment.CenterVertically) {
                Box(Modifier.size(48.dp),contentAlignment=Alignment.Center) {
                    if(!waiting && !rehearsal) Box(Modifier.fillMaxSize().clip(CircleShape)
                        .background(snow.copy(.10f)).semantics { contentDescription=if(finishing)"Close" else "Back" }
                        .terraceClick(motion){back()},contentAlignment=Alignment.Center) {
                        Symbol(TerraceIcon.NEXT,19,snow,if(finishing)0f else 90f)
                    }
                }
                Label(demo,15,850,if(practice)GlowLime else GlowIce,Modifier.weight(1f),center=true)
                Box(Modifier.size(48.dp),contentAlignment=Alignment.Center){ZecCoin()}
            }
            val page=when(phase) {
                SendPhase.Edit,SendPhase.Check->0
                SendPhase.Review->1
                else ->2
            }
            AnimatedContent(page,Modifier.fillMaxWidth().weight(1f),transitionSpec={
                (fadeIn(tween(if(motion)240 else 0))+slideInVertically(tween(if(motion)300 else 0)){it/16})
                    .togetherWith(fadeOut(tween(if(motion)130 else 0)))
            },label="Transfer step"){panel->
                when(panel) {
                    0 -> if(!practice) AmountPad(g,address,denomination,digits,usd,checking,notice ?: state.message,
                        ::updateAddress,{denomination=it;digits="";notice=null},
                        {digits=it;notice=null},::scan,::check)
                    1 -> if(practice || quote!=null) ReviewTransfer(g,quote,practice,asset,amount,usd,impact,
                        motion,clock,drag,expanded,{expanded=!expanded},expired,
                        if(practice)null else state.message,::lift,::check)
                    else -> ReceiptScene(g,phase,clock,motion,practice,quote,amount,asset,result,
                        {vm.transfers.checkStatus()},{g.panel=""})
                }
            }
        }
    }
}

@Composable internal fun HeroAmount(amount:String,asset:Currency,usd:Double?) {
    val tiny=amount.length>12
    val font=if(tiny)21 else if(amount.length>7) 34 else if(amount.length>5) 43 else 56
    Column(Modifier.fillMaxWidth(),horizontalAlignment=Alignment.CenterHorizontally) {
        Label(amount+" "+asset.name,font,900,snow,center=true)
        if(usd!=null && amount.toDoubleOrNull()!=null)
            Label("≈ "+money(usd*amount.toDouble()),13,800,GlowIce)
    }
}

@Composable private fun ReviewTransfer(
    g:Garden,q:PayQuote?,practice:Boolean,asset:Currency,amount:String,usd:Double?,impact:PayImpact?,
    motion:Boolean,clock:State<Float>,drag:MutableFloatState,expanded:Boolean,expand:()->Unit,
    expired:Boolean,error:String?,lift:()->Unit,renew:()->Unit
) {
    val saved=remember(q){if(q==null)emptyList() else g.prefs.book(q.sender)}
    val similar=q?.let {addressTwin(it.to.recipient,saved)}
    var acknowledged by remember(q) {mutableStateOf(false)}
    val scroll=rememberScrollState()
    val atBottom by remember { derivedStateOf { !scroll.canScrollForward } }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val h=maxHeight
        Column(Modifier.fillMaxSize().padding(bottom=10.dp)) {
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll)
                .heightIn(min=(h-99.dp).coerceAtLeast(0.dp)),horizontalAlignment=Alignment.CenterHorizontally) {
                Spacer(Modifier.weight(.6f))
                GlowPip(g.p,clock,motion,drag,false,(h*.205f).coerceIn(88.dp,170.dp))
                Label(if(practice)"To Pip" else "You send",18,850,GlowIce,center=true)
                HeroAmount(amount,asset,usd)
                if(q!=null) {
                    Spacer(Modifier.height(15.dp))
                    Label("To wallet",14,800,GlowIce,center=true)
                    val full=q.to.recipient
                    androidx.compose.material3.Text(
                        full.chunked((full.length+1)/2).joinToString("\n"),
                        Modifier.padding(top=4.dp).clearAndSetSemantics {contentDescription=full},
                        color=snow, fontFamily=androidx.compose.ui.text.font.FontFamily.Monospace,
                        fontWeight=androidx.compose.ui.text.font.FontWeight.Bold, fontSize=15.sp, lineHeight=20.sp,
                        textAlign=androidx.compose.ui.text.style.TextAlign.Center
                    )
                }
                Spacer(Modifier.weight(1f))
                Column(Modifier.fillMaxWidth().graphicsLayer {
                    alpha=1f-drag.floatValue*.92f
                    translationY=-drag.floatValue*15.dp.toPx()
                }) {
                    when {
                        similar!=null -> {
                            WarningText("Looks like a saved address, but differs.")
                            Label("Saved address",13,850,GlowIce)
                            Label(similar,15,800,snow)
                            if(!acknowledged) Label("I checked the full address",16,900,GlowLime,
                                Modifier.terraceClick(motion){acknowledged=true;g.tickFeedback()}.padding(vertical=14.dp))
                        }
                        q!=null && q.to.recipient in saved -> Label("Saved recipient",15,850,GlowLime)
                        q?.newWallet==true -> WarningText("New address. Check the recipient carefully.")
                    }
                    if(practice) {
                        GlowRow("From","Demo portfolio")
                        GlowRow("Network fee","Simulated")
                    } else if(q!=null) {
                        GlowRow("Network fee",Currency.SOL.format(q.fee)+" SOL")
                        if(q.rent>0) GlowRow("USDC account setup",Currency.SOL.format(q.rent)+" SOL")
                        GlowRow(if(asset==Currency.SOL)"Total" else "SOL debit",Currency.SOL.format(q.debit)+" SOL")
                        if(!g.hidden) {
                            val remaining=asset.format(q.remaining)+" "+asset.name
                            Row(Modifier.fillMaxWidth().heightIn(min=46.dp).terraceClick(motion){expand()},
                                verticalAlignment=Alignment.CenterVertically) {
                                Label("After sending",15,800,GlowIce,Modifier.weight(1f))
                                Label(remaining,16,900,snow)
                                Symbol(TerraceIcon.NEXT,16,GlowIce,if(expanded)180f else 0f)
                            }
                            AnimatedVisibility(expanded) {
                                Column(Modifier.fillMaxWidth()) {
                                    if(asset==Currency.USDC) GlowRow("SOL left",Currency.SOL.format(q.sol-q.debit)+" SOL")
                                    if(impact!=null) {
                                        GlowRow("Portfolio",money(impact.total)+" → "+money(impact.after))
                                        GlowRow("$asset share","%.1f%% → %.1f%%".format(Locale.US,impact.share*100,impact.nextShare*100))
                                    } else Label("A fresh, fully priced portfolio is needed for a USD estimate.",14,800,GlowIce)
                                }
                            }
                        }
                    }
                    if(error!=null) WarningText(error)
                }
            }
            Spacer(Modifier.height(8.dp))
            when {
                expired -> CoveButton("Refresh fee",true,renew)
                !atBottom -> {
                    val scope=rememberCoroutineScope()
                    CoveButton("See details",true) {scope.launch {scroll.animateScrollTo(scroll.maxValue)}}
                }
                similar!=null && !acknowledged -> CoveButton("Check the address above",false){}
                else -> LiftControl(practice,drag,motion,g::tickFeedback,lift)
            }
        }
    }
}

@Composable private fun GlowRow(title:String,detail:String) {
    Row(Modifier.fillMaxWidth().heightIn(min=41.dp),verticalAlignment=Alignment.CenterVertically,
        horizontalArrangement=Arrangement.spacedBy(6.dp)){
        Label(title,15,800,GlowIce,Modifier.weight(1f))
        Label(detail,16,900,snow,Modifier.widthIn(max=210.dp))
    }
    Box(Modifier.fillMaxWidth().height(1.dp).background(snow.copy(.13f)))
}

@Composable private fun GlowPip(pet:Pet,clock:State<Float>,motion:Boolean,drag:State<Float>,
    happy:Boolean,side:Dp) {
    val arrival=remember {Animatable(if(happy && motion)0f else 1f)}
    LaunchedEffect(happy){if(happy && motion){arrival.snapTo(0f);arrival.animateTo(1f,tween(980,easing=LinearEasing))}}
    Box(Modifier.size(side),contentAlignment=Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val u=size.width
            val foot=Offset(u*.5f,u*.897f)
            drawCircle(Brush.radialGradient(listOf(Color(0x60575fff),Color.Transparent),center,u*.5f),u*.5f)
            drawOval(Brush.radialGradient(listOf(Color(0xc96aeaff),Color(0x0a69f9ff)),foot,u*.4f),
                Offset(u*.14f,u*.845f),Size(u*.72f,u*.107f),style=Stroke(1.5.dp.toPx()))
            drawOval(Color(0x640b073d),Offset(u*.23f,u*.852f),Size(u*.54f,u*.077f))
        }
        LimeLayer(pet,true,Modifier.fillMaxSize().graphicsLayer {
            val d=drag.value
            translationY=-d*size.height*.06f
            rotationZ=-3f*d
            val z=if(happy)sin(PI*arrival.value).toFloat() else d
            scaleX=1f+.05f*z;scaleY=1f+.05f*z
        }) {
            val d=drag.value
            val u=arrival.value
            LimePose(clock.value+1.24f, Mood.SUN,
                if(happy && u<1f)Move.WIN else Move.IDLE,if(happy)u else 0f,
                -.23f+.5f*d,-14f+18f*d,Growth.at(pet.xp).shape,still=!motion)
        }
    }
}

@Composable private fun ReceiptScene(g:Garden,phase:SendPhase,clock:State<Float>,motion:Boolean,practice:Boolean,
    q:PayQuote?,amount:String,asset:Currency,receipt:Receipt?,retry:()->Unit,done:()->Unit) {
    val success=phase==SendPhase.Done
    val failed=phase==SendPhase.Failed
    val rest=remember { mutableFloatStateOf(0f) }
    val recipient=if(practice)"Pip" else q?.to?.recipient?.short()
    val progress=animateFloatAsState(if(success)1f else 0f,tween(if(motion)420 else 0),label="Confirmation")
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center) {
        if(success || failed) {
            Box(contentAlignment=Alignment.BottomEnd) {
                GlowPip(g.p,clock,motion,rest,success,174.dp)
                if(success)Canvas(Modifier.size(55.dp).graphicsLayer {
                    scaleX=.6f+.4f*progress.value;scaleY=scaleX
                }){
                    val w=size.width
                    drawCircle(GlowInk,w*.5f)
                    drawCircle(GlowLime,w*.434f)
                    val s=progress.value
                    val a=Offset(.29f*w,.51f*w);val b=Offset(.44f*w,.66f*w);val c=Offset(.72f*w,.35f*w)
                    drawLine(GlowInk,a,a+(b-a)*min(1f,s*2.6f),.088f*w,StrokeCap.Round)
                    if(s>.38f)drawLine(GlowInk,b,b+(c-b)*((s-.38f)/.62f),.088f*w,StrokeCap.Round)
                }
            }
            Spacer(Modifier.height(13.dp))
            Label(when {
                practice -> "Demo complete"
                success -> "Transfer confirmed"
                receipt?.state=="Failed" -> "Transfer failed"
                else -> "Check your wallet"
            },21,900,if(success)GlowLime else Color(0xffffcc9a),center=true)
            if(q!=null || practice) HeroAmount(amount,asset,null)
            Label(when {
                practice -> "No funds moved"
                failed -> "Check the transaction before trying again."
                recipient!=null -> "Sent to "+recipient
                else -> "Confirmed on Solana"
            },16,800,snow,center=true)
            if(!practice && success && receipt?.state=="Confirmed" && q!=null && q.sender==receipt.owner) SaveRecipient(g,q)
            Spacer(Modifier.height(if(practice)34.dp else 12.dp))
            Box(Modifier.widthIn(max=182.dp)) {CoveButton("Done",true,done)}
            receipt?.let { Label("View in Explorer",15,850,snow,Modifier.terraceClick(motion){g.explore(it.signature)}
                .padding(17.dp)) }
        } else {
            Canvas(Modifier.size(124.dp).graphicsLayer()) {
                val w=size.width
                val t=clock.value
                for(i in 0..2){
                    val k=if(motion)(t*1.12f+i/3f)%1f else .28f+i*.2f
                    val y=w*(.89f-k*.69f)
                    val alpha=sin(PI*k).toFloat()
                    val start=Offset(.32f*w,y);val mid=Offset(.5f*w,y-w*.16f);val end=Offset(.68f*w,y)
                    val c=lerp(Color(0xff91deff),snow,k)
                    for(j in 0..2){
                        val width=w*(.048f+.067f*j)
                        val glow=c.copy(alpha=alpha*(if(j==0)1f else .11f))
                        drawLine(glow,start,mid,width,StrokeCap.Round)
                        drawLine(glow,mid,end,width,StrokeCap.Round)
                    }
                }
            }
            if(q!=null || practice) {
                HeroAmount(amount,asset,null)
                Spacer(Modifier.height(9.dp))
            }
            Label(when {
                practice -> "Sending to Pip…"
                phase==SendPhase.Pending -> "Confirming on Solana…"
                else -> "Approve in your wallet"
            },22,900,snow,Modifier.semantics {liveRegion=LiveRegionMode.Polite},center=true)
            if(!practice && phase==SendPhase.Pending && receipt!=null) {
                Label("Waiting for confirmation. Don’t send again.",15,800,GlowIce,
                    Modifier.padding(vertical=12.dp),center=true)
                Row {
                    Label("Check status",15,850,snow,Modifier.clickable {retry()}.padding(16.dp))
                    Label("Explorer",15,850,snow,Modifier.clickable {g.explore(receipt.signature)}.padding(16.dp))
                }
                Label("Close",15,800,GlowIce,Modifier.clickable{done()}.padding(16.dp))
            }
        }
    }
}
