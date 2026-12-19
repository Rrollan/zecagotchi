package com.solagotchi

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.Locale

internal data class WalletSplit(val start:Long,val end:Long,val priceEffect:Double,val unitsEffect:Double) {
    val net get()=priceEffect+unitsEffect
    fun save()=listOf(start,end,priceEffect,unitsEffect).joinToString("|")
    companion object {
        fun load(raw:String?)=runCatching{
            val s=raw!!.split('|')
            WalletSplit(s[0].toLong(),s[1].toLong(),s[2].toDouble(),s[3].toDouble())
                .takeIf{it.priceEffect.isFinite() && it.unitsEffect.isFinite() && it.start in 1 until it.end}
        }.getOrNull()
    }
}

// Exact additive attribution for two complete snapshots, valuing the change in
// units at the newer price. Unknown prices for removed positions are not inferred.
internal fun compareWallet(old:Forecast,fresh:Forecast):WalletSplit? {
    if(fresh.wallet==null || fresh.demo || old.wallet!=fresh.wallet ||
        fresh.time-old.time !in 1L..86400000L || old.time<=0)return null
    for(f in listOf(old,fresh)) {
        if(f.fromCache || f.totalHeld!=f.coins.size || f.hasUnpricedAssets ||
            f.coins.distinctBy{it.mint}.size!=f.coins.size ||
            f.coins.any{ !it.price.isFinite() || it.price<=0 || !it.units.isFinite() || it.units<0 })return null
    }
    val newer=fresh.coins.associateBy{it.mint}
    val price=old.coins.sumOf{c->((newer[c.mint]?.price ?: return null)-c.price)*c.units}
    val size=fresh.total-old.total-price
    if(!price.isFinite() || !size.isFinite() || fresh.coins.isEmpty())return null
    return WalletSplit(old.time,fresh.time,price,size)
}

@Composable internal fun WalletDifference(g:Garden,f:Forecast){
    if(f.demo || f.wallet==null || f.wallet!=g.owner || f.fromCache || g.hidden)return
    val split=remember(f){WalletSplit.load(g.prefs.getString("comparison",null))}?.takeIf{it.end==f.time} ?:return
    val clock=DateTimeFormatter.ofPattern("MMM d, HH:mm",Locale.US).withZone(ZoneId.systemDefault())
    val from=clock.format(Instant.ofEpochMilli(split.start))
    Column(Modifier.fillMaxWidth().background(Color(0xffedeaff),RoundedCornerShape(24.dp)).padding(16.dp),
        verticalArrangement=Arrangement.spacedBy(7.dp)){
        Label("Since "+from+" → "+quoteTime(split.end),13,850,Cobalt)
        Label(signedUsd(split.net),28,900,Ink)
        for((title,change) in listOf("Market prices" to split.priceEffect,"Changes in holdings" to split.unitsEffect)){
            Row(Modifier.fillMaxWidth()){
                Label(title,15,800,Soft,Modifier.weight(1f))
                Label(signedUsd(if(kotlin.math.abs(change)<1e-8)0.0 else change),16,900,Ink)
            }
        }
        Label("Balance changes use the latest prices. They can include transfers, swaps and fees.",13,750,Soft)
    }
}
