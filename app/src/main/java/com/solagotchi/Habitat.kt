package com.solagotchi

import android.content.res.Resources
import android.graphics.BitmapFactory
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import androidx.core.graphics.createBitmap
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.*

import java.lang.ref.SoftReference
import kotlin.math.*

/** Retain one decoded terrace across short section changes. The reference is reclaimable. */
internal class TerraceArt private constructor(val floor: ImageBitmap, val objects: List<ImageBitmap>) {
    companion object {
        private var recent = SoftReference<TerraceArt>(null)

        @Synchronized
        fun load(resources: Resources): TerraceArt {
            recent.get()?.let { return it }
            val floor = BitmapFactory.decodeResource(resources, R.drawable.terrace).asImageBitmap()
            val pieces = listOf(R.drawable.terrace_feed, R.drawable.terrace_play, R.drawable.terrace_drops).map {
                BitmapFactory.decodeResource(resources, it).asImageBitmap()
            }
            return TerraceArt(floor, pieces).also { recent = SoftReference(it) }
        }
    }
}

@Composable
internal fun rememberTerraceArt(): TerraceArt? {
    val resources = LocalResources.current
    return produceState<TerraceArt?>(null, resources) {
        value = withContext(Dispatchers.Default) { TerraceArt.load(resources) }
    }.value
}

private fun DrawScope.petBitmap(bitmap: ImageBitmap, x: Float, base: Float, span: Float) {
    val side = span.roundToInt().coerceAtLeast(1)
    drawImage(bitmap, dstOffset = IntOffset((x - side / 2f).roundToInt(), (base - Sole * side).roundToInt()),
        dstSize = IntSize(side, side), filterQuality = FilterQuality.Low)
}

@Composable
internal fun pipPortrait(p: Pet, mood: Mood, resolution: Int): ImageBitmap? {
    val age = Growth.at(p.xp)
    return produceState<ImageBitmap?>(null, p.skin, p.hat, mood, age, resolution) {
        val bitmap = withContext(Dispatchers.Default) { createBitmap(resolution, resolution) }
        value = Portraits.frame(bitmap, p, mood, .1f).asImageBitmap()
    }.value
}

@Composable
fun Still(p: Pet, sz: Int = 80, mood: Mood = Mood.BREEZE) {
    val image = pipPortrait(p, mood, 220)
    Canvas(Modifier.size(sz.dp)) {
        image?.let { petBitmap(it, center.x, size.height * .9f, size.width * 1.08f) }
    }
}

private data class FixedPose(val pet: Pet, val mood: Mood, val event: Int, val showAction: Boolean, val gesture: Int)

/** The display clock and the active gesture share one lifetime. Never catch up on hidden time. */
@Composable
internal fun SceneClock(
    scene: SceneMotion, visible: Boolean, motion: Boolean, keep: Boolean = false,
    actions: TerraceActions? = null, play: suspend CoroutineScope.() -> Unit
) {
    val owner = LocalLifecycleOwner.current
    val playHere by rememberUpdatedState(play)
    LaunchedEffect(owner, scene, visible, motion, keep, actions) {
        if (!visible) return@LaunchedEffect
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            try {
                playHere()
            } finally {
                actions?.stop()
                scene.interrupt(keep)
            }
        }
    }
}

@Composable
internal fun SceneFrame(
    g: Garden, scene: SceneMotion, weather: Mood, visible: Boolean, motion: Boolean,
    react: Boolean, keep: Boolean = false, game: Boolean = false, actions: TerraceActions? = null,
    dispatch: (TerraceItem) -> Unit = {}
) {
    val currentMood by rememberUpdatedState(weather)
    val route by rememberUpdatedState(dispatch)
    // Nested action sheets own a separate window even when Garden.panel is empty.
    SceneClock(scene, visible && LocalWindowInfo.current.isWindowFocused, motion, keep, actions) {
        val event = { if (react) g.event else 0 }
        scene.observe(event(), g.move, currentMood,g.take)
        if (!motion) {
            snapshotFlow {
                FixedPose(g.p, currentMood, event(), react && g.bubble != null, scene.manualRevision)
            }.collect { update ->
                scene.observe(update.event, g.move, update.mood,g.take)
                scene.still(Growth.at(update.pet.xp).shape, update.showAction)
            }
        } else {
            var last = withFrameNanos { it }
            while (isActive) {
                val now = withFrameNanos { it }
                scene.observe(if (react) g.event else 0, g.move, currentMood,g.take)
                scene.step(
                    min(.05f, (now - last) / 1e9f), g.tilt, Growth.at(g.p.xp).shape,
                    if (game) g.player else Float.NaN
                )
                last = now
                actions?.advance(scene.time, route)
            }
        }
    }
}

internal fun Modifier.pipTouch(
    scene: SceneMotion, keep: Boolean, name: String, ru: Boolean, launch:Boolean=false, hat:Int=0,
    act: (Move) -> Unit
): Modifier {
    val pet = if (ru) "Погладить $name" else "Pet $name"
    val sleep = if (ru) "Уложить спать" else "Take a nap"
    fun hit(zone:PipContact) {
        scene.contact=zone
        try { act(if(zone==PipContact.TAIL) Move.TAIL else Move.HEART) }
        finally { scene.contact=PipContact.BODY }
    }
    return testTag("pip-stage").semantics {
        contentDescription = pet
        role = Role.Button
        onClick(pet) { hit(PipContact.BODY); true }
        onLongClick(sleep) { act(Move.SLEEP); true }
        customActions = (if(launch) listOf(CustomAccessibilityAction(if(ru)"Прыжок с разворотом" else "Spin jump"){act(Move.SPIN);true})else emptyList()) + listOf(
            CustomAccessibilityAction(if (ru) "Пощекотать хвост" else "Tickle tail") { hit(PipContact.TAIL); true },
            CustomAccessibilityAction(if(ru) "Коснуться жетона" else "Tap badge") { hit(PipContact.BADGE); true },
            CustomAccessibilityAction(if(ru) "Коснуться носа" else "Boop nose") { hit(PipContact.NOSE); true },
            CustomAccessibilityAction(if (ru) "Повернуть влево" else "Turn left") { scene.turnOnce(-65f, keep); true },
            CustomAccessibilityAction(if (ru) "Повернуть вправо" else "Turn right") { scene.turnOnce(65f, keep); true },
            CustomAccessibilityAction(if (ru) "Лицом к себе" else "Face forward") { scene.turnOnce(0f, keep); true }
        )
    }.pointerInput(scene, keep, launch, hat) {
        awaitEachGesture {
            val down = awaitFirstDown()
            val width = size.width.toFloat()
            if (width <= 0f) return@awaitEachGesture
            val slop = viewConfiguration.touchSlop
            val deadline = down.uptimeMillis + viewConfiguration.longPressTimeoutMillis
            var last = down.uptimeMillis
            var drag = false
            var slept = false
            var rising = false
            scene.touch(lookAt(down.position.x, width))
            try {
                while (true) {
                    val event = if (drag || slept || rising) awaitPointerEvent() else {
                        withTimeoutOrNull((deadline - last).coerceAtLeast(1L)) { awaitPointerEvent() }
                    }
                    if (event == null) {
                        slept = true
                        act(Move.SLEEP)
                        continue
                    }
                    val p = event.changes.singleOrNull() ?: break
                    if (p.id != down.id || p.isConsumed) break
                    if (slept) {
                        if (!p.pressed) break
                        continue
                    }
                    last = p.uptimeMillis
                    val delta = p.position - down.position
                    if (launch && !drag && (rising || delta.y < -slop && -delta.y > abs(delta.x))) {
                        rising=true
                        p.consume()
                        if (!p.pressed) {
                            if(-delta.y>max(slop*2.5f, size.height*.115f)) act(Move.SPIN)
                            break
                        }
                        continue
                    }
                    if (!drag && horizontalMotion(delta, slop)) {
                        drag = true
                        if (!keep) act(Move.SCRATCH)
                    } else if (!drag && abs(delta.y) > slop) break
                    if (drag) {
                        scene.drag(lookAt(p.position.x, width), delta.x / width, keep)
                        p.consume()
                    }
                    if (!p.pressed) {
                        if (!drag && !slept) {
                            p.consume()
                            hit(if(keep) PipContact.BODY else pipContact(down.position.x,down.position.y,
                                width,size.height.toFloat(),scene.growth,scene.yaw,hat,launch))
                        }
                        break
                    }
                }
            } finally {
                scene.release(keep)
            }
        }
    }
}

private fun Modifier.gameControl(g: Garden): Modifier =
    onSizeChanged { g.game.resize(it.width, it.height) }
        .pointerInput(g.game.run, g.active) {
            if (!g.active) return@pointerInput
            val round = g.game.run
            awaitEachGesture {
                val down = awaitFirstDown()
                try {
                    var p = down
                    do {
                        g.game.steer(p.position.x / size.width, true)
                        p.consume()
                        p = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                    } while (p.pressed && !p.isConsumed)
                } finally {
                    round.release()
                }
            }
        }

private fun skyTint(mood: Mood): Color = when (mood) {
    Mood.STORM -> Color(0x77402d77)
    Mood.RAIN -> Color(0x63334778)
    Mood.SUN -> Color(0x13ffdb77)
    Mood.CURIOUS -> Color(0x1dbe89ff)
    Mood.NAP -> Color(0x4a283877)
    else -> Color.Transparent
}

internal fun DrawScope.skyParticles(mood: Mood, t: Float, alpha: Float, terrace: Boolean) {
    if (alpha <= 0f) return
    val w = size.width
    val h = size.height
    val top = if (terrace) .142f else .01f
    val bottom = if (terrace) MatY else .967f
    val span = bottom - top
    val storm = mood == Mood.STORM
    if (mood == Mood.RAIN || storm) {
        // Keep the same physical slope on the wide game board and the tall home sky.
        val slope = if (storm) .52f else .29f
        val drift = h * span * slope
        for (i in 0 until if (storm) 44 else 29) {
            val near = i % 3 == 0
            val speed = (if (storm) 1.09f else .74f) + if (near) .24f else .044f * (i % 4)
            val q = (i * .1933f + t * speed) % 1f
            val x = (w + drift) * ((i * .61803f) % 1f) - q * drift
            val y = h * (top + q * span)
            val length = density * (if (near) 13f else 7f) * (if (storm) 1.28f else 1f)
            val dx = slope * length
            if (x < 0f || x - dx > w) continue
            val fade = alpha * min(1f, min(q, 1f - q) * 13f)
            val tip = Offset(x - dx, y + length)
            val stroke = density * if (near) 1.8f else 1.2f
            drawLine(Color(0xffb5edff), Offset(x, y), tip, stroke, StrokeCap.Round,
                alpha = fade * if (near) .78f else .56f)
            if (near) drawLine(Color.White, Offset(x - dx * .64f, y + length * .64f),
                tip, stroke, StrokeCap.Round, alpha = fade * .91f)
        }
        return
    }

    val sun = mood == Mood.SUN
    val bright = sun || mood == Mood.CURIOUS
    val glow = when (mood) {
        Mood.SUN -> Color(0xffffce49)
        Mood.CURIOUS -> Color(0xffe4bcff)
        else -> Color.White
    }
    for (i in 0 until if (bright) 18 else 10) {
        val q = (i * .1847f + t * (.038f + .006f * (i % 3))) % 1f
        val y = h * (bottom - q * span)
        val x = w * (.04f + .92f * ((i * .387f) % 1f) + sin(t * .71f + i) * .017f)
        val fade = min(1f, min(q, 1f - q) * 8f)
        val spark = (.55f + sin(t * 2.02f + i * 4.73f) * .45f) * fade
        val r = density * (.74f + spark * if (bright) 1.55f else 1.15f)
        val strength = (if (bright) .92f else .56f) * alpha * spark
        val p = Offset(x, y)
        if (sun) drawCircle(glow, r * 4.25f, p, strength * .12f)
        drawCircle(glow, r * 2.1f, p, strength * .32f)
        drawCircle(if (sun) Color(0xfffff6c9) else Color.White, r, p, strength)
        if (bright && spark > .6f) {
            val beam = GeckoPose.ease(.6f, .97f, spark) * r
            drawLine(Color.White, Offset(x - 2.3f * beam, y), Offset(x + 2.3f * beam, y),
                .59f * r, StrokeCap.Round, alpha = strength)
            drawLine(Color.White, Offset(x, y - 3f * beam), Offset(x, y + 3f * beam),
                .59f * r, StrokeCap.Round, alpha = strength)
        }
    }
}

@Composable
private fun Environment(scene: SceneMotion, night: Boolean, terrace: Boolean, modifier: Modifier) {
    Canvas(modifier.graphicsLayer()) {
        scene.stillRevision
        val time = scene.time
        val mix = scene.blend
        val active = scene.mood
        val before = scene.previousMood
        val tint = lerp(skyTint(before), skyTint(active), mix)
        if (tint.alpha > 0f) drawRect(tint)
        if (night && !terrace) {
            drawRect(Color(0x6e142053))
            val x = size.width * .76f
            val y = size.height * .18f
            val r = 12.dp.toPx()
            drawCircle(Color(0x34fff5ce), r * 1.54f, Offset(x, y))
            drawCircle(Color(0xffffefbb), r, Offset(x, y))
        }
        if (before != active && mix < 1f) skyParticles(before, time, 1f - mix, terrace)
        skyParticles(active, time, if (active == before) 1f else mix, terrace)
    }
}

/** Reuse outlines and solid inks for every reaction and falling object. */
internal class SceneShapes {
    private fun path(data: String) = PathParser().parsePathString(data).toPath()
    val star = path("M10.4 2 Q12 -1 13.6 2 L16.2 6.9 21.6 7.8 Q24.4 8.2 22.4 10.8 L18.5 14.8 19.4 20.3 Q19.7 23.2 17 22 L12 19.5 7 22 Q4.3 23.2 4.6 20.3 L5.5 14.8 1.6 10.8 Q-.4 8.2 2.4 7.8 L7.8 6.9Z")
    val heart = path("M12 22 C8 19 1 14 1 8 Q1 2 7 2 Q10 2 12 5 Q14 2 17 2 Q23 2 23 8 C23 14 16 19 12 22Z")
}

internal fun DrawScope.contactShadow(x: Float, base: Float, side: Float, spread: Float) {
    if(side<1f)return
    val radius=side*.308f
    withTransform({ translate(x,base);scale(1f,.132f,Offset.Zero) }) {
        val shade=Color(0xff602543)
        drawCircle(Brush.radialGradient(listOf(shade.copy(.36f*spread),shade.copy(.092f*spread),
            shade.copy(0f)),Offset.Zero,radius),radius,Offset.Zero)
        for(dir in -1..1 step 2) {
            val sole=Offset((dir*.094f-.009f)*side,0f)
            val r=side*.102f
            drawCircle(Brush.radialGradient(listOf(shade.copy(.48f*spread*spread),shade.copy(0f)),sole,r),r,sole)
        }
    }
}

private fun DrawScope.badge(path: Path, x: Float, y: Float, diameter: Float, angle: Float, heart: Boolean) {
    if (diameter < 1f) return
    withTransform({
        translate(x, y)
        rotate(angle, Offset.Zero)
        scale(diameter / 24f, diameter / 24f, Offset.Zero)
        translate(-12f, -12f)
    }) {
        translate(0f, 1.5f) { drawPath(path, if (heart) DuoRedEdge else Color(0xffff9200)) }
        drawPath(path, if (heart) DuoRed else DuoYellow)
        if (heart) drawLine(Color.White, Offset(5f, 8f), Offset(7f, 6.2f), 2.2f, StrokeCap.Round)
        else drawLine(Color(0xfffff5b3), Offset(10.5f, 8.7f), Offset(12f, 5.8f), 2.2f, StrokeCap.Round)
    }
}

internal fun DrawScope.burst(scene: SceneMotion, shapes: SceneShapes, cx: Float, y: Float, side: Float) {
    val action = scene.action
    val u = scene.phase
    val scale = min(side, size.width)
    if (action == Move.TAIL) {
        // Three marks open out like a fan above the tip of the tail.
        for (i in 0..2) {
            val q = u - i * .053f
            val amount = GeckoPose.pulse(q, .01f, .14f, .27f, .6f)
            if (amount <= 0f) continue
            val a = -.98f + i * .59f + .19f * sin(q * 21f)
            val dir = Offset(cos(a), sin(a))
            val at = Offset(cx + scale * .256f, y - side * .204f) + dir * (scale * (.039f + .085f * q))
            val tip = at + dir * (scale * .058f * amount)
            drawLine(Color(0xffff9200), at, tip, scale * .018f, StrokeCap.Round, alpha = amount)
            drawLine(DuoYellow, at, tip, scale * .012f, StrokeCap.Round, alpha = amount)
        }
        return
    }

    val pat = action == Move.HEART
    if (!pat && action != Move.WIN && action != Move.SPIN) return
    if (pat && scene.variant>=3) {
        val pin=scene.variant==4
        val pivot=Offset(cx+side*(if(pin) -.024f else .075f),y-side*(if(pin) .408f else .49f))
        val start=if(pin) .19f else .34f
        for(i in 0..6) {
            val f=((u-start-i*.014f)*2.05f).coerceIn(0f,1f)
            if(f<=0f || f>=1f) continue
            val a=if(pin) i*.8976f+.25f*f else (.02f+i*.124f)
            val r=side*((if(pin) .06f else .089f)+(.18f+i%2*.057f)*(1f-(1f-f)*(1f-f)))
            val point=pivot+Offset(cos(a),sin(a))*r
            val k=sin(f*PI.toFloat())
            if(pin) {
                val tint=when(i%3){0->Color(0xff18ffbc); 1->Color(0xff8754ff);else->Color.White}
                val v=Offset(.017f*k*side,0f)
                val h=Offset(0f,.023f*k*side)
                drawLine(tint,point-v,point+v,.009f*side*k,StrokeCap.Round)
                drawLine(Color.White,point-h,point+h,.008f*side*k,StrokeCap.Round)
            } else {
                drawLine(Color.White,point,point+Offset(.03f,.024f*sin(a))*side*k,
                    side*.013f*k,StrokeCap.Round,alpha=k)
            }
        }
        return
    }
    val count = if (pat) 2 + scene.variant else 6
    for (i in 0 until count) {
        val q = u * 1.43f - .067f * i
        if (q <= 0f || q >= 1f) continue
        val enter = GeckoPose.ease(0f, .2f, q)
        val exit = 1f - GeckoPose.ease(.62f, 1f, q)
        val strength = enter * exit
        val dir = if (i % 2 == 0) 1f else -1f
        val spread = .23f + (.21f + i * .017f) * q - q * q * .068f
        val x = cx + dir * scale * (spread + .031f * sin(5f * q + i))
        val top = y - side * .35f - scale * ((.56f + i * .025f) * q - (if (pat) .22f else .46f) * q * q)
        val angle = dir * if (pat) 11f + sin(q * 6.28f) * 13f else 16f + q * 82f
        val diameter = scale * (.083f + .019f * sin(PI.toFloat() * q)) * strength
        badge(if (pat) shapes.heart else shapes.star, x, top, diameter, angle, pat)
        val p = Offset(x - dir * diameter * .52f, top + diameter * .65f)
        val delta = Offset(dir * .027f, -.029f) * (scale * strength)
        drawLine(DuoGreen, p, p + delta, scale * .014f, StrokeCap.Round, alpha = strength)
    }
}

@Composable
internal fun Actor(
    pet: Pet, scene: SceneMotion, room: Float, motion: Boolean, visible: Boolean, modifier: Modifier,
    game: StarCamera? = null, preview: Boolean = false, closet: Boolean = false, horizon: Float = MatY
) {
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val awake = visible && lifecycle.isAtLeast(Lifecycle.State.RESUMED) && LocalWindowInfo.current.isWindowFocused
    BoxWithConstraints(modifier) {
        val density = LocalDensity.current
        val widthPx = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
        val heightPx = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)
        val staged = game!=null && (game.game.state==RoundState.Ready || game.game.state==RoundState.Result)
        fun gameSize() = game!!.size(widthPx,heightPx)
        val base = heightPx * when {
            closet || game != null -> .91f
            preview -> .84f
            else -> horizon
        }
        val fixedTexSide = when {
            // Change the size of the visual layer without reallocating EGL buffers mid-frame.
            game != null -> min(840f,min(widthPx*.81f,heightPx*.615f))
            closet || preview -> min(widthPx * 1.12f, heightPx * .96f)
            else -> min(910f,min(widthPx*1.19f,room*1.24f))
        }.coerceAtLeast(64f)
        val texDp = with(density) { fixedTexSide.toDp() }

        // The two ovals expand around the same contact point even at maximum lift.
        Canvas(Modifier.fillMaxSize().graphicsLayer()) {
            val x = if (game == null) center.x else size.width * game.x()
            val side = when {
                game != null -> gameSize()
                closet || preview -> min(size.width * 1.12f, size.height * .96f)
                else -> terraceSpan(size.width,room,scene.growth,pet.hat)*(if(horizon!=MatY) 1.057f else 1f)
            }
            contactShadow(x, base, side*bodyScale(scene.growth), if (motion) scene.shadowScale else 1f)
        }

        LimeLayer(pet, awake,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .requiredSize(texDp)
                    .graphicsLayer {
                        val x = if (game == null) widthPx * .5f else widthPx * game.x()
                        val visibleSide = when {
                            game != null -> gameSize()
                            closet || preview -> min(widthPx * 1.12f, heightPx * .96f)
                            else -> terraceSpan(widthPx,room,scene.growth,pet.hat)*(if(horizon!=MatY) 1.057f else 1f)
                        }
                        val lift = if (motion) scene.hop else 0f
                        val squeeze = scene.impact * .06f
                        val allowance=if(closet || preview || game!=null) 1f else
                            availableJump(room,visibleSide,headroom(scene.growth,pet.hat))
                        val feet = base - visibleSide * lift * allowance
                        val ratio = visibleSide * (1f-lift*JumpDepth) / size.width.coerceAtLeast(1f)
                        transformOrigin = TransformOrigin(.5f, PipSole)
                        scaleX = ratio * (1f + squeeze)
                        scaleY = ratio * (1f - squeeze)
                        rotationZ = if (game == null) 0f else scene.lean
                        translationX = x - size.width * .5f
                        translationY = feet - size.height * PipSole
                    },
        ) {
            scene.stillRevision
            val run=if(game!=null && !staged) game.game.frame else null
            val hit=run?.lastCatch
            val reach=if(hit==null || !motion) 0f else {
                val phase=run.elapsed-hit.caughtAt
                GeckoPose.pulse(phase,0f,.09f,.16f,.40f)*(if(hit.hour%2==0) -1f else 1f)
            }
            val aim=run?.flying?.firstOrNull { !it.missed }?.let {
                ((it.x-run.player)*3f).coerceIn(-1f,1f)
            } ?: 0f
            val celebration=game?.finale?.value ?: 1f
            LimePose(if(motion) scene.time else 0f, scene.mood,
                if(celebration<1f) Move.WIN else scene.action,
                if(celebration<1f) celebration else scene.phase,
                scene.look,scene.yaw,scene.growth,scene.variant,
                (scene.rise*55f).coerceIn(0f,1f),scene.chartDirection,scene.blend,!motion,if(game==null || staged) 0f else scene.lean/6.5f,
                reach, if(motion) aim else 0f, run!=null, bloom=if(motion) scene.bloom else -1f)
        }

        val shapes = remember { SceneShapes() }
        Canvas(Modifier.fillMaxSize().graphicsLayer()) {
            if (motion && scene.action != Move.IDLE) {
                val x = if (game == null) center.x else size.width * game.x()
                val side = when {
                    game != null -> gameSize()
                    closet || preview -> min(size.width * 1.12f, size.height * .96f)
                    else -> terraceSpan(size.width,room,scene.growth,pet.hat)*(if(horizon!=MatY) 1.057f else 1f)
                }
                burst(scene, shapes, x, base - side * scene.hop, side*bodyScale(scene.growth))
            }

        }
    }
}

/** Home owns the controls and the chart. Only its hero area can start a pet gesture. */
@Composable
internal fun Habitat(
    g: Garden, modifier: Modifier, scene: SceneMotion, weather: Mood,
    actions: TerraceActions, room: Float, motion: Boolean, visible: Boolean, route: (TerraceItem) -> Unit, island: Boolean = false
) {
    val pet = g.p
    SceneFrame(g, scene, weather, visible, motion, react = true, actions = actions, dispatch = route)
    Box(modifier) {
        val fill = Modifier.matchParentSize()
        if (island) { Isle(pet.night, fill); Tide(scene, pet.night, fill) } else CoveBackdrop(scene, pet.night, fill)
        Environment(scene, pet.night, true, fill)
        Actor(pet, scene, room, motion, visible, fill)
    }
}

/** Separate viewports share the frame scheduler, never Home's drag or feeding state. */
@Suppress("ModifierParameter") // Keep the public named argument used by existing scenes.
@Composable
fun Habitat(g: Garden, mod: Modifier, preview: Mood? = null, game: Boolean = false, closet: Boolean = false) {
    val weather = preview ?: g.pipMood
    val pet = g.p
    val scene = remember(game, closet) { SceneMotion(Growth.at(pet.xp).shape, weather) }
    val motion = systemMotionEnabled() && (!game || g.game.state != RoundState.Paused)
    val visible = (!game && (preview != null || closet)) || g.panel.isEmpty()
    SceneFrame(
        g, scene, weather, visible, motion,
        react = !game && preview == null, keep = closet, game = game
    )
    val controls = when {
        game -> Modifier.gameControl(g)
        preview != null && !closet -> Modifier
        else -> Modifier.pipTouch(scene, closet, pet.name, g.ru) { move ->
            if (!closet) g.react(move,if(move==Move.SLEEP) "" else "pat",scene.contact)
        }
    }
    Box(mod.then(controls).then(if(game) Modifier.clipToBounds() else Modifier.clip(RoundedCornerShape(23.dp)).background(Lilac))) {
        val fill = Modifier.matchParentSize()
        val camera=if(game) rememberCamera(g.game,systemMotionEnabled()) else null
        if (camera!=null) {
            StarOcean(camera, fill, systemMotionEnabled())
        } else if (!closet) {
            ShoreInset(pet.night, scene, fill)
            Environment(scene, false, false, fill)
        }
        Actor(pet, scene, 0f, motion, visible, fill, camera, !game && !closet, closet)
        if(game) Starfall(g.game,fill,systemMotionEnabled())
    }
}


// Anchor the same terrace under the feet in small replay and game viewports.
@Composable
internal fun TerraceInset(modifier: Modifier, floor: Float) {
    val art = rememberTerraceArt()?.floor
    Box(modifier.background(Color(0xff1684e3)).drawWithCache {
        val scale = if (art == null) 1f else maxOf(size.width / art.width, size.height * floor / (MatY * art.height),
            size.height * (1f-floor) / ((1f-MatY)*art.height))
        val w = ((art?.width ?: 0)*scale).roundToInt()
        val h = ((art?.height ?: 0)*scale).roundToInt()
        val origin = IntOffset(((size.width-w)*.5f).roundToInt(), (size.height*floor-h*MatY).roundToInt())
        onDrawBehind {
            if (art != null) drawImage(art, dstOffset = origin, dstSize = IntSize(w,h), filterQuality = FilterQuality.Medium)
        }
    })
}
