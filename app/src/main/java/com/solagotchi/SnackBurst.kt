package com.solagotchi

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import kotlin.math.*

internal enum class TerraceItem(val en: String, val ru: String, val seconds: Float) {
    FEED("Feed", "Кормить", SnackArrival),
    PLAY("Play", "Играть", .255f),
    DROPS("Drops", "Подарки", .296f);

    fun title(russian: Boolean) = if (russian) ru else en
}

/** Press is reversible. Only a completed click can arm a route or dispatch the feed event. */
@Stable
internal class TerraceActions {
    var pending by mutableStateOf<TerraceItem?>(null)
        private set
    private var since = 0f
    private var fedAt = -10f
    private var returning by mutableStateOf<TerraceItem?>(null)
    private var returnAt = 0f
    private var returnPeak = 0f
    val animated get() = pending != null || returning != null
    var origin = Offset.Zero
    var launch = Offset.Zero
        private set
    private var interruptedAt = Float.POSITIVE_INFINITY

    fun snackAlpha(time: Float): Float = if (time < interruptedAt) 1f
        else 1f - GeckoPose.ease(0f, .095f, time - interruptedAt)

    fun activate(item: TerraceItem, time: Float, motion: Boolean, dispatch: (TerraceItem) -> Unit) {
        if (pending == item) return
        pending = null
        if (returning == item) returning = null
        if (!motion) {
            dispatch(item)
            return
        }
        if (item == TerraceItem.FEED) {
            if (time - fedAt >= SnackArrival) {
                fedAt = time
                // A changed quest can replace the button during the flight.
                launch = origin
                interruptedAt = Float.POSITIVE_INFINITY
                dispatch(item)
            }
        } else {
            pending = item
            since = time
        }
    }

    fun progress(time: Float): Float {
        val item = pending ?: return 0f
        return ((time - since) / item.seconds).coerceIn(0f, 1f)
    }

    fun inMotion(item: TerraceItem) = item == pending || item == returning

    fun openness(item: TerraceItem, time: Float): Float = when (item) {
        pending -> max(sin(progress(time) * PI.toFloat()), 0f)
        returning -> returnPeak * (1f - GeckoPose.ease(0f, .18f, time - returnAt))
        else -> 0f
    }

    fun interrupt(time: Float) {
        if (time - fedAt in 0f..(SnackArrival + .28f)) interruptedAt = min(interruptedAt, time)
        val item = pending ?: return
        returnPeak = openness(item, time)
        returnAt = time
        returning = item
        pending = null
    }

    fun advance(time: Float, dispatch: (TerraceItem) -> Unit) {
        if (returning != null && time - returnAt >= .18f) returning = null
        val item = pending ?: return
        if (progress(time) >= .99999f) {
            pending = null
            dispatch(item)
        }
    }

    fun cancel() {
        pending = null
    }

    fun stop() {
        pending = null
        returning = null
        fedAt = -10f
        interruptedAt = Float.POSITIVE_INFINITY
        launch = Offset.Zero
    }
}

/** A second gesture owns the screen from its first contact, even if it ends as a long press. */
internal fun Modifier.interruptRoute(actions: TerraceActions, scene: SceneMotion) = pointerInput(actions, scene) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        actions.interrupt(scene.time)
    }
}

private const val Rad = .01745329252f

internal fun tongueTip(t: Float, look: Float, turn: Float, growth: Float, u: Float): Offset =
    BiteProjection().point(t, look, turn, growth, u)

internal fun sliceFlight(start: Offset, target: Offset, progress: Float, height: Float): Offset {
    val q = progress.coerceIn(0f, 1f)
    return start + (target - start) * q - Offset(0f, 4f * q * (1f - q) * height)
}

/** A short first hop and a smaller, inelastic bounce off the tiled floor. */
internal fun juiceHop(progress: Float): Float {
    val t = progress.coerceIn(0f, 1f)
    val first = t <= .68f
    val q = if (first) t / .68f else (t - .68f) / .32f
    return 4f * q * (1f - q) * if (first) 1f else .22f
}

private val CitrusGold = Color(0xffffc635)
private val CitrusWhite = Color(0xfffff6c3)
private val CitrusPeel = Color(0xffef6410)
private val CitrusFlesh = Color(0xffffa402)

/** Keep the last contact inside one 60 Hz frame of the tongue strike. */
internal fun citrusProgress(time: Float, index: Int): Float {
    val depart = .112f + index * .052f
    return (time - depart) / (SnackArrival + .006f * index - depart)
}

internal fun citrusPoint(start: Offset, target: Offset, q: Float, index: Int, radius: Float): Offset {
    if (q <= 0f) return start
    if (q >= 1f) return target
    val arc = max(abs(start.y - target.y) * (.36f + .031f * index), radius * 6f)
    val side = when (index) { 1 -> -1f; 2 -> 1f; else -> 0f }
    return sliceFlight(start, target, q, arc) + Offset(sin(q * PI.toFloat()) * radius * side * 6.15f, 0f)
}

internal fun biteFlash(time: Float) = GeckoPose.pulse(time, SnackArrival - .028f, SnackArrival,
    SnackArrival + .037f, SnackArrival + .265f)

// Project the bite from the same ground contact that drives the 3D scene.
internal fun citrusCatch(feet: Offset, side: Float, growth: Float): Offset =
    feet + Offset(.065f, -.493f * (.87f + .13f * growth.coerceIn(0f, 1f))) * side

private fun DrawScope.citrusSlice(point: Offset, r: Float, spin: Float) {
    rotate(spin, point) {
        val pivot = point - Offset(0f, r * .4f)
        fun wedge(f: Float, color: Color) {
            val a = r * f
            drawArc(color, 0f, 180f, true, pivot - Offset(a, a), Size(a * 2f, a * 2f))
        }
        wedge(1f, CitrusPeel)
        wedge(.9f, CitrusWhite)
        wedge(.77f, CitrusFlesh)
        for (k in 1..3) {
            val angle = k * PI.toFloat() / 4f
            drawLine(CitrusWhite, pivot, pivot + Offset(cos(angle), sin(angle)) * (.8f * r), r * .082f)
        }
        drawLine(CitrusWhite, pivot - Offset(r * .9f, 0f), pivot + Offset(r * .9f, 0f),
            r * .09f, StrokeCap.Round)
        drawCircle(Paper, r * .078f, pivot + Offset(r * .58f, r * .19f))
        drawCircle(CitrusGold, r * .065f, pivot + Offset(-r * .24f, r * .55f))
    }
}

private fun DrawScope.citrusSpark(point: Offset, radius: Float, angle: Float) {
    rotate(angle, point) {
        val dx = Offset(radius * .68f, 0f)
        val dy = Offset(0f, radius)
        drawLine(CitrusGold, point - dx, point + dx, radius * .42f, StrokeCap.Round)
        drawLine(CitrusWhite, point - dy, point + dy, radius * .39f, StrokeCap.Round)
        drawCircle(Paper, radius * .28f, point)
    }
}

/** Three wedges, a spray from the peel and one short flash share the scene clock. */
@Composable
internal fun FlyingSlices(
    scene: SceneMotion, actions: TerraceActions, room: Float, hat: Int,
    modifier: Modifier, floor: Float? = null
) {
    Spacer(modifier.graphicsLayer {
        if (scene.eating) {
            compositingStrategy = CompositingStrategy.ModulateAlpha
            alpha = actions.snackAlpha(scene.time)
        } else alpha = 1f
    }.drawWithCache {
        val w = size.width
        val radius = min(w, size.height * .54f) * .012f
        val feet = Offset(w * MatX, floor ?: (size.height * MatY))
        val projection = BiteProjection()
        val rays = Array(9) { i ->
            val angle = i * 2f * PI.toFloat() / 9f + .25f
            Offset(cos(angle), sin(angle))
        }
        val glow = Brush.radialGradient(
            listOf(CitrusWhite, DuoYellow.copy(.62f), DuoOrange.copy(0f)), Offset.Zero,
            radius = (radius * 8f).coerceAtLeast(1f)
        )
        onDrawBehind {
            val t = scene.feedingTime
            if (t !in .07f..(SnackArrival + .27f) || actions.launch == Offset.Zero ||
                actions.snackAlpha(scene.time) == 0f) return@onDrawBehind
            val tracking = GeckoPose.ease(.4f, SnackArrival, t)
            val uv = projection.point(scene.time + SnackArrival - t, scene.look * tracking,
                scene.yaw * tracking, scene.growth, TongueStrike, hat)
            val span = terraceSpan(w, room, scene.growth, hat) * (if (floor != null) 1.057f else 1f)
            val target = feet + (uv - Offset(.5f, Sole)) * span
            val start = actions.launch
            for (i in 2 downTo 0) {
                val q = citrusProgress(t, i)
                if (q !in 0f..1f) continue
                val launch = start + Offset(radius * sin(i * 8f) * 2f, radius)
                val point = citrusPoint(launch, target, q, i, radius)
                val shrink = 1f - .68f * GeckoPose.ease(.78f, 1f, q)
                val r = radius * (4.15f - .52f * i) * shrink
                // Smaller droplets carry on after separating from the fruit.
                for (k in 1..3) {
                    val behind = q - k * .037f
                    if (behind <= 0f) continue
                    val drip = citrusPoint(launch, target, behind, i, radius) +
                        Offset((i - 1f) * k * .56f, k * k * .32f) * radius
                    val taper = (.85f - k * .15f) * shrink
                    drawCircle(if (k == 2) CitrusWhite else CitrusGold, radius * taper, drip)
                }
                val spin = (if (i == 1) -310f else 336f) * q + i * 77f
                citrusSlice(point, r, spin)
            }
            for (i in 0..7) {
                val q = (t - .1f - .018f * i) / (.505f + .02f * i)
                if (q !in 0f..1f) continue
                val distance = (if (i % 2 == 0) 1 else -1) * (5f + 1.16f * i) * radius
                val p = start + Offset(distance * q, radius * (4f - juiceHop(q) * (6f + i)))
                val r = radius * (1f - q * q)
                if (i % 3 == 0) citrusSpark(p, r * 1.24f, 150f * q)
                else drawCircle(CitrusGold, r * .68f, p)
            }
            val glint = biteFlash(t)
            if (glint > 0f) {
                translate(target.x, target.y) {
                    drawCircle(glow, radius * 8f, Offset.Zero, alpha = .68f * glint)
                }
                val travel = (t - SnackArrival).coerceAtLeast(0f)
                for (i in rays.indices) {
                    val direction = rays[i]
                    val d = radius * (2.2f + travel * (29f + (i % 3) * 8f))
                    val p = target + direction * d
                    if (i % 3 == 1) citrusSpark(p, radius * 1.55f * glint, 19f + travel * 215f)
                    else drawLine(if (i % 2 == 0) CitrusWhite else DuoYellow, p,
                        p + direction * (radius * glint * 2.7f), radius * .65f * glint, StrokeCap.Round)
                }
            }
        }
    })
}

@Composable
internal fun Modifier.terracePress(source: MutableInteractionSource, motion: Boolean, floor: Float = .94f): Modifier {
    val down by source.collectIsPressedAsState()
    val pressure by animateFloatAsState(if (down) 1f else 0f,
        animationSpec = when {
            !motion -> snap()
            down -> tween(76, easing = LinearOutSlowInEasing)
            else -> spring(dampingRatio = .64f, stiffness = 545f)
        }, label = "Terrace press")
    return graphicsLayer {
        val amount = pressure
        if (motion) {
            scaleX = 1f - (1f - floor) * amount
            scaleY = 1f - (1f - floor) * amount
        }
        alpha = 1f - .16f * amount.coerceIn(0f, 1f)
    }
}

@Composable
internal fun TerraceObject(
    item: TerraceItem, art: ImageBitmap?, scene: SceneMotion, actions: TerraceActions,
    motion: Boolean, ru: Boolean, textSize: Int, modifier: Modifier, onClick: () -> Unit
) {
    val press = remember { MutableInteractionSource() }
    val selected = actions.inMotion(item)
    val active = motion && (selected || (item == TerraceItem.FEED && scene.eating))
    val night=LocalCove.current==true
    val (top,bottom)=actionColors(item,night)
    val shape=androidx.compose.foundation.shape.RoundedCornerShape(23.dp)
    val edge=if(night)Color(0xff10092c) else when(item){
        TerraceItem.FEED -> Color(0xfff59874)
        TerraceItem.PLAY -> Color(0xffaf7ae7)
        TerraceItem.DROPS -> Color(0xffeda536)
    }
    Box(modifier.testTag("terrace-${item.name}").terracePress(press, motion,.93f)
        .clickable(press,null, role=Role.Button,onClick=onClick).background(edge,shape)){
        val origin=if(item==TerraceItem.FEED)Modifier.onGloballyPositioned {
            actions.origin=it.boundsInRoot().center
        } else Modifier
        Column(Modifier.fillMaxSize().padding(bottom=5.dp)
            .background(Brush.verticalGradient(listOf(top,bottom)),shape)
            .border(1.dp,Color.White.copy(if(night).14f else .48f),shape)
            .padding(horizontal=2.dp,vertical=3.dp),horizontalAlignment=Alignment.CenterHorizontally){
            Box(Modifier.weight(1f).fillMaxWidth().then(origin),contentAlignment=Alignment.Center){
                CoveIcon(item,art,scene,actions,motion,Modifier.fillMaxHeight().aspectRatio(1f,false).graphicsLayer {
                    val pop=if(active && selected) actions.openness(item,scene.time) else 0f
                    translationY=-size.height*.10f*pop
                    scaleX=1.15f+pop*.08f
                    scaleY=scaleX
                })
            }
            TerraceText(item.title(ru),textSize,weight=900,center=true)
        }
    }
}
