package com.solagotchi

import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.unit.*
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.*

internal const val WATCH_RULE = "pip_price_watch"
internal const val TOKEN_NOTICE=329
internal const val WALLET_NOTICE=328
internal data class WatchRule(val mint:String,val move:Int) {
    fun wire() = mint+"|"+move
    companion object {
        fun parse(text:String?):WatchRule? {
            val parts=text?.split('|') ?: return null
            val move=parts.getOrNull(1)?.toIntOrNull() ?: return null
            if(parts.size!=2 || parts[0].isBlank() || move !in listOf(-10,-5,-2,2,5,10)) return null
            return WatchRule(parts[0],move)
        }
    }
}

internal fun Forecast.tokenCheck(rule:WatchRule,latched:Boolean,now:Long):DropCheck? {
    if(fromCache || wallet==null || now-time !in 0L..300000L) return null
    val coin=coins.singleOrNull {it.mint==rule.mint} ?: return null
    if(!coin.price.isFinite() || coin.price<=0) return null
    val move=coin.change?.takeIf{it.isFinite() && it>=-100} ?: return null
    val toward=if(rule.move<0)-move else move
    val hit=toward>=abs(rule.move)-1e-9
    return DropCheck(hit && !latched,hit || latched && toward>abs(rule.move)-.5)
}

internal fun Context.clearSignals(clearWatch:Boolean) {
    val manager=getSystemService(NotificationManager::class.java)
    manager.cancel(WALLET_NOTICE)
    manager.cancel(TOKEN_NOTICE)
    prefs.edit().apply {
        if(clearWatch) remove(WATCH_RULE)
        remove("tokenSent");remove("dropSent")
        for(id in listOf(TOKEN_NOTICE,WALLET_NOTICE)) {
            remove("point"+id);remove("focus"+id);remove("stamp"+id)
        }
    }.apply()
}

// The Intent carries only an opaque timestamp and slot. Never display an address,
// symbol, amount or action supplied by another app.
internal fun Context.deliverPoint(id:Int, snapshot:Forecast, focus:Coin?, detail:String):Boolean {
    if(Build.VERSION.SDK_INT>=33 && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED) return false
    val manager=getSystemService(NotificationManager::class.java)
    if(!manager.areNotificationsEnabled())return false
    val channel="portfolio_moves"
    manager.createNotificationChannel(NotificationChannel(channel,"Portfolio alerts",NotificationManager.IMPORTANCE_DEFAULT))
    if(manager.getNotificationChannel(channel)?.importance==NotificationManager.IMPORTANCE_NONE)return false
    val stamp=System.currentTimeMillis()
    val target=Intent(this,MainActivity::class.java).putExtra("page",1)
        .putExtra("signal",id).putExtra("stamp",stamp)
        .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    val link=PendingIntent.getActivity(this,id,target,PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    val title=when {snapshot.demo -> "Pip · Demo price alert"; id==TOKEN_NOTICE -> "Pip · Price alert"; else -> "Pip · Portfolio alert"}
    val text=if(prefs.getBoolean("private",false)) "Open Zecagotchi to see what changed." else detail
    val notice=Notification.Builder(this,channel).setContentTitle(title).setContentText(text)
        .setVisibility(Notification.VISIBILITY_PRIVATE).setSmallIcon(R.drawable.star)
        .setStyle(Notification.BigTextStyle().bigText(text)).setContentIntent(link).setAutoCancel(true).build()
    prefs.edit().putString("point"+id,snapshot.encode()).putString("focus"+id,focus?.mint)
        .putLong("stamp"+id,stamp).apply()
    return runCatching {manager.notify(id,notice);true}.getOrDefault(false)
}

internal fun Context.tokenAlert(fresh:Forecast):Boolean {
    if(!prefs.getBoolean("alerts",false) || (prefs.getString("watch",null) ?: Basket)!=fresh.wallet)return false
    val rule=WatchRule.parse(prefs.getString(WATCH_RULE,null)) ?: return false
    val check=fresh.tokenCheck(rule,prefs.getBoolean("tokenSent",false),System.currentTimeMillis()) ?: return false
    if(!check.alert) {
        if(!check.latched)prefs.edit().remove("tokenSent").apply()
        return false
    }
    val c=fresh.coins.first {it.mint==rule.mint}
    val text=c.symbol.take(14)+"  "+pct(c.change)+" in 24h  ·  "+unitQuote(c.price)
    if(!deliverPoint(TOKEN_NOTICE,fresh,c,text))return false
    prefs.edit().putBoolean("tokenSent",true).apply()
    return true
}

internal fun Garden.receivePoint(intent:Intent) {
    val id=intent.getIntExtra("signal",-1)
    if(id!=WALLET_NOTICE && id!=TOKEN_NOTICE)return
    val stamp=intent.getLongExtra("stamp",0)
    if(stamp<=0 || prefs.getLong("stamp"+id,-1)!=stamp)return
    if(panel.startsWith("pay-") || active || rush.open || game.open)return
    overview()
    page=1
    signalStamp=stamp
    signal=id
    panel="signal"
}

@Composable internal fun PriceAlertControl(g:Garden,coin:Coin) {
    val label=coin.symbol.take(10)
    val nm=g.host.getSystemService(NotificationManager::class.java)
    val blocked=!nm.areNotificationsEnabled() || nm.getNotificationChannel("portfolio_moves")?.importance==NotificationManager.IMPORTANCE_NONE
    val paused=!g.alerts || blocked
    var opened by remember(coin.mint){mutableStateOf(false)}
    val selected=g.priceRule?.takeIf{it.mint==coin.mint}
    Column(Modifier.fillMaxWidth().background(Color(0xfff0edff),RoundedCornerShape(22.dp)).padding(horizontal=14.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min=54.dp).terraceClick(systemMotionEnabled()) { opened=!opened;g.tickFeedback() },
            verticalAlignment=Alignment.CenterVertically) {
            Label("Price alert",16,900,Ink,Modifier.weight(1f))
            Label(selected?.let{ if(paused)"Enable alerts" else (if(it.move>0)"+" else "")+it.move+"% · 24h" }?:"Set alert",15,900,Cobalt)
            Symbol(TerraceIcon.NEXT,17,Cobalt,if(opened)180f else 0f)
        }
        if(opened) {
            Label("Notify me when "+label+" moves this much in 24h.",14,800,Soft)
            for(direction in listOf(-1,1)) {
                Row(Modifier.fillMaxWidth().padding(top=7.dp),horizontalArrangement=Arrangement.spacedBy(7.dp)){
                    for(size in listOf(2,5,10)){
                        val move=size*direction
                        Pill((if(move>0)"+" else "")+move+"%",selected?.move==move,Modifier.weight(1f)){
                            val rule=WatchRule(coin.mint,move)
                            if(g.priceRule!=rule) {
                                g.priceRule=rule
                                g.prefs.edit().putString(WATCH_RULE,rule.wire()).remove("tokenSent")
                                    .remove("point329").remove("stamp329").apply()
                                g.host.getSystemService(NotificationManager::class.java).cancel(TOKEN_NOTICE)
                            }
                            g.buzz()
                            if(paused) g.host.setAlerts(true) else g.host.tokenAlert(g.walletReport)
                        }
                    }
                }
            }
            val other=g.priceRule?.takeIf {it.mint!=coin.mint}?.let{r->g.walletReport.coins.find{it.mint==r.mint}?.symbol}
            Label(when {
                other!=null -> "This replaces your "+other.take(12)+" alert."
                selected!=null && paused -> "Allow notifications and tap your threshold again."
                else -> "One token at a time. Android checks about every 30 min."
            },13,800,Soft,Modifier.padding(vertical=9.dp))
            if(selected!=null && paused) Label("Notification settings",15,900,Cobalt,Modifier.terraceClick(true){
                val intent=Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE,g.host.packageName)
                runCatching {g.host.startActivity(intent)}
            }.padding(vertical=12.dp))
            if(selected!=null) Label("Remove alert",15,900,Cobalt,Modifier.terraceClick(true){
                g.clearTokenWatch()
            }.padding(vertical=14.dp))
        }
    }
}

internal fun Garden.clearTokenWatch(){
    priceRule=null
    prefs.edit().remove(WATCH_RULE).remove("tokenSent").remove("point329").remove("stamp329").apply()
    host.getSystemService(NotificationManager::class.java).cancel(TOKEN_NOTICE)
}

@Composable internal fun SignalSheet(g:Garden,state:WalletUiState) {
    val id=g.signal
    val f=remember(id,g.owner,g.signalStamp){g.host.storedForecast("point"+id)}
    val token=id==TOKEN_NOTICE
    val mint=g.prefs.getString("focus"+id,null)
    val c=f.coins.find {it.mint==mint}
    if(g.signalStamp!=g.prefs.getLong("stamp"+id,-1L) || !state.restored || g.hidden || f.time<=0 || f.wallet!=(state.address ?: Basket) ||
        f.wallet!=g.walletReport.wallet || (token && c==null)) {
        Label(if(g.hidden)"Amounts hidden" else "Open your current portfolio",20,900)
        Key("View market",Cobalt,Modifier.fillMaxWidth()){g.panel=""}
        return
    }
    val whenLocal=Instant.ofEpochMilli(f.time).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("MMM d · HH:mm", Locale.US))
    Label(if(token)c!!.symbol+" alert" else "Portfolio alert",24,900)
    Label((if(f.demo)"Demo quote" else "Quote")+"  ·  "+whenLocal,15,800,Soft)
    if(token && c!=null) {
        Label(unitQuote(c.price)+"   "+pct(c.change),26,900,if((c.change?:0.0)<0)Red else Ink)
        if(c.spark.size==25) SampleRibbon(c.spark)
        c.delta?.let{Label("24h price effect  "+signedUsd(it),16,850)}
    } else {
        Label(money(f.total)+"   "+pct(f.change),24,900)
        f.coins.minByOrNull{it.delta?:0.0}?.let {Label("Largest drag  "+it.symbol+"  "+signedUsd(it.delta?:0.0),16,850)}
        if(f.replayCoins.size==f.coins.size && f.coins.isNotEmpty())SampleRibbon(f.timeline())
    }
    val live=g.walletReport.coins.firstOrNull{it.mint==mint}
    Key(if(token && live!=null)"Open "+live.symbol else "Open breakdown",Cobalt,Modifier.fillMaxWidth()) {
        if(token && live!=null){g.share=live;g.panel="holding"}else g.panel="analysis"
    }
}

@Composable private fun SampleRibbon(values:List<Double>) {
    val curve=remember(values){ValueCurve(values)}
    Canvas(Modifier.fillMaxWidth().height(72.dp).padding(5.dp)){
        val p=Path()
        for(i in 0..180){
            val x=size.width*i/180f
            val y=curve.height(curve.last*i/180f)*size.height
            if(i==0)p.moveTo(x,y) else p.lineTo(x,y)
        }
        drawPath(p,Cobalt,style=androidx.compose.ui.graphics.drawscope.Stroke(3.dp.toPx(),cap=StrokeCap.Round))
    }
}
