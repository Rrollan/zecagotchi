package com.solagotchi

import java.util.Locale
import kotlin.math.abs

const val SOL = "So11111111111111111111111111111111111111112"
const val BONK = "DezXAZ8z7PnrnRJjz3wXBoRgixCa6xjnB7YaB1pPB263"
const val JUP = "JUPyiwrYJFskUPiHa7hkeR8VUtAeFoSYbKedZNsDvCN"
const val SKR = "SKRbvo6Gf7GondiT3BbTfuRDPqLWei4j2Qy2NPGZhW3"
const val ZEC = "zcash"
val coinBook = linkedMapOf(
    SOL to ("solana" to "SOL"), BONK to ("bonk" to "BONK"),
    JUP to ("jupiter-exchange-solana" to "JUP"), SKR to ("seeker" to "SKR"),
    "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v" to ("usd-coin" to "USDC"),
    "Es9vMFrzaCERmJfrF4H2FYD4KCoNkY11McCe8BenwNYB" to ("tether" to "USDT")
)
fun pct(x: Double?) = when {
    x == null || !x.isFinite() -> "—"
    x == 0.0 -> "0.00%"
    abs(x) < .00005 -> if (x < 0) "-<0.0001%" else "+<0.0001%"
    abs(x) < .005 -> "%+.4f%%".format(Locale.US,x)
    else -> "%+.2f%%".format(Locale.US,x)
}
fun money(x: Double?) = x?.let {
    (if(it<0)"−" else "") + when {
        abs(it) >= 0.01 || it == 0.0 -> "$" + "%,.2f".format(Locale.US,abs(it))
        abs(it) < 1e-9 -> "$" + "%.3g".format(Locale.US,abs(it))
        else -> "$" + "%.9f".format(Locale.US,abs(it)).trimEnd('0')
    }
} ?: "—"

fun String.short() = take(4) + "…" + takeLast(4)
enum class Mood { SUN, BREEZE, RAIN, STORM, CURIOUS, NAP }
enum class Move { IDLE, HEART, EAT, SPIN, WIN, SCRATCH, SLEEP, TAIL }
data class Coin(
    val mint: String, val symbol: String, val price: Double,
    val change: Double?, val units: Double = 1.0, val reserve: Double? = null,
    val range: Double? = null, val spark: List<Double> = emptyList(), val marketScan:Boolean = false
) {
    val value get() = price * units
    val previous get() = change?.takeIf { it > -100 }?.let { value / (1.0 + it / 100) }
    val delta get() = previous?.let { value-it }
    val thin get() = reserve != null && reserve < 100_000
    val volatile get() = (range ?: 0.0) >= 12 || abs(change ?: 0.0) >= 8
}
data class Forecast(
    val coins: List<Coin> = emptyList(), val wallet: String? = null,
    val totalHeld: Int = 0, val newMint: String? = null, val time: Long = 0L,
    val fromCache: Boolean = false, val unpriced: Map<String,Double> = emptyMap()
) {
    val total = coins.sumOf { it.value }
    val historical = coins.filter { it.previous!=null }
    val measured = historical.sumOf { it.value }
    val partial = historical.size<coins.size
    val replayCoins = coins.filter { coin-> coin.spark.size==25 && coin.spark.all { it.isFinite() && it>0 } }
    val previous = coins.sumOf { it.previous ?: 0.0 }
    val change = if (previous > 0) (measured / previous-1) * 100 else null
    val driver = coins.filter { it.delta != null }.maxByOrNull { abs(it.delta!!) }
    val risk = if (total > 0) coins.filter { it.thin || it.volatile }.sumOf { it.value } / total else 0.0
    val demo get()=wallet==SOL || wallet==Basket
    val mood = when {
        newMint != null -> Mood.CURIOUS
        coins.isEmpty() -> Mood.NAP
        wallet != null && risk >= .45 -> Mood.STORM
        (change ?: 0.0) <= -1 -> Mood.RAIN
        (change ?: 0.0) >= 1 -> Mood.SUN
        else -> Mood.BREEZE
    }
    fun story(ru: Boolean): String {
        val d = driver
        val cause = if (wallet == null) coins.firstOrNull()?.symbol.orEmpty() else d?.symbol.orEmpty()
        return when {
            newMint != null -> if(ru) "Новый гость! Изучим ${coins.find{it.mint == newMint}?.symbol ?: newMint.short()}?" else "New arrival! Let's inspect ${coins.find{it.mint == newMint}?.symbol ?: newMint.short()}."
            mood == Mood.STORM -> if(ru) "Ух! ${(risk*100).toInt()}% в резких или малоликвидных токенах." else "Whoa! ${(risk*100).toInt()}% in volatile or thinly traded tokens."
            coins.isEmpty() && wallet != null -> if(ru) "Нет активов с доступной ценой." else "No holdings with available prices."
            coins.isEmpty() -> if(ru) "Жду первого прогноза…" else "Waiting for my first forecast…"
            change == null -> if(ru) "Для части активов нет истории за сутки." else "Some assets lack 24h history."
            wallet != null -> if(ru) "Больше всего повлиял $cause  ·  ${money(d?.delta)}" else "Biggest impact from $cause  ·  ${money(d?.delta)}"
            mood == Mood.SUN -> if(ru) "$cause растёт! Ловим звёзды?" else "$cause is up! Let's catch some stars."
            mood == Mood.RAIN -> if(ru) "$cause падает. Я пока под пледом." else "$cause is down. Blanket time!"
            else -> if(ru) "$cause движется плавно. Погладь меня!" else "$cause is drifting. Give me a pat!"
        }
    }
}
data class Pet(val skin:Int=0, val hat:Int=0, val xp:Int=0, val done:Set<String> = emptySet(),
               val name:String="Pip", val fed:Long=0, val high:Int=0, val night:Boolean=false) {
    val level get() = xp / 100 + 1
    fun hearts(now:Long) = if(fed==0L) 2 else (3-((now-fed)/21600000L).toInt()).coerceIn(0,3)
}
val quests = linkedMapOf("feed" to 15,"pat" to 10,"play" to 25,"read" to 20,"scan" to 30)
fun Pet.earn(key:String) = if(key in done || key !in quests) this else copy(xp=xp+quests.getValue(key),done=done+key)


// The replay sheet explicitly reports how many priced holdings have a complete series.
// Never fill a missing token with a flat line.
fun Forecast.timeline(): List<Double> {
    if(replayCoins.isEmpty())return emptyList()
    return List(25) { i -> replayCoins.sumOf { it.spark[i] * it.units } }
}
