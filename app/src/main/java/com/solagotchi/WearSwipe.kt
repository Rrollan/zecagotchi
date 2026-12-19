package com.solagotchi

import android.content.SharedPreferences
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.min

private val coatRequirements = intArrayOf(0, 0, 0, 25, 75, 100)
private val hatRequirements = intArrayOf(0, 50, 15, 100, 0)
internal const val WearThreshold = .75f

internal data class Look(val skin: Int, val hat: Int) {
    init {
        require(skin in coatRequirements.indices && hat in hatRequirements.indices)
    }
    val id get() = skin * hatRequirements.size + hat
    fun preview(pet: Pet) = pet.copy(skin = skin, hat = hat)

    companion object {
        fun from(pet: Pet) = Look(pet.skin.coerceIn(coatRequirements.indices), pet.hat.coerceIn(hatRequirements.indices))
        fun restore(id: Int) = Look(id / hatRequirements.size, id % hatRequirements.size)
    }
}

internal data class WearAccess(val xp: Int, val skr: Boolean, val dj: Boolean, val genesis:Boolean=false) {
    fun skinXp(index: Int) = if ((index == 4 && skr) || (index == 5 && genesis)) 0 else coatRequirements[index]
    fun hatXp(index: Int) = hatRequirements[index]
    fun canUseSkin(index: Int) = xp >= skinXp(index)
    fun canUseHat(index: Int) = if (index == 4) dj else xp >= hatXp(index)
    fun allows(look: Look) = canUseSkin(look.skin) && canUseHat(look.hat)

    companion object {
        fun resolve(
            xp: Int, wallet: WalletUiState, reportOwner: String?, watch: String?, holding: Boolean, bond: String?
        ): WearAccess {
            val connected = wallet.address?.takeIf { it.isNotBlank() && !wallet.isLoading }
            val tracked = connected != null && connected == reportOwner && connected == watch
            return WearAccess(xp, tracked && holding, connected != null && connected == bond)
        }
    }
}

internal sealed interface WearResult {
    data class Worn(val changed: Boolean) : WearResult
    data class Locked(val access: WearAccess) : WearResult
    data object Failed : WearResult
}

/** Only inspect existing access. Selecting a locked accessory never initiates a wallet action. */
internal class WearStore(
    private val prefs: SharedPreferences,
    private val wallet: () -> WalletUiState,
    private val reportOwner: () -> String?
) {
    private companion object { val lock = Mutex() }

    fun access(state: WalletUiState, owner: String?) = WearAccess(
        prefs.getInt("xp",0), prefs.getBoolean("detective",false),
        prefs.getInt("stories",0)>0, prefs.getInt("stories",0)>=3
    )

    suspend fun wear(look: Look): WearResult = withContext(Dispatchers.IO) {
        lock.withLock {
            val latestOwner = reportOwner()
            val fresh = access(wallet(), latestOwner)
            if (!fresh.allows(look)) return@withLock WearResult.Locked(fresh)
            val oldSkin = prefs.getInt("skin", 0)
            val oldHat = prefs.getInt("hat", 0)
            val hadSkin = prefs.contains("skin")
            val hadHat = prefs.contains("hat")
            if (look.skin == oldSkin && look.hat == oldHat) return@withLock WearResult.Worn(false)
            // Never serialize a preview Pet. XP, quests, settings and widget feeds can change while trying it on.
            val editor = prefs.edit().putInt("skin", look.skin).putInt("hat", look.hat)
            if (editor.commit()) {
                WearResult.Worn(true)
            } else {
                prefs.edit(commit = true) {
                    if (hadSkin) putInt("skin", oldSkin) else remove("skin")
                    if (hadHat) putInt("hat", oldHat) else remove("hat")
                }
                WearResult.Failed
            }
        }
    }
}

internal fun wearProgress(start: Float, distance: Float, width: Float, height: Float): Float {
    val travel = width - height
    if (travel <= 0f || !travel.isFinite() || !start.isFinite() || !distance.isFinite()) return 0f
    return (start + distance / travel).coerceIn(0f, 1f)
}

@Composable
internal fun Modifier.wearGesture(
    handle: CollectionPull, motion: Boolean, buzz: () -> Unit, wear: () -> Unit
) = followPull(handle, motion, WearThreshold, buzz, wear,
    grip = { x, width, height, progress ->
        abs(x - (height * .5f + (width - height) * progress)) <= height * .61f
    }, advance = ::wearProgress)

private val TrackInk = Color(0xff6741df)

@Composable
internal fun WearSwipe(
    look: Look, ru: Boolean, saving: Boolean, worn: Boolean, motion: Boolean,
    buzz: () -> Unit, wear: () -> Unit
) {
    val handle = remember(look) { CollectionPull() }
    val finish = remember(look) { Animatable(0f) }
    val flash = remember(look) { Animatable(0f) }
    val scope = rememberCoroutineScope()
    var foreground by remember { mutableStateOf(false) }
    LifecycleResumeEffect(handle) {
        foreground = true
        onPauseOrDispose {
            foreground = false
            handle.pull(if (worn) 1f else 0f)
        }
    }
    val animated = foreground && motion
    LaunchedEffect(handle, saving, worn, animated) {
        handle.settle(scope, animated, if (saving || worn) 1f else 0f)
        if (!worn) finish.snapTo(0f)
        else if (!animated) finish.snapTo(1f)
        else finish.animateTo(1f, tween(350, easing = LinearEasing))
    }

    val dragging by remember(handle) { derivedStateOf { handle.progress >= WearThreshold } }
    val ready = dragging || saving || worn
    val check = animateFloatAsState(
        if (ready) 1f else 0f,
        if (!animated) snap() else if (ready) tween(162, easing = LinearOutSlowInEasing) else tween(103),
        label = "Release to wear"
    )
    LaunchedEffect(handle, ready, animated) {
        flash.snapTo(0f)
        if (animated && ready) flash.animateTo(1f, tween(320, easing = LinearOutSlowInEasing))
    }
    val prompt = when {
        worn -> if (ru) "Надето" else "Look saved"
        saving -> if (ru) "Сохраняем…" else "Saving…"
        dragging -> if (ru) "Отпусти" else "Release"
        else -> if (ru) "Сдвинь вправо" else "Slide to wear"
    }
    val active = !saving && !worn && foreground
    val semanticsLabel = if (ru) "Надеть выбранный образ" else "Wear this look"
    val large = LocalDensity.current.fontScale > 1.3f
    val drag = if (active) Modifier.wearGesture(handle, motion, buzz, wear) else Modifier
    val height = if (large) 68.dp else 62.dp
    Box(Modifier.fillMaxWidth().height(height).testTag("wear-swipe")
        .clip(CircleShape).background(TrackInk)
        .trackLight({ handle.progress }, { check.value }, { flash.value }, { finish.value }, worn)
        .then(drag)
        .clearAndSetSemantics {
            contentDescription = semanticsLabel
            stateDescription = prompt
            role = Role.Button
            if (active) onClick { buzz(); wear(); true } else disabled()
            if (worn || saving) liveRegion = LiveRegionMode.Polite
        }, contentAlignment = Alignment.Center) {
        // Leave a clear area around the moving thumb, including at large font scales.
        val left = if (ready) 13.dp else height
        val right = if (saving || worn) height else if (dragging) height + 45.dp else 48.dp
        Label(prompt, if (large) 14 else 16, 900, if (ready) DuoGreenTint else Color.White,
            Modifier.padding(start = left, end = right).graphicsLayer {
                val progress = handle.progress
                alpha = when {
                    worn || saving -> 1f
                    progress >= WearThreshold -> (.8f + progress - WearThreshold).coerceAtMost(1f)
                    else -> (1f - progress * 5.6f).coerceAtLeast(0f)
                }
            }, center = true)
    }
}

/** The highlight follows the thumb. Only a completed save sweeps the entire edge. */
private fun Modifier.trackLight(
    value: () -> Float, check: () -> Float, burst: () -> Float, finish: () -> Float, worn: Boolean
) = drawWithCache {
    val w = size.width
    val h = size.height
    val r = h * .5f
    val inset = 1.dp.toPx()
    val rail = CornerRadius(r - inset)
    val origin = Offset(inset, inset)
    val track = Size(w - inset * 2, h - inset * 2)
    val edge = Stroke(2.dp.toPx())
    val face = r - 7.dp.toPx()
    val lip = 3.5.dp.toPx()
    val stroke = 3.25.dp.toPx()
    val inner = Stroke(1.dp.toPx())
    val halo = Brush.radialGradient(listOf(Color(0xffe1d6ff).copy(.78f), Color.Transparent), Offset.Zero, h * 1.2f)
    val band = Brush.horizontalGradient(
        listOf(Color.Transparent, DuoGreen.copy(.13f), Color(0xffe1d6ff).copy(.55f)), -w * .78f, 0f)
    val sweep = Brush.horizontalGradient(listOf(Color.Transparent, Color(0xffe1d6ff), snow, Color(0xffe1d6ff), Color.Transparent),
        -.22f * w, .22f * w)
    val gloss = Brush.verticalGradient(listOf(Color.White, Color(0xffefeaff)), r - face, r + face)
    val low = Color(0xff4f2bb5)
    val top = Offset(0f, r - lip * .5f)
    val base = Offset(0f, r + lip * .5f)
    val tip = Offset(w - r * .77f, r)
    onDrawBehind {
        val p = value()
        val x = r + (w - h) * p
        val done = finish()
        val light = burst()
        val morph = check().coerceIn(0f, 1f)
        val tint = lerp(Color(0xff7652ed), Color(0xffe1d6ff), if (worn) 1f else (p + morph * .23f).coerceAtMost(1f))
        drawRoundRect(tint, origin, track, rail, style = edge)
        if (!worn && p < 1f) {
            val fade = ((1f - p) * 2.3f).coerceAtMost(1f)
            for (i in 0..2) {
                val point = tip - Offset(r * .26f * i, 0f)
                for (sign in -1..1 step 2) {
                    drawLine(Color(0xffe1d6ff), point, point + Offset(-r * .13f, r * .15f * sign),
                        1.7.dp.toPx(), StrokeCap.Round, alpha = fade * (.86f - i * .25f))
                }
            }
        }
        translate(x, 0f) {
            drawRect(band, Offset(-w * .78f, 0f), Size(w * .78f, h), alpha = min(p * 5f, 1f))
            translate(0f, r) {
                drawCircle(halo, h * 1.2f, Offset.Zero, alpha = .31f + .44f * morph)
                if (light > 0f && light < 1f) {
                    val fade = 1f - light
                    drawCircle(Color(0xffe1d6ff), face + r * 1.3f * light, Offset.Zero, fade * .8f, style = edge)
                    for (i in 0..5) {
                        val a = Offset(1f, (i % 3 - 1) * .42f) * if (i < 3) 1f else -1f
                        val from = a * (face + r * .91f * light)
                        drawLine(Color(0xffe1d6ff), from, from + a * (.36f * r * fade), inset * 2.3f,
                            StrokeCap.Round, alpha = fade)
                    }
                }
            }
            drawCircle(low, face, base)
            drawCircle(gloss, face, top)
            drawCircle(Color.White, face, top, style = inner)
            val start = top + Offset(-.30f * r, -.01f * r)
            val elbow = top + Offset((.30f - .38f * morph) * r, .22f * morph * r)
            val end = top + Offset((.04f + .30f * morph) * r, -.265f * r)
            val leg = top + Offset((.04f - .12f * morph) * r, (.265f - .045f * morph) * r)
            // The dark mark stays legible on the light thumb.
            for (i in 0..1) {
                val width = if (i == 0) stroke + 2f * inset else stroke
                val ink = if (i == 0) Color.Transparent else low
                drawLine(ink, start, elbow, width, StrokeCap.Round)
                drawLine(ink, elbow, end, width, StrokeCap.Round)
                if (morph < 1f) drawLine(ink, elbow, leg, width, StrokeCap.Round, alpha = 1f - morph)
            }
        }
        if (done > .001f && done < .999f) {
            val shift = (-.3f + done * 1.6f) * w
            translate(shift, 0f) {
                drawRoundRect(sweep, Offset(inset - shift, inset), track, rail, style = edge)
            }
        }
    }
}
