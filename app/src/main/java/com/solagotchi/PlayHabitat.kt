package com.solagotchi

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import androidx.lifecycle.*
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.rive.Fit
import app.rive.Rive
import app.rive.RivePointerInputMode
import app.rive.rememberViewModelInstanceResult
import java.time.LocalDate
import kotlin.math.*
import kotlin.random.Random
import kotlinx.coroutines.*

private data class TideHud(val mode:TideMode,val count:Int,val missed:Int,val streak:Int,val taps:Int,
    val watching:Boolean,val cursor:Int,val pattern:Int,val flash:Int,val active:Int)
private fun TideRun.hud()=TideHud(mode,score,missed,streak,cracks,watching,noteIndex,path.size,flash,
    if(age<.62f)mood else 0)

@Composable private fun Emote(frame:State<TidePose>,mode:TideMode,modifier:Modifier) {
    val file=LocalTide.current ?: return
    val vm=rememberViewModelInstanceResult(file)
    if(vm !is app.rive.Result.Success)return
    val model=vm.value
    val guide=mode==TideMode.READY || mode==TideMode.ARRIVE
    LaunchedEffect(model,guide){
        snapshotFlow {
            val s=frame.value
            if(guide && s.impulse==0f)s.kind to (s.time/2.3f%1f)
            else (if(s.mood==2)4 else if(s.kind==1)5 else 3) to (if(s.mood<=0)1f else 1f-s.impulse)
        }.collect{(id,f)->
            model.setNumber("item",id.toFloat())
            model.setNumber("phase",f)
        }
    }
    Rive(file,modifier,playing=true,viewModelInstance=model,fit=Fit.Contain(),
        pointerInputMode=RivePointerInputMode.PassThrough)
}

private fun controlTip(i:Int,slow:Boolean)=when(i){
    0->"Drag to catch pink shells"
    1->"Repeat the crystal melody"
    else->if(slow)"Touch the height of each ring" else "Hold to rise. Release to dive."
}

@Composable internal fun PlayHabitat(g:Garden,i:Int){
    val area=Inlet.entries[i]
    var first by remember{mutableStateOf(!g.island.has(i))}
    val motion=systemMotionEnabled()
    var sound by remember{mutableStateOf(g.prefs.getBoolean("park.audio",true))}
    val note=parkNotes(g,sound)
    val owner=LocalLifecycleOwner.current
    var earned by remember{mutableIntStateOf(0)}
    var won by remember{mutableIntStateOf(0)}
    val game=remember(i){
        TideRun(i,Random.nextInt(),!motion,g.island.pending==i){event,n->
            when(event){
                TideEvent.NOTE->{note(n);g.tickFeedback()}
                TideEvent.GOOD,TideEvent.WON->{note(n%4);g.buzz()}
                TideEvent.MISS->{note(4);g.tickFeedback()}
                TideEvent.HATCH->{g.keepIsland(g.island.hatch(i));note(3);g.buzz()}
                else->{note(n%4);g.buzz()}
            }
        }
    }
    val pose=remember{mutableStateOf(game.pose())}
    var ui by remember{mutableStateOf(game.hud())}
    fun update(){
        if(game.mode==TideMode.WON && ui.mode!=TideMode.WON){
            val before=g.host.pet().xp
            won=islandStars(game.missed)
            val (log,xp)=g.island.win(i,won,LocalDate.now().toString())
            g.keepIsland(log,xp)
            g.complete("read")
            earned=g.p.xp-before
        }
        if(game.wonReady)game.finish(g.island.pending==i)
        pose.value=game.pose()
        ui=game.hud()
    }
    fun leave(next:Boolean=false){
        if(next)g.travelFrom=i
        g.visitIsland()
    }
    fun start(){first=!g.island.has(i);earned=0;g.buzz();game.start();note(0);update()}
    val mode=ui.mode
    val inGame=mode==TideMode.PLAY || mode==TideMode.READY
    val ready=mode==TideMode.READY
    val intro=mode==TideMode.ARRIVE
    val egg=mode==TideMode.EGG
    val home=mode==TideMode.FRIEND
    val rest=mode==TideMode.REST
    val goBack={
        if(inGame){game.pause();update()}else if(rest){game.resume();update()}else leave(home)
    }
    BackHandler{goBack()}
    DisposableEffect(owner,game){
        val listener=LifecycleEventObserver{_,e->
            if(e==Lifecycle.Event.ON_PAUSE){game.pause();update()}
        }
        owner.lifecycle.addObserver(listener)
        onDispose{owner.lifecycle.removeObserver(listener)}
    }
    LaunchedEffect(game,owner,motion){
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED){
            var last=withFrameNanos{it}
            while(isActive){
                val now=withFrameNanos{it}
                game.tick((now-last)/1e9f);last=now;update()
                if(game.mode==TideMode.REST || !motion && game.mode in listOf(TideMode.ARRIVE,TideMode.FRIEND,TideMode.EGG))delay(80)
            }
        }
    }
    LaunchedEffect(mode){
        if(mode==TideMode.FRIEND || mode==TideMode.WON)for(k in 0..3){note(k);delay(95)}
    }
    val ink=if(i==0)Ink else snow
    val tip=controlTip(i,!motion)
    val panel=if(i==1)Color(0xff271d54) else Color(0xfffffaf1)
    val text=if(i==1)snow else Ink
    BoxWithConstraints(Modifier.fillMaxSize().background(if(i==1)Color(0xff18103b) else Color(0xff4fc4ff))){
        val w=maxWidth
        val h=maxHeight
        val short=h<675.dp
        val little=w<355.dp
        val stageWidth=w.coerceAtMost(h*.73f)
        TideView(g.p,Modifier.align(Alignment.Center).width(stageWidth).fillMaxHeight(),unavailable={
            Column(Modifier.align(Alignment.Center).fillMaxWidth(.9f).background(snow,RoundedCornerShape(24.dp)).padding(18.dp)){
                Label("This scene needs OpenGL ES 3.",19)
                Key("Return to island"){leave()}
            }
        }) {pose.value}
        if(!rest){
            Box(Modifier.align(Alignment.Center).width(stageWidth).fillMaxHeight().pointerInput(game){
                awaitEachGesture{
                    val down=awaitFirstDown(false)
                    val x=down.position.x/size.width
                    val y=down.position.y/size.height
                    val then=game.mode
                    when(then){
                        TideMode.EGG -> if(y in .22f.. .70f)game.tapEgg()
                        TideMode.ARRIVE,TideMode.FRIEND -> game.pet((x-.5f)*2)
                        else -> game.finger(x,y,true)
                    }
                    down.consume()
                    try{
                        while(true) {
                            val c=awaitPointerEvent().changes.firstOrNull{it.id==down.id}?:break
                            if(!c.pressed)break
                            val u=c.position.x/size.width
                            if(then==TideMode.ARRIVE || then==TideMode.FRIEND)game.turn((u-x)*2f)
                            else if(then==TideMode.READY || then==TideMode.PLAY)game.finger(u,c.position.y/size.height,false)
                            c.consume()
                        }
                    }finally{game.release()}
                }
            }.semantics {
                if(egg)onClick("Tap egg"){game.tapEgg();true}
                if(intro || home)onClick("Pet "+area.buddy){game.pet(0f);true}
                if(i!=1 && inGame)customActions=listOf(
                    CustomAccessibilityAction(if(i==0)"Left" else "Rise"){game.assist(false);true},
                    CustomAccessibilityAction(if(i==0)"Right" else "Dive"){game.assist(true);true})
            })
        }
        if(motion && !rest) {
            val edge=if(intro || ready)88.dp else stageWidth*.53f
            Emote(pose,mode,Modifier.align(Alignment.Center).size(edge).graphicsLayer {
                val s=pose.value
                val gesture=(intro || ready) && s.impulse==0f
                translationX=stageWidth.toPx()*((if(gesture).5f else s.sparkleX)-.5f)
                translationY=h.toPx()*((if(gesture)if(intro).627f else .804f else s.sparkleY)-.5f)
            })
        }
        Column(Modifier.align(Alignment.TopCenter).safeDrawingPadding().widthIn(max=530.dp)
            .fillMaxWidth().padding(horizontal=16.dp,vertical=9.dp),horizontalAlignment=Alignment.CenterHorizontally) {
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(7.dp)){
                Box(Modifier.size(47.dp).background(snow.copy(.93f),CircleShape).terraceClick(motion,if(inGame)"Pause" else "Back"){goBack()},
                    contentAlignment=Alignment.Center){
                    if(inGame)Row(horizontalArrangement=Arrangement.spacedBy(4.dp)){repeat(2){Box(Modifier.size(5.dp,18.dp).background(Ink,CircleShape))}}
                    else Symbol(TerraceIcon.NEXT,20,Ink,90f)
                }
                if(inGame || rest)Row(Modifier.weight(1f).background(snow.copy(.92f),CircleShape).padding(horizontal=11.dp,vertical=10.dp),
                    verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)){
                    repeat(game.goal){id->
                        Box(Modifier.weight(1f).height(12.dp).background(if(id<ui.count)Color(0xff79cf32) else Color(0xffddd9ef),CircleShape))
                    }
                    Label((ui.count).toString()+"/"+game.goal,14,950)
                }else Label(area.title,if(little)18 else 22,950,ink,Modifier.weight(1f),center=true)
                Box(Modifier.size(47.dp).background(snow.copy(.93f),CircleShape)
                    .terraceClick(motion,if(sound)"Mute" else "Enable sound"){
                        sound=!sound;g.prefs.edit().putBoolean("park.audio",sound).apply();g.tickFeedback()
                    },contentAlignment=Alignment.Center){
                    Canvas(Modifier.size(23.dp)){
                        val a=size.width
                        val p=Path().apply{
                            moveTo(a*.03f,a*.34f);lineTo(a*.24f,a*.34f);lineTo(a*.52f,a*.1f)
                            lineTo(a*.52f,a*.9f);lineTo(a*.24f,a*.66f);lineTo(a*.03f,a*.66f);close()
                        }
                        drawPath(p,Ink)
                        if(sound)for(j in 0..1){
                            val r=a*(.21f+j*.19f)
                            drawArc(Ink,-52f,104f,false,center-androidx.compose.ui.geometry.Offset(r,r),
                                androidx.compose.ui.geometry.Size(r*2,r*2),style=androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx(),cap=StrokeCap.Round))
                        }else drawLine(Ink,androidx.compose.ui.geometry.Offset(.19f*a,.08f*a),
                            androidx.compose.ui.geometry.Offset(.89f*a,.9f*a),3.dp.toPx(),cap=StrokeCap.Round)
                    }
                }
            }
            if(inGame){
                Spacer(Modifier.height(12.dp))
                val message=when{
                    i==1 && ui.active<0->"Listen again"
                    i==1 && ui.watching->"Watch and listen"
                    i==1->"Your turn   "+ui.cursor+" / "+ui.pattern
                    ui.active<0->if(i==0)"Follow the shell!" else "Aim for the center"
                    ui.streak>1 && ui.active>0 -> ui.streak.toString()+" in a row!"
                    else->tip
                }
                Label(message,if(short)16 else 18,950,snow,Modifier.background(Color(0xbc281e4c),CircleShape)
                    .padding(horizontal=16.dp,vertical=8.dp).semantics{liveRegion=LiveRegionMode.Polite},center=true)
            }
        }
        if(i==1 && inGame){
            Row(Modifier.align(Alignment.Center).width(stageWidth).height(h*.22f).offset(y=h*.162f)){
                for(n in 0..3)Box(Modifier.weight(1f).fillMaxHeight().semantics {
                    contentDescription="Crystal "+(n+1);onClick{game.key(n);true}
                })
            }
            Box(Modifier.align(Alignment.BottomCenter).safeDrawingPadding().padding(bottom=26.dp)
                .background(Color(0xff4b367b),CircleShape).terraceClick(motion,"Hear again",!ui.watching){game.repeatTune()}
                .padding(horizontal=25.dp,vertical=15.dp)){
                Label(if(ui.watching)"Listen…" else "Play it again",16,900,snow)
            }
        }
        if(intro || home || egg || rest){
            if(rest)Box(Modifier.matchParentSize().background(Color(0x88321a54)).clickable {game.resume();update()})
            Column(Modifier.align(Alignment.BottomCenter).safeDrawingPadding().padding(horizontal=14.dp,vertical=if(short)9.dp else 20.dp)
                .widthIn(max=468.dp).fillMaxWidth().heightIn(max=h*.375f).clip(RoundedCornerShape(31.dp))
                .background(panel).verticalScroll(rememberScrollState()).padding(horizontal=17.dp,vertical=if(short)12.dp else 18.dp),
                verticalArrangement=Arrangement.spacedBy(if(short)7.dp else 10.dp),horizontalAlignment=Alignment.CenterHorizontally) {
                val title=when{
                    rest->"Paused"
                    intro->area.buddy
                    egg->"A mystery egg!"
                    first->area.buddy+" joined Pip!"
                    else->"Island clear!"
                }
                Label(title,if(short)25 else 31,950,text,center=true)
                if((home || egg) && !rest)Row(horizontalArrangement=Arrangement.spacedBy(6.dp),verticalAlignment=Alignment.CenterVertically){
                    repeat(3){n->QuestArt(Toy.STAR,Modifier.size(25.dp).alpha(if(n<(won.takeIf{it>0} ?: g.island.stars[i]))1f else .22f))}
                    Label(if(earned>0)" +"+earned+" XP" else if(game.best>0)" "+game.best+" in a row" else "Saved",16,900,text)
                }
                if(intro || rest)Label(tip,16,800,text,center=true)
                when {
                    rest->{
                        Key("Resume",Butter,Modifier.fillMaxWidth()){game.resume();update()}
                        Key("Back to island",Lilac,Modifier.fillMaxWidth()){leave()}
                    }
                    egg->Key("Tap the egg   "+ui.taps+"/3",Butter,Modifier.fillMaxWidth()){game.tapEgg();update()}
                    home->{
                        Key(if(i==2)"Walk to Coral Keys" else "Walk to "+Inlet.entries[i+1].title,
                            Butter,Modifier.fillMaxWidth()){leave(true)}
                        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(10.dp)){
                            Key("Home",Lilac,Modifier.weight(1f)){g.page=0;g.react(Move.WIN);g.eventText("Hi, "+area.buddy+"!")}
                            Key("Play again",Lilac,Modifier.weight(1f)){start()}
                        }
                    }
                    else -> Key(area.order,Butter,Modifier.fillMaxWidth(),size=18){start()}
                }
            }
        }
    }
}
