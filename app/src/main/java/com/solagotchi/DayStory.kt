package com.solagotchi

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleStartEffect
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DecimalStyle
import java.util.Locale
import org.json.*
import kotlin.math.abs

/** Use a single, immutable formatter pair for every visible price and history label. */
@Immutable
internal class MarketClock(private val locale: Locale, private val zone: ZoneId) {
    private fun format(pattern: String) = DateTimeFormatter.ofPattern(pattern, locale)
        .withDecimalStyle(DecimalStyle.of(locale)).withZone(zone)

    private val hour = format("HH:mm")
    private val day = format("dd.MM HH:mm")

    fun time(millis: Long) = if (millis == 0L) "—" else hour.format(Instant.ofEpochMilli(millis))

    fun period(first: Long, last: Long): String {
        val start = Instant.ofEpochMilli(first).atZone(zone)
        val end = Instant.ofEpochMilli(last).atZone(zone)
        // A repeated hour can make a later check appear earlier when daylight saving ends.
        if (start.offset != end.offset) {
            fun offset(id: String) = if (id == "Z") "UTC" else "UTC$id"
            return "${day.format(start)} ${offset(start.offset.id)} → ${day.format(end)} ${offset(end.offset.id)}"
        }
        return "${day.format(start)} → ${day.format(end)}"
    }
}

internal val LocalMarketClock = compositionLocalOf { MarketClock(Locale.getDefault(), ZoneId.systemDefault()) }

@Composable
internal fun quoteTime(millis: Long): String {
    val clock = LocalMarketClock.current
    return remember(clock, millis) { clock.time(millis) }
}

// A zone change doesn't have to recreate the Activity or trigger a new quote.
@Composable
internal fun rememberMarketClock(): MarketClock {
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    var zone by remember { mutableStateOf(ZoneId.systemDefault()) }
    LifecycleStartEffect(context) {
        val changes = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                zone = ZoneId.systemDefault()
            }
        }
        ContextCompat.registerReceiver(context, changes, IntentFilter(Intent.ACTION_TIMEZONE_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED)
        zone = ZoneId.systemDefault()
        onStopOrDispose { context.unregisterReceiver(changes) }
    }
    return remember(locale, zone) { MarketClock(locale, zone) }
}

internal data class Slide(val peak:Int, val low:Int, val percent:Double)

// Compare the same two samples for all assets. The full-day leader may be different.
internal fun Forecast.dipDriver(dip: Slide): Pair<String, Double>? {
    if (hasUnpricedAssets || replayCoins.size != coins.size ||
        dip.peak !in 0..23 || dip.low !in (dip.peak + 1)..24) return null
    return replayCoins.map {
        it.symbol to (it.spark[dip.low] - it.spark[dip.peak]) * it.units
    }.filter { it.second.isFinite() && it.second < 0 }.minByOrNull { it.second }
}

/** Largest peak-to-later-trough move, distinct from the close-to-close daily return. */
internal fun drawdown(values:List<Double>):Slide? {
    if(values.size<2 || values.any { !it.isFinite() || it<=0.0 }) return null
    var high=0
    var best:Slide?=null
    for(i in 1..values.lastIndex) {
        if(values[i]>=values[high]) high=i
        val loss=(values[i]/values[high]-1)*100
        if(loss<(best?.percent ?: 0.0)) best=Slide(high,i,loss)
    }
    return best
}

internal fun Forecast.mover():Coin? {
    val movement=change ?: return null
    if(movement==0.0) return null
    val down=movement<0
    return historical.filter { if(down) it.delta!!<0 else it.delta!!>0 }.maxByOrNull { abs(it.delta!!) }
}

internal fun signedUsd(delta: Double) = (if(delta>0) "+" else "")+money(delta)
internal fun sampleLabel(index:Int,ru:Boolean) = if (index==24) {
    if(ru)"Последняя цена" else "Latest quote"
} else if(ru)"Замер ${index+1} из 24" else "Sample ${index+1} of 24"

// Legacy sparklines have no timestamps per point. Keep separate on-device
// observations to answer "when?". Store price inputs only, with no wallet address or amounts.
internal const val HISTORY="local_prices_v1"
internal data class Observation(val time:Long,val prices:Map<String,Double>)
internal fun history(prefs:SharedPreferences):List<Observation> = runCatching {
    val rows=JSONArray(prefs.getString(HISTORY,"[]"))
    List(rows.length()) { i->
        val row=rows.getJSONObject(i)
        val prices=row.getJSONObject("p")
        Observation(row.getLong("t"),prices.keys().asSequence().associateWith { prices.getDouble(it) })
    }
}.getOrDefault(emptyList())

internal fun record(prefs:SharedPreferences,f:Forecast):String {
    val old=history(prefs).filter { f.time-it.time in 1..86400000L }
    val recent=old.lastOrNull()
    val rows=if(recent!=null && old.size>1 && f.time-recent.time<300000L) old.dropLast(1) else old
    val all=rows.takeLast(287)+Observation(f.time,f.coins.associate { it.mint to it.price })
    return JSONArray().apply {
        all.forEach { put(JSONObject().put("t",it.time).put("p",JSONObject(it.prices))) }
    }.toString()
}

internal fun observedSeries(f:Forecast,rows:List<Observation>):List<Pair<Long,Double>> {
    if(f.coins.isEmpty()) return emptyList()
    return rows.mapNotNull { snapshot->
        if(f.time-snapshot.time !in 0..86400000L)return@mapNotNull null
        var value=0.0
        for(coin in f.coins) value+=(snapshot.prices[coin.mint]?:return@mapNotNull null)*coin.units
        if(value>0 && value.isFinite()) snapshot.time to value else null
    }
}

// Keep the chart on the same horizontal scale as Replay. Sparklines
// do not carry point timestamps, so the phone log is the only source of clock times.
@Composable
private fun DipChart(prices: List<Double>, dip: Slide) {
    val min = prices.min()
    val range = prices.max() - min
    if (range <= 0.0) return
    Canvas(Modifier.fillMaxWidth().height(64.dp).padding(horizontal=7.dp, vertical=8.dp)) {
        fun point(i: Int) = Offset(size.width * i / prices.lastIndex,
            size.height * (1.0 - (prices[i] - min) / range).toFloat())
        val peak = point(dip.peak)
        val low = point(dip.low)
        drawRect(Red.copy(alpha=.065f),Offset(peak.x,0f),androidx.compose.ui.geometry.Size(low.x-peak.x,size.height))
        for (i in 1..prices.lastIndex) {
            val falling = i > dip.peak && i <= dip.low
            drawLine(if(falling) Red else Soft.copy(alpha=.46f), point(i-1), point(i),
                2.7.dp.toPx(), StrokeCap.Round)
        }
        for (position in listOf(peak,low)) {
            drawCircle(Paper, 6.dp.toPx(), position)
            drawCircle(Red, 4.dp.toPx(), position)
        }
    }
}

@Composable
internal fun DayStory(g:Garden,f:Forecast) {
    // Don't show the previous token's dates while the new series loads.
    val rows by key(f) {
        produceState<List<Pair<Long, Double>>>(emptyList()) {
            value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                if (f.demo || g.marketMint != null) emptyList() else observedSeries(f, history(g.prefs))
            }
        }
    }
    val dip=remember(rows){drawdown(rows.map { it.second })}
    val graph=remember(f){if (f.wallet!=null && (f.hasUnpricedAssets || f.replayCoins.size!=f.coins.size)) emptyList() else f.timeline()}
    val trough=remember(graph){drawdown(graph)}
    val wallet=f.wallet!=null
    fun usd(v:Double)=if(wallet) money(v) else unitQuote(v)
    Column(Modifier.fillMaxWidth().padding(top=7.dp),verticalArrangement=Arrangement.spacedBy(5.dp)) {
        if(f.change!=null) {
            val change=signedUsd(f.measured-f.previous)
            val scope=if(wallet)g.l("Price effect","Вклад цен") else g.l("Per token","За монету")
            Label("$scope  ·  $change  "+g.l("in 24h","за 24 ч"),16,900)
            if(wallet) {
                val movers=f.historical.sortedByDescending { abs(it.delta!!) }.take(3)
                movers.forEach { coin ->
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
                        Label(coin.symbol+"  "+pct(coin.change),14,800,Soft,Modifier.weight(1f))
                        Label(signedUsd(coin.delta!!),14,900,if(coin.delta!!<0)Red else Green)
                    }
                }
                Label(g.l("At current quantities · ${f.historical.size} of ${maxOf(f.totalHeld,f.coins.size)} assets. Excludes transfers.",
                    "По текущим остаткам · ${f.historical.size} из ${maxOf(f.totalHeld,f.coins.size)} активов. Без переводов."),12,800,Soft)
            }
        }
        if (trough!=null) {
            val values=usd(graph[trough.peak])+" → "+usd(graph[trough.low])
            Label(g.l("Biggest dip on chart","Самое сильное падение"),14,900)
            Label(values+"   "+pct(trough.percent),15,900,Red)
            DipChart(graph,trough)
            if(wallet && f.coins.size > 1) f.dipDriver(trough)?.let { (symbol, delta) ->
                Label(g.l("Biggest drag  ·  $symbol  ","Главный вклад  ·  $symbol  ")+signedUsd(delta),14,900)
                Label(g.l("Estimated at current balances, from peak to low.",
                    "Оценка по текущим остаткам, от пика до минимума."),12,800,Soft)
            }
        }
        if(rows.size>=2) {
            val from=rows[dip?.peak?:0]
            val to=rows[dip?.low?:rows.lastIndex]
            val title=if(dip!=null)g.l("Dip between checks","Между замерами") else g.l("No drop observed","Снижения не замечено")
            val clock = LocalMarketClock.current
            val period = remember(from.first, to.first, clock) { clock.period(from.first, to.first) }
            Label(title+(dip?.let {"  "+pct(it.percent)}?:""),14,900)
            Label(period,14,800,Soft)
            Label(g.l("From ${rows.size} phone checks over the last 24h, local time. Gaps are possible.",
                "Замеров за сутки — ${rows.size}. Время местное. Возможны пропуски."),12,800,Soft)

        }
    }
}
