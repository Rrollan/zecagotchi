package com.solagotchi

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.*

private val views=intArrayOf(R.drawable.sail_0,R.drawable.sail_1,R.drawable.sail_2,
    R.drawable.sail_3,R.drawable.sail_4,R.drawable.sail_5)
private val shells=intArrayOf(R.drawable.shell_0,R.drawable.shell_1,R.drawable.shell_2,
    R.drawable.shell_3,R.drawable.shell_4,R.drawable.shell_5)
private val residents=intArrayOf(R.drawable.wild_0,R.drawable.wild_1,R.drawable.wild_2)

@Composable internal fun Shell(i:Int,m:Modifier)=Image(painterResource(shells[i]),"Mystery egg",m)
@Composable internal fun Resident(i:Int,m:Modifier)=Image(painterResource(residents[i]),WildGame.friends[i],m)

@Composable internal fun Ports(g:Garden,game:IslandWalk,select:(Int)->Unit,close:()->Unit){
    val motion=systemMotionEnabled()
    val friends=g.outerGame?.completed ?: g.prefs.getInt("sea.gardens",0)
    BoxWithConstraints(Modifier.fillMaxSize().background(Ink.copy(.46f)).clickable(onClick=close),contentAlignment=Alignment.Center) {
        val wide=maxWidth>=660.dp && maxHeight<465.dp
        Column(Modifier.widthIn(max=if(wide)756.dp else 540.dp).fillMaxWidth().padding(12.dp).clip(RoundedCornerShape(28.dp))
            .background(Color(0xfffffcf4)).clickable(enabled=false){}.verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement=Arrangement.spacedBy(10.dp)){
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                Label("Sail to an island",23,950,Ink,Modifier.weight(1f))
                Label("Close",15,950,Cobalt,Modifier.clip(CircleShape).background(Lilac)
                    .terraceClick(motion,"Close",click=close).padding(horizontal=13.dp,vertical=12.dp))
            }
            @Composable fun Group(region:Int,mod:Modifier){
                Column(mod,verticalArrangement=Arrangement.spacedBy(5.dp)){
                val outer=region==1
                Label(if(outer)"Outer islands" else "Home islands",16,950,Soft)
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(7.dp)){
                    for(i in 0..2){
                        val title=islandName(i,outer)
                        val active=game.outer==outer && game.at==i
                        val can=outer || g.island.unlocked(i)
                        val met=if(outer)friends and (1 shl i)!=0 else g.island.has(i)
                        Column(Modifier.weight(1f).clip(RoundedCornerShape(17.dp)).background(if(active)Lilac else snow)
                            .border(if(active)2.dp else 1.dp,if(active)Cobalt else Color(0xffe7e2de),RoundedCornerShape(17.dp))
                            .then(if(can)Modifier.terraceClick(motion,title){select(i+region*3)} else Modifier)
                            .padding(4.dp),horizontalAlignment=Alignment.CenterHorizontally){
                            Image(painterResource(views[i+region*3]),null,Modifier.fillMaxWidth().aspectRatio(if(wide)1.67f else 1.2f)
                                .clip(RoundedCornerShape(13.dp)).alpha(if(can)1f else .38f),contentScale=ContentScale.Crop)
                            Label(title,13,950,Ink,Modifier.padding(top=6.dp),center=true)
                            Row(Modifier.height(29.dp),verticalAlignment=Alignment.CenterVertically) {
                                val m=Modifier.size(25.dp)
                                if(!met)Shell(i+region*3,m) else if(outer)Resident(i,m) else IslandArt(i,m)
                                Label(if(!can)"Locked" else if(outer)WildGame.friends[i] else Inlet.entries[i].buddy,12,850,Soft)
                            }
                        }
                    }
                }
                }
            }
            if(wide)Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(12.dp)){
                Group(1,Modifier.weight(1f))
                Group(0,Modifier.weight(1f))
            }else{
                Group(1,Modifier.fillMaxWidth())
                Group(0,Modifier.fillMaxWidth())
            }
        }
    }
}
