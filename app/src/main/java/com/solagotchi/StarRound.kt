package com.solagotchi

import kotlin.math.abs
import kotlin.math.min
import kotlin.math.tanh
import kotlin.random.Random

internal const val StarSeconds = 20
internal const val StarGoal = 3
internal const val StarMin = .12f
internal const val StarMax = .88f
internal const val StarHours = 24
internal const val MagnetGoal = 3
internal const val CatchWidth = .135f
internal const val MagnetWidth = .249f

/** A charged magnet saves one near miss. It never doubles XP or changes the value of a drop. */
internal class CatchChain {
    var charge = 0
        private set
    val armed get() = charge == MagnetGoal
    var saves = 0
        private set
    var streak = 0
        private set
    var best = 0
        private set

    fun land(distance: Float): Boolean {
        when {
            distance <= CatchWidth -> charge = min(MagnetGoal, charge + 1)
            armed && distance <= MagnetWidth -> {
                saves++
                charge = 0
            }
            else -> {
                if (!armed) charge = 0
                streak = 0
                return false
            }
        }
        best = maxOf(best, ++streak)
        return true
    }
}


/**
 * Freeze a single complete observation window for the round. Keep only relative
 * heights and directions in memory. An unavailable series has no price trace.
 */
internal class StarWind private constructor(
    val heights: FloatArray, private val drift: FloatArray, private val gems: IntArray,
    val ticker: String?
) {
    fun direction(hour: Int) = drift[hour]
    fun bonus(hour: Int) = gems[hour / 6] == hour

    companion object {
        fun read(report: Forecast, now: Long, hidden: Boolean): StarWind? {
            if (hidden || report.fromCache || report.time <= 0 || now - report.time !in 0..3_600_000L) return null
            // A known quote may also carry a pool reserve. Only the complete
            // hourly series is used here, and never a subset of the wallet.
            if (report.totalHeld > report.coins.size || report.coins.isEmpty() || report.coins.any {
                    it.mint !in coinBook || !it.spark.canReplay() || !it.price.isFinite() || it.price <= 0 ||
                        !it.units.isFinite() || it.units <= 0
                }) return null
            val samples = report.timeline()
            if (!samples.canReplay()) return null
            val low = samples.min()
            val spread = samples.max() - low
            val heights = FloatArray(samples.size) {
                if (spread == 0.0) .5f else ((samples[it] - low) / spread).toFloat()
            }
            val drift = FloatArray(StarHours)
            val gems = IntArray(4)
            var largest = -1.0
            for (hour in 0 until StarHours) {
                val move = changeSince(samples[hour], samples[hour + 1]) ?: return null
                if (hour % 6 == 0) largest = -1.0
                if (abs(move) > largest) {
                    largest = abs(move)
                    gems[hour / 6] = hour
                }
                // A large move cannot throw a target beyond the reachable lanes.
                drift[hour] = tanh(move * .85).toFloat() * .165f
            }
            // The UI may name a public coin, never an address or a wallet holding.
            val ticker = if (report.wallet == null) report.coins.singleOrNull()?.let {
                coinBook.getValue(it.mint).second
            } else null
            return StarWind(heights, drift, gems, ticker)
        }
    }
}

internal class Drop(
    val hour: Int, val start: Float, val end: Float, val bonus: Boolean
) {
    val launch = hour * .782f
    val duration = 2.53f - .033f * hour
    var x = start
        private set
    var y = -.052f
        private set
    var caughtAt = -1f
        private set
    val points get() = if (bonus) 3 else 1

    fun sample(clock: Float) {
        val t = ((clock - launch) / duration).coerceIn(0f, 1f)
        x = start + (end - start) * (t * (2f - t))
        y = -.052f + 1.12f * t * (.67f + .33f * t)
    }

    var pulled = false
        private set
    var missed = false
        private set

    fun miss() { missed = true }
    fun catch(clock: Float, magnet: Boolean) {
        caughtAt = clock
        pulled = magnet
    }
}

/** Fixed pool, with a short list of references in flight. Nothing is copied on a frame. */
internal class StarRound(val wind: StarWind?, seed: Int) {
    val targets: Array<Drop>
    val flying = ArrayList<Drop>(5)
    var elapsed = 0f
        private set
    var score = 0
        private set
    val chain = CatchChain()
    val streak get() = chain.streak
    val best get() = chain.best
    var lastCatch: Drop? = null
        private set
    var player = .5f
        private set
    var contact = .78f
        private set
    var crown = .70f
        private set
    private var clock = 0.0
    private var next = 0
    val launchedHour get() = (next - 1).coerceAtLeast(0)
    private var held = false
    private var resumeTilt = 0f
    val done get() = elapsed >= StarSeconds
    val seconds get() = StarSeconds - elapsed.toInt()

    init {
        val random = Random(seed)
        val bonuses = IntArray(4) { it * 6 + random.nextInt(6) }
        var previous = .5f
        targets = Array(StarHours) { hour ->
            val dx = wind?.direction(hour) ?: 0f
            val left = maxOf(StarMin, StarMin - dx, previous - .45f - dx)
            val right = minOf(StarMax, StarMax - dx, previous + .45f - dx)
            val start = if (hour == 0) .5f - dx else left + (right - left) * random.nextFloat()
            previous = (start + dx).coerceIn(StarMin, StarMax)
            Drop(hour, start, previous, wind?.bonus(hour) ?: (bonuses[hour / 6] == hour))
        }
    }

    fun resize(width: Int, height: Int) {
        if (width <= 0 || height <= 0) return
        val ratio = width.toFloat() / height
        contact = .91f - .48f * min(.43f * ratio, .42f)
        // First contact at the crown. Keep the original grace zone down to the scarf.
        crown = .91f - .81f * min(.46f * ratio, .45f)
    }

    fun steer(fraction: Float, pressed: Boolean) {
        if (done || !fraction.isFinite()) return
        held = pressed
        player = fraction.coerceIn(StarMin, StarMax)
        resumeTilt = elapsed + .36f
    }

    fun release() {
        if (held) steer(player, false)
    }

    /** Integrate long frames in short steps so a star cannot pass through Pip. */
    fun advance(seconds: Double, tilt: Float): Int {
        if (done || seconds <= 0 || !seconds.isFinite()) return 0
        val finish = min(StarSeconds.toDouble(), clock + seconds)
        val old = score
        val lean = if (tilt.isFinite() && abs(tilt) > .095f) tilt.coerceIn(-1f, 1f) else 0f
        while (clock < finish) {
            val step = min(1.0 / 50.0, finish - clock)
            clock = min(finish, clock + step)
            elapsed = clock.toFloat()
            if (!held && elapsed >= resumeTilt) {
                player = (player + lean * step.toFloat() * .9f).coerceIn(StarMin, StarMax)
            }
            while (next < targets.size && elapsed >= targets[next].launch) flying.add(targets[next++])
            var i = 0
            while (i < flying.size) {
                val item = flying[i]
                item.sample(elapsed)
                val dx = abs(item.x - player)
                // Resolve a miss before the following target arrives, even on tall displays.
                // A released near miss has until the scarf to come back under direct control.
                if (!item.missed && item.y >= crown && (dx <= CatchWidth || item.y >= contact + .068f)) {
                    if (chain.land(dx)) {
                        score += item.points
                        item.catch(elapsed, dx > CatchWidth)
                        lastCatch = item
                        flying.removeAt(i)
                        continue
                    }
                    item.miss()
                }
                if (item.y > 1.055f) flying.removeAt(i) else i++
            }
        }
        return score - old
    }
}
