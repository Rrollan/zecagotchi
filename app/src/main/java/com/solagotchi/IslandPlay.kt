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
import kotlinx.coroutines.flow.first
import kotlin.math.*
import kotlin.random.Random
import java.time.LocalDate

@Composable internal fun parkNotes(g:Garden, enabled:Boolean):(Int)->Unit {
    val pool=remember {android.media.SoundPool.Builder().setMaxStreams(5)
        .setAudioAttributes(android.media.AudioAttributes.Builder()
            .setUsage(android.media.AudioAttributes.USAGE_GAME)
            .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION).build()).build()}
    val ids=remember { listOf(R.raw.park_note0,R.raw.park_note1,R.raw.park_note2,R.raw.park_note3,R.raw.park_note4)
        .map{pool.load(g.host,it,1)} }
    DisposableEffect(pool){ onDispose{pool.release()} }
    val sound=rememberUpdatedState(enabled)
    return remember { { i:Int -> if(sound.value) { pool.play(ids[i],.44f,.44f,1,0,1f) } } }
}

@Composable internal fun SecretReef(g:Garden,back:()->Unit) {
    val motion=systemMotionEnabled()
    val today=LocalDate.now()
    var shuffle by rememberSaveable {mutableIntStateOf(0)}
    val cards=rememberSaveable(shuffle){reefDeck(today.toEpochDay().toInt()+shuffle).toIntArray()}
    var flipped by rememberSaveable{mutableIntStateOf(-1)}
    var other by rememberSaveable{mutableIntStateOf(-1)}
    var matches by rememberSaveable{mutableIntStateOf(0)}
    var turns by rememberSaveable{mutableIntStateOf(0)}
    var earned by rememberSaveable{mutableIntStateOf(0)}
    val count=matches.countOneBits()/2
    val won=count==6
    val note=parkNotes(g,g.prefs.getBoolean("park.audio",true))
    var record by remember{mutableIntStateOf(g.prefs.getInt("park.best",0))}
    LaunchedEffect(other) {
        if(other<0)return@LaunchedEffect
        if(cards[flipped]==cards[other]){
            delay(270)
            matches=matches or (1 shl flipped) or (1 shl other)
            note(3);g.buzz()
            if(matches.countOneBits()==12){
                if(g.island.reefDay!=today.toString()){
                    earned=20
                    g.keepIsland(g.island.copy(reefDay=today.toString()),earned)
                }
                if(record==0 || turns<record){
                    record=turns;g.prefs.edit().putInt("park.best",turns).apply()
                }
            }
        } else delay(920)
        flipped=-1;other=-1
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal=16.dp,vertical=8.dp),
        horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(11.dp)){
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
            Box(Modifier.size(46.dp).background(snow,CircleShape).terraceClick(motion,"Back to island"){back()},contentAlignment=Alignment.Center){
                Symbol(TerraceIcon.NEXT,18,Ink,90f)
            }
            Label("Secret Reef",25,950,Ink,Modifier.weight(1f))
            Label("$count / 6",18,950,Cobalt)
        }
        Label(if(won)"All six pairs!"+if(earned>0)"  +20 XP" else "" else "Flip two cards. Find the twins.",17,900,center=true)
        Column(Modifier.fillMaxWidth().widthIn(max=410.dp).clip(RoundedCornerShape(27.dp))
            .background(Brush.verticalGradient(listOf(Color(0xff10afd4),Color(0xff233382)))).padding(12.dp),
            verticalArrangement=Arrangement.spacedBy(7.dp)){
            repeat(4){r->
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                    repeat(3){c->
                        val i=r*3+c
                        val found=matches and (1 shl i)!=0
                        val face=found || i==flipped || i==other
                        val turn by animateFloatAsState(if(face)180f else 0f,if(motion)tween(245) else snap(),label="Reef flip")
                        Box(Modifier.weight(1f).aspectRatio(1.13f)
                            .terraceClick(motion,if(face)"Tile ${cards[i]+1}" else "Flip card ${i+1}",!face && other<0){
                                if(other<0 && i!=flipped && matches and (1 shl i)==0) {
                                    if(flipped<0)flipped=i else {turns++;other=i}
                                    g.tickFeedback();note(cards[i]%3)
                                }
                            }.graphicsLayer{
                                rotationY=if(turn>90)turn-180 else turn;cameraDistance=12*density
                            }.background(if(found)DuoGreenTint else if(turn>90)snow else Color(0xff3e41a4),RoundedCornerShape(19.dp))
                            .border(2.dp,if(found)DuoGreen else Color(0x90b2ebff),RoundedCornerShape(19.dp)),
                            contentAlignment=Alignment.Center){
                            if(turn>90)IslandArt(cards[i],Modifier.fillMaxSize(.82f).aspectRatio(1f))
                            else IslandArt(6,Modifier.fillMaxSize(.60f).aspectRatio(1f))
                        }
                    }
                }
            }
        }
        Label("$turns turns"+if(record>0)"  ·  Best $record" else "  ·  First clear today +20 XP",15,850,Soft)
        if(won)Row(horizontalArrangement=Arrangement.spacedBy(10.dp)){
            Key("Shuffle",Lilac,Modifier.weight(1f)){shuffle++;matches=0;turns=0;earned=0}
            Key("Island",Butter,Modifier.weight(1f)){back()}
        }
    }
}
