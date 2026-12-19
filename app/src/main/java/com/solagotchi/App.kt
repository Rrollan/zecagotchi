package com.solagotchi

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.animation.core.*
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.core.view.WindowCompat
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.*
import androidx.lifecycle.*
import androidx.lifecycle.compose.*
import kotlinx.coroutines.*
import kotlin.math.*

internal fun needsPipStage(page: Int, panel: String, playing: Boolean): Boolean =
    page == 0 || page == 5 || (page == 4 && playing) || panel == "preview" || panel == "rewind"

@Composable fun App(g: Garden) {
    CompositionLocalProvider(LocalMarketClock provides rememberMarketClock()) {
        RiveStage(systemMotionEnabled() && (g.page==TidePage || needsPipStage(g.page, g.panel, g.active)), island=g.page==TidePage) {
            GardenContent(g)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable private fun GardenContent(g: Garden) {
    val state = remember { WalletUiState() }
    val owner=androidx.lifecycle.compose.LocalLifecycleOwner.current
    LaunchedEffect(owner){
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED){
            while(true){delay(60000);g.tick()}
        }
    }
    LaunchedEffect(g.page) {
        if (g.page != 1) g.overview()
    }
    BackHandler(g.panel.isEmpty() && g.page != 0) {
        when (g.page) {
            RushPage -> if (g.rush.state == RoundState.Playing) g.rush.pause() else g.leaveRush()
            4 -> if (g.active) g.game.pause() else g.leaveGame()
            ArcadePage -> g.page = g.arcadeOrigin
            2, TidePage -> g.page = 1
            1 -> g.page = 0
            else -> g.page = 0
        }
    }
    MaterialTheme(colorScheme=lightColorScheme(primary=DuoGreen,onPrimary=snow,surface=Paper,onSurface=Ink,background=Paper)){
        val pages = rememberSaveableStateHolder()
        // Keep each scroll position without retaining invisible screens, clocks or GL surfaces.
        when(g.page){
            0 -> HomeScreen(g,state)
            TidePage -> key(g.tideIndex) { PlayHabitat(g,g.tideIndex) }
            else -> StandardPage(g,state,pages)
        }
        if(g.panel!=""){
            ModalBottomSheet(onDismissRequest={g.panel=""},sheetState=rememberModalBottomSheetState(skipPartiallyExpanded=true),
                containerColor=Paper,contentColor=Ink,shape=RoundedCornerShape(topStart=32.dp,topEnd=32.dp),
                dragHandle={Box(Modifier.padding(vertical=12.dp).size(37.dp,5.dp).background(Soft.copy(.29f),RoundedCornerShape(8.dp)))}) {
                Column(Modifier.fillMaxWidth().verticalScroll(key(g.panel) { rememberScrollState() }).padding(horizontal=20.dp).imePadding(),
                    verticalArrangement=Arrangement.spacedBy(14.dp)){
                    when(g.panel){
                        "widgets" -> PostcardShelf(g)
                        "wallet", "analysis" -> ShoreMenu(g)
                        "quick" -> ShoreMenu(g)
                        "friends" -> FriendShelf(g)
                        "settings"->Settings(g)
                        "preview"->PreviewWeather(g)
                    }
                    Spacer(Modifier.height(24.dp))
                }
            }
        }
    }
}
@Composable
internal fun StandardPage(g:Garden,state:WalletUiState,pages:androidx.compose.runtime.saveable.SaveableStateHolder) {
    val play = g.page == 4 || g.page == RushPage || g.page==ArcadePage
    val motion = systemMotionEnabled()
    DisposableEffect(g.host,play) {
        val controller = WindowCompat.getInsetsController(g.host.window,g.host.window.decorView)
        val old = controller.isAppearanceLightStatusBars
        val nav = controller.isAppearanceLightNavigationBars
        controller.isAppearanceLightStatusBars = !play
        if (play) controller.isAppearanceLightNavigationBars = false
        onDispose {
            controller.isAppearanceLightStatusBars = old
            if (play) controller.isAppearanceLightNavigationBars = nav
        }
    }
    CompositionLocalProvider(LocalCove provides false) {
    if(g.page==RushPage) {
        RushScreen(g)
    } else if(g.page==ArcadePage) {
        Arcade(g)
    } else Box(Modifier.fillMaxSize().background(if (play) MidnightSea else CoastPaper)) {
        if (!play) SectionSky(g.page)
        BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding().imePadding(),contentAlignment=Alignment.TopCenter) {
            val w=if (play || g.page==1) maxWidth else minOf(maxWidth,540.dp)
            val screenH=maxHeight
            val tight=screenH<640.dp
            val dense=w<356.dp || LocalDensity.current.fontScale>1.17f || tight || g.ru && w<386.dp
            Column(Modifier.width(w).fillMaxHeight()) {

                val phase = remember(g.page) { Animatable(if(motion) 0f else 1f) }
                LaunchedEffect(phase) { phase.animateTo(1f, tween(246, easing=LinearOutSlowInEasing)) }
                Box(Modifier.weight(1f).fillMaxWidth().graphicsLayer {
                    translationY=(1f-phase.value)*14.dp.toPx()
                    alpha=.42f+.58f*phase.value
                }) {
                    pages.SaveableStateProvider(g.page) {
                        if (play) Play(g, screenH) else if (g.page==1) Adventures(g) else Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                            .padding(horizontal=18.dp,vertical=11.dp),
                            verticalArrangement=Arrangement.spacedBy(14.dp)) {
                            when(g.page) {
                                2->InspectRequest(g)
                                3->Quests(g)
                                5->Wardrobe(g,state)
                            }
                            Spacer(Modifier.height(4.dp))
                        }
                    }
                }
                if(!play) HomeNavigation(g,motion,dense,Modifier.align(Alignment.CenterHorizontally).widthIn(max=610.dp).padding(horizontal=12.dp,vertical=6.dp).fillMaxWidth()
                    .height(if(tight || dense) 60.dp else 74.dp)) {}
            }
        }
    }
}

}

@Composable fun Header(g:Garden,s:WalletUiState) {
    val motion = systemMotionEnabled()
    val small=LocalConfiguration.current.screenWidthDp<380 || LocalDensity.current.fontScale>1.12f
    Row(Modifier.fillMaxWidth().padding(start=16.dp,end=10.dp,top=3.dp,bottom=3.dp),
        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(2.dp)) {
        Row(Modifier.weight(1f).heightIn(min=48.dp).terraceClick(motion,g.l("Home","Дом")) {
            g.buzz(); g.page=0
        },verticalAlignment=Alignment.CenterVertically) {
            PipBadge(g.p,if(small) 34 else 39)
            Spacer(Modifier.width(8.dp))
            TerraceText(g.p.name, if(small) 18 else 21,weight=900)
        }
        Box(Modifier.heightIn(min=48.dp).terraceClick(motion) {g.buzz();g.panel="wallet"},
            contentAlignment=Alignment.Center) {
            Row(Modifier.background(if(s.address!=null) DuoGreenTint else DuoPurpleTint,CircleShape)
                .border(2.dp,if(s.address!=null) DuoGreen else Color(0xffD5C4FF),CircleShape)
                .padding(horizontal=12.dp,vertical=8.dp), verticalAlignment=Alignment.CenterVertically) {
                if(s.address!=null) {
                    Box(Modifier.size(8.dp).background(DuoGreen,CircleShape))
                    Spacer(Modifier.width(6.dp))
                }
                TerraceText(if(small && s.address!=null) s.address.take(4)+"…" else
                    s.address?.short() ?: g.l("Connect","Кошелёк"),if(small) 12 else 14, color = if(s.address!=null) Green else DuoPurple)
            }
        }
        if (g.page != 2) IconControl(TerraceIcon.SCAN,g.l("Token scanner","Сканер токена"),motion) {
            g.buzz(); g.page=2
        }
        IconControl(TerraceIcon.GEAR,g.l("Settings","Настройки"),motion) {g.buzz();g.panel="settings"}
    }
}

@Composable fun ForecastPanel(g:Garden,detail:Boolean=false){
    val f=g.report
    val wallet=f.wallet!=null
    val first=f.coins.firstOrNull()
    val tint=if((f.change?:0.0)<0) Red else Green
    val label=if(f.demo)g.l("Public example","Пример из сети") else if(wallet)g.l("My wallet","Мой кошелёк") else (first?.symbol?:coinBook[g.prefs.getString("focus",SOL)]?.second.orEmpty())+g.l(" watch"," · рынок")
    val value=when {
        g.hidden->"••••••"
        f.coins.isEmpty()->"—"
        else->money(f.total)
    }
    Panel(Modifier.fillMaxWidth(),snow,22,4,if(!detail)({g.openDetail()}) else null){
        Column(Modifier.fillMaxWidth().padding(horizontal=16.dp,vertical=13.dp),verticalArrangement=Arrangement.spacedBy(5.dp)){
            Row(verticalAlignment=Alignment.CenterVertically){
                Label(label,15,900,Ink,Modifier.weight(1f),lines=1)
                val time=when{
                    g.busy->g.l("Updating…","Обновляю…")
                    g.error && f.time==0L -> g.l("Offline","Нет связи")
                    g.error || f.fromCache || (f.time>0 && g.now-f.time>3600000)->g.l("Cached","Сохранено")
                    else->quoteTime(f.time)
                }
                Label(time,12,800,Soft)
                Spacer(Modifier.width(10.dp))
                Label(if(detail)"↻" else "→",20,900,Ink,Modifier.clickable {if(detail)g.refresh(true) else g.openDetail()}.padding(horizontal=3.dp))
            }
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                Label(value,if(value.length>10)20 else if(value.length>8)23 else 28,900,Ink,Modifier.weight(1f),lines=1)
                if(first!=null && !g.hidden){
                    if(!wallet && first.spark.size>2 && value.length<10) Spark(first.spark,tint,Modifier.width(64.dp).height(30.dp))
                    Spacer(Modifier.width(10.dp))
                    Label(pct(f.change)+"  24h",13,900,tint,Modifier.background(if(tint==Green)Color(0xffdcf8ea) else Color(0xffffe6eb),RoundedCornerShape(10.dp))
                        .padding(horizontal=8.dp,vertical=6.dp))
                }
            }
            Label(if(g.error)g.l("Refresh failed. Tap to retry.","Не удалось обновить. Нажми ещё раз.") else if(g.busy && f.time==0L)g.l("Checking the sky…","Проверяю погоду…") else if(g.hidden)g.l("Values hidden","Данные скрыты") else f.story(g.ru),
                14,800,if(g.error)Red else Ink,if(g.error)Modifier.clickable {g.refresh(true)} else Modifier,lines=3)
            if(f.partial && !g.hidden && f.change!=null)Label(g.l("24h based on ${f.historical.size}/${f.coins.size} priced tokens","За 24 ч учтено ${f.historical.size} из ${f.coins.size} оценённых токенов"),12,800,Soft)
        }
    }
}
@Composable fun Spark(values:List<Double>,color:Color,mod:Modifier){
    Canvas(mod){
        val lo=values.min();val hi=values.max()
        val line=Path()
        values.forEachIndexed { i,v ->
            val x=size.width*i/values.lastIndex
            val y=if(hi==lo)center.y else (size.height*.9f-((v-lo)/(hi-lo))*size.height*.8f).toFloat()
            if(i==0)line.moveTo(x,y) else line.lineTo(x,y)
        }
        drawPath(line,color,style=Stroke(2.dp.toPx(),cap=StrokeCap.Round,join=StrokeJoin.Round))
        line.lineTo(size.width,size.height);line.lineTo(0f,size.height);line.close()
        drawPath(line,Brush.verticalGradient(listOf(color.copy(alpha=.22f),Color.Transparent)))
    }
}
@Composable fun Title(s:String){Label(s,26,900)}
@Composable fun Section(title:String,caption:String="",content:@Composable ColumnScope.()->Unit) {
    Panel(Modifier.fillMaxWidth(),snow,21,3){
        Column(Modifier.fillMaxWidth().padding(16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
            if(title.isNotEmpty())Label(title,19,900)
            if(caption.isNotEmpty())Label(caption,14,700,Soft)
            content()
        }
    }
}
@Composable fun Pill(text:String,on:Boolean,mod:Modifier=Modifier,action:()->Unit) {
    val source = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val shape = RoundedCornerShape(16.dp)
    val lip = if (on) DuoBlueEdge else DuoBorderDark
    val fill = if (on) DuoBlue else snow
    val border = if (on) DuoBlueEdge else DuoBorder
    Box(
        mod.heightIn(min=48.dp).pressMotion(source)
            .clip(shape).background(lip, shape).padding(bottom = 3.dp)
            .clip(shape).background(fill, shape).border(2.dp, border, shape)
            .semantics { selected=on }.clickable(source,null,role=Role.Tab,onClick=action)
            .padding(vertical=9.dp,horizontal=8.dp),
        contentAlignment=Alignment.Center
    ) { Label(text,14,900,if(on) snow else Ink,center=true,lines=2) }
}
