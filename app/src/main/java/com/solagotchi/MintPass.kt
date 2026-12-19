package com.solagotchi

import android.content.Context
import android.graphics.Bitmap
import androidx.core.graphics.createBitmap
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.material3.Text
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.*
import kotlin.math.*

internal const val PassTurnMs = 280

// Narrow the data boundary before drawing the card or recording the PNG.
internal data class MintIdentity(val mint: String, val ticker: String) {
    val fileName get() = "Pip-$ticker-${mint.take(5)}.png"

    companion object {
        fun from(mint: String, ticker: String): MintIdentity? {
            if (mintFrom(mint) != mint) return null
            val name = ticker.filter { it.isLetterOrDigit() }.take(12).ifBlank { "SPL" }
            return MintIdentity(mint, name)
        }
    }
}

internal fun passLight(x: Float, width: Int): Float =
    if (width < 1 || !x.isFinite()) 0f else (x * 2f / width - 1f).coerceIn(-1f, 1f)

private val PassDeepWater = Color(0xff15103d)
private val Ice = Color(0xffbef3ff)
private val Spectrum = listOf(
    DuoBlue, Color(0xff70e8ff), DuoPurple, Color(0xffb1a0ff), DuoYellow, Color(0xfffff2a4),
    DuoGreen, Color(0xff75f1b9), DuoBlue
)

// A short fade after release leaves the solid, scannable card at rest.
internal fun foilAfterglow(progress: Float): Float {
    if (!progress.isFinite()) return 0f
    val t = progress.coerceIn(0f, 1f)
    return (1f - t) * (1f - t) * (1f + 2f * t)
}

@Stable
private class PassMotion {
    var focus by mutableFloatStateOf(0f)
        private set
    var light by mutableFloatStateOf(0f)
        private set
    private var settling: Job? = null

    fun drag(x: Float) {
        settling?.cancel()
        settling = null
        focus = x.coerceIn(-1f, 1f)
        light = 1f
    }

    fun reset() {
        settling?.cancel()
        settling = null
        focus = 0f
        light = 0f
    }

    fun settle(scope: CoroutineScope) {
        settling?.cancel()
        val from = focus
        val brightness = light
        settling = scope.launch {
            animate(0f, 1f, animationSpec = tween(325, easing = LinearEasing)) { fraction, _ ->
                val fade = foilAfterglow(fraction)
                light = brightness * fade
                focus = from * fade
            }
        }
    }
}

@Composable
private fun Modifier.sweepHeader(motion: PassMotion, enabled: Boolean): Modifier {
    if (!enabled) return this
    val scope = rememberCoroutineScope()
    return pointerInput(motion) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            var horizontal = false
            try {
                while (true) {
                    val touch = awaitPointerEvent().changes.singleOrNull() ?: break
                    if (touch.isConsumed || touch.id != down.id || !touch.pressed) break
                    if (!horizontal) {
                        val delta = touch.position - down.position
                        if (delta.getDistance() < viewConfiguration.touchSlop) continue
                        if (abs(delta.y) >= abs(delta.x)) break
                        horizontal = true
                    }
                    motion.drag(passLight(touch.position.x, size.width))
                    touch.consume()
                }
            } finally {
                if (horizontal) motion.settle(scope)
            }
        }
    }
}

// Advance through the existing 12 s blink cycle in eight short glances.
// The endpoints avoid closed eyes. The eased holds cost no frame callbacks.
internal fun portraitTime(glance: Int, progress: Float): Float {
    val p = progress.coerceIn(0f, 1f)
    val position = when {
        p < .1f -> 5f * p * p
        p > .9f -> .9f - 5f * (1f - p) * (1f - p)
        else -> p - .05f
    }
    return .96f + (glance + position / .9f) * 1.5f
}

// Keep the first portrait out of exports until it is ready.
// The bitmap pool lives only as long as this card and uses one frame without motion.
internal class PassArtwork(val code: ImageBitmap?, val frames: Array<Bitmap>) {
    val portraits = frames.map { it.asImageBitmap() }
}

internal suspend fun preparePass(
    context: Context, id: MintIdentity, pet: Pet, motion: Boolean, code: ImageBitmap? = null
): PassArtwork = withContext(Dispatchers.Default) {
    Stage.resources = context.applicationContext.resources
    val frames = Array(if (motion) 3 else 1) { createBitmap(256, 256) }
    val portrait = async {
        Portraits.frame(frames.first(), pet, Mood.BREEZE, portraitTime(0, 0f), look = .15f)
    }
    val qr = code ?: mintCode(id.mint).asImageBitmap()
    portrait.await()
    PassArtwork(qr, frames)
}

// Only the portrait layer observes the frame state. No bitmap crosses back to
// the renderer until two more have been produced. Skip missed frames.
@Composable
private fun Portrait(pet: Pet, animate: Boolean, art: PassArtwork, modifier: Modifier) {
    if (art.frames.isEmpty()) {
        Image(androidx.compose.ui.res.painterResource(R.drawable.cheeky_badge), null,
            modifier.clip(CircleShape).background(Ice))
        return
    }
    val age = Growth.at(pet.xp)
    val owner = LocalLifecycleOwner.current
    val image = remember(art) { mutableStateOf(art.portraits.first()) }
    LaunchedEffect(owner, animate, art) {
        if (!animate || art.frames.size == 1) return@LaunchedEffect
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var next = (art.portraits.indexOf(image.value) + 1) % art.frames.size
            var glance = 0
            do {
                var start = 0L
                var due = 0L
                while (isActive) {
                    val frame = withFrameNanos { it }
                    if (frame < due) continue
                    if (start == 0L) start = frame
                    val progress = ((frame - start) / 1_580_000_000f).coerceAtMost(1f)
                    Portraits.frame(art.frames[next], pet, Mood.BREEZE, portraitTime(glance, progress), look = .15f)
                    image.value = art.portraits[next]
                    next = (next + 1) % art.frames.size
                    if (progress == 1f) break
                    due = frame + 46_000_000L
                }
                delay(if (glance % 3 == 0) 2_180L else 1_360L)
                glance++
            } while (isActive)
        }
    }
    val zoom = (if (pet.hat in 1..3) 1.45f else 1.62f) - .06f * age.shape
    Canvas(modifier.clip(CircleShape).background(Ice).graphicsLayer {}.testTag("mint-portrait")) {
        val shot = image.value
        val side = (size.width * zoom).roundToInt()
        val y = .334f - .072f * age.shape
        drawImage(shot, dstOffset = IntOffset(((size.width - side) / 2).roundToInt(),
            (size.height * .48f - side * y).roundToInt()), dstSize = IntSize(side, side),
            filterQuality = FilterQuality.Low)
    }
}

private fun Modifier.passFoil(light: () -> Float, strength: () -> Float) = drawWithCache {
    val w = size.width
    val h = size.height
    val corner = CornerRadius(29.dp.toPx())
    val inset = 4.dp.toPx()
    val innerSize = Size(w - 2 * inset, h - 2 * inset)
    val inner = CornerRadius(corner.x - inset)
    val foil = Brush.sweepGradient(Spectrum, size.center)
    val ocean = Brush.radialGradient(listOf(Color(0xff233cb1), Color(0xff262067), PassDeepWater),
        Offset(.16f * w, -.09f * h), w * 1.28f)
    val edge = Stroke(2f * inset)
    val hairline = Stroke(.8.dp.toPx())
    val shine = Brush.horizontalGradient(
        listOf(Color.Transparent, Ice.copy(.43f), Paper, DuoYellowTint, Color.Transparent),
        -.34f * w, .28f * w
    )
    val glare = Brush.linearGradient(
        listOf(Color.Transparent, Ice.copy(.23f), Color.Transparent, Paper.copy(.11f), Color.Transparent),
        Offset(-.16f * w, 0f), Offset(.18f * w, -.12f * w)
    )
    val glint = Path().apply {
        val r = 6.dp.toPx()
        moveTo(0f, -r)
        quadraticTo(.14f * r, -.08f * r, .75f * r, 0f)
        quadraticTo(.15f * r, .09f * r, 0f, r)
        quadraticTo(-.12f * r, .11f * r, -.75f * r, 0f)
        quadraticTo(-.12f * r, -.11f * r, 0f, -r)
    }
    val sparkY = 12.dp.toPx()
    onDrawBehind {
        if (innerSize.minDimension <= 0f) return@onDrawBehind
        val u = light()
        val energy = strength()
        drawRoundRect(foil, cornerRadius = corner)
        drawRoundRect(ocean, Offset(inset, inset), innerSize, inner)
        drawRoundRect(Paper.copy(.35f), Offset(inset, inset), innerSize, inner, style = hairline)
        // Six rising bands give the foil a direction. Only the rim and the artwork catch light.
        val pivot = Offset(.71f * w + u * .069f * w, -.55f * w)
        repeat(6) {
            drawCircle(Ice.copy(.12f), (.62f + it * .055f) * w, pivot, style = hairline)
        }
        val x = (.5f + u * .54f) * w
        if (energy > 0f) translate(x, 0f) {
            drawRoundRect(shine, Offset(-x, 0f), size, corner, alpha = energy, style = edge)
            drawRoundRect(glare, Offset(inset - x, inset), innerSize, inner, alpha = energy)
        }
        repeat(4) { i ->
            val sx = (.56f + i * .11f + u * .026f) * w
            val sy = sparkY + (i % 2) * sparkY * .84f
            translate(sx, sy) {
                scale(.42f + .17f * (i % 3), pivot = Offset.Zero) {
                    val approach = (1f - abs(sx - x) / (w * .35f)).coerceIn(0f, 1f)
                    drawPath(glint, Ice.copy(.34f + .66f * energy * approach))
                }
            }
        }
    }
}

@Composable
private fun PassHeader(
    id: MintIdentity, pet: Pet, ru: Boolean, enabled: Boolean, art: PassArtwork,
    motion: PassMotion, turn: () -> Float, onTap: () -> Unit, tight: Boolean
) {
    val press = remember { MutableInteractionSource() }
    val big = LocalDensity.current.fontScale >= 1.2f
    val nameSize = when {
        id.ticker.length > 8 -> 13
        id.ticker.length > 5 || big -> 16
        else -> 20
    }
    val face = if (tight) 60.dp else 72.dp
    Row(Modifier.fillMaxWidth().testTag("mint-header").sweepHeader(motion, enabled).graphicsLayer {
        cameraDistance = 14f * density
        val tilt = turn()
        rotationY = tilt * -14f
        rotationX = tilt * 3f
    }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(11.dp)) {
        val description = if (ru) "Подсветить пропуск" else "Shine the pass"
        val action = if (enabled) Modifier.pressMotion(press).semantics {
            contentDescription = description
        }.clickable(press, null, role = Role.Button, onClick = onTap) else Modifier
        val ring = remember { Brush.sweepGradient(Spectrum) }
        Box(Modifier.size(face).clip(CircleShape).then(action).background(ring)
            .padding(3.dp).background(Paper, CircleShape).padding(1.dp)) {
            Portrait(pet, enabled, art, Modifier.fillMaxSize())
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Label(if (ru) "Пропуск Пипа" else "Pip Pass", 13, 900, Paper)
            Row(Modifier.testTag("mint-ticker")
                .background(DuoYellowTint, CircleShape).border(2.dp, DuoYellow, CircleShape)
                .padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                if (id.mint == SOL && id.ticker.length <= 6) ZecCoin()
                Label(id.ticker, nameSize, 900, Ink, lines = 2, center = true)
            }
        }
        Box(Modifier.size(25.dp).drawWithCache {
            val paths = Array(3) { i ->
                val shift = size.width * .16f
                val left = if (i == 1) 0f else shift
                val delta = if (i == 1) shift else -shift
                val y = size.height * (.1f + .3f * i)
                Path().apply {
                    moveTo(left, y)
                    relativeLineTo(size.width - shift, 0f)
                    relativeLineTo(delta, size.height * .2f)
                    relativeLineTo(shift - size.width, 0f)
                    close()
                }
            }
            onDrawBehind {
                drawPath(paths[0], DuoBlue)
                drawPath(paths[1], DuoGreenShine)
                drawPath(paths[2], DuoYellow)
            }
        })
    }
}

@Composable
private fun PassAddress(id: MintIdentity, ru: Boolean) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Canvas(Modifier.fillMaxWidth().height(12.dp)) {
            val diameter = 4.dp.toPx()
            val half = size.width / 2
            val step = 8.dp.toPx()
            for (i in 1..(half / step).toInt()) {
                drawCircle(Ice.copy(.57f), diameter * .19f, Offset(half - step * i, center.y))
                drawCircle(Ice.copy(.57f), diameter * .19f, Offset(half + step * i, center.y))
            }
            drawCircle(Butter, diameter * .58f)
        }
        Label(if (ru) "Адрес токена Solana" else "Solana token mint", 11, 800, Ice, center = true)
        // Wrap the unmodified base58 string into two balanced lines. A fixed
        // character width also makes it easier to compare individual letters.
        val type = TextStyle(color = snow, fontSize = 13.sp, fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace, textAlign = TextAlign.Center, lineHeight = 16.sp)
        val measurer = rememberTextMeasurer()
        val density = LocalDensity.current
        val line = remember(measurer, density, id.mint) {
            val half = id.mint.take((id.mint.length + 1) / 2)
            with(density) { (measurer.measure(half, type, softWrap = false).size.width + 1).toDp() }
        }
        Text(id.mint, Modifier.width(line).testTag("mint-address"), style = type)
    }
}

@Composable
private fun PassCode(code: ImageBitmap?, ru: Boolean, modifier: Modifier) {
    val description = if (ru) "QR с адресом токена" else "QR token address"
    // This whole surface stays outside the moving layers. Preserve ZXing's
    // quiet zone and use nearest sampling so the modules have clean edges.
    Box(modifier.aspectRatio(1f).clip(RoundedCornerShape(14.dp)).background(Color.White).padding(6.dp)) {
        if (code == null) {
            Label(if (ru) "Готовим QR…" else "Preparing QR…", 14, 800, Soft, Modifier.align(Alignment.Center))
        } else Image(code, description, Modifier.fillMaxSize().testTag("mint-code").graphicsLayer {},
            filterQuality = FilterQuality.None)
    }
}

@Composable
internal fun MintPass(
    id: MintIdentity, pet: Pet, art: PassArtwork, ru: Boolean, motionEnabled: Boolean,
    buzz: () -> Unit, modifier: Modifier = Modifier
) {
    val window = LocalWindowInfo.current.containerSize
    val height = with(LocalDensity.current) { window.height.toDp() }
    val pass = remember { PassMotion() }
    val tilt = remember { Animatable(if (motionEnabled) 1f else 0f) }
    var pulse by remember { mutableIntStateOf(0) }
    var active by remember { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        active = true
        onPauseOrDispose {
            active = false
            pass.reset()
        }
    }
    val enabled = motionEnabled && active && art.frames.isNotEmpty()
    LaunchedEffect(enabled, pulse) {
        if (!enabled) {
            pass.reset()
            tilt.snapTo(0f)
        } else {
            tilt.snapTo(1f)
            tilt.animateTo(0f, tween(PassTurnMs, easing = CubicBezierEasing(.2f, .75f, .27f, 1f)))
        }
    }
    val turn = { if (enabled) tilt.value * (1f - pass.light) - pass.focus * .34f else 0f }
    val light = { if (enabled) (pass.focus - tilt.value * (1f - pass.light)).coerceIn(-1f, 1f) else 0f }
    val strength = { if (enabled) max(pass.light, (tilt.value * 2.25f).coerceAtMost(1f)) else 0f }
    val shine = { pass.reset(); buzz(); pulse++; Unit }
    val landscape = window.width > window.height
    val radius = RoundedCornerShape(29.dp)
    BoxWithConstraints(modifier.fillMaxWidth().testTag("mint-pass").clip(radius)
        .passFoil(light, strength).padding(horizontal = 18.dp, vertical = 13.dp)) {
        if (landscape && maxWidth >= 386.dp) {
            val side = minOf(maxWidth * .46f, height * .51f, 226.dp)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(17.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    PassHeader(id, pet, ru, enabled, art, pass, turn, shine, tight = true)
                    PassAddress(id, ru)
                }
                PassCode(art.code, ru, Modifier.width(side))
            }
        } else {
            val tight = height < 745.dp || LocalDensity.current.fontScale >= 1.28f
            val side = minOf(maxWidth, if (tight) 218.dp else 255.dp)
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(7.dp)) {
                PassHeader(id, pet, ru, enabled, art, pass, turn, shine, tight)
                PassCode(art.code, ru, Modifier.width(side))
                PassAddress(id, ru)
            }
        }
    }
}
