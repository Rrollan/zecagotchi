package com.solagotchi

import androidx.compose.runtime.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import kotlin.math.*

internal const val MatX = .5f
internal const val MatY = .58f
internal const val Sole = .889f
internal const val SupperSeconds = 1.9f
internal const val TongueStrike = .35f
internal const val SnackArrival = SupperSeconds * TongueStrike

/** The same point in the source artwork and the window. Never stretch the floor plan. */
internal data class TerraceCrop(val left: Float, val top: Float, val width: Float, val height: Float) {
    companion object {
        fun cover(view: Size, image: Size): TerraceCrop {
            val scale = max(view.width / image.width, view.height / image.height)
            val w = image.width * scale
            val h = image.height * scale
            return TerraceCrop((view.width - w) * MatX, (view.height - h) * MatY, w, h)
        }
    }
}

/** Exact damped spring at a fixed target. Critical damping remains the default for layouts. */
internal class TerraceSpring(initial: Float = 0f) {
    var value = initial
        private set
    var speed = 0f
        private set

    fun snap(next: Float) {
        value = next
        speed = 0f
    }

    // Carry momentum across a gesture boundary without feeding the full drag velocity
    // into a much softer return spring.
    fun handOff(ratio: Float) {
        speed *= ratio
    }

    fun update(target: Float, frequency: Float, seconds: Float, damping: Float = 1f) {
        if (!seconds.isFinite() || seconds <= 0f || !target.isFinite() ||
            !frequency.isFinite() || frequency <= 0f || damping !in .01f..1f) return
        val offset = value - target
        if (abs(offset) < .0002f && abs(speed) < .0005f) return snap(target)
        val rate = frequency * damping
        val decay = exp(-rate * seconds)
        val cosine: Float
        val sine: Float
        if (damping == 1f) {
            cosine = 1f
            sine = seconds
        } else {
            val angular = frequency * sqrt(1f - damping * damping)
            cosine = cos(angular * seconds)
            sine = sin(angular * seconds) / angular
        }
        value = target + (offset * cosine + (speed + rate * offset) * sine) * decay
        speed = (speed * cosine - (frequency * frequency * offset + rate * speed) * sine) * decay
    }
}

internal fun actionDuration(move: Move): Float = when (move) {
    Move.EAT -> SupperSeconds
    Move.SPIN -> 1.12f
    Move.SLEEP -> 4f
    Move.WIN -> 1.46f
    else -> 1.25f
}

internal fun sceneLift(move: Move, progress: Float): Float {
    val u = progress.coerceIn(0f, 1f)
    // Short take-off, acceleration due to gravity, then foot contact before the clip ends.
    val arc = ((u - .065f) / .75f).coerceIn(0f, 1f)
    val height = when (move) {
        Move.SPIN -> .122f
        Move.WIN -> .107f
        Move.HEART -> .061f
        Move.SCRATCH -> .025f
        else -> 0f
    }
    return 4f * arc * (1f - arc) * height
}

internal fun landing(move: Move, progress: Float): Float {
    val strength = when (move) {
        Move.SPIN, Move.WIN -> 1f
        Move.HEART -> .56f
        Move.SCRATCH -> .18f
        else -> 0f
    }
    return strength * GeckoPose.pulse(progress, .815f, .844f, .859f, .996f)
}

// The new head, legs and hat cages bound the skinned silhouette in the orthographic camera.
internal fun bodyScale(age:Float)=.85f+.14f*age.coerceIn(0f,1f)-.029f*PipAge.adult(age)
internal fun headroom(shape: Float, hat: Int) =
    .742f + .144f * shape.coerceIn(0f, 1f) + when (hat) {
        1 -> .009f
        2 -> .006f
        3 -> .011f
        4 -> .008f
        else -> 0f
    }

/** The jump arcs slightly away from the camera. Preserve the parabola even under a tall header. */
internal const val JumpDepth = .66f
internal fun availableJump(room: Float, span: Float, head: Float): Float {
    val margin = room / span - head - .009f
    return (margin / .122f + head * JumpDepth).coerceIn(0f, 1f)
}

/** Fit the visible mesh, not the transparent square returned by Stage. The feet stay on Sole. */
internal fun terraceSpan(width: Float, room: Float, shape: Float, hat: Int): Float {
    val growth = shape.coerceIn(0f, 1f)
    // An adult still grows on screen. Reserve width for a side view of the striped tail.
    val heightFit = room * (.906f + growth * .069f) / headroom(growth, hat)
    val widthFit = width / (.706f + growth * .178f)
    return min(widthFit, heightFit).coerceAtLeast(1f)
}

/** A pointer owns gaze until release. Sensor drift cannot move the rug out from under the feet. */
@Stable
internal class SceneMotion(shape: Float = 0f, initialMood: Mood = Mood.BREEZE) {
    private val gazeSpring = TerraceSpring()
    private val yawSpring = TerraceSpring()
    private val swaySpring = TerraceSpring()
    private val bank = TerraceSpring()
    private var lastPlayer = Float.NaN
    private val ageSpring = TerraceSpring(shape)
    private val interest = TerraceSpring()
    private var focusUntil = 0f
    private var interestTarget = 0f
    var chartDirection = 0f
        private set
    private var stationaryTurn: Float? = null
    var time by mutableFloatStateOf(.68f)
        private set
    var pointer by mutableStateOf(false)
        private set
    private var aimedAt = 0f
    private var turnTarget = 0f
    private var startYaw = 0f
    private var lastEvent = -1
    var variant = 2
        private set
    private var elapsed by mutableFloatStateOf(0f)
    private var changeTime = 0f
    var action by mutableStateOf(Move.IDLE)
        private set
    var mood = initialMood
        private set
    var previousMood = initialMood
        private set
    val blend get() = GeckoPose.ease(0f, .38f, time - changeTime)
    // A static preview can change expression, outfit or turn without advancing time.
    var stillRevision by mutableIntStateOf(0)
        private set
    val look get() = gazeSpring.value.coerceIn(-1f, 1f)
    var lean by mutableFloatStateOf(0f)
        private set
    val yaw get() = yawSpring.value
    val sway get() = swaySpring.value
    private var naturalShape by mutableFloatStateOf(shape)
    var bloom by mutableFloatStateOf(-1f)
        private set
    private var startShape=shape
    private var endShape=shape
    val growth get() = if (bloom < 0f) naturalShape else GrowthBeat.shape(startShape,endShape,bloom)
    fun showGrowth(previous:Growth, destination:Growth, progress:Float) {
        startShape=previous.shape
        endShape=destination.shape
        bloom=progress
    }
    fun endGrowth() {
        if(bloom<0f) return
        ageSpring.snap(endShape)
        naturalShape=endShape
        bloom=-1f
    }
    val phase get() = if (action == Move.IDLE) 0f else (elapsed / actionDuration(action)).coerceIn(0f, 1f)
    val lift get() = sceneLift(action, phase)
    val impact get() = landing(action, phase)
    // Keep the shadow on the floor during lift. The sneeze and badge tap stay planted.
    val hop get() = if (bloom>=0f) GrowthBeat.hop(bloom) else when (action) {
        Move.SPIN, Move.WIN -> lift * .81f
        Move.HEART -> when(variant) { 0,2 -> lift*.52f; else -> 0f }
        else -> 0f
    }
    val shadowScale get() = if (action == Move.SCRATCH) 1f else 1f - 2.75f * hop + .115f * impact
    val eating get() = action == Move.EAT
    val feedingTime get() = if (eating) elapsed else -1f
    val inspecting get() = time < focusUntil || interest.value > .0002f
    val rise get() = if (action == Move.IDLE) interest.value else 0f
    val lively get() = pointer || abs(yaw - turnTarget) > .45f || action != Move.IDLE || blend < 1f || inspecting
    var manualRevision by mutableIntStateOf(0)
        private set

    var backdropOffset by mutableFloatStateOf(0f)
        private set

    // Look up at the selected quote without taking ownership of the touch or rotating the body.
    private var chartX = 0f
    fun inspect(delta: Double?, x: Float = 0f) {
        chartX = x.coerceIn(-1f, 1f)
        val amount = delta?.takeIf { it.isFinite() }?.toFloat()?.coerceIn(-1f, 1f) ?: 0f
        chartDirection = amount
        interestTarget = .016f + .008f * amount
        focusUntil = time + if (x != 0f) .42f else .17f
    }

    fun turnOnce(angle: Float, keep: Boolean = false) {
        release(keep)
        yawSpring.snap(angle.coerceIn(-180f, 180f))
        stationaryTurn = yaw
        turnTarget = if (keep) yaw else 0f
        manualRevision++
    }

    fun touch(x: Float) {
        pointer = true
        stationaryTurn = null
        startYaw = yaw
        turnTarget = yaw
        aimedAt = x.coerceIn(-1f, 1f)
        manualRevision++
    }

    fun drag(x: Float, delta: Float, keep: Boolean = false) {
        if (!pointer) return
        aimedAt = x.coerceIn(-1f, 1f)
        val angle = startYaw + delta * 365f
        turnTarget = if (keep) angle else angle.coerceIn(-182f, 182f)
        manualRevision++
    }

    fun release(keep: Boolean = false) {
        if (!pointer) return
        pointer = false
        aimedAt = 0f
        if (keep) yawSpring.snap(turnTarget) else {
            yawSpring.handOff(13f / 40f)
            turnTarget = 0f
        }
        gazeSpring.handOff(16f / 52f)
        manualRevision++
    }

    var contact=PipContact.BODY
    fun observe(event: Int, move: Move, weather: Mood, take:Int=-1) {
        if (lastEvent != event) {
            if (lastEvent >= 0) {
                elapsed = 0f
                if (move == Move.HEART || move == Move.TAIL)
                    variant = if(take>=0) take else (variant+1)%3
                action = move
            }
            lastEvent = event
        }
        if (mood != weather) {
            previousMood = mood
            mood = weather
            changeTime = time
        }
    }

    // A direction cue follows actual travel, including manual steering. Holding the
    // phone against a boundary, pausing, or starting a new round always settles flat.
    private fun steer(player: Float, dt: Float) {
        if (!player.isFinite()) {
            if (lastPlayer.isFinite()) resetSteering()
            return
        }
        val speed = if (lastPlayer.isFinite()) (player - lastPlayer) / dt else 0f
        lastPlayer = player
        bank.update((speed * 1.24f).coerceIn(-1f, 1f), 25f, dt, .82f)
        lean = bank.value.coerceIn(-1f, 1f) * 6.5f
    }

    private fun resetSteering() {
        lastPlayer = Float.NaN
        bank.snap(0f)
        lean = 0f
    }

    fun step(dt: Float, tilt: Float, mature: Float, player: Float = Float.NaN) {
        if (dt <= 0f || !dt.isFinite()) return
        time += dt
        stationaryTurn = null
        interest.update(if (time < focusUntil && !pointer) interestTarget else 0f, 24f, dt)
        if (action != Move.IDLE) {
            elapsed += dt
            if (elapsed >= actionDuration(action)) action = Move.IDLE
        }
        steer(player, dt)
        val sensor = if (tilt.isFinite()) tilt.coerceIn(-1f, 1f) else 0f
        val gaze = when {
            pointer -> aimedAt
            eating -> -.17f * GeckoPose.pulse(phase, .025f, .14f, .2f, .345f)
            player.isFinite() -> lean * .11f
            time < focusUntil -> chartX
            else -> sensor * .76f
        }
        gazeSpring.update(gaze, if (pointer) 52f else 16f, dt, if (pointer) .80f else .78f)
        when {
            pointer -> yawSpring.update(turnTarget, 40f, dt, .78f)
            player.isFinite() -> yawSpring.update(lean * 2.4f, 34f, dt, .86f)
            eating -> yawSpring.update(turnTarget, 21f, dt)
            else -> yawSpring.update(turnTarget, 13f, dt, .76f)
        }
        swaySpring.update(if (pointer || eating) 0f else sensor, 8.5f, dt)
        if (abs(backdropOffset + sway) > .001f || sway == 0f) backdropOffset = -sway
        ageSpring.update(mature, 7f, dt)
        naturalShape = ageSpring.value
    }

    fun still(mature: Float, reacting: Boolean) {
        resetSteering()
        ageSpring.snap(mature)
        naturalShape = mature
        gazeSpring.snap(if (pointer) aimedAt else 0f)
        yawSpring.snap(stationaryTurn ?: turnTarget)
        interest.snap(0f)
        focusUntil = 0f
        swaySpring.snap(0f)
        backdropOffset = 0f
        if (!reacting) action = Move.IDLE
        elapsed = when (action) {
            Move.EAT -> SnackArrival
            Move.SPIN -> 0f
            else -> actionDuration(action) * .3f
        }
        previousMood = mood
        time = .68f
        changeTime = time - 1f
        stillRevision++
    }

    fun interrupt(keep: Boolean) {
        release(keep)
        resetSteering()
        if (!keep) {
            yawSpring.snap(0f)
            turnTarget = 0f
        }
        stationaryTurn = null
        focusUntil = 0f
        interest.snap(0f)
        gazeSpring.snap(0f)
        swaySpring.snap(0f)
        backdropOffset = 0f
        action = Move.IDLE
    }
}

internal enum class PipContact { BODY, BADGE, NOSE, TAIL }

// Keep the pin and nose touch areas in model units, even when the hero shrinks on short screens.
internal fun pipContact(x:Float,y:Float,width:Float,height:Float,age:Float,yaw:Float,
                        hat:Int=0,lagoon:Boolean=false):PipContact {
    if(abs(yaw)>35f || height<=0f || width<=0f) return PipContact.BODY
    val drawWidth=width / if(lagoon) .94f else .89f
    val side=terraceSpan(drawWidth,height,age,hat)*studioScale(age,hat)*(if(lagoon) 1.057f else 1f)
    val dx=(x-width*.5f)/side
    val up=(height-y)/side
    val badge=(PipAge.hip(age)+PipAge.spine(age)*(1.19f+PipAge.pinOffset(age))-.063f)/6.12f
    val nose=(PipAge.hip(age)+2.4f*PipAge.spine(age)+PipAge.chinOffset(age))/6.12f
    return when {
        x>width*.63f && y>height*.50f -> PipContact.TAIL
        abs(dx+.01f)<.092f && abs(up-badge)<.078f -> PipContact.BADGE
        abs(dx-.036f)<.126f && abs(up-nose)<.094f -> PipContact.NOSE
        else -> PipContact.BODY
    }
}

internal fun lookAt(x: Float, width: Float) =
    if (width > 0f) (2f * x / width - 1f).coerceIn(-1f, 1f) else 0f

internal fun horizontalMotion(delta: Offset, slop: Float) =
    abs(delta.x) >= slop && abs(delta.x) > abs(delta.y)
