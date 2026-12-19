package com.solagotchi

import androidx.compose.runtime.*
import androidx.lifecycle.ViewModel
import kotlin.random.Random

internal enum class RoundState { Ready, Playing, Paused, Result }

/** Keeps a rotation in the same round. No Activity, sensor, wallet or price history is retained. */
internal class StarSession : ViewModel() {
    var from = 0
        private set
    var open = false
        private set
    var state by mutableStateOf(RoundState.Ready)
        private set
    var run by mutableStateOf(StarRound(null, 0))
        private set
    var score by mutableIntStateOf(0)
        private set
    var seconds by mutableIntStateOf(StarSeconds)
        private set
    var charge by mutableIntStateOf(0)
        private set
    var combo by mutableIntStateOf(0)
        private set
    var earned by mutableIntStateOf(0)
        private set
    var record by mutableStateOf(false)
        private set
    private var width = 0
    private var height = 0
    private var revision by mutableIntStateOf(0)
    val frame: StarRound get() {
        revision // Read by draw layers, not by the page composition.
        return run
    }

    fun enter(origin: Int, wind: StarWind?) {
        from = if (origin == 3 || origin==ArcadePage) origin else 0
        open = true
        prepare(wind)
        state = RoundState.Ready
    }

    fun leave(): Int {
        open = false
        state = RoundState.Ready
        run.release()
        run = StarRound(null, 0)
        return from
    }

    private fun prepare(wind: StarWind?) {
        run = StarRound(wind, Random.nextInt()).also { it.resize(width, height) }
        seconds = StarSeconds
        score = 0
        charge = 0
        combo = 0
        record = false
        earned = 0
    }

    fun start(wind: StarWind?) {
        if (!open || state == RoundState.Playing) return
        prepare(wind)
        state = RoundState.Playing
    }

    fun pause() {
        if (state != RoundState.Playing) return
        run.release()
        state = RoundState.Paused
    }

    fun resume() {
        if (!open || state != RoundState.Paused) return
        run.steer(run.player, false)
        state = RoundState.Playing
    }

    fun resize(w: Int, h: Int) {
        width = w
        height = h
        run.resize(w, h)
    }

    fun steer(x: Float, hold: Boolean) {
        if (state != RoundState.Playing) return
        run.steer(x, hold)
        revision++
    }

    fun step(delta: Double, tilt: Float): Int {
        if (state != RoundState.Playing) return 0
        val points = run.advance(delta, tilt)
        charge = run.chain.charge
        combo = run.streak
        score = run.score
        seconds = run.seconds
        revision++
        if (run.done) state = RoundState.Result
        return points
    }

    fun result(before: Pet): Pet {
        if (state != RoundState.Result) return before
        val rewarded = if (score >= StarGoal) before.earn("play") else before
        record = score > before.high
        earned = rewarded.xp - before.xp
        return if (record) rewarded.copy(high = score) else rewarded
    }
}
