package com.solagotchi

import android.graphics.BitmapFactory
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*
import kotlin.math.*

/** The shoreline, feet and gesture targets all share one measured baseline in screen space. */
@Composable
internal fun Lagoon(
    g:Garden, scene:SceneMotion, actions:TerraceActions, mood:Mood, motion:Boolean, active:Boolean,
    dispatch:(TerraceItem)->Unit,
    w:Dp,h:Dp,top:Dp,safeBottom:Dp,start:Dp,end:Dp,profile:()->Unit
) {
    val d=LocalDensity.current
    val pet=g.p
    val night=pet.night
    val tight=h-top-safeBottom<707.dp || w<355.dp || d.fontScale>1.18f
    val safe=h-top-safeBottom
    val nav=if(tight) 60.dp else 72.dp
    val footPad=if(tight) 5.dp else 11.dp
    val rack=(safe*.146f).coerceIn(77.dp,135.dp)
    val rail=(safe*.026f).coerceIn(8.dp,28.dp)
    val floor=h-safeBottom-nav-footPad-rack-rail-(if(tight) 5.dp else 17.dp)
    var header by remember(w,h,d.fontScale){mutableStateOf(if(tight) 110.dp else 151.dp)}
    val roomDp=(floor-top-header+10.dp).coerceIn(72.dp,minOf(w*1.22f,536.dp).coerceAtLeast(72.dp))
    val room=with(d){roomDp.toPx()}
    val pxFloor=with(d){floor.toPx()}
    val sheetWidth=w.coerceAtMost(564.dp)
    val tone=if(night) Color(0xff1d1745) else Color(0xfffff7ec)

    SceneFrame(g,scene,mood,active,motion,react=true,actions=actions,dispatch=dispatch)
    Box(Modifier.fillMaxSize().background(tone).interruptRoute(actions,scene)) {
        Shore(night,scene,pxFloor,Modifier.matchParentSize())
        Actor(pet,scene,room,motion,active,Modifier.matchParentSize(),horizon=floor/h)
        Box(Modifier.align(Alignment.TopCenter).offset(y=floor-roomDp).width(w*.94f).height(roomDp)
            .pipTouch(scene,false,pet.name,g.ru,launch=true,hat=pet.hat) { move ->
                actions.cancel()
                g.react(move,if(move==Move.SLEEP || move==Move.SPIN) "" else "pat",scene.contact)
            })
        Column(Modifier.align(Alignment.TopCenter).width(sheetWidth).padding(top=top,start=start+3.dp,end=end+3.dp)
            .heightIn(max=(floor-top-105.dp).coerceAtLeast(116.dp))
            .onSizeChanged{header=with(d){it.height.toDp()}}
            .verticalScroll(rememberScrollState())) {
            IslandHomeHeader(g,motion,tight,safe<480.dp,profile)
        }
        if(g.island.companion>=0 && safe>=480.dp) {
            val side=if(tight)66.dp else 84.dp
            HomeFriend(g,Modifier.align(Alignment.TopEnd).offset(x=-end,y=floor-side).size(side))
        }
        Column(Modifier.align(Alignment.BottomCenter).width(sheetWidth)
            .padding(start=start,end=end,bottom=safeBottom+footPad),horizontalAlignment=Alignment.CenterHorizontally){
            Row(Modifier.fillMaxWidth().height(rack),horizontalArrangement=Arrangement.SpaceEvenly){
                for(item in TerraceItem.entries) LagoonToy(g,item,scene,actions,motion, { dispatch(it) },
                    Modifier.weight(1f).fillMaxHeight(),tight)
            }
            Spacer(Modifier.height(rail))
            HomeNavigation(g,motion,tight,Modifier.fillMaxWidth().height(nav)){actions.cancel()}
        }
        if(motion&&active) FlyingSlices(scene,actions,room,pet.hat,Modifier.matchParentSize(),pxFloor)
        GrowthMoment(g,scene,motion,active,Modifier.align(Alignment.TopCenter).offset(y=floor-roomDp).width(w).height(roomDp))
    }
}

@Composable
internal fun ShoreMenu(g: Garden) {
    val motion=systemMotionEnabled()
    @Composable fun Tool(name:String,icon:TerraceIcon,action:()->Unit) {
        Row(Modifier.fillMaxWidth().heightIn(min=55.dp).terraceClick(motion) {
            g.buzz(); action()
        },verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(15.dp)) {
            Symbol(icon,22,Cobalt)
            Label(name,17,850,Ink,Modifier.weight(1f))
            Symbol(TerraceIcon.NEXT,16,Soft,-90f)
        }
    }
    Column(Modifier.fillMaxWidth().padding(bottom=18.dp)) {
        Column(Modifier.padding(horizontal=10.dp)) {
            Tool("Island friends",TerraceIcon.QUESTS) {g.panel="friends"}
            Tool("Storybook",TerraceIcon.PLAY) {g.visitIsland("books")}
            Tool("Check Zcash QR",TerraceIcon.SCAN) {g.panel="";g.page=2}
            Tool("Widgets",TerraceIcon.HOME) {g.panel="widgets"}
            Tool("Settings",TerraceIcon.GEAR) {g.panel="settings"}
        }
    }
}

@Composable
private fun LagoonToy(g:Garden,item:TerraceItem,scene:SceneMotion,actions:TerraceActions,motion:Boolean,
                      dispatch:(TerraceItem)->Unit,modifier:Modifier,dense:Boolean){
    val press=remember{MutableInteractionSource()}
    val icon=when(item){
        TerraceItem.FEED->R.drawable.terrace_feed
        TerraceItem.PLAY->R.drawable.terrace_play
        TerraceItem.DROPS->R.drawable.terrace_drops
    }
    val still=androidx.compose.ui.res.painterResource(icon)
    Column(modifier.testTag("terrace-${item.name}").terracePress(press,motion,.84f)
        .clickable(press,null,role=Role.Button) {
            if(item!=TerraceItem.FEED)g.buzz()
            actions.activate(item,scene.time,motion,dispatch)
        },horizontalAlignment=Alignment.CenterHorizontally){
        Box(Modifier.weight(1f).fillMaxWidth().onGloballyPositioned{
            if(item==TerraceItem.FEED)actions.origin=it.boundsInRoot().center
        },contentAlignment=Alignment.Center){
            val effect=Modifier.fillMaxHeight().aspectRatio(1f,false).graphicsLayer{
                val t=if(motion)scene.time else 0f
                val pop=if(motion)actions.openness(item,t)else 0f
                val beat=sin(t*2.14f+item.ordinal*1.9f)
                rotationZ=(if(motion)beat*2.8f else 0f)+pop*8f
                translationY=if(motion)-size.height*(.025f*beat+.116f*pop)else 0f
                scaleX=1.1f+pop*.1f; scaleY=scaleX
            }
            if(motion)CoveIcon(item,null,scene,actions,true,effect)else Image(still,null,effect)
        }
        TerraceText(item.title(g.ru),if(dense)15 else 18,weight=900,center=true)
    }
}

@Composable
internal fun ShoreInset(night: Boolean, scene: SceneMotion, modifier: Modifier) {
    BoxWithConstraints(modifier) {
        val floor = with(LocalDensity.current) { maxHeight.toPx() * .84f }
        Shore(night, scene, floor, Modifier.matchParentSize())
    }
}

@Composable
private fun Shore(night:Boolean,scene:SceneMotion,floor:Float,modifier:Modifier) {
    val resources=LocalResources.current
    val day by produceState<ImageBitmap?>(null,resources,night){
        value=withContext(Dispatchers.IO){
            BitmapFactory.decodeResource(resources,if(night)R.drawable.cove_night else R.drawable.cove_day).asImageBitmap()
        }
    }
    val sky=if(night)Color(0xff211949)else Color(0xfffff7eb)
    val sand=if(night)Color(0xff190f38)else Color(0xffffedcf)
    val art=day
    Canvas(modifier.graphicsLayer().drawWithCache {
        val w=size.width
        val h=size.height
        val ratio=if(art!=null)art.width.toFloat()/art.height else .8f
        val backdropW=max(w*1.05f,min(floor*.72f,w*1.19f))
        val backdropH=backdropW/ratio
        val base=if(night).735f else .844f
        val origin=floor-base*backdropH
        val end=origin+backdropH
        val fadeTop=Brush.verticalGradient(0f to sky,.5f to sky.copy(.985f),.72f to sky.copy(.82f),1f to sky.copy(0f),
            startY=origin,endY=origin+backdropH*(if(night).217f else .319f))
        val fadeBottom=Brush.verticalGradient(listOf(sand.copy(0f),sand),floor+backdropH*.028f,end)
        val ground=Brush.verticalGradient(listOf(sand,sky),end,h.coerceAtLeast(end+1f))
        val bounds=IntSize(backdropW.roundToInt(),backdropH.roundToInt())
        // The sky continues through the system bar. Keep the central column free of texture.
        val skyEnd = origin + backdropH * (if (night) .20f else .323f)
        val blueHour = if (night) Color(0xff161336) else Color(0xffc8e9ff)
        val horizon = if (night) Color(0xff302460) else Color(0xffffebdf)
        val highSky = Brush.verticalGradient(0f to blueHour,
            .50f to (if (night) Color(0xff241c53) else Color(0xfff0ecff)),
            .77f to horizon, 1f to horizon.copy(0f), endY = skyEnd.coerceAtLeast(1f))
        val cloud = Path().apply {
            moveTo(-.15f, .015f)
            cubicTo(-.13f,-.045f,-.066f,-.065f,-.033f,-.045f)
            cubicTo(-.02f,-.114f,.083f,-.107f,.086f,-.034f)
            cubicTo(.118f,-.057f,.161f,-.035f,.16f,-.007f)
            cubicTo(.204f,-.008f,.224f,.008f,.23f,.026f)
            cubicTo(.146f,.037f,.009f,.037f,-.15f,.015f)
            close()
        }
        onDrawBehind {
            drawRect(sky)
            val drift=scene.backdropOffset*.012f+scene.look*.009f
            if(art!=null)drawImage(art,dstOffset=IntOffset(((w-backdropW)*.5f+w*drift).roundToInt(),
                origin.roundToInt()),dstSize=bounds,filterQuality=FilterQuality.Medium)
            drawRect(fadeTop)
            if (skyEnd > w * .4f) {
                drawRect(highSky)
                if (night) {
                    repeat(14) { i ->
                        val x = (.033f + (i*37%17)*.026f)
                        if (x < .235f) {
                            val y = skyEnd*(.20f + (i*71%19)*.039f)
                            drawCircle(Color.White.copy(.40f), w*(.0015f + (i%3)*.0013f),
                                Offset(w*((if(i%2==0)x else 1f-x) + drift),y))
                        }
                    }
                } else {
                    val glide = .020f * sin(scene.time * .22f) + drift
                    translate(w*(-.046f + glide),skyEnd*.615f) {
                        scale(w, w, Offset.Zero) { drawPath(cloud, Color.White, .68f) }
                    }
                    translate(w*(1.015f + glide*.6f),skyEnd*.455f) {
                        scale(-.72f*w,.72f*w,Offset.Zero) { drawPath(cloud,Color.White,.62f) }
                    }
                }
            }
            drawRect(fadeBottom,Offset(0f,floor),Size(w,h-floor))
            if(end<h)drawRect(ground,Offset(0f,end-1f),Size(w,h-end+1f))
        }
    }){}
    Canvas(modifier.graphicsLayer()){
        val w=size.width
        val backdropH=max(w*1.05f,min(floor*.72f,w*1.19f))/.8f
        val origin=floor-(if(night).735f else .844f)*backdropH
        val drift=scene.backdropOffset*.012f+scene.look*.009f
        val t=scene.time
        for(i in 0..16) {
            val pulse=max(0f,sin(i*5.872f+t*(1.53f+i%4*.14f)))
            val r=(.0021f+.0041f*pulse)*w
            val x=w*((i*137%103)/103f+.018f*sin(.63f*t+3*i)+drift)
            val y=origin+backdropH*((if(night).583f else .585f)+.110f*(i*197%101)/101)
            drawLine(Color.White,Offset(x-r*2,y),Offset(x+r*2,y),r*.64f,StrokeCap.Round,alpha=pulse*.79f)
            if(i%3==0)drawLine(Color.White,Offset(x,y-r*2),Offset(x,y+r*2),r*.50f,StrokeCap.Round,alpha=pulse*.8f)
        }
    }
}
