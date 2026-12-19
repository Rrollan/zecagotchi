package com.solagotchi

import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.os.Build
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.unit.*
import app.rive.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.*

/** Shared Vulkan Rive worker and preloaded assets for both Pip and interactive controls. */
internal val LocalTide = staticCompositionLocalOf<RiveFile?> { null }
internal val LocalControls = staticCompositionLocalOf<RiveFile?> { null }
internal val LocalPipRive = staticCompositionLocalOf<RiveFile?> { null }

// VkMakeApiVersion(0, 1, 2, 0) as used by android.hardware.vulkan.version.
private const val Vulkan12 = (1 shl 22) or (2 shl 12)

// The ranchu Vulkan 1.1 driver can crash inside Rive's native command server at startup.
// Select GLES before creating the worker. Native SIGSEGV is outside Kotlin's exception handling.
internal fun pipBackend(hardware: String, hasVulkan12: Boolean): RenderBackend =
    if (hardware == "ranchu" && !hasVulkan12) RenderBackend.OpenGL else RenderBackend.Vulkan

// A stage is present even while its two resources are loading or the backend is unavailable.
private val LocalStageOwner = staticCompositionLocalOf { false }

@Composable
internal fun RiveStage(motion: Boolean, island:Boolean=false, content: @Composable () -> Unit) {
    val context = LocalContext.current.applicationContext
    val backend = remember(context, motion) {
        if (!motion || !context.canPlayPip()) return@remember null
        try {
            app.rive.runtime.kotlin.core.Rive.init(context)
            pipBackend(Build.HARDWARE, context.packageManager.hasSystemFeature(
                PackageManager.FEATURE_VULKAN_HARDWARE_VERSION, Vulkan12
            ))
        } catch (e: LinkageError) {
            android.util.Log.w("Cove", "Rive unavailable", e)
            null
        } catch (e: RuntimeException) {
            android.util.Log.w("Cove", "Rive initialization failed", e)
            null
        }
    }
    val worker = backend?.let { rememberRiveWorkerOrNull(renderBackend = it) }
    val tide = worker?.takeIf { island }?.let { rememberRiveFile(RiveFileSource.RawRes.from(R.raw.tide), it) }
    val controls = worker?.takeUnless { island }?.let { rememberRiveFile(RiveFileSource.RawRes.from(R.raw.cove_controls), it) }
    CompositionLocalProvider(
        LocalStageOwner provides true,
        LocalTide provides (tide as? app.rive.Result.Success)?.value,
        LocalControls provides (controls as? app.rive.Result.Success)?.value,
    ) { content() }
}

@Composable
internal fun CoveControls(motion: Boolean, content: @Composable () -> Unit) {
    // A file becoming available must not move the subtree to a new call site mid-gesture.
    // Standalone previews can still supply their own stage.
    if (LocalStageOwner.current) content()
    else RiveStage(motion, content=content)
}

@Composable
internal fun CoveIcon(
    item: TerraceItem, art: ImageBitmap?, scene: SceneMotion, actions: TerraceActions,
    motion: Boolean, modifier: Modifier
) {
    fun progress(): Float = when {
        item == TerraceItem.FEED && scene.eating -> (scene.feedingTime / .52f).coerceIn(0f, 1f)
        actions.pending == item -> actions.progress(scene.time)
        else -> 0f
    }
    val file = LocalControls.current
    val vm = if (file != null) rememberViewModelInstanceResult(file) else null
    if (file != null && vm is app.rive.Result.Success) {
        val instance = vm.value
        LaunchedEffect(instance, item, scene, actions) {
            instance.setNumber("item", item.ordinal.toFloat())
            snapshotFlow { progress() }.collect { instance.setNumber("phase", it) }
        }
        // The clock lives in Compose. Pause idle artboards and still accept binding updates.
        val active = actions.inMotion(item) || (item == TerraceItem.FEED && scene.eating)
        Rive(
            file, modifier, playing = motion && active, viewModelInstance = instance, fit = Fit.Contain(),
            pointerInputMode = RivePointerInputMode.PassThrough
        )
    } else {
        val res = LocalResources.current
        val atlas by produceState<ImageBitmap?>(null, res, item, motion) {
            if (!motion) return@produceState
            val id = when (item) {
                TerraceItem.FEED -> R.drawable.cove_feed
                TerraceItem.PLAY -> R.drawable.cove_play
                TerraceItem.DROPS -> R.drawable.cove_drops
            }
            value = withContext(Dispatchers.Default) { BitmapFactory.decodeResource(res, id).asImageBitmap() }
        }
        val sheet = atlas
        if (motion && sheet != null) {
            Canvas(modifier) {
                val side = sheet.width / 4
                val index = (progress() * 15).roundToInt()
                drawImage(
                    sheet, srcOffset = IntOffset(index % 4 * side, index / 4 * side),
                    srcSize = IntSize(side, side), dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
                    filterQuality = FilterQuality.Medium
                )
            }
        } else if (art != null) Image(art, null, modifier)
    }
}

@Composable
internal fun CoveBackdrop(scene: SceneMotion, night: Boolean, modifier: Modifier) {
    val res = LocalResources.current
    val image by produceState<ImageBitmap?>(null, res, night) {
        value = withContext(Dispatchers.Default) {
            BitmapFactory.decodeResource(res, if (night) R.drawable.cove_night else R.drawable.cove_day).asImageBitmap()
        }
    }
    val paper = if (night) NightSea else CovePaper
    val sky = if (night) Color(0xff191344) else CovePaper
    Box(modifier.background(paper).graphicsLayer().drawWithCache {
        val art = image
        val ratio = if (art == null) .8f else art.width.toFloat() / art.height
        val ground = if (night) .726f else .835f
        val h = size.height
        val w = size.width
        val height = max(h * .55f, min(w * 1.04f / ratio, h * .88f))
        val width = height * ratio
        val top = h * MatY - height * ground
        val bounds = IntSize(width.roundToInt(), height.roundToInt())
        val fade = Brush.verticalGradient(0f to sky, .12f to sky, .255f to sky.copy(0f), .572f to paper.copy(0f), .65f to paper)
        val edges = if (width < w) Brush.horizontalGradient(
            0f to sky, (.55f - .5f * width / w) to sky,
            (.61f - .5f * width / w) to sky.copy(0f), (.39f + .5f * width / w) to sky.copy(0f), (.45f + .5f * width / w) to sky, 1f to sky
        ) else null
        onDrawBehind {
            if (art != null) drawImage(
                art, dstOffset = IntOffset(((w - width) / 2 + scene.backdropOffset * w * .013f).roundToInt(), top.roundToInt()),
                dstSize = bounds, filterQuality = FilterQuality.Medium
            )
            edges?.let { drawRect(it) }
            drawRect(fade)
            val t = scene.time
            for (i in 0..13) {
                val a = (t * .36f + .37f * i) % 1
                val x = (.5f + (if (i % 2 == 0) -1 else 1) * (.29f + .17f * ((i * 17 % 13) / 13f)) + .021f * sin(t * 1.35f + i)) * w
                val y = top + height * ((if (night) .57f else .584f) + .125f * (i % 6) / 6)
                val radius = (.012f + .013f * (i % 3)) * w
                drawLine(Color.White.copy(.55f * sin(a * PI.toFloat())), Offset(x - radius / 2, y), Offset(x + radius / 2, y), 1.5.dp.toPx(), StrokeCap.Round)
            }
        }
    })
}

internal fun actionColors(item: TerraceItem, night: Boolean): Pair<Color, Color> = when {
    night -> Color(0xff3a2869) to Color(0xff281951)
    item == TerraceItem.FEED -> Color(0xffffe7d8) to Color(0xffffbda5)
    item == TerraceItem.PLAY -> Color(0xffefdfff) to Color(0xffd5aeff)
    else -> Color(0xffffefae) to Color(0xffffd566)
}
