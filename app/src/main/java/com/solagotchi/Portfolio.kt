package com.solagotchi

import android.content.SharedPreferences
import org.json.JSONArray
import kotlin.math.abs

// UI-only sample. This value is never passed to the Solana RPC or used for wallet permissions.
internal const val Basket = "demo:portfolio"
private val exampleUnits = mapOf(SOL to 12.0, BONK to 20_000_000.0, JUP to 1400.0, SKR to 5000.0,
    coinBook.keys.elementAt(4) to 300.0)

internal fun samplePortfolio(prices: List<Coin>, time: Long, stale: Boolean): Forecast {
    val holdings = prices.distinctBy { it.mint }.mapNotNull { quote ->
        exampleUnits[quote.mint]?.let { quote.copy(units = it) }
    }.sortedByDescending { it.value }
    return Forecast(if (holdings.size >= 2) holdings else emptyList(), Basket, exampleUnits.size,
        time = time, fromCache = stale)
}

internal const val BALANCES = "portfolio_samples_v1"
internal data class TotalAt(val time: Long, val amount: Double)

/** Only fresh complete snapshots. No addresses or individual amounts in the local balance timeline. */
internal fun walletObservations(prefs: SharedPreferences): List<TotalAt> = runCatching {
    val rows = JSONArray(prefs.getString(BALANCES, "[]"))
    List(rows.length()) {
        val pair = rows.getJSONArray(it)
        TotalAt(pair.getLong(0), pair.getDouble(1))
    }
}.getOrDefault(emptyList())

internal fun recordBalance(prefs: SharedPreferences, report: Forecast): String? {
    if (report.wallet == null || report.demo || report.fromCache || report.hasUnpricedAssets ||
        report.time <= 0 || report.coins.size != report.totalHeld || !report.total.isFinite()) return null
    val rows = walletObservations(prefs).filter { report.time - it.time in 1..86400000L }
    val recent = if (rows.size > 1 && report.time - rows.last().time < 300000L) rows.dropLast(1) else rows
    return JSONArray().apply {
        (recent.takeLast(287) + TotalAt(report.time, report.total)).forEach {
            put(JSONArray().put(it.time).put(it.amount))
        }
    }.toString()
}

internal data class PortfolioChart(val prices: List<Double>, val times: List<Long> = emptyList()) {
    val observed get() = times.isNotEmpty()
}

/** A partial token series must never masquerade as the full USD value. */
internal fun Forecast.portfolioChart(rows: List<TotalAt>): PortfolioChart {
    if (coins.isEmpty() && totalHeld > 0) return PortfolioChart(emptyList())
    val complete = !hasUnpricedAssets && coins.size == replayCoins.size && coins.isNotEmpty()
    val observations = if (demo || wallet == null || hasUnpricedAssets) emptyList() else
        rows.filter { time - it.time in 0..86400000L && it.amount >= 0 && it.amount.isFinite() }
            .distinctBy { it.time }.sortedBy { it.time }
    // A full rolling day of measured balances includes changes in token quantities.
    if (observations.size > 1 && observations.last().time == time &&
        abs(observations.last().amount - total) < .000001 &&
        (!complete || observations.last().time - observations.first().time >= 23 * 3600000L)) {
        return PortfolioChart(observations.map { it.amount }, observations.map { it.time })
    }
    if (!complete) return PortfolioChart(emptyList())
    val series = timeline().toMutableList()
    series[series.lastIndex] = total
    return PortfolioChart(series)
}

internal fun Forecast.impactAt(i: Int): Pair<String,Double>? {
    if (i !in 1..24 || replayCoins.size != coins.size || hasUnpricedAssets) return null
    return replayCoins.map { coin ->
        coin.symbol to ((if (i == 24) coin.price else coin.spark[i]) - coin.spark.first()) * coin.units
    }.maxByOrNull { abs(it.second) }?.takeIf { abs(it.second) > .000001 }
}
