package com.solagotchi

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.painterResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.withContext

internal data class LimePose(val time:Float, val mood:Mood, val action:Move, val phase:Float,
                             val look:Float, val yaw:Float, val growth:Float,
                             val variant:Int=0, val focus:Float=0f, val watch:Float=0f,
                             val moodPower:Float=1f, val still:Boolean=false, val stride:Float=0f,
                             val reaching:Float=0f, val target:Float=0f, val catching:Boolean=false,
                             val running:Boolean=false, val flight:Float=0f, val sliding:Float=0f,
                             val cadence:Float=0f, val landing:Float=0f, val bloom:Float=-1f)

@Composable
internal fun LimeLayer(pet:Pet, visible:Boolean, modifier:Modifier, sample:()->LimePose) {
    val live=remember { LiveTerrace() }
    val owner=LocalLifecycleOwner.current
    val state by rememberUpdatedState(sample)
    val surface=live.window
    Box(modifier) {
        if (!live.ready || live.unsupported)
            Image(painterResource(R.drawable.pip_lime),null,Modifier.fillMaxSize())
        // Let the TextureView latch a frame while the poster is visible. Zero alpha
        // can skip TextureView drawing, so keep the first pass below one alpha step.
        if (!live.unsupported) LiveLayer(live,Modifier.fillMaxSize().alpha(if (live.ready) 1f else .001f))
    }
    LaunchedEffect(surface,owner,pet.skin,pet.hat,visible) {
        if (surface==null || !visible && live.ready) return@LaunchedEffect
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            // At most one pending pose. Never build a queue of obsolete gesture events.
            snapshotFlow { state() }.conflate().collect { s ->
                if (!visible && live.ready || surface.closed) return@collect
                val ok=withContext(Stage.worker) {
                    val span=surface.viewportWidth.toFloat()
                    surface.closed || Stage.present(surface,span,span*Sole,pet,s)
                }
                if (!ok) live.unsupported=true
            }
        }
    }
}
