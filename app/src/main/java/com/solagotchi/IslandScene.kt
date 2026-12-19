package com.solagotchi

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import androidx.lifecycle.*
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.*
import kotlin.math.*
import kotlin.random.Random
import java.time.LocalDate

/** Companion stills come from IslandStageTest. Egg stills are rendered by the shared studio. */
@Composable internal fun IslandArt(tile:Int,modifier:Modifier,description:String?=null) {
    val res=LocalResources.current
    if(tile in 3..5){Shell(tile-3,modifier);return}
    if(tile in 0..2){
        val image=when(tile){0->R.drawable.buddy_mango;1->R.drawable.buddy_lumi;else->R.drawable.buddy_puff}
        Image(androidx.compose.ui.res.painterResource(image),description,modifier,contentScale=ContentScale.Fit)
        return
    }
    val pic=remember(res){IslandTextures.atlas(res)}
    Canvas(modifier.then(if(description==null)Modifier else Modifier.semantics{contentDescription=description})){
        val side=pic.width/3
        drawImage(pic,IntOffset(side*(tile%3),side*(tile/3)),IntSize(side,side),
            IntOffset.Zero,IntSize(size.width.roundToInt(),size.height.roundToInt()),filterQuality=FilterQuality.Medium)
    }
}
private object IslandTextures {
    private var sheet:ImageBitmap?=null
    fun atlas(res:android.content.res.Resources)=sheet ?: ImageBitmap.imageResource(res,R.drawable.island_friends).also{sheet=it}
}
@Composable internal fun islandClock(running:Boolean):State<Float> {
    val clock=remember{mutableFloatStateOf(0f)}
    val lifecycle=LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle,running){
        if(running) lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED){
            var last=withFrameNanos{it}
            while(isActive) withFrameNanos{ now->
                clock.floatValue+=((now-last)/1e9f).coerceIn(0f,.06f)
                last=now
            }
        }
    }
    return clock
}
@Composable internal fun IslandHomeHeader(g:Garden,motion:Boolean,tight:Boolean,mini:Boolean,profile:()->Unit){
    val pet=g.p
    val age=Growth.at(pet.xp)
    val ink=if(pet.night)snow else Ink
    val plate=if(pet.night)Color(0xdd30245f) else Color(0xdfffffff)
    val log=g.island
    val i=log.next
    val pending=log.pending!=null
    val grown=log.count==3
    Row(Modifier.fillMaxWidth().padding(top=5.dp),horizontalArrangement=Arrangement.spacedBy(8.dp),
        verticalAlignment=Alignment.CenterVertically) {
        Row(Modifier.weight(1f).heightIn(min=54.dp).clip(RoundedCornerShape(26.dp)).background(plate)
            .terraceClick(motion,"Growth and friends",click=profile).padding(horizontal=7.dp,vertical=5.dp),
            verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
            PipBadge(pet,42)
            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(4.dp)){
                Row(verticalAlignment=Alignment.CenterVertically){
                    Label(pet.name,17,950,ink,Modifier.weight(1f),lines=1)
                    Label("${pet.xp} XP",13,900,ink)
                }
                val xp by animateFloatAsState(age.progress(pet.xp),if(motion)tween(420) else snap(),label="Island growth")
                Box(Modifier.fillMaxWidth().height(8.dp).clip(CircleShape).background(Color(0x20684fb2))){
                    Box(Modifier.fillMaxHeight().fillMaxWidth(xp).background(Color(0xff8ed52a),CircleShape))
                }
            }
            Spacer(Modifier.width(2.dp))
        }
        Row(Modifier.heightIn(min=48.dp).terraceClick(motion,"Fullness. Tap to feed"){ g.react(Move.EAT,"feed") },
            verticalAlignment=Alignment.CenterVertically){
            repeat(3){QuestArt(Toy.HEART,Modifier.size(if(tight)19.dp else 23.dp).alpha(if(it<pet.hearts(g.now))1f else .26f))}
        }
        Box(Modifier.size(48.dp).clip(CircleShape).background(plate).terraceClick(motion,"More options"){
            g.buzz();g.panel="quick"
        },contentAlignment=Alignment.Center){
            Canvas(Modifier.size(24.dp)){repeat(3){drawCircle(ink,2.2.dp.toPx(),Offset(size.width*(.18f+it*.32f),center.y))}}
        }
    }
    if(!mini) {
        val reply=g.bubble
        val today=LocalDate.now().toString()
        val caseReady=grown && log.reefDay==today && "scan" !in g.p.done

        val goal=when {
            caseReady -> "Pip’s secret ticket"
            grown && log.reefDay!=LocalDate.now().toString() -> "Dive into Secret Reef"
            pending -> "Hatch your egg"
            grown && log.total==9 -> "Visit your island"
            grown -> "Master "+Inlet.entries[i].title
            else -> "Explore "+Inlet.entries[i].title
        }
        val note=when{
            caseReady -> "Spot the right Zcash request  ·  +30 XP"
            grown && log.reefDay!=LocalDate.now().toString() -> "Find all six pairs  ·  +20 XP"
            pending -> "A new friend is waiting"
            grown -> "${log.total} of 9 stars"
            else -> "${Inlet.entries[i].order} to find an egg"
        }
        Row(Modifier.padding(top=if(tight)8.dp else 14.dp).fillMaxWidth()
            .clip(RoundedCornerShape(24.dp)).background(plate)
            .terraceClick(motion,goal){g.buzz();g.visitIsland(if(caseReady)"case" else if(grown && log.reefDay!=today)"reef" else "map")}
            .padding(horizontal=10.dp,vertical=if(tight)6.dp else 9.dp),
            verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(9.dp)){
            val time=islandClock(motion)
            val icon=Modifier.size(if(tight)41.dp else 52.dp).graphicsLayer{
                rotationZ=6f*sin(time.value*2.6f);translationY=2.dp.toPx()*sin(time.value*2f)
            }
            if(reply!=null) QuestArt(Toy.HEART,icon)
            else if(caseReady) QuestArt(Toy.LENS,icon)
            else IslandArt(if(grown && log.reefDay!=today)6 else if(pending)i+3 else i+6,icon)
            Crossfade(reply,Modifier.weight(1f),animationSpec=if(motion)tween(180) else snap(),label="Pip speaks") { text->
                Column(Modifier.semantics{liveRegion=LiveRegionMode.Polite}) {
                    Label(text ?: goal,if(tight)15 else 18,950,ink,lines=2)
                    Label(if(text==null)note else goal,if(tight)12 else 14,800,if(pet.night)Color(0xffd2d4ff) else Soft,lines=2)
                }
            }
            Box(Modifier.size(38.dp).background(Butter,CircleShape),contentAlignment=Alignment.Center){
                Symbol(TerraceIcon.NEXT,19,Ink,-90f)
            }
        }
    }
}
@Composable internal fun HomeFriend(g:Garden,modifier:Modifier) {
    val i=g.island.companion
    val active=systemMotionEnabled()
    val t=islandClock(active)
    var jump by remember{mutableIntStateOf(0)}
    val kick=remember{Animatable(0f)}
    LaunchedEffect(jump) {
        if(jump>0 && active) {
            kick.snapTo(1f);kick.animateTo(0f,tween(1050,easing=LinearEasing))
        }
    }
    TideView(g.p,modifier.terraceClick(active,"Pet "+Inlet.entries[i].buddy){
        jump++
        g.react(if(i==1)Move.SPIN else Move.HEART,"pat")
        g.eventText(listOf("Mango says hi!","Lumi loves that!","Puff wants to play!")[i])
    },g.panel.isEmpty(),unavailable={IslandArt(i,Modifier.fillMaxSize())}){
        TidePose(i,t.value,impulse=kick.value,mood=2,portrait=true,reduced=!active)
    }
}
@Composable internal fun FriendShelf(g:Garden) {
    Label("Island friends",26,950)
    val log=g.island
    for(i in 0..2){
        val place=Inlet.entries[i]
        val found=log.has(i)
        val picked=log.companion==i
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(if(picked)DuoGreenTint else snow)
            .terraceClick(systemMotionEnabled()) {
                g.buzz()
                if(found){g.keepIsland(log.equip(if(picked)-1 else i));g.panel=""}
                else g.visitIsland()
            }.padding(12.dp),horizontalArrangement=Arrangement.spacedBy(13.dp),verticalAlignment=Alignment.CenterVertically){
            IslandArt(if(found)i else i+3,Modifier.size(72.dp))
            Column(Modifier.weight(1f)) {
                Label(if(found)place.buddy else place.title,19,950)
                Label(if(found)place.habit else if(log.pending==i)"Ready to hatch" else "Win at ${place.title} to find this egg.",14,750,Soft)
                Label(if(picked)"At home  ·  Rest" else if(found)"Bring home" else "Go to island",14,900,Cobalt)
            }
        }
    }
}
