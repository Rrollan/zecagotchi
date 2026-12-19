package com.solagotchi

import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build

internal data class DropCheck(val alert:Boolean, val latched:Boolean)

// Only the 24h price effect for current holdings. A transfer is not a loss.
// Allow a half percentage point of recovery before the next notification.
internal fun Forecast.dropCheck(threshold:Int, latched:Boolean, now:Long):DropCheck? {
    val delta=change ?: return null
    if(threshold !in listOf(2,5,10) || wallet==null || demo || fromCache || partial ||
        hasUnpricedAssets || !delta.isFinite() || now-time !in 0L..300_000L) return null
    val crossed=delta <= -threshold + 1e-9
    return DropCheck(crossed && !latched,crossed || latched && delta < -threshold+.5)
}

internal fun Context.portfolioAlert(fresh:Forecast):Boolean {
    val threshold=prefs.getInt("dropPercent",0)
    if(!prefs.getBoolean("alerts",false) || prefs.getString("watch",null)!=fresh.wallet) return false
    val decision=fresh.dropCheck(threshold,prefs.getBoolean("dropSent",false),System.currentTimeMillis()) ?: return false
    if(!decision.alert) {
        if(!decision.latched) prefs.edit().remove("dropSent").apply()
        return false
    }
    val driver=fresh.mover()
    val detail="24h "+pct(fresh.change)+(driver?.let{" · "+it.symbol.take(12)+" "+signedUsd(it.delta!!)}?:"")
    if(!deliverPoint(WALLET_NOTICE,fresh,driver,detail))return false
    prefs.edit().putBoolean("dropSent",true).apply()
    return true
}
