package com.solagotchi

import android.app.*
import android.content.*
import android.hardware.*
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import androidx.compose.runtime.*
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.*
import kotlin.math.*

class Garden(val host:MainActivity):SensorEventListener {
    internal var island by mutableStateOf(IslandLog.read(host.prefs))
    internal var walkGame:IslandWalk?=null
    internal var outerGame:IslandWalk?=null
    internal var atSea by mutableStateOf(host.prefs.getBoolean("sea.active",false))
    internal var travelFrom = -1
    internal var tideIndex = 0
    internal fun sailTo(i:Int) {
        if(!island.unlocked(i))return
        panel="";tideIndex=i;page=TidePage
    }
    internal var islandRoute by mutableStateOf("")
    fun visitIsland(route:String="map") {
        panel=""
        islandRoute=route
        page=1
    }
    val prefs=host.prefs
    val scope=host.lifecycleScope

    val ru = host.russian
    fun l(en:String,rus:String)=if(ru) rus else en
    var page by mutableIntStateOf(0)
    internal var paymentAsset=Currency.SOL
    var scanned by mutableStateOf<String?>(null)
    var panel by mutableStateOf("")
    var p by mutableStateOf(host.pet())
    internal var lastHomeAge = Growth.at(prefs.getInt("lastShownGrowthXp",p.xp))
        set(value) {
            if (field!=value || !prefs.contains("lastShownGrowthXp"))
                prefs.edit().putInt("lastShownGrowthXp",value.xp).apply()
            field=value
        }
    var now by mutableLongStateOf(System.currentTimeMillis())
    private var home by mutableStateOf(Forecast())
    private var quote by mutableStateOf<Forecast?>(null)
    var marketMint by mutableStateOf<String?>(null)
        private set
    private var browseJob: Job? = null
    private var reading by mutableStateOf(false)
    private var quoteError by mutableStateOf(false)
    private val browsing get() = page == 1 && marketMint != null
    val report get() = if (browsing) quote ?: Forecast() else home
    internal val walletReport get() = home
    val owner get() = home.wallet?.takeUnless { home.demo }
    fun overview() {
        browseJob?.cancel()
        marketMint = null
        quote = null
        reading = false
        quoteError = false
    }
    fun browse(mint: String, force: Boolean = false) {
        if (marketMint != mint) quote = null
        marketMint = mint
        page = 1
        browseJob?.cancel()
        browseJob = scope.launch {
            reading = true
            quoteError = false
            try { quote = host.tokenQuote(mint, force) }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { quoteError = true }
            finally { if (isActive) reading = false }
        }
    }
    private var loadingHome by mutableStateOf(false)
    private var homeError by mutableStateOf(false)
    internal val walletLoading get() = loadingHome
    internal val walletError get() = homeError
    val busy get() = if (browsing) reading else loadingHome
    val error get() = if (browsing) quoteError else homeError
    var move by mutableStateOf(Move.IDLE)
    var event by mutableIntStateOf(0)
    var bubble by mutableStateOf<String?>(null)
    var tilt by mutableFloatStateOf(0f)
    var haptics by mutableStateOf(prefs.getBoolean("haptics",true))
    internal var priceRule by mutableStateOf(WatchRule.parse(prefs.getString(WATCH_RULE,null)))
    internal var signalStamp by mutableStateOf(0L)
    internal var signal by mutableIntStateOf(0)
    var alerts by mutableStateOf(prefs.getBoolean("alerts",false))
    var hidden by mutableStateOf(prefs.getBoolean("private",false))
    internal val scout = ScoutSession(scope, { mint ->
        withContext(Dispatchers.IO) { host.scanToken(mint) }
    }, { complete("scan"); buzz() })
    val input by scout::input
    var seen by scout::seen
    var share by mutableStateOf<Coin?>(null)
    fun editMint(s: String) {
        scout.edit(s)
    }
    var finding by mutableStateOf(false)
    var note by mutableStateOf("")
    private var load:Job?=null
    private var say:Job?=null
    private var lastShake=0L
    val sensors=host.getSystemService(SensorManager::class.java)
    val accel=sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    fun tick(){
        now=System.currentTimeMillis()
        p=host.pet()

    }
    fun buzz(){
        if(haptics) host.window.decorView.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
    }
    private var lastTick = 0L
    fun tickFeedback() {
        val t = SystemClock.uptimeMillis()
        if (!haptics || t-lastTick < 55L) return
        lastTick = t
        host.window.decorView.performHapticFeedback(
            if (android.os.Build.VERSION.SDK_INT >= 34) HapticFeedbackConstants.SEGMENT_TICK
            else HapticFeedbackConstants.CLOCK_TICK
        )
    }
    fun save(next:Pet){
        p=next
        host.save(next)
        refreshWidget(host)
    }
    fun eventText(text:String){
        say?.cancel()
        bubble=text
        say=scope.launch { delay(2100);bubble=null }
    }
    private var lastGesture=0L
    internal var take=0
        private set
    private var pats=0
    private var tickles=0
    private var lastZone=PipContact.BODY
    internal fun react(m:Move,key:String="",zone:PipContact=PipContact.BODY){
        val stamp=SystemClock.uptimeMillis()
        // Do not tear down an acting pose on contact bounce or a double tap.
        if(m==move && zone==lastZone && stamp-lastGesture<320L && event>0)return
        lastZone=zone
        take=when {
            zone==PipContact.NOSE -> 3
            zone==PipContact.BADGE -> 4
            m==Move.TAIL -> tickles++ % 2
            m==Move.HEART -> pats++ % 3
            else -> 0
        }
        lastGesture=stamp
        buzz()
        move=m;event++
        now=System.currentTimeMillis()
        val before=host.pet()
        val after=(if(m==Move.EAT) before.copy(fed=now) else before).earn(key)
        if(before!=after)save(after)
        val msg=when(m){
            Move.TAIL->if(take==0) l("Tickles!", "Щекотно!") else l("Gotcha!", "Попался!")
            Move.EAT->l("Yum!","Вкусно!")
            Move.WIN->l("Star catcher!","Ловец звёзд!")
            Move.SPIN->l("Wheee!","Уиии!")
            Move.SLEEP->"Zzz…"
            Move.SCRATCH->l("Watching you!","Слежу за пальцем!")
            else->when (take) {
                3->l("Ah… achoo!", "Ап… апчхи!")
                4->l("Shielded and stylish!", "Мой значок SOL!")
                0->l("High five!","Пять!")
                1->l("You found my spot!","Вот тут, за щекой!")
                else->l("One more?","Ещё разок?")
            }
        }
        val age=Growth.at(after.xp)
        val response=if(age!=Growth.at(before.xp))l("I grew!","Я вырос!") else msg
        eventText(response+if(after.xp>before.xp)"  +${after.xp-before.xp} XP" else "")
    }
    fun complete(key:String){
        val current=host.pet()
        if(key !in current.done){save(current.earn(key));buzz()}
    }
    fun openDetail() = visitIsland()
    fun changeSource(owner:String?,mint:String=SOL){
        overview()
        require(owner != Basket)
        if(prefs.getString("watch",null)==owner && prefs.getString("focus",SOL)==mint){refresh(true);return}
        host.clearSignals(true)
        priceRule=null
        prefs.edit().putString("watch",owner).putString("focus",mint).remove(HISTORY).remove(BALANCES).remove("forecast").remove("dropSent").remove("held").remove("skr").remove("seeker").remove("seekerChecked").remove("seekerTime").remove("comparison").apply()

        homeError = false
        refreshWidget(host)
        refresh(true)
    }
    // Kept for the inactive legacy views. The game has no market data source.
    fun refresh(force:Boolean=false) = tick()
    fun refreshWallet(force:Boolean=true) = tick()
    fun scan(text: String) {
        scout.scan(text)
    }
    override fun onAccuracyChanged(sensor:Sensor?,accuracy:Int){}
    override fun onSensorChanged(e:SensorEvent) {
        if(e.sensor.type!=Sensor.TYPE_ACCELEROMETER)return
        val (x,y,z)=e.values
        val side=when(host.window.decorView.display?.rotation){1->y;2->-x;3->-y;else->x}
        val target=(-side/4).coerceIn(-1f,1f)
        if(abs(target-tilt)>.028f)tilt=tilt*.77f+target*.23f
        val ts=SystemClock.elapsedRealtime()
        if(page==0 && panel.isEmpty() && ts-lastShake>2200 && x*x+y*y+z*z>340){
            lastShake=ts;react(Move.SPIN,"pat")
        }
    }
    internal val game by lazy { androidx.lifecycle.ViewModelProvider(host)[StarSession::class.java] }
    internal val active get() = game.state == RoundState.Playing
    internal val player get() = game.frame.player

    private fun starWind() = StarWind.read(report, System.currentTimeMillis(), hidden)

    internal val rush by lazy { androidx.lifecycle.ViewModelProvider(host)[RushSession::class.java] }
    var arcadeOrigin by mutableIntStateOf(0)
    fun openArcade() {
        arcadeOrigin=if(page==3)3 else 0
        page=ArcadePage
    }
    fun enterRush() {
        rush.enter(prefs.getInt(RushBest,0))
        page=RushPage
    }
    fun leaveRush() {
        rush.leave()
        page=ArcadePage
    }
    fun advanceRush(dt:Double) {
        val before=rush.lives
        val coins=rush.coins
        val shield=rush.shield
        if(rush.step(dt)) {
            val pet=host.pet()
            val next=rush.result(pet)
            if(next!=pet) save(next)
            if(rush.record) prefs.edit().putInt(RushBest,rush.best).apply()
            buzz()
        } else if(rush.lives<before || rush.shield!=shield) buzz()
        else if(coins!=rush.coins) tickFeedback()
    }
    fun enterGame() {
        game.enter(page, starWind())
        page = 4
    }

    fun leaveGame() { page = game.leave() }

    fun start() {
        if (active) return
        game.start(starWind())
        buzz()
    }

    fun advance(dt: Double) {
        if (!active) return
        val gained = game.step(dt, tilt)
        if (gained > 0) {
            if (gained >= 3 || game.run.lastCatch?.pulled == true) buzz() else tickFeedback()
        }
        if (game.state == RoundState.Result) {
            val before = host.pet()
            val next = game.result(before)
            if (next != before) save(next)
            if (game.earned > 0) buzz()
        }
    }
}

// Only repeat read-only cold loads. Never apply the retry policy to wallet actions.
internal suspend fun <T> retryColdQuotes(cold:Boolean,wait:suspend (Long)->Unit={delay(it)},load:suspend ()->T):T {
    var attempt=0
    while(true) {
        try {return load()}
        catch(c:CancellationException){throw c}
        catch(e:Exception){
            if(!cold || attempt>=2 || e is MarketResponse && e.status<500 ||
                e !is java.io.IOException && e !is org.json.JSONException)throw e
            wait(if(attempt++==0) 1100L else 2800L)
        }
    }
}
