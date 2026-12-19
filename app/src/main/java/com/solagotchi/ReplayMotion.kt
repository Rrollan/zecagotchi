package com.solagotchi

import androidx.compose.runtime.*
import kotlin.math.roundToInt

private const val HourlySamples = 24
internal const val MillisPerSample = 360

internal fun List<Double>.canReplay() = size == HourlySamples + 1 && all { it.isFinite() && it > 0 }

internal fun replayMood(delta: Double) = when {
    delta >= 1 -> Mood.SUN
    delta <= -1 -> Mood.RAIN
    else -> Mood.BREEZE
}

/** Fractional positions drive drawing only. Quotes and weather always use a recorded sample. */
@Stable
internal class ReplayMotion(
    series: List<Double>, start: Int = 0, autoPlay: Boolean = false,
    private val onMoodChange: () -> Unit = {}
) {
    init { require(series.canReplay()) }

    // Freeze one complete set of observations. Each frame only needs a cursor, each quote a lookup.
    private val quotes = series.toDoubleArray()
    private val changes = DoubleArray(quotes.size) { changeSince(quotes[0], quotes[it]) ?: 0.0 }
    private val weather = Array(quotes.size) { replayMood(changes[it]) }
    val last = quotes.lastIndex
    var cursor by mutableFloatStateOf(start.coerceIn(0, last).toFloat())
        private set
    var playing by mutableStateOf(autoPlay && start < last)
        private set
    val index by derivedStateOf { cursor.roundToInt() }
    // Once stopped, the marker must point at the observation whose price is displayed.
    // Keep the fractional timestamp for a smooth continuation on Play.
    val marker get() = if (playing) cursor else index.toFloat()
    val value get() = quotes[index]
    val delta get() = changes[index]
    val mood get() = weather[index]

    fun pause() { playing = false }

    fun play() {
        if (index == last) seek(0)
        playing = true
    }

    fun seek(target: Int) {
        pause()
        position(target.coerceIn(0, last).toFloat())
    }

    fun advanceFrame(elapsedNanos: Long, durationScale: Float) {
        if (!playing) return
        if (durationScale <= 0f || !durationScale.isFinite()) return pause()
        if (elapsedNanos > 0L) advance(cursor + elapsedNanos / (1_000_000f * MillisPerSample * durationScale))
    }

    fun advance(next: Float) {
        if (!playing || !next.isFinite() || next < cursor) return
        position(next.coerceAtMost(last.toFloat()))
        if (cursor == last.toFloat()) pause()
    }

    private fun position(point: Float) {
        val before = index
        val after = point.roundToInt()
        cursor = point
        if (weather[before] != weather[after]) onMoodChange()
    }
}
