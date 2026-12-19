package com.solagotchi

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.runtime.*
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
import androidx.core.graphics.createBitmap
import kotlin.math.*

internal val ArcadeNavy=Color(0xff101338)

/** This is a posed frame of the same rig used in the live run, including hat, age and color. */
@Composable
internal fun CoverPip(p:Pet, pose:Int, modifier:Modifier) {
    val art by produceState<ImageBitmap?>(null,p.skin,p.hat,Growth.at(p.xp),pose) {
        val canvas=createBitmap(640,640)
        val turn=if(pose==0) -33f else -20f
        value=when(pose) {
            0->Stage.frame(canvas,p,Mood.SUN,5f,Move.WIN,.43f,-.15f,turn)
            1->Stage.frame(canvas,p,Mood.SUN,1.64f,look=-.23f,turn=turn)
            else->Stage.frame(canvas,p,Mood.BREEZE,1.54f,turn=-12f)
        }.asImageBitmap()
    }
    val image=art
    if(image!=null) Image(image,null,modifier,contentScale=ContentScale.Fit,filterQuality=FilterQuality.Medium)
    else Image(painterResource(R.drawable.pip_lime),null,modifier)
}

@Composable
internal fun Arcade(g:Garden) {
    val motion=systemMotionEnabled()
    val best=g.prefs.getInt(RushBest,0)
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xff1a2054),ArcadeNavy)))) {
        Column(Modifier.safeDrawingPadding().widthIn(max=510.dp).fillMaxSize().align(Alignment.TopCenter)
            .verticalScroll(rememberScrollState()).padding(horizontal=18.dp,vertical=10.dp),
            verticalArrangement=Arrangement.spacedBy(18.dp)) {
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(48.dp).background(snow.copy(.12f),CircleShape).testTag("arcade-back")
                    .semantics { contentDescription="Back" }.terraceClick(motion) { g.page=g.arcadeOrigin },
                    contentAlignment=Alignment.Center) { Symbol(TerraceIcon.NEXT,23,snow,90f) }
                Label("Games",29,900,snow,Modifier.weight(1f).semantics { heading() })
                QuestArt(Toy.PAD,Modifier.size(53.dp).rotate(9f))
            }
            ExpeditionBanner(g)
            for(rush in listOf(true,false)) {
                GameCard(g.p,rush,if(rush)best else g.p.high,motion) {
                    g.tickFeedback()
                    if(rush) g.enterRush() else g.enterGame()
                }
            }
            val done="play" in g.p.done
            Row(Modifier.fillMaxWidth().padding(horizontal=4.dp),verticalAlignment=Alignment.CenterVertically,
                horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                QuestArt(Toy.STAR,Modifier.size(38.dp))
                Column(Modifier.weight(1f)) {
                    Label(if(done)"Daily quest complete" else "Daily quest  +${quests.getValue("play")} XP",16,900,
                        if(done)SeaMint else MoonMilk)
                    if(!done) Label("Finish a run with $RushGoal coins or score 3 in Star Catch.",14,800,Color(0xffc8cbf6))
                }
            }
        }
    }
}

@Composable
private fun GameCard(p:Pet,rush:Boolean,best:Int,motion:Boolean,act:()->Unit) {
    val shape=RoundedCornerShape(30.dp)
    val unitText=if(rush)"$best m" else "$best pts"
    val appear=remember { Animatable(if(motion) 0f else 1f) }
    LaunchedEffect(appear) {
        if(motion) appear.animateTo(1f,tween(400,if(rush)20 else 108,easing=LinearOutSlowInEasing))
    }
    BoxWithConstraints(Modifier.fillMaxWidth().graphicsLayer {
        translationY=20.dp.toPx()*(1f-appear.value)
        alpha=appear.value
    }.testTag(if(rush)"arcade-rush" else "arcade-star").terraceClick(motion,click=act)
        .clip(shape).background(if(rush)Color(0xff0153a9) else Color(0xff38259b))
        .border(1.5.dp,snow.copy(.28f),shape)) {
        val w=maxWidth
        val h=(w*.72f).coerceIn(215.dp,302.dp)
        Image(painterResource(if(rush)R.drawable.rush_bay else R.drawable.star_lagoon),null,
            Modifier.matchParentSize(),contentScale=ContentScale.Crop,
            alignment=BiasAlignment(0f,if(rush)-.40f else .57f))
        Box(Modifier.matchParentSize().background(Brush.horizontalGradient(
            0f to (if(rush)Color(0xf503418c) else Color(0xef1c175c)),
            .36f to (if(rush)Color(0xb60456aa) else Color(0xb3361a83)), .73f to Color.Transparent)))
        Box(Modifier.matchParentSize()) {
            val props=rushSheet()
            val toys=toySheet()
            Canvas(Modifier.matchParentSize()) {
                val u=size.width
                val y=size.height
                repeat(3) { i ->
                    val pos=when(i){0->Offset(u*.51f,y*.153f);1->Offset(u*.916f,y*.83f);else->Offset(u*.90f,y*.13f)}
                    rotate(if(i==1)22f else -19f,pos) {
                        if(rush) prop(props,JettyItem.COIN,pos,if(i==2)u*.109f else u*.146f)
                        else toy(toys,if(i==1) Toy.GEM else Toy.STAR,pos,if(i==2)u*.122f else u*.164f)
                    }
                }
            }
            CoverPip(p,if(rush)0 else 1,Modifier.align(Alignment.BottomEnd).offset(x=w*.119f,y=w*.156f)
                .requiredSize(w*.84f).graphicsLayer {
                    rotationZ=if(rush)10f else -7f
                    translationX=(1f-appear.value)*size.width*.22f
                })
        }
        val font=LocalDensity.current.fontScale
        Column(Modifier.width(w*.5f).heightIn(min=h).padding(start=20.dp,top=18.dp,bottom=18.dp),
            verticalArrangement=Arrangement.SpaceBetween) {
            Label("Best  $unitText",13,900,snow,Modifier.background(ArcadeNavy.copy(.48f),CircleShape)
                .padding(horizontal=11.dp,vertical=5.dp))
            Column(Modifier.rotate(-4f).padding(vertical=6.dp)) {
                val title=if(rush)"Cove" else "Star"
                val line=if(rush)"Rush" else "Catch"
                val n=(min(46f,w.value*.116f)/font).roundToInt()
                for(t in listOf(title,line)) Box(Modifier.offset(y=if(t==line)(-7).dp else 0.dp)) {
                    Label(t,n,900,Color(0xff2b135f),Modifier.offset(y=4.dp))
                    Label(t,n,900,if(t==title) snow else Color(0xffffde49))
                }
            }
            Row(Modifier.background(Color(0xffffd33d),CircleShape).heightIn(min=43.dp)
                .padding(horizontal=18.dp,vertical=7.dp),verticalAlignment=Alignment.CenterVertically,
                horizontalArrangement=Arrangement.spacedBy(7.dp)) {
                Symbol(TerraceIcon.PLAY,15,Ink)
                Label("Play",16,900,Ink)
            }
        }
    }
}
