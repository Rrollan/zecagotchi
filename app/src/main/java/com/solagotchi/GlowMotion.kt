package com.solagotchi

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*
import kotlin.math.*

internal val GlowIce = Color(0xffc7ceff)
internal val GlowLime = Color(0xffc0ff62)
internal val GlowInk = Color(0xff14153c)
internal val GlowInkLight = Color(0xff22225a)
internal const val LiftThreshold = .68f

// Travel is measured from the original touch. A cancelled stream, extra finger,
// sideways fling or return below threshold can never commit.
internal fun liftValue(up:Float,side:Float,travel:Float): Float =
    if(!up.isFinite() || !side.isFinite() || !travel.isFinite() || travel<=0 || abs(side)>travel*.85f) 0f
    else (up/travel).coerceIn(0f,1f)

internal fun liftAccepted(progress:Float,released:Boolean,singlePointer:Boolean)=
    released && singlePointer && progress in LiftThreshold..1f

internal enum class SendPhase { Edit, Check, Review, Launch, Wallet, Pending, Done, Failed }

@Composable internal fun rememberCoveTime(enabled:Boolean):State<Float> {
    val time=remember { mutableFloatStateOf(0f) }
    val active=LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(enabled,active) {
        if(!enabled || !active) return@LaunchedEffect
        var last=withFrameNanos { it }
        while(isActive) {
            val now=withFrameNanos { it }
            time.floatValue+=((now-last)/1e9f).coerceIn(0f,.055f)
            last=now
        }
    }
    return time
}

private fun DrawScope.halo(at:Offset,r:Float,tint:Color,intensity:Float) {
    if(intensity<=.001f) return
    drawCircle(Brush.radialGradient(listOf(tint.copy(alpha=intensity.coerceAtMost(1f)),
        tint.copy(alpha=.4f*intensity),tint.copy(alpha=0f)),at,r),r,at)
}

@Composable internal fun CoveLight(phase:SendPhase, clock:State<Float>, drag:State<Float>, motion:Boolean) {
    val sending=phase==SendPhase.Launch || phase==SendPhase.Wallet || phase==SendPhase.Pending
    val finish=phase==SendPhase.Done
    val power=animateFloatAsState(if(sending)1f else if(finish).75f else 0f,
        tween(if(motion)440 else 0),label="Cove light")
    val win=animateFloatAsState(if(finish)1f else 0f,tween(if(motion)780 else 0),label="Shore ripple")
    Box(Modifier.fillMaxSize().background(Color(0xff0d0e34))) {
        Image(painterResource(R.drawable.star_lagoon),null,Modifier.fillMaxWidth().fillMaxHeight(.88f)
            .graphicsLayer { translationY = -drag.value*size.height*.023f;alpha=if(phase==SendPhase.Edit || phase==SendPhase.Check) .49f else .93f },
            contentScale=ContentScale.Crop,alignment=Alignment.BottomCenter)
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
            0f to Color(0x5508072d), .32f to Color(0x55130950), .53f to Color(0x311d1853),
            .65f to Color(0x74131b54), .76f to Color(0xe20e133c),.84f to Color(0xff101238),1f to Color(0xff0c0f32))))
        Canvas(Modifier.fillMaxSize().graphicsLayer()) {
            val w=size.width;val h=size.height
            val t=clock.value
            val pull=drag.value
            val energy=max(power.value,if(sending)1f else pull)
            if(phase==SendPhase.Edit || phase==SendPhase.Check) {
                drawRect(Brush.verticalGradient(0f to Color(0x05111941),.43f to Color(0x25131a44),
                    .56f to Color(0xd9111641),1f to Color(0xff0e1136)))
            }
            for(i in 0..16) {
                val star=Offset(w*(.05f+(i*37%93)/100f),h*(.06f+(i*23%51)*.01f))
                val k=.53f+.45f*sin(t*(1.4f+i%3)+i*7f)
                drawCircle(Color.White.copy(alpha=k*.75f),(.57f+i%3*.24f).dp.toPx(),star)
                if(i%4==0) {
                    val d=(1f+2.5f*k).dp.toPx()
                    drawLine(Color.White.copy(alpha=k*.8f),star-Offset(0f,d),star+Offset(0f,d),.7.dp.toPx())
                    drawLine(Color.White.copy(alpha=k*.8f),star-Offset(d*.75f,0f),star+Offset(d*.75f,0f),.7.dp.toPx())
                }
            }
            val a=(.5f+.5f*sin(t*1.9f))
            val frost=lerp(Color(0xff2ce3ff),Color(0xff9292ff),a)
            val lilac=lerp(Color(0xffa668ff),Color(0xff42bdff),a)
            val low=if(finish)Color(0xff4affb1) else frost
            val crest=h*(1.01f-(if(sending) .18f else pull*.18f)-power.value*.08f)
            halo(Offset(w*.24f,crest),w*.69f,low,.13f+.53f*energy)
            halo(Offset(w*.79f,crest+w*.03f),w*.67f,lilac,.21f+.54f*energy)
            if(energy>.005f) {
                val edge=Brush.sweepGradient(listOf(frost,lilac,low,lilac,Color(0xffffb8df),frost),center)
                val r=34.dp.toPx()
                val y=h*(1f-energy*.88f)
                for(j in 1..11) {
                    val stroke=(j*j*.42f).dp.toPx()
                    drawRoundRect(edge,cornerRadius=CornerRadius(r),style=Stroke(stroke),alpha=energy*(.16f/j+.017f))
                }
                halo(Offset(0f,y),w*.44f,lilac,.58f*energy)
                halo(Offset(w,y),w*.48f,low,.62f*energy)
                if(sending){
                    val shift=sin(t*3f)
                    halo(Offset(w*(.5f+.23f*shift),h*.81f),w*.81f,lilac,.62f*power.value)
                    halo(Offset(w*(.5f-.18f*shift),h*.92f),w*.56f,frost,.63f*power.value)
                }
            }
            val z=win.value
            if(z in .001f.. .999f) {
                val origin=Offset(w*.5f,h*.345f)
                drawCircle(Brush.linearGradient(listOf(GlowLime,Color.Cyan,lilac)),w*z*.92f,origin,
                    alpha=(1f-z)*.7f,style=Stroke((2f+z*6).dp.toPx()))
                for(i in 0..23) {
                    val angle=i*2.4f
                    val path=Offset(cos(angle),sin(angle))
                    val at=origin+path*w*(.07f+z*(.25f+i%5*.055f))+Offset(0f,w*z*z*.17f)
                    drawLine(if(i%3==0)GlowLime else if(i%3==1) Color.White else frost,
                        at,at+path*(w*.052f*(1f-z)),w*.009f,StrokeCap.Round,alpha=1f-z)
                }
            }
        }
    }
}

@Composable internal fun LiftControl(
    practice:Boolean, drag:MutableFloatState, motion:Boolean, tick:()->Unit, onLift:()->Unit
) {
    val scope=rememberCoroutineScope()
    val action by rememberUpdatedState(onLift)
    val feedback by rememberUpdatedState(tick)
    val travel=with(LocalDensity.current){108.dp.toPx()}
    var reset by remember { mutableStateOf<Job?>(null) }
    var armed by remember { mutableStateOf(false) }
    var hint by remember { mutableStateOf(false) }
    val view=LocalView.current
    val title=if(practice)"Swipe up to try" else "Swipe up to sign"
    val accessible=if(practice)"Run demo transfer" else "Open wallet to sign"
    fun springHome(value:Float) {
        armed=false
        reset?.cancel()
        if(!motion) { drag.floatValue=0f;return }
        reset=scope.launch {
            animate(value,0f,animationSpec=spring(dampingRatio=.73f,stiffness=280f)) {
                x,_->drag.floatValue=x.coerceIn(0f,1f)
            }
        }
    }
    LaunchedEffect(hint) { if(hint){delay(1700);hint=false} }
    Box(Modifier.fillMaxWidth().height(72.dp)) {
        Canvas(Modifier.fillMaxSize().graphicsLayer()) {
            val d=drag.floatValue
            val top=4.dp.toPx()-travel*d
            val r=32.dp.toPx()
            val w=size.width
            val path=Size(w,size.height-8.dp.toPx()+travel*d)
            val at=Offset(0f,top)
            drawRoundRect(Brush.verticalGradient(listOf(Color(0xffaddbff).copy(alpha=.5f*d),
                Color(0xff27205f).copy(alpha=.56f*d)),startY=top,endY=size.height),at,path,CornerRadius(r))
            drawRoundRect(Color.White.copy(alpha=.30f+.38f*d),at,path,CornerRadius(r),style=Stroke(1.dp.toPx()))
            halo(Offset(w*.27f,top+r),w*.5f,Color(0xff24efff),.11f+d*.52f)
            halo(Offset(w*.75f,top+r),w*.5f,Color(0xff958aff),.17f+d*.55f)
        }
        val lifting by remember { derivedStateOf {drag.floatValue>.32f} }
        if(lifting) Label(if(armed) if(practice)"Demo · No funds" else "Approve next in your wallet" else "Keep sliding",
            14,850,snow,Modifier.align(Alignment.BottomCenter).padding(bottom=18.dp),center=true)
        Box(Modifier.fillMaxSize().padding(horizontal=5.dp,vertical=9.dp)
            .semantics(mergeDescendants=true) {
                role=Role.Button
                onClick(accessible) {action();true}
            }.onKeyEvent {
                if(it.key==androidx.compose.ui.input.key.Key.Enter && it.type==KeyEventType.KeyUp) {action();true} else false
            }.focusable().pointerInput(travel,motion) {
                awaitEachGesture {
                    val down=awaitFirstDown()
                    down.consume()
                    reset?.cancel()
                    hint=false
                    var distance=0f
                    var single=true
                    var released=false
                    try {
                        while(true){
                            val event=awaitPointerEvent()
                            if(event.changes.size!=1) {single=false;break}
                            val change=event.changes.first()
                            if(change.id!=down.id || change.isConsumed)break
                            distance=liftValue(down.position.y-change.position.y,change.position.x-down.position.x,travel)
                            if(distance>=LiftThreshold && !armed) feedback()
                            armed=distance>=LiftThreshold
                            drag.floatValue=distance
                            change.consume()
                            if(!change.pressed) { released=true;break }
                        }
                    } finally {
                        if(liftAccepted(distance,released,single) && view.hasWindowFocus()) action()
                        else {
                            hint=single && released && distance<.08f
                            springHome(if(hint && motion).16f else drag.floatValue)
                        }
                    }
                }
            }.graphicsLayer {
                translationY=-travel*drag.floatValue
                val k=1f-.02f*drag.floatValue
                scaleX=k;scaleY=k
            }.clip(CircleShape).background(Brush.horizontalGradient(listOf(Color(0xffeffffc),snow,Color(0xffe8e8ff)))),
            contentAlignment=Alignment.Center) {
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                Symbol(TerraceIcon.NEXT,17,GlowInk,180f)
                Label(if(armed) if(practice)"Release to try" else "Release to sign" else if(hint)"Drag this button up" else title,18,900,GlowInk)
            }
        }
    }
}
