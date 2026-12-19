package com.solagotchi

import kotlin.math.abs

internal data class PayImpact(val total:Double, val after:Double, val share:Double, val nextShare:Double)

internal fun PayQuote.impact(report:Forecast, now:Long, hidden:Boolean):PayImpact? {
    if(hidden || report.demo || report.wallet!=sender || report.fromCache || report.hasUnpricedAssets ||
        now-report.time !in 0L..300000L || report.total<=0) return null
    val solCoin = report.coins.find { it.mint == SOL } ?: return null
    val asset = report.coins.find { it.mint == to.asset.mint } ?: return null
    val spend = to.asset.format(amount).toDouble()
    // Do not combine an old holdings snapshot with a new on-chain quote.
    if(abs(solCoin.units - sol / 1e9)>1e-9 || (to.asset==Currency.USDC &&
        abs(asset.units - tokens / 1e6)>1e-6)) return null
    val cost = (fee+rent)/1e9 * solCoin.price
    val after = (report.total - spend*asset.price - cost).coerceAtLeast(0.0)
    val left = to.asset.format(remaining).toDouble()*asset.price
    return PayImpact(report.total,after,asset.value/report.total,
        if(after>1e-8) (left/after).coerceIn(0.0,1.0) else 0.0)
}
