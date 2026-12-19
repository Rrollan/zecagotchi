package com.solagotchi

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import java.util.Locale
import kotlin.math.*

internal val CoastPaper = Color(0xfffffcf7)

@Composable
internal fun SectionSky(page: Int) {
    val top = when(page) {
        5 -> Color(0xffe0d4ff)
        3 -> Color(0xffd9ecff)
        2 -> Color(0xffcff9f0)
        else -> Color(0xffdfeaff)
    }
    val middle = when(page) {
        5 -> Color(0xffffe6df)
        3 -> Color(0xffedf2ff)
        else -> Color(0xfff2f1ff)
    }
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
        0f to top, .29f to middle, .56f to CoastPaper)))
}

@Composable
internal fun SectionSwitch(titles: List<String>, selected: Int, choose: (Int)->Unit) {
    val offset by animateFloatAsState(selected.toFloat(),spring(.78f,480f),label="Section")
    BoxWithConstraints(Modifier.fillMaxWidth().background(Ink.copy(.064f),CircleShape).padding(4.dp)) {
        val cell = maxWidth/titles.size
        Box(Modifier.matchParentSize()) {
            Spacer(Modifier.width(cell).fillMaxHeight().offset { IntOffset((offset*cell.toPx()).roundToInt(),0) }
                .shadow(2.dp,CircleShape).background(Paper,CircleShape))
        }
        Row(Modifier.fillMaxWidth()) {
            titles.forEachIndexed { i, t ->
                Box(Modifier.weight(1f).heightIn(min=42.dp).clip(CircleShape)
                    .semantics { this.selected=selected==i }
                    .clickable(role=Role.Tab){ if(selected!=i) choose(i) }
                    .padding(horizontal=5.dp,vertical=6.dp),contentAlignment=Alignment.Center) {
                    Label(t,15,900,if(i==selected) Cobalt else Soft,center=true)
                }
            }
        }
    }
}

private val hues = listOf(Color(0xff7754f7),Color(0xff408cf5),Color(0xff15bda1),
    Color(0xffff9246),Color(0xfff46592),Color(0xff6ebddf),Color(0xffb277ed))
internal fun tokenTint(mint: String): Color = when(mint) {
    SOL -> hues[0]
    JUP -> hues[2]
    BONK -> hues[3]
    SKR -> hues[4]
    else -> if(coinBook[mint]?.second=="USDC") hues[1] else hues[mint.hashCode().mod(hues.size)]
}

private fun Coin.countLabel(): String {
    if (units < .00001) return "%.4g".format(Locale.US,units)
    return if (units >= 1e9) "%.3g".format(Locale.US,units)
        else "%,.5f".format(Locale.US,units).trimEnd('0').trimEnd('.')
}

@Composable
internal fun AllocationView(g: Garden, f: Forecast) {
    val ru = g.ru
    val hidden = g.hidden
    var byDay by rememberSaveable(f.wallet,hidden) { mutableStateOf(false) }
    var limit by rememberSaveable(f.wallet) { mutableIntStateOf(12) }
    val coins = remember(f,byDay,hidden) {
        when {
            hidden -> f.coins.sortedBy { it.symbol }
            byDay -> f.coins.sortedByDescending { it.delta?.let(::abs) ?: -1.0 }
            else -> f.coins.sortedByDescending { it.value }
        }
    }
    fun open(coin:Coin) {
        g.buzz()
        g.share=coin
        g.panel="holding"
    }
    if (hidden) {
        Label(g.l("Values hidden","Суммы скрыты"),21,900,Soft)
    } else {
        Column(Modifier.fillMaxWidth(),horizontalAlignment=Alignment.CenterHorizontally,
            verticalArrangement=Arrangement.spacedBy(13.dp)) {
            AnimatedContent(byDay, transitionSpec={
                (fadeIn(tween(190,85)) + scaleIn(initialScale=.945f)) togetherWith fadeOut(tween(105))
            },label="Wallet composition") { daily ->
                if (daily) DailyImpact(g, f)
                else BalanceRing(f,ru,systemMotionEnabled(),::open) { byDay=true;g.tickFeedback() }
            }
            if (f.hasUnpricedAssets || f.partial || g.error || f.fromCache && g.now-f.time>3600000) {
                Label(listOfNotNull(
                    if(f.hasUnpricedAssets) f.pricedCaption(ru) else null,
                    if(f.partial) g.l("24h history for ${f.historical.size} of ${f.coins.size}",
                        "История за сутки у ${f.historical.size} из ${f.coins.size}") else null,
                    if(g.error || f.fromCache && g.now-f.time>3600000) g.l("Cached ", "Сохранено ")+quoteTime(f.time) else null
                ).joinToString(" · "),13,800,Soft,center=true)
            }
            SectionSwitch(listOf(g.l("Allocation","Состав"),g.l("24h impact","За сутки")),if(byDay)1 else 0) {
                byDay=it==1;g.tickFeedback()
            }
        }
    }
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().heightIn(min=48.dp),verticalAlignment=Alignment.CenterVertically) {
            Label(if(byDay) g.l("Price impact","Вклад в изменение") else g.l("Holdings","Активы"),20,900,Ink,Modifier.weight(1f))
            Row(Modifier.heightIn(min=48.dp).terraceClick(systemMotionEnabled()) { g.browse(SOL) }
                .padding(horizontal=4.dp),verticalAlignment=Alignment.CenterVertically) {
                Label(g.l("Prices","Курсы"),15,900,Cobalt)
                Symbol(TerraceIcon.NEXT,16,Cobalt,-90f)
            }
        }
        if(byDay) Label(g.l("Current holdings, excluding transfers","По текущим остаткам, без переводов"),13,700,Soft,
            Modifier.padding(bottom=6.dp))
        coins.take(limit).forEachIndexed { i,c ->
            key(c.mint) {
                if(i>0) Spacer(Modifier.fillMaxWidth().padding(start=56.dp).height(1.dp).background(Ink.copy(.068f)))
                AssetLine(c, f.total, byDay, hidden, ru) { open(c) }
            }
        }
        if(coins.size>limit) Key(g.l("Show more","Показать ещё"),snow,Modifier.fillMaxWidth()) {limit+=24}
    }
}

@Composable
private fun BalanceRing(f:Forecast,ru:Boolean,motion:Boolean,open:(Coin)->Unit,change:()->Unit) {
    val progress = remember { Animatable(if(motion)0f else 1f) }
    LaunchedEffect(motion){ if(motion) progress.animateTo(1f,tween(595,easing=LinearOutSlowInEasing)) else progress.snapTo(1f) }
    val list = remember(f) { f.coins.filter{it.value > 0}.sortedByDescending { it.value } }
    val value = money(f.total)
    val subtitle = if(f.hasUnpricedAssets) { if(ru) "Оценённые активы" else "Priced assets" }
        else f.marketTitle(null,ru)
    val line = if(f.change!=null) pct(f.change) + (if(ru) " за 24 ч" else " in 24h") else null
    val scale = LocalDensity.current.fontScale
    val onPress by rememberUpdatedState(open)
    val large=scale>1.26f || value.length>13
    val side = if (LocalConfiguration.current.screenHeightDp < 720) 192.dp else 220.dp
    Box(Modifier.fillMaxWidth().heightIn(min=if(large) 118.dp else side),contentAlignment=Alignment.Center) {
        if (!large) Canvas(Modifier.size(side).testTag("balance-ring")
            .pointerInput(f) {
                detectTapGestures { pos ->
                    val d = pos-Offset(size.width/2f,size.height/2f)
                    if(d.getDistance() < size.width*.35f || d.getDistance() > size.width*.51f) return@detectTapGestures
                    val a = (atan2(d.x,-d.y)/(2*PI)+1.0)%1.0
                    var end=0.0
                    list.firstOrNull { end+=it.value/f.total; a<end }?.let(onPress)
                }
            }) {
            val w=size.minDimension
            val stroke=w*.081f
            val r=w*.5f-stroke*.62f
            val start=center-Offset(r,r)
            val dim=Size(2*r,2*r)
            drawCircle(Paper.copy(.58f),r-stroke*.63f)
            drawCircle(Ink.copy(.045f),r,style=Stroke(stroke))
            var angle=-90f
            for(coin in list) {
                val degrees=(360*coin.value/f.total).toFloat()
                val gap=if(list.size==1)0f else min(2.3f,degrees*.16f)
                val sweep=min(degrees,360*progress.value-angle-90f)-gap
                if(sweep>0) {
                    val tint=tokenTint(coin.mint)
                    val style=Stroke(stroke)
                    drawArc(lerp(tint,Ink,.17f),angle+gap/2,sweep,false,start+Offset(0f,1.8.dp.toPx()),dim,style=style)
                    drawArc(Brush.verticalGradient(listOf(lerp(tint,snow,.18f),tint)),angle+gap/2,sweep,false,start,dim,style=style)
                }
                angle+=degrees
            }
        }
        Column(Modifier.widthIn(max=if(large) 400.dp else side*.73f)
            .clip(RoundedCornerShape(24.dp)).clickable(role=Role.Button,onClickLabel=if(ru)"За сутки" else "24h breakdown",onClick=change)
            .padding(vertical=13.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(5.dp)) {
            Label(subtitle,13,800,Soft,center=true)
            Label(value,if(large) 28 else min(31,(side.value*1.18f/scale/value.length).toInt().coerceAtLeast(16)),900,Ink,center=true)
            if(line!=null) Label(line,13,900,quoteInk(f.change),center=true)
        }
    }
    // Keep allocation visible when large text needs the full width for the balance.
    if (large && list.isNotEmpty() && f.total > 0.0) {
        Canvas(Modifier.fillMaxWidth().height(15.dp).clip(CircleShape).testTag("balance-strip")){
            var x=0f
            clipRect(right=size.width*progress.value) {
                list.forEach { coin ->
                    val width=(coin.value/f.total).toFloat()*size.width
                    drawRect(tokenTint(coin.mint),Offset(x,0f),Size(width,size.height))
                    if(x>0f) drawLine(Paper,Offset(x,0f),Offset(x,size.height),1.dp.toPx())
                    x+=width
                }
            }
        }
    }
}

@Composable
private fun DailyImpact(g:Garden,f:Forecast) {
    val daily=remember(f) { f.portfolioChart(walletObservations(g.prefs)) }
    val values=daily.prices
    val thumb=remember(values){ ScrubCursor() }
    var i by remember(values) { mutableIntStateOf(values.lastIndex) }
    val end=i==values.lastIndex
    val reading=if(i>=0) money(values[i]) else money(f.total)
    val time=if(i<0) "" else if(daily.observed) quoteTime(daily.times[i]) else if(end) quoteTime(f.time) else sampleLabel(i,g.ru)
    val label=if(f.hasUnpricedAssets) f.pricedCaption(g.ru) else f.marketTitle(null,g.ru)
    Column(Modifier.fillMaxWidth().heightIn(min=if(LocalConfiguration.current.screenHeightDp<720)192.dp else 220.dp),
        verticalArrangement=Arrangement.spacedBy(7.dp,Alignment.CenterVertically),horizontalAlignment=Alignment.CenterHorizontally) {
        Label(label,14,800,Soft)
        Label(reading,31,900)
        if(values.size>=2) {
            SampleGraph(values,{thumb.at(i.toFloat())},Cobalt,Modifier.fillMaxWidth().height(94.dp)
                .scrubSamples(values.lastIndex,i,label,"$time · $reading",onSelect={
                    if(i!=it){i=it;g.tickFeedback()}
                },thumb=thumb))
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically) {
                Label(if(daily.observed)g.l("On device","По замерам") else g.l("24 hours","24 часа"),13,800,Soft)
                Label(if(end) time else "$time  ↺",14,900,Cobalt,Modifier.clickable(enabled=!end,role=Role.Button,
                    onClickLabel=g.l("Latest","Сейчас")){ thumb.reset();i=values.lastIndex }.padding(5.dp))
            }
        } else Label(g.l("No complete price history","Нет полной истории цен"),14,800,Soft)
        Row(Modifier.terraceClick(systemMotionEnabled()) { g.panel="analysis" }.padding(horizontal=8.dp,vertical=6.dp),
            verticalAlignment=Alignment.CenterVertically) {
            val day=if(f.change==null)g.l("Details","Подробнее") else signedUsd(f.measured-f.previous)+"   "+pct(f.change)
            Label(day,16,900,quoteInk(f.change))
            Symbol(TerraceIcon.NEXT,15,Soft,-90f)
        }
    }
}

@Composable
internal fun AssetLine(c:Coin,total:Double,day:Boolean,hidden:Boolean,ru:Boolean,open:()->Unit) {
    val move=c.change
    val value=when {
        hidden -> "••••"
        day -> c.delta?.let(::signedUsd) ?: "—"
        else -> money(c.value)
    }
    val sub=when {
        hidden -> c.mint.short()
        day -> c.countLabel()+" "+c.symbol
        else -> c.countLabel()+"  ·  "+(portfolioWeight(c.value,total) ?: "—")
    }
    val history=remember(c,hidden){c.tickerHistory(hidden)}
    val large=LocalDensity.current.fontScale>1.16f || value.length>11 || c.symbol.length>6 || sub.length>21
    Row(Modifier.fillMaxWidth().heightIn(min=69.dp).terraceClick(systemMotionEnabled(),
        if(ru)"Открыть ${c.symbol}" else "Open ${c.symbol}",click=open).padding(vertical=10.dp),
        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)) {
        CoinSeal(c)
        Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(2.dp)) {
            Label(c.symbol,17,900)
            Label(sub,13,700,Soft)
            if(c.mint !in coinBook && !hidden) Label(c.mint.short(),12,700,Soft)
        }
        if(!large && history.isNotEmpty()) {
            val curve=remember(history){ValueCurve(history)}
            Spacer(Modifier.width(55.dp).height(24.dp).drawWithCache {
                val path=Path()
                for(i in 0..curve.last*5) {
                    val x=i/5f
                    val px=x*size.width/curve.last
                    val py=curve.height(x)*size.height
                    if(i==0) path.moveTo(px,py) else path.lineTo(px,py)
                }
                val pen=Stroke(1.85.dp.toPx(),cap=StrokeCap.Round,join=StrokeJoin.Round)
                onDrawBehind {drawPath(path,tokenTint(c.mint),style=pen)}
            })
        }
        Column(Modifier.widthIn(min=if(large)62.dp else 84.dp,max=if(large)145.dp else 110.dp),
            horizontalAlignment=Alignment.End,verticalArrangement=Arrangement.spacedBy(2.dp)) {
            Label(value,if(value.length>11)14 else 17,900,if(day)quoteInk(move) else Ink)
            if(!hidden) Label(pct(move),13,900,quoteInk(move))
        }
    }
}

@Composable
internal fun CoinSeal(c:Coin) {
    val color=tokenTint(c.mint)
    Box(Modifier.size(42.dp).background(Brush.verticalGradient(listOf(lerp(color,Paper,.16f),color)),CircleShape),
        contentAlignment=Alignment.Center) {
        when(c.mint) {
            SOL -> Canvas(Modifier.size(23.dp)) {
                val u=size.width/24
                for(i in 0..2) {
                    val x=if(i==1)0f else 4f
                    val y=2f+7.7f*i
                    drawPath(Path().apply {
                        moveTo(x*u,y*u);lineTo((x+20)*u,y*u);lineTo((24-x)*u,(y+4.6f)*u)
                        lineTo((4-x)*u,(y+4.6f)*u);close()
                    },if(i==0)Color(0xff9cffde)else Paper)
                }
            }
            JUP -> Canvas(Modifier.size(26.dp)) {
                rotate(-25f) {
                    val r=size.width*.48f
                    clipPath(Path().apply{addOval(Rect(center,r))}) {
                        drawCircle(Color(0xffffe07e),r)
                        for(i in 1..4) drawArc(color,190f,160f,false,
                            Offset(-r*.55f,i*r*.43f),Size(r*3.45f,r*2.05f),style=Stroke(r*.15f))
                    }
                }
            }
            else -> {
                val dollar=coinBook[c.mint]?.second=="USDC"
                if(dollar) Canvas(Modifier.size(29.dp)){
                    for(angle in listOf(-68f,112f))drawArc(Paper,angle,136f,false,style=Stroke(1.6.dp.toPx(),cap=StrokeCap.Round))
                }
                Label(if(dollar)"$" else c.symbol.take(1),20,900,Paper)
            }
        }
    }
}

@Composable
internal fun PositionSheet(g:Garden) {
    val f=g.report
    val coin=f.coins.firstOrNull {it.mint==g.share?.mint}
    if(coin==null) {
        Label(g.l("Price unavailable","Цена недоступна"),18,900)
        return
    }
    if(g.owner!=null && g.owner==f.wallet){
        Currency.entries.firstOrNull {it.mint==coin.mint}?.let { QuickActions(g,asset=it) }
    }
    QuoteInspector(g,coin)
    if(!g.hidden && g.walletReport.wallet!=null && g.marketMint==null)PriceAlertControl(g,coin)
}

/** The value owned and a token's unit quote are two different quantities. */
@Composable
internal fun QuoteInspector(g:Garden, coin:Coin) {
    val report = g.report
    val wallet = report.wallet != null
    val shown = !g.hidden
    val samples=remember(coin,shown) { coin.tickerHistory(!shown) }
    val thumb=remember(samples) { ScrubCursor() }
    var at by remember(samples){ mutableIntStateOf(samples.lastIndex) }
    val latest=at==samples.lastIndex
    val value=if(latest)coin.price else samples[at]
    val move=if(latest)coin.change else changeSince(samples.first(),value)
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,
        horizontalArrangement=Arrangement.spacedBy(11.dp)) {
        CoinSeal(coin)
        Column(Modifier.weight(1f)) {
            Label(coin.symbol,22,900)
            Label(coin.mint.short(),13,800,Soft)
        }
        if(wallet && shown) Column(horizontalAlignment=Alignment.End,modifier=Modifier.weight(1.2f)){
            Label(money(coin.value),20,900)
            Label(coin.countLabel()+" "+coin.symbol,13,800,Soft)
        }
    }
    if(shown) {
        Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(7.dp)) {
            val scope=g.l("Price per ${coin.symbol}","Цена за 1 ${coin.symbol}")
            Label(scope,14,800,Soft)
            FlowRow(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,
                itemVerticalAlignment=Alignment.CenterVertically) {
                Label(unitQuote(value),26,900)
                if(move!=null) Label(pct(move)+if(latest)g.l(" · 24h"," · 24 ч")else g.l(" from start"," от начала"),14,900,quoteInk(move))
            }
            if(samples.size>=2){
                SampleGraph(samples,{thumb.at(at.toFloat())},tokenTint(coin.mint),Modifier.fillMaxWidth().height(130.dp)
                    .scrubSamples(samples.lastIndex,at,scope,unitQuote(value),onSelect={
                        if(it!=at){ at=it;g.tickFeedback() }
                    },thumb=thumb))
                SampleSteps(at,samples.lastIndex,g.ru){thumb.reset();at=it;g.tickFeedback()}
            } else Label(g.l("No price history","Нет истории цен"),13,800,Soft)
            if(wallet && coin.delta!=null) Row(Modifier.fillMaxWidth().padding(vertical=4.dp),verticalAlignment=Alignment.CenterVertically) {
                Label(g.l("Price impact · 24h","Вклад в портфель за сутки"),14,800,Soft,Modifier.weight(1f))
                Label(signedUsd(coin.delta!!),16,900,quoteInk(coin.delta))
            }
            if(coin.thin || coin.volatile) Label(if(coin.thin)g.l("Low reserves","Малые резервы") else g.l("High volatility","Высокая волатильность"),14,800,Red)
        }
    } else Label(g.l("Values hidden","Суммы скрыты"),16,800,Soft)
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(9.dp)) {
        Key(g.l("Token QR","QR токена"),snow,Modifier.weight(1f),"scan",14) {g.share=coin;g.panel="qr"}
        Key(g.l("Inspect","Проверить"),Cobalt,Modifier.weight(1f),size=14) {g.panel=""; g.page=2;g.scan(coin.mint)}
    }
}

@Composable
internal fun XpCount(xp:Int) {
    Row(Modifier.heightIn(min=46.dp).background(Paper.copy(.80f),CircleShape)
        .padding(horizontal=13.dp,vertical=10.dp),verticalAlignment=Alignment.CenterVertically,
        horizontalArrangement=Arrangement.spacedBy(6.dp)) {
        Glyph("star",22)
        Label("$xp XP",15,900,Ink)
    }
}
