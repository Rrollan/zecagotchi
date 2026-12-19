package com.solagotchi

import android.view.KeyEvent as AndroidKey
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.focus.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.isActive
import kotlin.math.*

private fun Garden.drive(input:RushInput) {
    if(rush.state==RoundState.Playing) {
        rush.input(input)
        tickFeedback()
    }
}

private fun Modifier.rushControls(g:Garden):Modifier {
    val session=g.rush
    return testTag("rush-field").semantics {
        contentDescription="Cove Rush"
        customActions=RushInput.entries.map {
            CustomAccessibilityAction(it.name.lowercase().replaceFirstChar(Char::uppercase)) { g.drive(it); true }
        }
    }.pointerInput(session.state) {
        if(session.state!=RoundState.Playing) return@pointerInput
        awaitEachGesture {
            val start=awaitFirstDown()
            val threshold=max(19.dp.toPx(),viewConfiguration.touchSlop*1.7f)
            while(true) {
                val p=awaitPointerEvent().changes.firstOrNull { it.id==start.id } ?:break
                if(p.isConsumed) break
                val shift=p.position-start.position
                if(max(abs(shift.x),abs(shift.y))>=threshold) {
                    p.consume()
                    g.drive(if(abs(shift.x)>abs(shift.y)) {
                        if(shift.x>0f)RushInput.RIGHT else RushInput.LEFT
                    } else if(shift.y>0f)RushInput.SLIDE else RushInput.JUMP)
                    break
                }
                if(!p.pressed) {
                    if(p.uptimeMillis-start.uptimeMillis<310L) g.drive(RushInput.JUMP)
                    break
                }
            }
        }
    }
}

@Composable
internal fun RushScreen(g:Garden) {
    val session=g.rush
    val state=session.state
    val live=state==RoundState.Playing
    val motion=systemMotionEnabled()
    val focused=LocalWindowInfo.current.isWindowFocused
    val focus=remember { FocusRequester() }
    val sheet=rushSheet()
    LifecycleResumeEffect(session) { onPauseOrDispose { session.pause() } }
    LaunchedEffect(live,focused) {
        if(!live)return@LaunchedEffect
        if(!focused) { session.pause();return@LaunchedEffect }
        focus.requestFocus()
        var last=withFrameNanos { it }
        while(isActive && session.state==RoundState.Playing) {
            val t=withFrameNanos { it }
            g.advanceRush(((t-last)*1e-9).coerceAtMost(.075))
            last=t
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize().background(Color(0xff26beff)).onPreviewKeyEvent {
        if(it.type!=KeyEventType.KeyDown || !live)return@onPreviewKeyEvent false
        when(it.nativeKeyEvent.keyCode) {
            AndroidKey.KEYCODE_DPAD_LEFT ->g.drive(RushInput.LEFT)
            AndroidKey.KEYCODE_DPAD_RIGHT ->g.drive(RushInput.RIGHT)
            AndroidKey.KEYCODE_DPAD_UP,AndroidKey.KEYCODE_SPACE->g.drive(RushInput.JUMP)
            AndroidKey.KEYCODE_DPAD_DOWN->g.drive(RushInput.SLIDE)
            else->return@onPreviewKeyEvent false
        }
        true
    }.focusRequester(focus).focusable(live)) {
        val camera=remember(constraints.maxWidth,constraints.maxHeight) {
            Pier(constraints.maxWidth.toFloat(),constraints.maxHeight.toFloat())
        }
        val width=maxWidth
        val height=maxHeight
        val compact=height<650.dp || width<356.dp || LocalDensity.current.fontScale>1.19f
        val wide=width>height
        val fill=Modifier.matchParentSize()
        val stage=state==RoundState.Ready || state==RoundState.Result
        val zoom=animateFloatAsState(if(stage)1f else 0f,if(motion)tween(420) else snap(),label="Pier camera")
        val size=with(LocalDensity.current){ min(568f,camera.body*1.12f).toDp() }
        Box(fill.rushControls(g)) {
            RushStage(session,g.p,camera,motion,zoom,Modifier.matchParentSize()) {
                PierFallback(session,camera,motion,sheet,zoom,Modifier.matchParentSize())
                LimeLayer(g.p,focused,Modifier.requiredSize(size).graphicsLayer {
                    val r=session.frame
                    val u=zoom.value
                    val from=camera.pipX(r)
                    transformOrigin=TransformOrigin(.5f,Sole)
                    translationX=from+(camera.w*.5f-from)*u-this.size.width*.5f
                    translationY=camera.feet-camera.lift(r,motion,PipAge.stride(Growth.at(g.p.xp).shape))*(1f-u)-camera.h*.042f*u-this.size.height*Sole
                    scaleX=camera.body*(1f+u*.43f)/this.size.width
                    scaleY=scaleX
                }) { session.racePose(g.p,zoom.value,motion) }
            }
        }
        if(live && !wide) {
            // Read the meter here only when the instruction changes. Counting
            // metres must not recompose the camera, gestures and render surface.
            val hint by remember(session) {
                derivedStateOf {
                    val streak = session.streak
                    if (streak > 0 && streak % 5 == 0) "Perfect ×$streak  ·  Magnet!" else when(session.distance) {
                        in 9..23 -> "Swipe right  →"
                        in 34..46 -> "↑  Jump"
                        in 55..69 -> "↓  Slide"
                        in 78..92 -> "←  Swipe left"
                        else -> ""
                    }
                }
            }
            if (hint.isNotEmpty()) Label(hint,17,900,snow,
                Modifier.align(Alignment.BottomCenter).padding(bottom=height*.076f).background(ArcadeNavy.copy(.88f),CircleShape)
                    .padding(horizontal=18.dp,vertical=9.dp))
        }
        if(!live) Box(fill.background(Brush.verticalGradient(
            0f to Color(0x99122154),.44f to Color.Transparent,.72f to Color.Transparent,1f to Color(0xf5101434))))
        if(state==RoundState.Paused) Box(fill.background(ArcadeNavy.copy(.51f)))
        Box(fill.safeDrawingPadding().padding(horizontal=16.dp,vertical=8.dp)) {
            if(live) {
                RushHud(g,sheet,compact)
            } else {
                Box(Modifier.align(Alignment.TopStart).size(48.dp).background(ArcadeNavy.copy(.74f),CircleShape)
                    .semantics { contentDescription="Back to games" }.testTag("rush-leave")
                    .terraceClick(motion){g.leaveRush()},contentAlignment=Alignment.Center) {
                    Symbol(TerraceIcon.NEXT,24,snow,90f)
                }
                val over=state==RoundState.Result
                val pause=state==RoundState.Paused
                val title=when { pause->"Paused"; over->"${session.distance} m";else->"Cove Rush" }
                val sub=when {
                    pause->"${session.distance} m  ·  ${session.coins} coins"
                    over->(if(session.record)"New best!" else "Best ${session.best} m")+"  ·  ${session.coins} coins"
                    else->"Best  ${session.best} m"
                }
                Column(Modifier.align(Alignment.TopCenter).padding(top=if(wide)0.dp else height*.053f),
                    horizontalAlignment=Alignment.CenterHorizontally) {
                    val titleSize=(min(if(wide)36f else 51f,width.value*.124f)/LocalDensity.current.fontScale).toInt()
                    Box(Modifier.rotate(if(motion) -3f else 0f)) {
                        Label(title,titleSize,900,ArcadeNavy,Modifier.offset(y=5.dp))
                        Label(title,titleSize,900,Color(0xffb45d1b),Modifier.offset(y=2.dp))
                        Label(title,titleSize,900,Color(0xffffdf51))
                    }
                    Label(sub,14,900,snow,Modifier.padding(top=9.dp).background(ArcadeNavy.copy(.76f),CircleShape)
                        .padding(horizontal=16.dp,vertical=6.dp))
                }
                val bottom=if(wide)Alignment.BottomEnd else Alignment.BottomCenter
                Column(Modifier.align(bottom).widthIn(max=if(wide)230.dp else 430.dp).fillMaxWidth()
                    .padding(bottom=5.dp),verticalArrangement=Arrangement.spacedBy(9.dp),
                    horizontalAlignment=Alignment.CenterHorizontally) {
                    if(!over && !wide && !compact) Label("5 clean dodges unlock a magnet",14,850,MoonMilk,
                        Modifier.fillMaxWidth(),center=true)
                    if(!over && !wide) Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceEvenly) {
                        for((art,text) in listOf(JettyItem.CRATE to "↔ Dodge",JettyItem.COOLER to "↑ Jump",JettyItem.GATE to "↓ Slide")) {
                            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(4.dp)) {
                                Canvas(Modifier.size(if(compact)23.dp else 29.dp)) { prop(sheet,art,center,this.size.width) }
                                Label(text,if(compact)12 else 15,900,snow)
                            }
                        }
                    }
                    if(over) Label(when {
                        session.xp>0 -> "Quest complete  +${session.xp} XP"
                        "play" !in g.p.done -> "Collect $RushGoal coins for today’s quest"
                        else -> "Daily quest complete"
                    },14,900,MoonMilk,center=true)
                    val label=when {pause->"Resume";over->"Run again";else->"Run"}
                    Box(Modifier.fillMaxWidth().testTag("rush-start").terraceClick(motion) {g.buzz();session.start()}
                        .background(Color(0xffed891d),CircleShape).padding(bottom=5.dp)
                        .background(Butter,CircleShape).heightIn(min=if(compact)47.dp else 55.dp),
                        contentAlignment=Alignment.Center) {
                        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(7.dp)) {
                            Symbol(TerraceIcon.PLAY,20,Ink)
                            Label(label,18,900,Ink)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RushHud(g:Garden, sheet:ImageBitmap,compact:Boolean) {
    val r=g.rush
    val motion=systemMotionEnabled()
    Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp),verticalAlignment=Alignment.CenterVertically) {
            Row(Modifier.background(ArcadeNavy.copy(.74f),CircleShape).padding(horizontal=10.dp,vertical=8.dp),
                horizontalArrangement=Arrangement.spacedBy(1.dp),verticalAlignment=Alignment.CenterVertically) {
                val d=if(compact)22.dp else 27.dp
                for(i in 0..2) QuestArt(Toy.HEART,Modifier.size(d).alpha(if(r.lives>i)1f else .3f))
            }
            DistanceLabel(r,compact,Modifier.weight(1f))
            Row(Modifier.background(ArcadeNavy.copy(.74f),CircleShape).padding(horizontal=9.dp,vertical=6.dp),
                verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(4.dp)) {
                Canvas(Modifier.size(28.dp)){prop(sheet,JettyItem.COIN,center,size.width)}
                Label("${r.coins}",16,900,snow)
            }
            Box(Modifier.size(48.dp).testTag("rush-pause").background(ArcadeNavy.copy(.74f),CircleShape)
                .semantics { contentDescription="Pause" }.terraceClick(motion) { r.pause() },
                contentAlignment=Alignment.Center) {
                Canvas(Modifier.size(21.dp)) {
                    for(i in intArrayOf(1,2))drawLine(snow,Offset(size.width*i/3,3.dp.toPx()),
                        Offset(size.width*i/3,size.height-3.dp.toPx()),4.dp.toPx(),StrokeCap.Round)
                }
            }
        }
        if(r.bonus>0 || r.shield) Row(Modifier.background(ArcadeNavy.copy(.72f),CircleShape)
            .padding(horizontal=9.dp,vertical=5.dp),verticalAlignment=Alignment.CenterVertically) {
            if(r.shield)Canvas(Modifier.size(30.dp)) {prop(sheet,JettyItem.SHIELD,center,size.width)}
            if(r.bonus>0) {
                Canvas(Modifier.size(28.dp)){prop(sheet,JettyItem.MAGNET,center,size.width)}
                Label("${r.bonus}s",14,900,snow)
            }
        }
    }
}


@Composable
private fun DistanceLabel(session:RushSession, compact:Boolean, modifier:Modifier) {
    Label("${session.distance} m",if(compact)16 else 21,900,snow,modifier,center=true)
}
