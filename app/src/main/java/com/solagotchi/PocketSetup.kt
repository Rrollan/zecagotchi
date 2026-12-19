package com.solagotchi

import android.os.Build
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.*
import androidx.lifecycle.*
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.*

private fun passwordReady(s:String)=s.length in 14..128 && s.trim()==s && s.toSet().size>=6

@Composable private fun WalletPassword(value:String,onChange:(String)->Unit){
    OutlinedTextField(value, {if(it.length<=128)onChange(it)},Modifier.fillMaxWidth().semantics{password()},
        shape=RoundedCornerShape(18.dp),singleLine=true,visualTransformation=PasswordVisualTransformation(),
        keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Password,autoCorrectEnabled=false,imeAction=ImeAction.Done),
        label={Text("Wallet password")},colors=OutlinedTextFieldDefaults.colors(focusedBorderColor=Cobalt,focusedLabelColor=Cobalt))
}

// The system file picker receives ciphertext only. We never retain a password in
// a saved state, a ViewModel, a navigation argument, a log or the clipboard.
@Composable internal fun PocketSetup(g:Garden,vm:MainViewModel,state:WalletUiState) {
    val panel=g.panel
    val create=panel=="vault-new"
    val restore=panel=="vault-restore"
    val copy=panel=="vault-copy"
    val remove=panel=="vault-remove"
    val setup=create || restore
    val a=g.host
    val window=a.window
    DisposableEffect(window) {
        val had=window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose {if(!had)window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)}
    }
    var pass by remember {mutableStateOf("")}
    var ready by remember { mutableStateOf<ByteArray?>(null) }
    var outgoing by remember { mutableStateOf<ByteArray?>(null) }
    var busy by remember {mutableStateOf(false)}
    var error by remember {mutableStateOf<String?>(null)}
    var agreed by remember {mutableStateOf(false)}
    val scope=rememberCoroutineScope()
    val owner=state.address
    val keyboard=LocalSoftwareKeyboardController.current
    val life=LocalLifecycleOwner.current
    DisposableEffect(life){
        val observer=LifecycleEventObserver { _,e->if(e==Lifecycle.Event.ON_STOP)pass="" }
        life.lifecycle.addObserver(observer)
        onDispose {life.lifecycle.removeObserver(observer)}
    }
    fun done(label:String){
        g.buzz()
        android.widget.Toast.makeText(a,label,android.widget.Toast.LENGTH_SHORT).show()
        g.panel=if(copy || panel=="vault-enable") "wallet-details" else "wallet"
    }
    fun back(){
        if(!busy)g.panel=if(setup)"wallet" else "wallet-details"
    }
    BackHandler { back() }
    fun job(failure:String,block:suspend ()->Unit) {
        if(busy)return
        keyboard?.hide()
        error=null
        busy=true
        scope.launch {
            try{block()}
            catch(e:CancellationException){throw e}
            catch(e:PaymentProblem){error=e.message}
            catch(_:Exception){error=failure}
            finally{busy=false}
        }
    }
    val save=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")){uri->
        val data=outgoing
        outgoing=null
        if(uri==null || data==null) error="Backup not saved. Choose a location to continue."
        else job("Couldn’t verify the file. Try a writable folder.") {
            withContext(Dispatchers.IO){vm.pockets.exportFile(data,uri)}
            if(copy)done("Encrypted backup saved") else ready=data
        }
    }
    val pick=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->
        if(uri!=null)job("Choose an intact .pipwallet file from Solagotchi.") {
            val data=withContext(Dispatchers.IO){vm.pockets.importFile(uri)}
            val w=PocketArchive.address(data)
            if(w in state.deviceWallets)error="Already on this device. Select it under Wallets."
            else {ready=data;pass=""}
        }
    }
    val verify=ready!=null
    val title=when {
        restore->"Restore wallet"
        create && verify->"Check your backup"
        create->"Create wallet"
        copy->"Save backup"
        remove->"Remove wallet"
        else->"Device unlock"
    }
    val action=when {
        restore->"Restore wallet"
        create && verify->"Open my wallet"
        create->"Save encrypted backup"
        copy->"Save another copy"
        remove->"Remove from this phone"
        else->"Enable device unlock"
    }
    Box(Modifier.fillMaxSize().background(Paper).safeDrawingPadding().imePadding(),contentAlignment=Alignment.TopCenter){
        Column(Modifier.widthIn(max=510.dp).fillMaxWidth().verticalScroll(rememberScrollState())
            .padding(horizontal=21.dp,vertical=14.dp),verticalArrangement=Arrangement.spacedBy(17.dp)) {
            WalletBack(title, if(setup) "Step "+(if(verify) "2" else "1")+" of 2" else owner?.short().orEmpty(),::back)
            if(setup)DuoProgressBar(if(verify)1f else .5f,height=8.dp)
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(23.dp)).background(if(remove)Color(0xffffe7ef)else WalletTint)
                .padding(14.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
                Still(g.p,78,if(remove)Mood.RAIN else Mood.SUN)
                Column(Modifier.weight(1f)) {
                    Label(when{
                        verify->"Confirm your password"
                        create->"Your keys stay with you"
                        restore->"Find your backup"
                        copy->"An encrypted copy"
                        remove->"Keep your backup"
                        else->"Approve on this phone"
                    },18,900,Harbor)
                    Label(when {
                        create && verify->"Re-enter the password to unlock the saved file."
                        restore && verify->"Enter the password you used to create this file."
                        create->"A new Solana address. Your other wallets stay separate."
                        restore->"Choose your Solagotchi .pipwallet file. Never enter a recovery phrase here."
                        copy->"This file uses the same wallet password."
                        remove->"You’ll need the file and password to regain access."
                        else->"Biometrics or your screen lock can approve each signature."
                    },15,750,Soft)
                }
            }
            if(!state.restored){Label("Loading wallets…");return@Column}
            if(!setup && (!state.local || owner==null)){WalletError("Select a local wallet first.");return@Column}
            if(restore && !verify){
                WalletButton("Choose backup",!busy){pick.launch(arrayOf("*/*"))}
            }else{
                if(create && !verify) {
                    Label("Save the backup outside this phone. Keep your password separately. Losing either can lock you out permanently.",16,800,Ink)
                    Label("Experimental wallet · No independent security audit. Avoid storing significant funds.",14,800,Soft)
                }
                if(copy)Label("Save the file somewhere you can reach if you lose this phone.",16,800)
                if(panel=="vault-enable")Label("Anyone who can unlock this phone may sign. Keep your backup and wallet password.",16,800)
                if(verify) {
                    Label("Solana address",14,800,Soft)
                    Label(PocketArchive.address(checkNotNull(ready)),16,800,Harbor)
                }
                if(remove){
                    Label(checkNotNull(owner),16,850,Harbor)
                    Row(Modifier.fillMaxWidth().terraceClick(false){agreed=!agreed},verticalAlignment=Alignment.CenterVertically){
                        Checkbox(agreed,{agreed=it})
                        Label("I have the backup and its password.",15,800,Ink,Modifier.weight(1f))
                    }
                }
                WalletPassword(pass){pass=it;error=null}
                if(create && !verify)Label("14–128 characters, at least 6 different ones. No spaces at either end.",14,750,Soft)
                val allowed=!busy && !state.isLoading && pass.isNotEmpty() && (!remove || agreed) &&
                    (!create || verify || passwordReady(pass))
                if(busy)LinearProgressIndicator(Modifier.fillMaxWidth(),color=Cobalt)
                error?.let{WalletError(it)}
                DuoButton(if(busy)"One moment…" else action,if(remove) DuoRed else DuoPurple,
                    if(remove)DuoRedEdge else DuoPurpleEdge,snow,Modifier.fillMaxWidth(),size=17,enabled=allowed) {
                    if(!allowed)return@DuoButton
                    val pw=pass.encodeToByteArray()
                    pass=""
                    val failure=when{
                        create && !verify ->"Couldn’t create the backup. Try again."
                        panel=="vault-enable" ->"Check your password and screen lock. Password signing is still available."
                        else -> "The password or file didn’t match. Check both and retry."
                    }
                    job(failure) {
                        try{
                            when{
                                setup && verify->{
                                    vm.addLocal(checkNotNull(ready),pw)
                                    done(if(create)"Wallet ready" else "Wallet restored")
                                }
                                create || copy->{
                                    val file=withContext(Dispatchers.Default){
                                        if(create)PocketArchive.newWallet(pw) else {
                                            val w=checkNotNull(owner)
                                            vm.pockets.data(w).also {PocketArchive.unlocked(it,w,pw){}}
                                        }
                                    }
                                    outgoing=file
                                    save.launch("Solagotchi-"+PocketArchive.address(file).take(8)+".pipwallet")
                                }
                                remove->{vm.removeLocal(checkNotNull(owner),pw);done("Removed from this device")}
                                Build.VERSION.SDK_INT>=30->{
                                    val w=checkNotNull(owner)
                                    val file=withContext(Dispatchers.IO){vm.pockets.data(w)}
                                    DeviceSeal.enable(a,w,file,pw)
                                    done("Device unlock enabled")
                                }
                            }
                        }finally{pw.fill(0)}
                    }
                }
                if(verify)Label(if(restore)"Choose a different backup" else "Start over with a new address",
                    15,900,Cobalt,Modifier.terraceClick(false,enabled=!busy){ready=null;pass="";error=null}.padding(vertical=14.dp))
            }
            if(restore && !verify)error?.let{WalletError(it)}
        }
    }
}

@Composable internal fun ConfirmLocal(g:Garden,vm:MainViewModel,q:LocalChallenge) {
    val a=g.host
    val device=remember(q){DeviceSeal.enabled(a,q.address)}
    var pwd by remember(q){mutableStateOf("")}
    var manual by remember(q){mutableStateOf(!device)}
    var busy by remember(q){mutableStateOf(false)}
    var error by remember(q){mutableStateOf<String?>(null)}
    val scope=rememberCoroutineScope()
    val life=LocalLifecycleOwner.current
    DisposableEffect(q,life){
        val observer=LifecycleEventObserver{_,e->if(e==Lifecycle.Event.ON_STOP){pwd="";if(manual || !busy)q.abort()}}
        life.lifecycle.addObserver(observer)
        onDispose{life.lifecycle.removeObserver(observer)}
    }
    fun confirm() {
        if(busy)return
        val pw=if(manual)pwd.encodeToByteArray() else null
        pwd="";busy=true;error=null
        scope.launch {
            try { vm.confirm(a,q,pw) }
            catch(e:CancellationException){throw e}
            catch(e:PaymentProblem){error=e.message;manual=true}
            catch(_:Exception){error=if(manual)"Check your wallet password." else "Use your wallet password to continue.";manual=true}
            finally{pw?.fill(0);busy=false}
        }
    }
    Dialog({q.abort()},properties=DialogProperties(usePlatformDefaultWidth=false,securePolicy=SecureFlagPolicy.SecureOn)) {
        Column(Modifier.safeDrawingPadding().imePadding().padding(16.dp).widthIn(max=410.dp).fillMaxWidth()
            .clip(RoundedCornerShape(28.dp)).background(Paper).verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement=Arrangement.spacedBy(13.dp)){
            Label("Solana Mainnet · "+q.address.short(),14,850,Soft)
            Label(q.title,23,900,Harbor)
            if(q.quote!=null) Label("Recipient",14,850,Soft)
            if(q.quote!=null)AddressBlock(q.summary,Harbor) else Label(q.summary,15,800,Ink)
            q.quote?.let{Label("Fee and account setup · "+Currency.SOL.format(it.fee+it.rent)+" SOL",14,800,Soft)}
            if(manual)WalletPassword(pwd){pwd=it;error=null}
            error?.let{WalletError(it)}
            WalletButton(if(busy)"Checking…" else if(q.quote!=null)"Sign and send" else "Sign message",
                !busy && (!manual || pwd.isNotEmpty())){confirm()}
            if(device && !busy)Label(if(manual)"Use device unlock" else "Use wallet password",15,900,Cobalt,
                Modifier.fillMaxWidth().terraceClick(false){manual=!manual;pwd="";error=null}.padding(9.dp),center=true)
            Key("Cancel",snow,Modifier.fillMaxWidth()){q.abort()}
        }
    }
}
