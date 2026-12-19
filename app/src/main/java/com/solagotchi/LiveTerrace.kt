package com.solagotchi

import android.graphics.SurfaceTexture
import android.view.Surface
import android.view.TextureView
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.sin

/** A surface belongs to one Home composition. EGL and portraits share the same GL thread. */
internal class TerraceWindow(val texture: SurfaceTexture, val width: Int, val height: Int) {
    val performance = Performance()
    val surface = Surface(texture)
    @Volatile var viewportWidth = width
    @Volatile var viewportHeight = height
    var target: android.opengl.EGLSurface? = null
    @Volatile var closed = false
        private set

    fun close() {
        if (closed) return
        closed = true
        Stage.worker.executor.execute {
            Stage.detach(this)
            surface.release()
            texture.release()
        }
    }
}

internal class LiveTerrace : TextureView.SurfaceTextureListener {
    var window by mutableStateOf<TerraceWindow?>(null)
        private set
    var ready by mutableStateOf(false)
    var unsupported by mutableStateOf(false)
    var room by mutableFloatStateOf(0f)
    var floor = 0f

    override fun onSurfaceTextureAvailable(t: SurfaceTexture, w: Int, h: Int) {
        window = TerraceWindow(t, w, h)
    }
    override fun onSurfaceTextureSizeChanged(t: SurfaceTexture, w: Int, h: Int) {
        // The producer resizes the existing EGL window automatically.
        window?.let { if (it.texture === t) { it.viewportWidth = w; it.viewportHeight = h } }
    }
    override fun onSurfaceTextureDestroyed(t: SurfaceTexture): Boolean {
        val old = window ?: return true
        if (old.texture !== t) return true
        ready = false
        window = null
        old.close()
        return false
    }
    override fun onSurfaceTextureUpdated(t: SurfaceTexture) { if (!ready && window?.texture === t) ready = true }

    suspend fun draw(surface: TerraceWindow, p: Pet, scene: SceneMotion, motion: Boolean): Boolean {
        val span = terraceSpan(surface.viewportWidth.toFloat(), room, scene.growth, p.hat)
        val hop = scene.terraceHop(motion)
        val lift = hop * availableJump(room, span, headroom(scene.growth, p.hat))
        val radius = span * (1f - hop * JumpDepth)
        val base = floor - lift * span
        val mood = scene.mood
        val time = scene.time
        val move = scene.action
        val phase = scene.phase
        val look = scene.look
        val yaw = scene.yaw
        val growth = scene.growth
        return withContext(Stage.worker) {
            surface.closed || Stage.present(surface, radius, base, p, LimePose(time,mood,move,phase,look,yaw,growth,scene.variant,bloom=scene.bloom))
        }
    }
}

internal fun SceneMotion.terraceHop(enabled: Boolean) = when {
    !enabled -> 0f
    bloom>=0f -> GrowthBeat.hop(bloom)
    action != Move.IDLE -> lift
    inspecting -> rise
    mood == Mood.SUN -> max(0f, sin(4.14f * time)) * .018f
    else -> 0f
}

@Composable
internal fun LiveLayer(live: LiveTerrace, modifier: Modifier) {
    AndroidView(modifier = modifier, factory = { context ->
        TextureView(context).apply {
            isOpaque = false
            importantForAccessibility = android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO
            surfaceTextureListener = live
        }
    })
}
