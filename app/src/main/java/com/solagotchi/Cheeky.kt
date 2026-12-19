package com.solagotchi

import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Build
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.core.graphics.get
import app.rive.*
import kotlinx.coroutines.delay
import kotlin.math.min

internal fun Context.canPlayPip() = Build.VERSION.SDK_INT >= 29 &&
    packageManager.hasSystemFeature(PackageManager.FEATURE_VULKAN_HARDWARE_VERSION)

/** Maps Android gameplay moves to Rive pip.luau reaction IDs. */
internal fun Move.expressionId() = when (this) {
    Move.IDLE -> 0f
    Move.EAT -> 1f
    Move.TAIL -> 2f
    Move.HEART -> 3f
    Move.SLEEP -> 4f
    Move.SPIN -> 5f
    Move.WIN -> 6f
    Move.SCRATCH -> 8f
}

internal fun Mood.expressionId() = when (this) {
    Mood.BREEZE -> 0f
    Mood.SUN -> 1f
    Mood.RAIN -> 2f
    Mood.STORM -> 3f
    Mood.CURIOUS -> 4f
    Mood.NAP -> 5f
}

internal const val PipSole = 753f / 840
internal fun cheekySide(room: Float, width: Float, age: Float) =
    min(room * (1.09f + age * .108f), width * 1.1f)

/**
 * Live physics-driven Rive Pip renderer bound to a [SceneMotion] clock without per-frame recomposition.
 * Streams mood, skin, hat, growth age, 360° yaw, gaze, reaction, variant, phase and chart inspect
 * directly to the Rive ViewModelInstance on Vulkan (Android 10+), falling back to [fallback] otherwise.
 */
@Composable
internal fun RivePipStage(
    pet: Pet,
    scene: SceneMotion,
    motion: Boolean,
    visible: Boolean,
    modifier: Modifier = Modifier,
    turnOverride: (() -> Float)? = null,
    lookOverride: (() -> Float)? = null,
    reactionOverride: (() -> Float)? = null,
    phaseOverride: (() -> Float)? = null,
    fallback: @Composable () -> Unit
) {
    val file = if (motion) LocalPipRive.current else null
    val vm = if (file != null) rememberViewModelInstanceResult(file) else null
    if (file != null && vm is app.rive.Result.Success) {
        val instance = vm.value
        val curTurn by rememberUpdatedState(turnOverride)
        val curLook by rememberUpdatedState(lookOverride)
        val curReaction by rememberUpdatedState(reactionOverride)
        val curPhase by rememberUpdatedState(phaseOverride)
        LaunchedEffect(instance, pet.skin, pet.hat) {
            instance.setNumber("stage", 1f)
            instance.setNumber("skin", pet.skin.toFloat())
            instance.setNumber("hat", pet.hat.toFloat())
        }
        LaunchedEffect(instance, scene) {
            snapshotFlow { scene.time }.collect {
                instance.setNumber("mood", scene.mood.expressionId())
                instance.setNumber("age", scene.growth.coerceIn(0f, 1f))
                instance.setNumber("look", (curLook?.invoke() ?: scene.look).coerceIn(-1f, 1f))
                instance.setNumber("turn", curTurn?.invoke() ?: scene.yaw)
                instance.setNumber("reaction", curReaction?.invoke() ?: scene.action.expressionId())
                instance.setNumber("variant", (scene.variant % 3).toFloat())
                instance.setNumber("phase", (curPhase?.invoke() ?: scene.phase).coerceIn(0f, 1f))
                instance.setNumber("inspect", (scene.rise * 55f).coerceIn(0f, 1f))
            }
        }
        PipTexture(file, instance, modifier, visible && motion, fallback)
    } else {
        fallback()
    }
}

/**
 * Standalone live Rive Pip renderer for scenes without a [SceneMotion] clock (e.g. Wardrobe fitting room).
 */
@Composable
internal fun RivePip(
    pet: Pet,
    mood: Mood,
    age: Float,
    turn: () -> Float,
    look: () -> Float,
    reaction: () -> Float = { 0f },
    phase: () -> Float = { 0f },
    variant: Int = 0,
    motion: Boolean = true,
    visible: Boolean = true,
    modifier: Modifier = Modifier,
    fallback: @Composable () -> Unit = {}
) {
    val file = if (motion) LocalPipRive.current else null
    val vm = if (file != null) rememberViewModelInstanceResult(file) else null
    if (file != null && vm is app.rive.Result.Success) {
        val instance = vm.value
        val turnState by rememberUpdatedState(turn)
        val lookState by rememberUpdatedState(look)
        val reactState by rememberUpdatedState(reaction)
        val phaseState by rememberUpdatedState(phase)
        LaunchedEffect(instance, pet.skin, pet.hat, mood, age, variant) {
            instance.setNumber("stage", 1f)
            instance.setNumber("mood", mood.expressionId())
            instance.setNumber("skin", pet.skin.toFloat())
            instance.setNumber("hat", pet.hat.toFloat())
            instance.setNumber("age", age.coerceIn(0f, 1f))
            instance.setNumber("variant", (variant % 3).toFloat())
            instance.setNumber("inspect", 0f)
        }
        LaunchedEffect(instance, visible, motion) {
            if (!visible || !motion) return@LaunchedEffect
            while (true) {
                withFrameNanos {
                    instance.setNumber("turn", turnState())
                    instance.setNumber("look", lookState().coerceIn(-1f, 1f))
                    instance.setNumber("reaction", reactState())
                    instance.setNumber("phase", phaseState().coerceIn(0f, 1f))
                }
            }
        }
        PipTexture(file, instance, modifier, visible && motion, fallback)
    } else {
        fallback()
    }
}

/** Boundary between the drawing engine and the pose that covers a cold surface. */
internal typealias PipRenderer =
    @Composable (RiveFile, ViewModelInstance, Modifier, Boolean, (GetBitmapFun) -> Unit) -> Unit

internal val LocalPipRenderer = staticCompositionLocalOf<PipRenderer> {
    { file, instance, modifier, playing, available ->
        Rive(file, modifier, playing = playing, viewModelInstance = instance, fit = Fit.Contain(),
            pointerInputMode = RivePointerInputMode.PassThrough, onBitmapAvailable = available)
    }
}

/** Rive signals a readable buffer. The swap chain may still contain a clear frame.
 * Keep one visible pose until the same live surface actually contains the character. */
@Composable
private fun PipTexture(
    file: RiveFile, instance: ViewModelInstance, modifier: Modifier, playing: Boolean,
    fallback: @Composable () -> Unit
) = key(file, instance) {
    var source by remember { mutableStateOf<GetBitmapFun?>(null) }
    var ready by remember { mutableStateOf(false) }
    LaunchedEffect(source, playing) {
        val read = source ?: return@LaunchedEffect
        if (!playing || ready) return@LaunchedEffect
        // Skip the initial swap-chain rotation, then only read again if the image was empty.
        repeat(3) { withFrameNanos { } }
        var retry = 64L
        while (true) {
            val pixels = try {
                read()
            } catch (_: IllegalStateException) {
                // Texture was detached. Its replacement supplies a fresh getter.
                return@LaunchedEffect
            }
            val visible = try { pixels.hasPipPixels() } finally { pixels.recycle() }
            if (visible) {
                ready = true
                source = null
                return@LaunchedEffect
            }
            delay(retry)
            withFrameNanos { }
            retry = (retry * 2).coerceAtMost(1_000)
        }
    }
    if (!ready) fallback()
    // TextureView needs a drawable host. A zero-alpha layer can skip the update entirely.
    LocalPipRenderer.current(file, instance, if (ready) modifier else modifier.alpha(1f / 255), playing) {
        ready = false
        source = it
    }
}

/** Sparse samples on the transparent artboard. Independent of skin, pose, age and accessory. */
internal fun Bitmap.hasPipPixels(): Boolean {
    if (width < 16 || height < 16) return false
    var hits = 0
    for (y in 2..14) for (x in 2..14) {
        val pixel = this[x * width / 16, y * height / 16]
        if ((pixel ushr 24) <= 127 || (pixel and 0x00e0e0e0) == 0) continue
        if (++hits == 6) return true
    }
    return false
}
