package com.solagotchi

import android.Manifest
import android.appwidget.AppWidgetManager
import android.content.*
import android.content.pm.PackageManager
import android.hardware.SensorManager
import android.location.*
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.nfc.*
import android.os.*
import android.widget.Toast
import androidx.activity.*
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.lifecycle.lifecycleScope
import com.google.zxing.client.android.Intents
import com.journeyapps.barcodescanner.*

import kotlinx.coroutines.*
import kotlin.math.*

class MainActivity : ComponentActivity() {

    private lateinit var g:Garden
    private val photo=registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.GetContent()) { uri->
        if (uri != null) lifecycleScope.launch {
            g.scanned = withContext(Dispatchers.IO) { runCatching { readPhoto(uri) }.getOrDefault("") }
        }
    }
    fun gallery() {
        try { photo.launch("image/*") } catch (_: ActivityNotFoundException) { g.scanned="" }
    }
    private val qr = registerForActivityResult(ScanContract()) { result ->
        if (result.originalIntent?.getBooleanExtra(PickSavedCode, false) == true) gallery()
        else if (result.originalIntent?.getBooleanExtra(Intents.Scan.MISSING_CAMERA_PERMISSION, false) == true)
            Toast.makeText(this,"Camera unavailable. Paste a request instead.",Toast.LENGTH_LONG).show()
        else result.contents?.let { g.scanned=it }
    }
    private val push=registerForActivityResult(RequestPermission()) { allowed->
        if(allowed) setAlerts(true)
        else {
            prefs.edit().putBoolean("alerts",false).apply()
            g.alerts=false
            schedule(this)
        } }
    private val geo=registerForActivityResult(RequestPermission()) { allowed->
        if(allowed) locate() else g.note=g.l("Location is off. Choose a sky yourself.","Геолокация отключена. Выбери небо вручную.")
    }
    private var cancelLocation:CancellationSignal?=null
    override fun onCreate(savedInstanceState:Bundle?) {
        super.onCreate(savedInstanceState)
        if(!prefs.getBoolean("park.migrated",false)){
            getSystemService(android.app.job.JobScheduler::class.java).cancel(341)
            prefs.edit().remove("forecast").remove("prices").remove("watch").remove("focus").remove("private")
                .remove(WATCH_RULE).remove("dropPercent").remove("dropSent").remove("comparison")
                .remove(HISTORY).remove(BALANCES).putBoolean("park.migrated",true).apply()
            clearSignals(true)
            refreshWidget(this)
        }
        Stage.resources=resources
        enableEdgeToEdge()
        g=Garden(this)
        g.page=savedInstanceState?.getInt("page")?.takeIf { it in 0..3 || it==5 } ?: intent.getIntExtra("page",0).coerceIn(0,3)
        g.editMint(savedInstanceState?.getString("input").orEmpty())
        g.panel=savedInstanceState?.getString("panel").orEmpty()
        g.signalStamp=savedInstanceState?.getLong("signalStamp") ?: 0L
        g.signal=savedInstanceState?.getInt("signal") ?: 0
        if(savedInstanceState==null)g.receivePoint(intent)
        schedule(this)
        // Only a retained, unfinished screen can reopen. A new process starts at Home.
        if (savedInstanceState != null) {
            g.arcadeOrigin=savedInstanceState.getInt("arcadeOrigin")
            when {
                g.rush.open -> g.page=RushPage
                g.game.open -> g.page=4
                savedInstanceState.getInt("page")==ArcadePage -> g.page=ArcadePage
            }
        }
        setContent {
            App(g)
        }
    }
    override fun onNewIntent(intent:android.content.Intent) {
        super.onNewIntent(intent)
        g.receivePoint(intent)
    }
    override fun onSaveInstanceState(outState:Bundle){
        outState.putLong("signalStamp",g.signalStamp)
        outState.putInt("signal",g.signal)
        outState.putInt("arcadeOrigin",g.arcadeOrigin)
        outState.putInt("page",if(g.page==4 || g.page==RushPage)0 else g.page);outState.putString("input",g.input)
        outState.putString("panel",g.panel)
        super.onSaveInstanceState(outState)
    }
    override fun onResume(){
        super.onResume()
        g.tick()
        g.accel?.let { g.sensors.registerListener(g,it,SensorManager.SENSOR_DELAY_GAME) }
    }
    override fun onPause(){
        g.sensors.unregisterListener(g)
        super.onPause()
    }
    fun camera(){
        g.editMint(g.input)
        if (!packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)) {
            g.scanned=""
            return
        }
        try {
            qr.launch(ScanOptions().setDesiredBarcodeFormats(ScanOptions.QR_CODE).setBeepEnabled(false)
                .setOrientationLocked(false).setCaptureActivity(Scanner::class.java)
                .addExtra(Intents.Scan.SHOW_MISSING_CAMERA_PERMISSION_DIALOG, false)
                .setPrompt(g.l("Scan a Zcash request","Сканируй запрос Zcash")))
        } catch (_: ActivityNotFoundException) {
            g.scanned=""
        }
    }
    fun pin(compact:Boolean=false){
        val manager=AppWidgetManager.getInstance(this)
        if(!manager.isRequestPinAppWidgetSupported || !manager.requestPinAppWidget(ComponentName(this,if(compact) PipWidget::class.java else GardenWidget::class.java),null,null)){
            Toast.makeText(this,g.l("Long press Home → Widgets → Zecagotchi","Удерживай рабочий стол → Виджеты → Zecagotchi"),Toast.LENGTH_LONG).show()
        }
    }
    fun setAlerts(on:Boolean){
        if(on && Build.VERSION.SDK_INT>=33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED){
            push.launch(Manifest.permission.POST_NOTIFICATIONS);return
        }
        prefs.edit().putBoolean("alerts",on).apply()
        if(!on) {
            prefs.edit().putInt("dropPercent",0).remove("dropSent").apply()
            clearSignals(true)
            g.priceRule=null
        }
        g.alerts=on

        schedule(this)
    }
    fun locate(){
        if(checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION)!=PackageManager.PERMISSION_GRANTED){
            geo.launch(Manifest.permission.ACCESS_COARSE_LOCATION);return
        }
        val manager=getSystemService(LocationManager::class.java)
        fun applyLocation(loc:Location?) {
            if(!g.finding)return
            g.finding=false
            cancelLocation?.cancel()
            if(loc==null){
                g.note=g.l("Location unavailable. Pick a sky manually.","Нет сигнала. Выбери небо вручную.")
                return
            }
            // Approximate local solar elevation. Coordinates never leave this method.
            val utc=java.time.ZonedDateTime.now(java.time.ZoneOffset.UTC)
            val declination=Math.toRadians(-23.44*cos(2*PI*(utc.dayOfYear+10)/365.25))
            val angle=Math.toRadians((utc.hour+utc.minute/60.0-12)*15+loc.longitude)
            val lat=Math.toRadians(loc.latitude)
            val night=sin(lat)*sin(declination)+cos(lat)*cos(declination)*cos(angle)<0
            g.save(g.p.copy(night=night))
            g.note=if(night)g.l("Starlight matches your sky.","У тебя сейчас ночь.") else g.l("Daylight matches your sky.","У тебя сейчас день.")
        }
        g.note="";g.finding=true
        try{
            if(Build.VERSION.SDK_INT>=30 && manager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)){
                val signal=CancellationSignal()
                cancelLocation=signal
                manager.getCurrentLocation(LocationManager.NETWORK_PROVIDER,signal,mainExecutor){applyLocation(it)}
                lifecycleScope.launch { delay(9000);if(signal===cancelLocation && g.finding)applyLocation(null) }
            } else applyLocation(manager.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)?.takeIf {System.currentTimeMillis()-it.time<3600000})
        }catch(_:Exception){applyLocation(null)}
    }
    override fun onDestroy(){cancelLocation?.cancel();super.onDestroy()}
}

/** Decode the first NDEF record locally. A URI is treated only as text for mintFrom(). */
internal fun NdefRecord.scoutValue(): String? {
    if (tnf == NdefRecord.TNF_MIME_MEDIA && toMimeType() == "text/plain") {
        return String(payload, Charsets.UTF_8).takeIf { it.isNotBlank() }
    }
    if (tnf != NdefRecord.TNF_WELL_KNOWN || !type.contentEquals(NdefRecord.RTD_TEXT)) {
        return toUri()?.toString()
    }
    val bytes = payload
    val status = bytes.firstOrNull()?.toInt() ?: return null
    val start = 1 + (status and 63)
    val length = bytes.size - start
    val utf16 = status < 0
    if (status and 64 != 0 || length <= 0 || (utf16 && length % 2 != 0)) return null
    return String(bytes, start, length, if (utf16) Charsets.UTF_16 else Charsets.UTF_8)
        .takeIf { it.isNotBlank() }
}
