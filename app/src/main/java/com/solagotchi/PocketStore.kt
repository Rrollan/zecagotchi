package com.solagotchi

import android.app.KeyguardManager
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.CancellationSignal
import android.hardware.biometrics.BiometricPrompt
import android.hardware.biometrics.BiometricManager.Authenticators
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import androidx.annotation.RequiresApi
import androidx.activity.ComponentActivity
import kotlinx.coroutines.*
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

internal class PocketStore(private val app:Context) {
    private val root=File(app.noBackupFilesDir,"wallets")
    private fun slot(w:String):AtomicFile {
        PayWire.wallet(w)
        return AtomicFile(File(root,w+".pipwallet"))
    }
    fun all():List<String> = root.listFiles().orEmpty().map{ it.name.substringBefore('.') }
        .distinct().filter { name -> runCatching { PocketArchive.address(slot(name).readFully())==name }.getOrDefault(false) }.sorted()
    fun data(w:String)=slot(w).readFully().also { require(PocketArchive.address(it)==w) }
    fun install(file:ByteArray):String {
        val w=PocketArchive.address(file)
        require(w !in all())
        check(root.isDirectory || root.mkdirs())
        val dest=slot(w)
        val out=dest.startWrite()
        try { out.write(file);dest.finishWrite(out) }
        catch(e:Exception){ dest.failWrite(out);throw e }
        check(file.contentEquals(data(w)))
        return w
    }
    fun remove(w:String) {
        DeviceSeal.disable(app,w)
        slot(w).delete()
        check(!slot(w).baseFile.exists())
    }
    fun importFile(uri:Uri):ByteArray {
        require(uri.scheme=="content")
        return PocketArchive.read(checkNotNull(app.contentResolver.openInputStream(uri)))
    }
    fun exportFile(file:ByteArray,uri:Uri) {
        require(uri.scheme=="content")
        PocketArchive.address(file)
        checkNotNull(app.contentResolver.openOutputStream(uri,"wt")).use { it.write(file) }
        check(file.contentEquals(importFile(uri)))
    }
}

// Android 11+ ties a single cipher operation to a system authentication prompt.
// A lost or invalidated Keystore key cannot invalidate the portable backup.
internal object DeviceSeal {
    private fun alias(w:String)="com.solagotchi.pocket.v1.$w"
    private fun store()=KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    private fun file(c:Context,w:String):File {
        PayWire.wallet(w)
        return File(c.noBackupFilesDir,alias(w))
    }
    fun available(c:Context)=Build.VERSION.SDK_INT>=30 && c.getSystemService(KeyguardManager::class.java).isDeviceSecure
    fun enabled(c:Context,w:String)=available(c) && file(c,w).length()==60L
    fun disable(c:Context,w:String) {
        val f=file(c,w)
        if(f.exists()) check(f.delete())
        if(Build.VERSION.SDK_INT>=30)runCatching {store().deleteEntry(alias(w))}
    }
    @RequiresApi(30)
    private suspend fun prompt(a:ComponentActivity,cipher:Cipher,title:String,detail:String):Cipher =
        withContext(Dispatchers.Main.immediate){
            check(!a.isFinishing && !a.isDestroyed)
            suspendCancellableCoroutine { cont ->
                val cancel=CancellationSignal()
                cont.invokeOnCancellation { cancel.cancel() }
                val prompt=BiometricPrompt.Builder(a)
                    .setTitle(title).setSubtitle(detail)
                    .setAllowedAuthenticators(Authenticators.BIOMETRIC_STRONG or Authenticators.DEVICE_CREDENTIAL)
                    .setConfirmationRequired(true).build()
                prompt.authenticate(BiometricPrompt.CryptoObject(cipher),cancel,a.mainExecutor,
                    object:BiometricPrompt.AuthenticationCallback(){
                        override fun onAuthenticationError(code:Int, text:CharSequence) {
                            if(cont.isActive)cont.resumeWithException(PaymentProblem("Unlock cancelled. You can use your wallet password."))
                        }
                        override fun onAuthenticationSucceeded(result:BiometricPrompt.AuthenticationResult) {
                            if(!cont.isActive)return
                            if(result.cryptoObject?.cipher===cipher)cont.resume(cipher)
                            else cont.resumeWithException(PaymentProblem("Unlock failed. Try your wallet password."))
                        }
                    })
            }
        }
    @RequiresApi(30)
    suspend fun enable(a:ComponentActivity,w:String,bytes:ByteArray,pass:ByteArray) = withContext(Dispatchers.IO) {
        require(available(a) && !enabled(a,w))
        val spec=KeyGenParameterSpec.Builder(alias(w),KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setUserAuthenticationRequired(true)
            .setUserAuthenticationParameters(0,KeyProperties.AUTH_BIOMETRIC_STRONG or KeyProperties.AUTH_DEVICE_CREDENTIAL)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build()
        val key=KeyGenerator.getInstance("AES","AndroidKeyStore").apply{init(spec)}.generateKey()
        val cipher=Cipher.getInstance("AES/GCM/NoPadding").apply{init(Cipher.ENCRYPT_MODE,key)}
        val authorized=prompt(a,cipher,"Enable device unlock",w.short())
        val sealed=PocketArchive.unlocked(bytes,w,pass) { seed ->
            authorized.updateAAD(w.encodeToByteArray())
            authorized.iv+authorized.doFinal(seed)
        }
        check(sealed.size==60)
        file(a,w).writeBytes(sealed)
    }
    @RequiresApi(30)
    suspend fun sign(a:ComponentActivity,w:String,title:String,detail:String,bytes:ByteArray):ByteArray = withContext(Dispatchers.IO){
        val sealed=file(a,w).readBytes()
        require(sealed.size==60)
        val key=store().getKey(alias(w),null) as SecretKey
        val cipher=Cipher.getInstance("AES/GCM/NoPadding").apply{
            init(Cipher.DECRYPT_MODE,key,GCMParameterSpec(128,sealed,0,12))
        }
        val authorized=prompt(a,cipher,title,detail)
        authorized.updateAAD(w.encodeToByteArray())
        val seed=authorized.doFinal(sealed,12,48)
        try { PocketArchive.sign(seed,w,bytes) } finally { seed.fill(0) }
    }
}
