package com.solagotchi

import android.content.Context
import com.funkatronics.encoders.Base58
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import java.util.Locale
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive

val Context.prefs get() = getSharedPreferences("forest", Context.MODE_PRIVATE)
// One presentation language for the app, scanner, notifications and launcher surfaces.
// Retain legacy translations for the existing layout tests, but ignore old language overrides.
val Context.russian get() = false
fun Context.pet(): Pet = with(prefs) {
    Pet(getInt("skin",0),getInt("hat",0),getInt("xp",0),
        if(getString("day","")==LocalDate.now().toString()) getStringSet("done",emptySet()).orEmpty().toSet() else emptySet(),
        getString("name","Pip") ?: "Pip", getLong("fed",0),getInt("high",0),getBoolean("night",false))
}
fun Context.save(p:Pet) {
    prefs.edit().putInt("skin",p.skin).putInt("hat",p.hat).putInt("xp",p.xp)
        .putString("name",p.name).putLong("fed",p.fed).putInt("high",p.high)
        .putBoolean("night",p.night).putString("day",LocalDate.now().toString()).putStringSet("done",p.done).apply()
}
fun mintFrom(raw:String):String? {
    val input=raw.trim()
    val s=when {
        input.startsWith("solana:") -> input.substringAfter("solana:").substringBefore('?')
        input.startsWith("https://solscan.io/token/") -> input.substringAfter("token/").substringBefore('?')
        input.startsWith("https://explorer.solana.com/address/") -> input.substringAfter("address/").substringBefore('?')
        else -> input
    }
    return s.takeIf { it.length in 32..44 && runCatching { Base58.decode(it).size == 32 && Base58.encodeToString(Base58.decode(it)) == it }.getOrDefault(false) }
}

internal fun request(url:String, body:String?=null):String {
    val c = URL(url).openConnection() as HttpURLConnection
    try {
        c.connectTimeout=8500
        c.readTimeout=12000
        c.setRequestProperty("Accept","application/json")
        c.setRequestProperty("User-Agent","Zecagotchi-Android/1.0")
        if(body!=null){
            c.requestMethod="POST"
            c.doOutput=true
            c.setRequestProperty("Content-Type","application/json")
            c.outputStream.use { it.write(body.toByteArray()) }
        }
        val status = c.responseCode
        if (status != 200) throw MarketResponse(status)
        return c.inputStream.bufferedReader().use { it.readText() }
    } finally { c.disconnect() }
}
internal fun rpc(method:String, params:JSONArray):JSONObject {
    val body=JSONObject().put("id",1).put("jsonrpc","2.0").put("method",method).put("params",params)
    return JSONObject(request("https://api.mainnet-beta.solana.com",body.toString())).getJSONObject("result")
}
private fun balances(owner:String,candidates:MutableList<String>):Map<String,Double>{
    val result=linkedMapOf(SOL to rpc("getBalance",JSONArray().put(owner).put(JSONObject().put("commitment","confirmed"))).getLong("value")/1e9)
    for(program in listOf("TokenkegQfeZyiNwAJbNbGKPFXCWuBvf9Ss623VQ5DA","TokenzQdBNbLqP5VEhdkAS6EPFLC1PHnBqCXEpPxuEb")){
        val params=JSONArray().put(owner).put(JSONObject().put("programId",program))
            .put(JSONObject().put("encoding","jsonParsed").put("commitment","confirmed"))
        val accounts=rpc("getTokenAccountsByOwner",params).getJSONArray("value")
        for(i in 0 until accounts.length()){
            val info=accounts.getJSONObject(i).getJSONObject("account").optJSONObject("data")
                ?.optJSONObject("parsed")?.optJSONObject("info") ?: continue
            val mint=info.getString("mint")
            val count=info.getJSONObject("tokenAmount").optString("uiAmountString").toDoubleOrNull() ?: continue
            if(program==TOKEN_2022 && info.optString("owner")==owner && count==1.0 &&
                info.getJSONObject("tokenAmount").optInt("decimals",-1)==0)candidates.add(mint)
            if(count>0 && count.isFinite()) result[mint]=result.getOrDefault(mint,0.0)+count
        }
    }
    return result.filterValues { it>0 }
}

private fun JSONObject.num(key:String)=optDouble(key).takeIf { it.isFinite() }
private fun JSONArray.doubles() = (0 until length()).mapNotNull { optDouble(it).takeIf(Double::isFinite) }
private fun JSONArray.objects() = (0 until length()).map { getJSONObject(it) }
private fun market(path:String):String = error("Market removed from Zecagotchi")
internal data class PriceBatch(val coins: List<Coin>, val timestamp: Long, val fromCache: Boolean)

internal fun selectPrices(
    snapshot: String?, savedAt: Long, refresh: Boolean, now: Long,
    request: () -> String, save: (String, Long) -> Unit
): PriceBatch {
    val cached = if (snapshot != null && savedAt in 1..now) {
        runCatching { parsePrices(snapshot) }.getOrNull()?.takeIf { it.isNotEmpty() }
    } else null
    if (!refresh && cached != null && now - savedAt <= 59_000L) {
        return PriceBatch(cached, savedAt, true)
    }
    return try {
        val text = request()
        val prices = parsePrices(text)
        check(prices.isNotEmpty())
        save(text, now)
        PriceBatch(prices, now, false)
    } catch (cancelled: kotlinx.coroutines.CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        if (cached == null) throw failure
        PriceBatch(cached, savedAt, true)
    }
}

private fun Context.prices(refresh: Boolean) = selectPrices(
    prefs.getString("prices",null), prefs.getLong("priceTime",0), refresh, System.currentTimeMillis(),
    { market("/markets") },
    { text, time -> prefs.edit().putLong("priceTime",time).putString("prices",text).apply() }
)

private fun parsePrices(json: String): List<Coin> {
    return JSONArray(json).objects().mapNotNull { a->
        val entry=(coinBook + (ZEC to ("zcash" to "ZEC"))).entries.find { it.value.first==a.optString("id") } ?: return@mapNotNull null
        val price=a.num("current_price")?.takeIf { it>0 } ?: return@mapNotNull null
        val lo=a.num("low_24h")
        val hi=a.num("high_24h")
        Coin(entry.key,entry.value.second,price,a.num("price_change_percentage_24h"),
            range=if(lo!=null && hi!=null && lo>0) (hi/lo-1)*100 else null,
            spark=a.optJSONObject("sparkline_in_7d")?.optJSONArray("price")?.doubles()?.takeLast(24).orEmpty()+price)
    }
}
internal class MarketResponse(val status: Int) : java.io.IOException("HTTP $status")

/** The proxy caps each request at 25 mints, not the portfolio. Partial results retain their real coverage. */
internal suspend fun tokenBatches(
    mints: List<String>, hasQuote: Boolean, request: (List<String>) -> List<Coin>
): List<Coin> {
    val received = linkedMapOf<String, Coin>()
    var failure: Exception? = null
    for (batch in mints.distinct().chunked(25)) {
        kotlin.coroutines.coroutineContext.ensureActive()
        try {
            for (coin in request(batch)) {
                if (coin.mint in batch && coin.price.isFinite() && coin.price > 0)
                    received[coin.mint] = coin
            }
        } catch (stop: kotlinx.coroutines.CancellationException) {
            throw stop
        } catch (problem: Exception) {
            failure = problem
            if (problem is MarketResponse && problem.status == 429 ||
                problem is java.net.UnknownHostException || problem is java.net.SocketTimeoutException) break
        }
    }
    if (!hasQuote && received.isEmpty() && failure != null) throw failure
    return received.values.toList()
}

// A limited pool API must not turn a known mint into an invalid QR. The fallback
// supplies a market quote only, with no fabricated reserve, pool return or timestamp.
internal fun scanQuote(
    mint:String, pool:(String)->Coin?, markets:()->List<Coin>
):Coin? {
    val result=try { pool(mint) }
    catch(stop:kotlinx.coroutines.CancellationException){throw stop}
    catch(error:java.io.IOException){if(mint !in coinBook)throw error else null}
    if(result!=null || mint !in coinBook)return result
    return markets().firstOrNull { it.mint==mint }?.copy(reserve=null,marketScan=true)
}

internal fun Context.scanToken(mint:String)=scanQuote(mint,{inspect(listOf(it)).firstOrNull()}) {
    val quotes=prices(false)
    if(System.currentTimeMillis()-quotes.timestamp !in 0..120000L) throw java.io.IOException("Stale market")
    quotes.coins
}

fun inspect(mints:List<String>):List<Coin> {
    if(mints.isEmpty()) return emptyList()
    require(mints.size<=25 && mints.all { mintFrom(it)==it })
    val ids=mints.joinToString(",")
    val json=JSONObject(market("/tokens/$ids"))
    val pools=json.optJSONArray("included")?.objects()?.associateBy { it.optString("id") }.orEmpty()
    return json.getJSONArray("data").objects().mapNotNull { token ->
        val a=token.getJSONObject("attributes")
        val mint=a.getString("address").takeIf { it in mints } ?: return@mapNotNull null
        val poolId=token.optJSONObject("relationships")?.optJSONObject("top_pools")?.optJSONArray("data")?.optJSONObject(0)?.optString("id")
        val pool=poolId?.let { pools[it] }
        val base=pool?.optJSONObject("relationships")?.optJSONObject("base_token")?.optJSONObject("data")?.optString("id")
        val move=if(base=="solana_$mint") pool.optJSONObject("attributes")?.optJSONObject("price_change_percentage")?.num("h24") else null
        val symbol=coinBook[mint]?.second ?: a.optString("symbol").filter { it.isLetterOrDigit() }.take(12).ifEmpty { mint.short() }
        val price=a.num("price_usd")?.takeIf { it>0 } ?: return@mapNotNull null
        Coin(mint,symbol,price,move,reserve=a.num("total_reserve_in_usd"))
    }
}
internal fun Forecast.encode() = JSONObject().put("wallet",wallet).put("new",newMint).put("total",totalHeld).put("time",time).put("fromCache",fromCache)
    .put("unpriced",JSONObject(unpriced))
    .put("coins",JSONArray().also { arr->coins.forEach {
        arr.put(JSONObject().put("mint",it.mint).put("symbol",it.symbol).put("price",it.price)
            .put("change",it.change).put("units",it.units).put("reserve",it.reserve).put("range",it.range).put("spark",JSONArray(it.spark)))
    }}).toString()
fun Context.forecast():Forecast = Forecast()
internal fun Context.storedForecast(key:String):Forecast = runCatching {
    val a=JSONObject(prefs.getString(key,"{}")!!)
    Forecast(a.getJSONArray("coins").objects().map {
        Coin(it.getString("mint"),it.getString("symbol"),it.getDouble("price"),it.num("change"),it.getDouble("units"),
            it.num("reserve"),it.num("range"),it.getJSONArray("spark").doubles())
    },a.optString("wallet").ifBlank{null},a.optInt("total"),a.optString("new").ifBlank{null},a.getLong("time"),a.optBoolean("fromCache",false),
        a.optJSONObject("unpriced")?.let {obj->
            obj.keys().asSequence().associateWith { obj.optDouble(it) }.filterValues { it.isFinite() && it>0 }
        }.orEmpty())
}.getOrDefault(Forecast(wallet=prefs.getString("watch",null)))
fun Context.acknowledge(f:Forecast){
    if(f.newMint!=null && f==forecast()) prefs.edit().putString("forecast",f.copy(newMint=null).encode()).apply()
}

internal fun Context.markCached(report: Forecast) {
    val stored = forecast()
    if (stored.time > 0 && stored.copy(fromCache=true) == report && !stored.fromCache) {
        prefs.edit().putString("forecast",report.encode()).apply()
    }
}

internal fun Context.portfolio(raw: Forecast): Forecast = raw

internal suspend fun Context.tokenQuote(mint: String, force: Boolean) = withContext(Dispatchers.IO) {
    if (mint in coinBook) {
        val batch = prices(force)
        val coin = batch.coins.first { it.mint == mint }
        Forecast(listOf(coin), totalHeld = 1, time = batch.timestamp, fromCache = batch.fromCache)
    } else {
        val coin = inspect(listOf(mint)).first { it.mint == mint }
        Forecast(listOf(coin), totalHeld = 1, time = System.currentTimeMillis())
    }
}
