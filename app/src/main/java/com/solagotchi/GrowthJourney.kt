package com.solagotchi

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.platform.LocalResources
import android.graphics.BitmapFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.window.*
import androidx.lifecycle.*
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.first
import kotlin.math.*

private val Iris = Color(0xff5940dc)
private val Grape = Color(0xff2a2056)
private val Fog = Color(0xfff1efff)
private val CreamSky = Color(0xfffffcf5)

@Composable
private fun PlayMark(playing:Boolean, size:Int, tint:Color) {
    Canvas(Modifier.size(size.dp)) {
        val d=this.size.width
        if(playing){
            for(i in 0..1) drawRoundRect(tint,Offset(d*(.18f+.41f*i),.11f*d),Size(.23f*d,.78f*d),CornerRadius(.07f*d))
        } else drawPath(Path().apply {
            moveTo(d*.2f,d*.18f)
            quadraticTo(d*.2f,d*.015f,d*.345f,d*.101f)
            lineTo(d*.881f,d*.411f)
            quadraticTo(d*1.025f,d*.5f,d*.881f,d*.589f)
            lineTo(d*.345f,d*.899f)
            quadraticTo(d*.2f,d*.985f,d*.2f,d*.82f)
            close()
        },tint)
    }
}

@Composable
internal fun GrowthEntry(pet:Pet, motion:Boolean, tick:()->Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().testTag("growth-entry").clip(RoundedCornerShape(20.dp))
        .background(Fog).terraceClick(motion) { tick();open=true }
        .padding(horizontal=13.dp,vertical=7.dp),verticalAlignment=Alignment.CenterVertically,
        horizontalArrangement=Arrangement.spacedBy(10.dp)) {
        Box(Modifier.size(36.dp).background(Iris,CircleShape),contentAlignment=Alignment.Center) {
            PlayMark(false,17,Color.White)
        }
        Label(if(motion) "Watch ${pet.name} grow" else "Growth stages",16,900,Grape,Modifier.weight(1f))
        Symbol(TerraceIcon.NEXT,19,Iris,-90f)
    }
    if(open) GrowthViewer(pet,motion,tick){ open=false }
}

// The preview owns only a clock and a target. No Pet, XP, or collection writes.
@Stable
internal class GrowthPlayback(initial:Growth, private val motion:Boolean) {
    var playing by mutableStateOf(motion)
        private set
    var seconds by mutableFloatStateOf(0f)
        private set
    var shape by mutableFloatStateOf(if(motion) 0f else initial.shape)
        private set
    var phase by mutableFloatStateOf(-1f)
        private set
    var time by mutableFloatStateOf(0f)
        private set
    private var from=shape
    private var destination=shape
    private var travel=-1f
    private var manual=false
    val stage by derivedStateOf { GrowthBeat.stageAt(shape) }
    fun select(age:Growth) {
        playing=false
        manual=true
        from=shape
        destination=age.shape
        travel=if(motion) 0f else -1f
        phase=-1f
        if(!motion) shape=destination
    }
    fun toggle() {
        if (!motion) return
        if(manual || seconds>=GrowthBeat.total){
            seconds=0f
            time=0f
            shape=0f
            phase=-1f
            travel=-1f
            manual=false
        }
        playing=!playing
    }
    val paused get() = !playing && !manual && seconds < GrowthBeat.total
    val button by derivedStateOf { when {
        playing -> "Pause"
        manual || seconds>=GrowthBeat.total -> "Replay growth"
        else -> "Resume"
    } }
    fun advance(dt:Float) {
        if (!motion || paused) return
        time+=dt
        if (playing) {
            seconds=(seconds+dt).coerceAtMost(GrowthBeat.total)
            phase=GrowthBeat.phase(seconds)
            shape=GrowthBeat.at(seconds)
            if(seconds>=GrowthBeat.total)playing=false
        } else if (travel>=0f) {
            travel+=dt/1.02f
            phase=travel.coerceAtMost(1f)
            shape=GrowthBeat.shape(from,destination,phase)
            if(travel>=1f) { travel=-1f;phase=-1f }
        }
    }
}

@Composable
internal fun GrowthViewer(pet:Pet, motion:Boolean, tick:()->Unit, close:()->Unit) {
    val earned=Growth.at(pet.xp)
    val film=remember(motion) { GrowthPlayback(earned,motion) }
    val life=LocalLifecycleOwner.current
    val feedback by rememberUpdatedState(tick)
    LaunchedEffect(film,life) {
        if(!motion) return@LaunchedEffect
        life.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED){
            var last=withFrameNanos { it }
            while(isActive) {
                if(film.paused) {
                    snapshotFlow { !film.paused }.first { it }
                    last=withFrameNanos { it }
                }
                val now=withFrameNanos { it }
                val prior=film.stage
                film.advance(((now-last)/1e9f).coerceIn(0f,.07f))
                if(prior!=film.stage) feedback()
                last=now
            }
        }
    }
    val stage=film.stage
    Dialog(onDismissRequest=close,properties=DialogProperties(usePlatformDefaultWidth=false)) {
        BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding().padding(14.dp),
            contentAlignment=Alignment.Center) {
            val art=minOf(maxWidth-6.dp, (maxHeight-268.dp).coerceAtLeast(185.dp),356.dp)
            Column(Modifier.widthIn(max=405.dp).fillMaxWidth().clip(RoundedCornerShape(32.dp))
                .background(CreamSky).verticalScroll(rememberScrollState()).testTag("growth-viewer"),
                horizontalAlignment=Alignment.CenterHorizontally) {
                Box(Modifier.fillMaxWidth().height(art+46.dp).clipToBounds()
                    .pointerInput(film) {
                        var offset=0f
                        detectHorizontalDragGestures(onDragStart={offset=0f},onDragEnd={
                            if(abs(offset)>size.width*.1f){
                                val next=film.stage.ordinal+if(offset<0f)1 else -1
                                film.select(Growth.entries[next.coerceIn(0,3)])
                            }
                        }) { change,dx -> change.consume();offset+=dx }
                    }) {
                    GrowthBackdrop(film)
                    LimeLayer(pet,true,Modifier.size(art).align(Alignment.BottomCenter).graphicsLayer {
                        val hop=GrowthBeat.hop(film.phase)
                        transformOrigin=TransformOrigin(.5f,Sole)
                        scaleX=1f-hop*.46f
                        scaleY=scaleX
                        translationY=-size.height*hop
                    }) {
                        val p=film.phase
                        val t=film.time
                        val yaw=if(motion) -9f*sin(.99f*t)+10f*sin(6.283f*p)*GeckoPose.pulse(p,0f,.25f,.65f,1f) else 0f
                        LimePose(t,Mood.BREEZE,Move.IDLE,0f,0f,yaw,film.shape,still=!motion,bloom=p)
                    }
                    Row(Modifier.fillMaxWidth().padding(start=18.dp,end=7.dp,top=6.dp),
                        verticalAlignment=Alignment.CenterVertically) {
                        Label("${pet.name}’s growth",19,900,Color.White,Modifier.weight(1f),lines=1)
                        Box(Modifier.size(48.dp).semantics{ contentDescription="Close growth preview" }
                            .terraceClick(motion,click=close),contentAlignment=Alignment.Center){
                            Canvas(Modifier.size(34.dp).background(Color.White.copy(.24f),CircleShape)){
                                for(i in intArrayOf(-1,1))drawLine(Color.White,center+Offset(-6.dp.toPx(),i*6.dp.toPx()),
                                    center+Offset(6.dp.toPx(),-i*6.dp.toPx()),3.dp.toPx(),StrokeCap.Round)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Label(stage.title(false),27,900,Grape,Modifier.semantics{liveRegion=LiveRegionMode.Polite})
                val subtitle=when {
                    stage==earned -> "Current stage  ·  ${pet.xp} XP"
                    stage==Growth.HATCHLING -> "First steps  ·  0 XP"
                    stage<earned -> "Unlocked at ${stage.xp} XP"
                    else -> "Preview  ·  ${stage.xp-pet.xp} XP to go"
                }
                Label(subtitle,15,800,if(stage==earned) Color(0xff10704b) else Iris)
                Row(Modifier.fillMaxWidth().padding(14.dp),horizontalArrangement=Arrangement.spacedBy(7.dp)){
                    for(age in Growth.entries){
                        val chosen=stage==age
                        val card=RoundedCornerShape(18.dp)
                        Column(Modifier.weight(1f).testTag("stage-${age.name}")
                            .semantics(mergeDescendants=true){
                                selected=chosen
                                contentDescription="Preview ${age.title(false)}"
                            }.clip(card).background(if(chosen) Color(0xffeae6ff) else Color(0xfff1f2f7))
                            .border(2.dp,if(chosen) Iris else Color.Transparent,card)
                            .terraceClick(motion){film.select(age);tick()}
                            .padding(vertical=6.dp),horizontalAlignment=Alignment.CenterHorizontally){
                            val pic=pipPortrait(pet.copy(xp=age.xp),Mood.BREEZE,178)
                            Box(Modifier.fillMaxWidth().aspectRatio(1.25f),contentAlignment=Alignment.Center){
                                if(pic!=null) Image(pic,null,Modifier.fillMaxSize())
                            }
                            Label("${age.xp} XP",12,900,if(chosen) Iris else Grape,center=true)
                        }
                    }
                }
                if(motion){
                    Row(Modifier.fillMaxWidth().padding(start=14.dp,end=14.dp,bottom=14.dp)
                        .clip(RoundedCornerShape(19.dp)).background(Iris).heightIn(min=54.dp)
                        .terraceClick(true){tick();film.toggle()},
                        horizontalArrangement=Arrangement.spacedBy(8.dp,Alignment.CenterHorizontally),
                        verticalAlignment=Alignment.CenterVertically) {
                        PlayMark(film.playing,18,Color.White)
                        Label(film.button,17,900,Color.White)
                    }
                }
            }
        }
    }
}

internal fun DrawScope.bloomBurst(u:Float, x:Float, floor:Float, span:Float) {
    if(u<=0f || u>=1f)return
    val flare=GeckoPose.pulse(u,.01f,.12f,.16f,.56f)
    if(flare>0f) {
        val rx=span*(.12f+.36f*GeckoPose.ease(0f,.57f,u))
        val ry=rx*.236f
        drawOval(Color(0xfffffaac).copy(.9f*flare),Offset(x-rx,floor-ry), Size(2*rx,2*ry),
            style=Stroke((.03f*span*flare).coerceAtLeast(1f)))
    }
    for(i in 0 until 16){
        val t=((u-.036f*(i%5))/.69f).coerceIn(0f,1f)
        val amp=sin(t*PI.toFloat())
        if(amp<=0f)continue
        val dx=(if(i%2==0) 1 else -1)*(.13f+.27f*GeckoPose.ease(.01f,.88f,t))
        val point=Offset(x+dx*span,floor-(.46f+(i%7)*.066f)*span*(2*t-t*t))
        val r=span*(.012f+(i%3)*.006f)*amp
        val tint=when(i%3){0->Color.White;1->Color(0xffffe14a);else->Color(0xff42ffd2)}
        rotate(132f*t+i*35f,point) {
            drawRoundRect(tint,point-Offset(r,r*.44f),Size(2*r,r*.88f),CornerRadius(.32f*r))
        }
    }
}

@Composable
private fun GrowthBackdrop(film:GrowthPlayback) {
    val resources=LocalResources.current
    val skies by produceState<Pair<ImageBitmap,ImageBitmap>?>(null,resources){
        value=withContext(Dispatchers.IO){
            fun load(id:Int) = BitmapFactory.decodeResource(resources,id).asImageBitmap()
            load(R.drawable.cove_day) to load(R.drawable.cove_night)
        }
    }
    // Both scenes have the same ground plane but the island sits higher in the night painting.
    // Use their original aspect ratios. The actor is rendered separately on a transparent surface.
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(
        Color(0xff664ddb), Color(0xff8fe9ff),Color(0xffffe59f))))) {
        Canvas(Modifier.matchParentSize()) {
            val w=size.width
            val h=size.height
            val d=h-46.dp.toPx()
            val floor=h-d*(1-Sole)
            val t=film.time
            // Give each resting pose a single, sharp horizon. Light moves across the
            // daytime cove first. Only the final growth leap reveals the night island.
            val dawn=1f-GeckoPose.ease(0f,.42f,film.shape)
            val sunset=GeckoPose.ease(.42f,.74f,film.shape)
            val twilight=GeckoPose.ease(.746f,.999f,film.shape)
            fun landscape(image:ImageBitmap,base:Float) {
                val width=max(w*1.048f,floor*image.width/(image.height*base))
                val height=width*image.height/image.width
                val top=floor-height*base
                val left=center.x-width*.5f+sin(t*.71f)*w*.019f
                drawImage(image,dstOffset=IntOffset(left.roundToInt(),top.roundToInt()),
                    dstSize=IntSize(width.roundToInt(),height.roundToInt()))
            }
            skies?.let { (day,night) ->
                if(twilight<1f) {
                    landscape(day,.863f)
                    if(dawn>0f)drawRect(Brush.verticalGradient(listOf(
                        Color(0xff808ffc).copy(.48f*dawn),Color(0xffffe6b7).copy(.12f*dawn),
                        Color(0xffffd7a9).copy(.24f*dawn))))
                    if(sunset>0f) {
                        drawRect(Brush.verticalGradient(
                            0f to Color(0xff382084), .32f to Color(0xfff94b63),
                            .51f to Color(0xffff913a), .72f to Color(0xff8046cf),
                            1f to Color(0xffd94954)),alpha=.53f*sunset)
                        drawRect(Brush.radialGradient(listOf(Color(0xffffed85),Color(0xffff9844).copy(0f)),
                            Offset(.2f*w,.3f*h),.32f*w),alpha=.73f*sunset)
                    }
                }
                when {
                    twilight>=1f -> landscape(night,.729f)
                    twilight>0f -> {
                        val moon=Offset(.78f*w,.22f*h)
                        val r=hypot(moon.x,h-moon.y)*twilight
                        clipPath(Path().apply { addOval(Rect(moon,r)) }) { landscape(night,.729f) }
                        drawCircle(Color(0xffffe69c),r,moon,style=Stroke(w*.009f))
                    }
                }
            }
            val dark=Color(0xff21196c)
            drawRect(Brush.verticalGradient(listOf(dark.copy(.63f),dark.copy(0f)),0f,h*.30f))
            for(i in 0..13) {
                val x=w*((i*.618034f+.07f)%1f)
                val y=h*(.15f+(i%7)*.071f)+d*.018f*sin(i+t)
                val power=(.5f+.5f*sin(i*4.55f+t*3.3f))
                val r=d*(.003f+.01f*power)
                val tint=Color.White.copy(power*(.27f+.63f*twilight))
                drawLine(tint,Offset(x-r,y),Offset(x+r,y),r*.26f,StrokeCap.Round)
                drawLine(tint,Offset(x,y-r*1.25f),Offset(x,y+r*1.25f),r*.26f,StrokeCap.Round)
            }
            val lift=GrowthBeat.hop(film.phase)
            contactShadow(center.x,floor,d*bodyScale(film.shape),1f-6f*lift)
            bloomBurst((film.phase-.18f)*1.22f,center.x,floor,d)
        }
    }
}
