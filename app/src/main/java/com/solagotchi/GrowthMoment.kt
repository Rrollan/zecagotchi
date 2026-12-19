package com.solagotchi

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlin.math.*

/** A visual reward only. Leaving the screen never changes XP or repeats a grant. */
@Composable
internal fun GrowthMoment(g: Garden, scene: SceneMotion, enabled: Boolean, visible: Boolean, modifier: Modifier) {
    val stage = Growth.at(g.p.xp)
    val previous = g.lastHomeAge
    var milestone by remember { mutableStateOf<Growth?>(null) }
    val phase = remember { Animatable(0f) }
    LaunchedEffect(stage,visible,enabled) {
        milestone = null
        if (!visible) return@LaunchedEffect
        g.lastHomeAge = stage
        if (stage.ordinal <= previous.ordinal) return@LaunchedEffect
        phase.snapTo(if (enabled) 0f else .55f)
        try {
            if (enabled) {
                // Finish the bite or high-five before the new body takes the stage.
                scene.showGrowth(previous,stage,0f)
                if(scene.action != Move.IDLE) delay(610)
            }
            milestone = stage
            var landed = false
            if (enabled) {
                phase.animateTo(1f,tween(2230, easing=LinearEasing)) {
                    val u=(value*2.23f/GrowthBeat.length).coerceIn(0f,1f)
                    scene.showGrowth(previous,stage,u)
                    if (!landed && u>=.51f) { g.tickFeedback(); landed=true }
                }
            } else delay(2050)
        } finally {
            scene.endGrowth()
            milestone = null
        }
    }
    val age = milestone ?: return
    Box(modifier,contentAlignment=Alignment.Center) {
        if (enabled) Canvas(Modifier.matchParentSize()) {
            val r = size.minDimension
            val progress = ((phase.value-.15f)/.85f).coerceIn(0f,1f)
            bloomBurst(progress,center.x,size.height*.87f,r)
            for (i in 0 until 22) {
                val u = (progress*1.4f - (i%5)*.045f).coerceIn(0f,1f)
                val fade = sin(u*PI.toFloat()).coerceAtLeast(0f)
                if (fade<.01f) continue
                val sign = if (i%2 == 0) 1f else -1f
                val x = center.x + sign*r*(.14f + .26f*(1f-(1f-u).pow(3)) + .07f*sin(i*13f+u*4f))
                val y = size.height*(.89f-(.37f+.036f*(i%11))*4f*u*(1f-u))
                val point=Offset(x,y)
                val ray=Offset(cos(u*5+i),sin(u*5+i)) * (r*.019f*fade)
                val tint=when (i%3) { 0 -> Color.White; 1 -> Butter; else -> Mint }
                drawLine(tint,point-ray,point+ray,3.dp.toPx()*fade,StrokeCap.Round)
                if (i%3 != 2) {
                    val cross=Offset(ray.y,-ray.x)*.72f
                    drawLine(tint,point-cross,point+cross,2.dp.toPx()*fade,StrokeCap.Round)
                }
            }
        }
        Row(Modifier.align(Alignment.BottomCenter).padding(bottom=5.dp)
            .graphicsLayer {
                val u=phase.value
                alpha=GeckoPose.pulse(u,.26f,.4f,.82f,1f)
                scaleX=.78f+.22f*alpha+.055f*GeckoPose.pulse(u,.32f,.39f,.4f,.47f)
                scaleY=scaleX
                translationY=(1f-alpha)*14.dp.toPx()
            }
            .shadow(7.dp,CircleShape).background(Cream,CircleShape).border(1.dp,Color.White,CircleShape)
            .padding(horizontal=14.dp,vertical=8.dp)
            .semantics(mergeDescendants=true) { liveRegion=LiveRegionMode.Polite },
            verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(7.dp)) {
            Glyph("star",20)
            Label(g.l("New stage","Новый возраст")+" · "+age.title(g.ru),15,900,Ink)
        }
    }
}
