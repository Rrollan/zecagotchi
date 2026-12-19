package com.solagotchi

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import androidx.lifecycle.*
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.conflate
import kotlin.math.*

/** At most one pending frame per window on Pip's shared GL thread. */
@Composable internal fun TideView(pet:Pet,modifier:Modifier,liveNow:Boolean=true,
    unavailable:@Composable ()->Unit={},frame:()->TidePose) {
    val live=remember{LiveTerrace()}
    val surface=live.window
    val current by rememberUpdatedState(frame)
    val owner=LocalLifecycleOwner.current
    Box(modifier) {
        if(live.unsupported)unavailable() else LiveLayer(live,Modifier.matchParentSize())
    }
    LaunchedEffect(surface,owner,pet.hat,pet.skin,pet.xp,liveNow){
        if(surface==null || !liveNow && live.ready)return@LaunchedEffect
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            snapshotFlow { current() }.conflate().collect { pose->
                if(!surface.closed && !live.unsupported && (liveNow || !live.ready)){
                    if(!withContext(Stage.worker){Stage.drawTide(surface,pet,pose)})live.unsupported=true
                }
            }
        }
    }
}

@Composable internal fun IslandOverview(g:Garden,start:Int,open:(String)->Unit,roam:(Int)->Unit) {
    val log=g.island
    val motion=systemMotionEnabled()
    val clock=islandClock(motion && g.panel.isBlank())
    val from=remember{g.travelFrom.takeIf{it>=0}}
    var focus by rememberSaveable(log.hatched,log.total){mutableIntStateOf(if(from!=null)min(2,from+1) else start)}
    val route=remember{Animatable((from ?: focus).toFloat())}
    val spin=remember{Animatable(0f)}
    val pop=remember{Animatable(0f)}
    val scope=rememberCoroutineScope()
    var tip by remember{mutableStateOf("")}
    val selected=Inlet.entries[focus]
    val pending=log.pending==focus
    fun play(){
        if(!route.isRunning && log.unlocked(focus)){g.buzz();g.sailTo(focus)}
    }
    fun visit(i:Int){
        if(!log.unlocked(i)){tip="Meet "+Inlet.entries[i-1].buddy+" first";g.tickFeedback();return}
        tip=""
        if(i==focus)roam(i) else {focus=i;g.tickFeedback()}
    }
    LaunchedEffect(tip){if(tip.isNotBlank()){delay(2200);tip=""}}
    LaunchedEffect(focus){
        if(g.travelFrom!=-1){g.travelFrom=-1;if(motion)delay(290)}
        if(motion && abs(route.value-focus)>.001f){
            route.animateTo(focus.toFloat(),tween((abs(route.value-focus)*1220).toInt().coerceAtLeast(320),easing=FastOutSlowInEasing))
            g.tickFeedback();pop.snapTo(1f);pop.animateTo(0f,tween(710))
        }else route.snapTo(focus.toFloat())
    }
    BoxWithConstraints(Modifier.fillMaxSize().background(Color(0xff4acfe9))) {
        val small=maxHeight<640.dp
        val controls=if(small)135.dp else 155.dp
        val inset=if(small)50.dp else 62.dp
        val w=maxWidth
        val h=maxHeight-inset-controls
        Box(Modifier.fillMaxSize().padding(top=inset,bottom=controls)) {
            TideView(g.p,Modifier.matchParentSize(),g.panel.isEmpty(),unavailable={
                Column(Modifier.fillMaxSize(),verticalArrangement=Arrangement.SpaceEvenly,horizontalAlignment=Alignment.CenterHorizontally){
                    Inlet.entries.reversed().forEach{place->
                        Key(place.title,if(log.unlocked(place.ordinal))Butter else Lilac,Modifier.fillMaxWidth(.8f)){visit(place.ordinal)}
                    }
                }
            }){
                val f=route.value
                val moving=if(route.isRunning) ((if(f<=1f)1f else -1f)*route.velocity*.56f).coerceIn(-1f,1f) else 0f
                TidePose(3,clock.value,tilt=spin.value,impulse=pop.value,speed=moving,
                    route=f,unlocked=log.count,reduced=!motion)
            }
            val targets by rememberUpdatedState<(Int)->Unit>{visit(it)}
            val pos by rememberUpdatedState(focus)
            Box(Modifier.matchParentSize().pointerInput(motion){
                awaitEachGesture{
                    val start=awaitFirstDown(false)
                    var point=start.position
                    while(true) {
                        val c=awaitPointerEvent().changes.firstOrNull{it.id==start.id}?:break
                        point=c.position
                        val dx=(point.x-start.position.x)/size.width
                        if(motion && abs(dx)>.02f)scope.launch{spin.snapTo((dx*2).coerceIn(-1f,1f))}
                        c.consume()
                        if(!c.pressed)break
                    }
                    val travel=point-start.position
                    if(motion)scope.launch{spin.animateTo(0f,spring(.62f,220f))}
                    if(travel.getDistance()<viewConfiguration.touchSlop*1.7f){
                        val x=point.x/size.width;val y=point.y/size.height
                        val n=(0..2).minBy{abs(y-(.77f-it*.269f))+.44f*abs(x-(if(it==1).67f else .34f))}
                        targets(n)
                    }else if(abs(travel.y)>size.height*.115f){
                        val n=(pos+if(travel.y<0)1 else -1).coerceIn(0,2)
                        if(n!=pos)targets(n)
                    }
                }
            })
            for(i in 0..2)Box(Modifier.align(Alignment.Center).offset(x=w*(if(i==1).17f else -.16f),
                y=h*((1-i)*.269f)).size(66.dp)
                .semantics{contentDescription=Inlet.entries[i].title;onClick{visit(i);true}})
        }
        Row(Modifier.align(Alignment.TopCenter).fillMaxWidth().height(inset).background(Color(0xff5bc9ed))
            .padding(horizontal=18.dp),verticalAlignment=Alignment.CenterVertically){
            Label(g.p.name+"’s Island",if(small)24 else 29,950,Ink,Modifier.weight(1f))
            Row(Modifier.heightIn(min=46.dp).clip(CircleShape).background(snow.copy(.9f)).terraceClick(motion,"Island friends"){
                g.buzz();g.panel="friends"
            }.padding(horizontal=12.dp),verticalAlignment=Alignment.CenterVertically){
                QuestArt(Toy.STAR,Modifier.size(22.dp));Label(" "+log.total+"/9",15,950)
                Spacer(Modifier.width(8.dp))
                IslandArt(if(log.companion>=0)log.companion else 3+log.next,Modifier.size(28.dp))
                Label(" "+log.count+"/3",15,950)
            }
        }
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(controls)
            .background(Color(0xfffffbf3),RoundedCornerShape(topStart=29.dp,topEnd=29.dp))
            .padding(horizontal=18.dp),verticalArrangement=Arrangement.SpaceEvenly){
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
                Column(Modifier.weight(1f)){
                    Label(if(pending)"A mystery egg!" else selected.title,if(small)20 else 23,950)
                    Label(tip.ifEmpty{if(pending)"Tap to meet "+selected.buddy else selected.order},14,800,Soft)
                }
                Key("Run",Lilac,Modifier.width(68.dp),size=15){roam(focus)}
                Key(if(pending)"Hatch" else if(log.has(focus))"Replay" else "Play",Butter,Modifier.width(if(small)81.dp else 87.dp),size=15){play()}
            }
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(5.dp)){
                @Composable fun RowScope.Link(title:String,art:Toy,f:()->Unit){
                    Row(Modifier.weight(1f).heightIn(min=48.dp).clip(RoundedCornerShape(19.dp))
                        .background(Color(0xffeeebfb)).terraceClick(motion,title){g.tickFeedback();f()}.padding(horizontal=3.dp),
                        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.Center){
                        QuestArt(art,Modifier.size(if(small)19.dp else 22.dp));Label(" "+title,13,900,Ink,lines=1)
                    }
                }
                if(log.count==3)Link("Reef",Toy.LENS){open("reef")}
                Link("Case",Toy.STAR){open("case")}
                Link("Stories",Toy.BOOK){open("books")}
                Link("Zcash",Toy.WALLET){g.page=2}
            }
        }
    }
}
