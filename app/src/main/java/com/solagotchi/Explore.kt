package com.solagotchi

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
import kotlin.math.*
import androidx.activity.compose.BackHandler
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import java.time.LocalDate

@Composable internal fun IslandMap(g:Garden,open:(String)->Unit) {
    val motion=systemMotionEnabled()
    val log=g.island
    var overview by rememberSaveable { mutableStateOf(false) }
    var sailing by remember { mutableStateOf(false) }
    val home=remember(g,log.hatched,log.pending){
        val date=LocalDate.now().toString()
        val cleared=if(g.prefs.getString("trail.date","")==date)g.prefs.getInt("trail.mask",0) else 0
        val start=log.pending ?: (0..min(2,log.count)).firstOrNull{cleared and (1 shl it)==0} ?: 0
        (g.walkGame ?: IslandWalk(start,log.count,!motion).also{g.walkGame=it}).also{
            it.attach(log.count,log.pending,cleared)
            it.restoreGardens(g.prefs.getInt("trail.gardens",0))
        }
    }
    val sea=remember(g){
        (g.outerGame ?: IslandWalk(g.prefs.getInt("sea.port",0),2,!motion).offshore().also{g.outerGame=it}).also{
            it.attach(2,null,g.prefs.getInt("sea.cleared",0))
            it.restoreGardens(g.prefs.getInt("sea.gardens",0))
            it.restoreEggs(g.prefs.getInt("sea.eggs",0))
        }
    }
    home.connect(sea)
    val game=if(g.atSea && g.travelFrom<0)sea else home
    LaunchedEffect(game){
        g.atSea=game.outer
        g.prefs.edit().putBoolean("sea.active",game.outer).apply()
    }
    BackHandler(overview && g.panel.isEmpty()){overview=false}
    if(overview){
        Box(Modifier.fillMaxSize(),contentAlignment=Alignment.Center){
            Box(Modifier.widthIn(max=570.dp).fillMaxSize()){
                IslandOverview(g,home.at,open){i->
                    if(i!=home.at)home.cross(i)
                    overview=false
                }
            }
        }
    }else {WalkScene(g,game,motion,sailing,{game.stop();sailing=true}){
        game.stop();g.atSea=false;overview=true
    }}
    if(sailing){
        BackHandler{ sailing=false }
        Ports(g,game,{id->
            val next=if(id>=3)sea else home
            if(next!=game || id%3!=next.at)next.reenter(id%3)
            g.atSea=next.outer;sailing=false
        }){sailing=false}
    }
}

private fun Garden.trailWin(game:IslandWalk,i:Int,centis:Int) {
    val day=LocalDate.now().toString()
    if(game.outer){
        val best=prefs.getInt("sea.best$i",0)
        val improved=best==0 || centis<best
        val amount=if(prefs.getString("sea.won$i",null)==day)0 else 10
        val edit=prefs.edit().putString("sea.won$i",day)
            .putInt("sea.cleared",prefs.getInt("sea.cleared",0) or (1 shl i))
        if(improved)edit.putInt("sea.best$i",centis)
        keepIsland(island,amount,edit)
        game.result(improved,amount)
        return
    }
    val mask=if(prefs.getString("trail.date","")==day)prefs.getInt("trail.mask",0) else 0
    val bit=1 shl i
    val best=prefs.getInt("trail.best$i",0)
    val improved=best==0 || centis<best
    val edit=prefs.edit().putString("trail.date",day).putInt("trail.mask",mask or bit)
    if(improved)edit.putInt("trail.best$i",centis)
    val (log,gain)=if(!island.has(i) && island.pending==null)island.win(i,1,day) else island to 0
    val before=host.pet().xp
    keepIsland(log,gain+if(mask and bit==0)10 else 0,edit)
    complete("read")
    game.result(improved,p.xp-before)
}

@Composable private fun WalkScene(g:Garden,game:IslandWalk,motion:Boolean,sailing:Boolean,sail:()->Unit,map:()->Unit){
    val owner=LocalLifecycleOwner.current
    val audio=g.prefs.getBoolean("park.audio",true)
    val note=parkNotes(g,audio)
    val prefix=if(game.outer)"sea." else "trail."
    val best=remember(game){IntArray(3){g.prefs.getInt("${prefix}best$it",0)}}
    val live=g.panel.isEmpty() && !sailing
    fun snapshot()=TidePose(3,game.time,unlocked=if(game.outer)2 else g.island.count,reduced=!motion,walk=game.frame())
    val frame=remember(game){mutableStateOf(snapshot())}
    var hud by remember(game){mutableStateOf(game.hud(g.island.pending,best[game.at]))}
    DisposableEffect(game,motion){
        game.slow=!motion
        game.sound={e,k->
            note(k)
            if(e==TrailSound.WIN || e==TrailSound.FRIEND)g.buzz() else g.tickFeedback()
        }
        for(i in 0..2)game.setBest(i,g.prefs.getInt("${prefix}race$i",0))
        game.podium={i,time->
            val old=g.prefs.getInt("${prefix}race$i",0)
            if(old==0 || old>time)g.prefs.edit().putInt("${prefix}race$i",time).apply()
        }
        game.eggReady={g.prefs.edit().putInt("sea.eggs",game.waiting).apply()}
        game.bond={i->
            val prefs=g.prefs
            val key="${prefix}friendDay$i"
            val today=LocalDate.now().toString()
            val amount=if(prefs.getString(key,null)==today)0 else 10
            val completed=prefs.getInt("${prefix}gardens",0) or (1 shl i)
            if(amount>0)g.keepIsland(g.island,amount,prefs.edit().putString(key,today).putInt("${prefix}gardens",completed))
            amount
        }
        game.reward={i,time->
            g.trailWin(game,i,time)
            best[i]=g.prefs.getInt("${prefix}best$i",0)
        }
        val from=g.travelFrom
        if(from>=0){
            g.travelFrom=-1
            if(game.at!=from)game.reenter(from)
            game.cross(from+1)
        }
        onDispose {game.stop();game.eggReady={};game.sound={_,_->};game.reward={_,_->};game.podium={_,_->};game.bond={0}}
    }
    LaunchedEffect(game,hud.isle){
        if(game.outer)g.prefs.edit().putInt("sea.port",hud.isle).apply()
    }
    LaunchedEffect(game,owner,live){
        if(live) owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED){
            try {
                var last=withFrameNanos{it}
                while(isActive){
                    val now=withFrameNanos{it}
                    game.tick((now-last)*1e-9f)
                    val next=game.takeArrival()
                    if(next!=null){
                        g.atSea=next.outer
                        break
                    }
                    last=now
                    frame.value=snapshot()
                    hud=game.hud(g.island.pending,best[game.at])
                }
            } finally { game.stop() }
        }
    }
    BackHandler((hud.racing || hud.playing) && live){if(hud.racing)game.leaveRace() else game.endOuting()}
    fun action(){
        if(hud.racing || hud.playing){game.jump();return}
        when(hud.button){
            "Hatch"->g.sailTo(hud.isle)
            "Race"->game.raceFriend()
            "Jump"->game.jump()
            "Cross"->game.cross(hud.isle+1)
            else->game.guide()
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize().background(Color(0xff58cfe4))){
        val compact=maxWidth<390.dp || maxHeight<584.dp
        val wide=maxWidth>620.dp && maxWidth>maxHeight
        val panel=if(wide)minOf(326.dp,maxWidth*.39f) else 0.dp
        val ratio=maxHeight.value/(maxWidth-panel).value
        SideEffect { game.viewport(ratio, if(wide)6.12f else 6.38f) }
        var unavailable by remember{mutableStateOf(false)}
        TideView(g.p,Modifier.matchParentSize().padding(end=panel),live,unavailable={SideEffect{unavailable=true}}){frame.value}
        if(unavailable){
            Key("Open island map",Butter,Modifier.align(Alignment.Center).width(194.dp)){map()}
            return@BoxWithConstraints
        }
        if(live)WalkPad(game,Modifier.matchParentSize().padding(end=panel))
        if(hud.crossing){
            if(wide)Box(Modifier.align(Alignment.CenterEnd).width(panel).fillMaxHeight().background(Color(0xfffffcf4)),
                contentAlignment=Alignment.Center){
                Label(if(game.outer)"Coral Keys  ·  Beacon Hill" else "Beacon Hill  ·  Coral Keys",17,900,Ink)
            }
            return@BoxWithConstraints
        }
        val i=hud.isle
        val buddy=game.buddyName
        @Composable fun Pill(label:String,art:Toy?,tap:()->Unit){
            Row(Modifier.heightIn(min=47.dp).shadow(3.dp,CircleShape).background(snow,CircleShape)
                .clip(CircleShape).terraceClick(motion,label){g.tickFeedback();tap()}
                .padding(horizontal=if(compact)12.dp else 15.dp),verticalAlignment=Alignment.CenterVertically){
                if(art!=null){QuestArt(art,Modifier.size(25.dp));Spacer(Modifier.width(5.dp))}
                Label(label,if(compact)14 else 16,950,lines=1)
            }
        }
        Row(Modifier.fillMaxWidth().align(Alignment.TopCenter).padding(end=panel).padding(horizontal=10.dp,vertical=10.dp),
            horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically){
            Row(Modifier.heightIn(min=47.dp).clip(CircleShape).background(Ink.copy(.86f))
                .terraceClick(motion,"Island friends"){if(game.outer)sail() else g.panel="friends"}
                .padding(horizontal=14.dp),verticalAlignment=Alignment.CenterVertically){
                Label(islandName(i,game.outer),if(compact)14 else 16,950,snow)
                if(!compact && !game.outer){
                    Spacer(Modifier.width(7.dp))
                    QuestArt(Toy.STAR,Modifier.size(18.dp));Label(" "+g.island.stars[i]+"/3",14,950,snow)
                }
            }
            if(hud.racing)Pill("End race",null){game.leaveRace()}
            else if(hud.playing)Pill("Leave",null){game.endOuting()}
            else Row(horizontalArrangement=Arrangement.spacedBy(6.dp)){
                Pill("Sail",null,sail)
                if(!game.outer)Pill("Map",if(compact)null else Toy.LENS,map)
            }
        }
        androidx.compose.animation.AnimatedVisibility(!wide && maxHeight>525.dp && (hud.hinted || hud.invite.isNotEmpty()) && !hud.playing,Modifier.align(Alignment.TopCenter).padding(top=72.dp)){
            val invite=hud.invite.isNotEmpty()
            Row(Modifier.clip(CircleShape).background(snow.copy(.94f))
                .then(if(invite)Modifier.terraceClick(motion,hud.invite){game.playTogether()} else Modifier)
                .padding(horizontal=15.dp,vertical=8.dp),verticalAlignment=Alignment.CenterVertically){
                if(invite)QuestArt(Toy.HEART,Modifier.size(19.dp))
                Label(if(invite)" "+hud.invite else "Tap to move  ·  Drag to run",14,900,Ink)
            }
        }
        Column(if(wide)Modifier.align(Alignment.CenterEnd).width(panel).fillMaxHeight().background(Color(0xfffffcf4))
            .verticalScroll(rememberScrollState()).padding(12.dp)
            else Modifier.align(Alignment.BottomCenter).widthIn(max=536.dp).fillMaxWidth().padding(10.dp),
            verticalArrangement=Arrangement.spacedBy(10.dp)){
            if(wide){
                Label(islandName(i,game.outer),23,950)
                if(this@BoxWithConstraints.maxHeight>=307.dp)Label(if(game.outer)WildGame.games[i] else buddy,15,900,Cobalt)
            }
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically){
                if(hud.playing){
                    Spacer(Modifier.height(1.dp))
                }else if(hud.racing){
                    Row(Modifier.fillMaxWidth().background(Ink.copy(.86f),CircleShape).padding(10.dp),
                        verticalAlignment=Alignment.CenterVertically){
                        if(game.outer)Resident(i,Modifier.size(32.dp)) else IslandArt(i,Modifier.size(32.dp))
                        Label(" "+buddy+"  "+hud.theirProgress+"/8",15,950,snow)
                        Spacer(Modifier.weight(1f))
                        Label(hud.timer,16,950,snow,Modifier.padding(end=8.dp))
                    }
                }else{
                    Pill(if(game.outer && game.waiting and (1 shl i)!=0)"Hatch" else if(game.outer && (!compact || wide && panel>=298.dp) && !hud.cleared)WildGame.games[i] else if(hud.near && !compact && !hud.cleared && !wide)"Play with "+buddy else "Play",if(wide && hud.cleared)null else Toy.PAD){if(game.outer)game.playTogether() else g.sailTo(i)}
                    if(hud.cleared && hud.button!="Hatch"){
                        Pill("Again",null){game.replay()}
                        if(hud.button=="Cross")Key("Race",Lilac,Modifier.width(82.dp),size=16){game.raceFriend()}
                    }else if(hud.button!="Jump") Key("Jump",Lilac,Modifier.width(88.dp),size=16){game.jump()}
                }
            }
            Row(Modifier.fillMaxWidth().shadow(5.dp,RoundedCornerShape(25.dp))
                .background(Color(0xfffffdf7),RoundedCornerShape(25.dp)).padding(11.dp),
                verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
                if(!wide || panel>=309.dp)Box(Modifier.size(if(compact || wide)40.dp else 53.dp).clip(CircleShape).background(Color(0xffffeec0))
                    .then(if(hud.racing || hud.playing)Modifier else Modifier.terraceClick(motion,"Find "+buddy){game.go(game.frame().npc,2)}),contentAlignment=Alignment.Center){
                    if(game.wild?.egg==true)Shell(i+3,Modifier.fillMaxSize(.96f)) else if(game.outer)Resident(i,Modifier.fillMaxSize(.96f)) else IslandArt(if(hud.button=="Hatch")3+i else i,Modifier.fillMaxSize(.96f))
                    if(hud.friends && hud.button!="Hatch")QuestArt(Toy.HEART,Modifier.align(Alignment.BottomEnd).padding(end=4.dp,bottom=3.dp).size(18.dp))
                }
                Column(Modifier.weight(1f)){
                    Label(hud.title+if(hud.counter.isNotBlank())"  "+hud.counter else "",if(compact)15 else 17,950,lines=2)
                    Label(hud.detail,if(compact)12 else 13,800,Soft,lines=2)
                }
                Key(hud.button,if(hud.racing && hud.button!="Dash")Lilac else Butter,Modifier.width(if(compact || wide)82.dp else 90.dp),size=if(compact || wide)14 else 16){action()}
            }
            if(wide && this@BoxWithConstraints.maxHeight>=375.dp && !hud.racing && !hud.playing){
                Key("All islands",Lilac,Modifier.fillMaxWidth(),size=16){sail()}
            }
        }
    }
}

@Composable private fun WalkPad(game:IslandWalk,modifier:Modifier){
    var origin by remember{mutableStateOf(Offset.Zero)}
    var knob by remember{mutableStateOf(Offset.Zero)}
    val radius=45.dp
    Canvas(modifier.semantics{
        contentDescription="Pip’s trail. Tap a destination or drag to run."
        customActions=listOf(CustomAccessibilityAction("Go to the next objective"){game.guide();true},
            CustomAccessibilityAction("Play together"){game.playTogether();true},
            CustomAccessibilityAction("Pet companion"){game.cuddle();true},
            CustomAccessibilityAction("Jump"){game.jump();true})
    }.pointerInput(game){
        val r=radius.toPx()
        awaitEachGesture {
            val down=awaitFirstDown(false)
            var drag=false
            try {
                while(true){
                    val event=awaitPointerEvent()
                    val c=event.changes.firstOrNull{it.id==down.id}?:break
                    val delta=c.position-down.position
                    if(!c.pressed){
                        if(!drag && !c.isConsumed){
                            val x=c.position.x/size.width
                            val y=c.position.y/size.height
                            val aspect=size.height.toFloat()/size.width
                            if(c.uptimeMillis-down.uptimeMillis<350L || !game.petAt(x,y,aspect))game.tap(x,y,aspect)
                        }
                        c.consume();break
                    }
                    if(!drag && delta.getDistance()>viewConfiguration.touchSlop){drag=true;origin=down.position}
                    if(drag) {
                        knob=delta/max(1f,delta.getDistance()/r)
                        game.drag(knob.x/r,knob.y/r)
                        c.consume()
                    }
                }
            }finally{knob=Offset.Zero;game.release()}
        }
    }){
        if(knob!=Offset.Zero){
            drawCircle(Ink.copy(.19f),radius.toPx(),origin)
            drawCircle(snow.copy(.64f),radius.toPx(),origin,style=Stroke(2.dp.toPx()))
            drawCircle(snow.copy(.86f),18.dp.toPx(),origin+knob)
        }
    }
}
