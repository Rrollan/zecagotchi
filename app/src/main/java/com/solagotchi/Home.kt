package com.solagotchi

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.core.content.edit
import androidx.core.view.WindowCompat
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlin.math.*

internal val LocalCove = staticCompositionLocalOf<Boolean?> { null }
internal val CoveInk = Color(0xff282547)
internal val CovePaper = Color(0xfffffaf5)
internal val NightSea = Color(0xff18123b)
internal val coveText: Color @Composable get() = if (LocalCove.current == false) CoveInk else Color.White
internal val coveAccent: Color @Composable get() = if (LocalCove.current == false) Cobalt else Color(0xffd599ff)

private val Sunbeam = Color(0xffffed46)
private val DeepBlue = Color(0xff1b1939)
private val Coral = Color(0xffffd6c4)

@Composable
internal fun TerraceText(
    text: String, size: Int, modifier: Modifier = Modifier, weight: Int = 800,
    color: Color = coveText, center: Boolean = false, lines: Int = 1
) {
    val scale = LocalDensity.current.density
    ProvideTextStyle(androidx.compose.ui.text.TextStyle(shadow = if(LocalCove.current!=null) null else Shadow(Color(0x73002253),
        Offset(0f, scale * .96f), scale * 2.9f))) {
        Label(text, size, weight, color, modifier, lines, center)
    }
}

internal enum class TerraceIcon { SCAN, GEAR, EYE, CLOSED, HOME, MARKET, CLOSET, QUESTS, ARROW, PLAY, NEXT }

@Composable
internal fun Symbol(icon: TerraceIcon, size: Int, color: Color = Color.White, angle: Float = 0f) {
    Box(Modifier.size(size.dp).rotate(angle).drawWithCache {
        val path = Path()
        val stroke = Stroke(2.1f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val scale = this.size.minDimension / 24f
        when (icon) {
            TerraceIcon.HOME -> path.apply {
                moveTo(1f, 11.1f); lineTo(12f, 1.9f); lineTo(23f, 11.1f); lineTo(21f, 11.1f)
                lineTo(21f, 22f); lineTo(14.6f, 22f); lineTo(14.6f, 15.1f); lineTo(9.4f, 15.1f)
                lineTo(9.4f, 22f); lineTo(3f, 22f); lineTo(3f, 11.1f); close()
            }
            TerraceIcon.SCAN -> path.apply {
                moveTo(3f, 8f); lineTo(3f, 6f); quadraticTo(3f, 3f, 6f, 3f); lineTo(8f, 3f)
                moveTo(16f, 3f); lineTo(18f, 3f); quadraticTo(21f, 3f, 21f, 6f); lineTo(21f, 8f)
                moveTo(3f, 16f); lineTo(3f, 18f); quadraticTo(3f, 21f, 6f, 21f); lineTo(8f, 21f)
                moveTo(16f, 21f); lineTo(18f, 21f); quadraticTo(21f, 21f, 21f, 18f); lineTo(21f, 16f)
                moveTo(2f, 12f); lineTo(22f, 12f)
            }
            TerraceIcon.GEAR -> path.apply {
                for (index in 0 until 32) {
                    val a = (index - .5f) * PI.toFloat() / 16f
                    val radius = if (index % 4 < 2) 10.45f else 8.04f
                    val x = 12 + cos(a) * radius
                    val y = 12 + sin(a) * radius
                    if (index == 0) moveTo(x, y) else lineTo(x, y)
                }
                close()
                addOval(Rect(8.5f, 8.5f, 15.5f, 15.5f))
            }
            TerraceIcon.CLOSET -> path.apply {
                moveTo(9.1f, 6.4f); cubicTo(9.1f, .8f, 17.2f, 2.4f, 14.4f, 7.3f)
                quadraticTo(11.8f, 9.4f, 12f, 10.4f)
                lineTo(21f, 16.8f); quadraticTo(24f, 19.6f, 20.1f, 19.8f)
                lineTo(3.9f, 19.8f); quadraticTo(0f, 19.6f, 3f, 16.8f); lineTo(12f, 10.4f)
            }
            TerraceIcon.QUESTS -> path.apply {
                addRoundRect(RoundRect(Rect(4f, 4.1f, 20f, 22f), CornerRadius(3.1f)))
                moveTo(8.3f, 13.4f); lineTo(11.2f, 16.2f); lineTo(16.2f, 10.6f)
            }
            TerraceIcon.EYE, TerraceIcon.CLOSED -> path.apply {
                moveTo(1.5f, 12f); cubicTo(6f, 3f, 18f, 3f, 22.5f, 12f)
                cubicTo(18f, 21f, 6f, 21f, 1.5f, 12f); close()
                addOval(Rect(8.9f, 8.9f, 15.1f, 15.1f))
                if (icon == TerraceIcon.CLOSED) {
                    moveTo(3f, 3f); lineTo(21f, 21f)
                }
            }
            TerraceIcon.PLAY -> path.apply {
                moveTo(9.25f, 6.8f); lineTo(17.2f, 12f); lineTo(9.25f, 17.2f); close()
            }
            TerraceIcon.ARROW -> path.apply {
                moveTo(4f, 20f); lineTo(19f, 5f)
                moveTo(6f, 5f); lineTo(19f, 5f); lineTo(19f, 18f)
            }
            TerraceIcon.NEXT -> path.apply {
                moveTo(4.5f, 8f); lineTo(12f, 15.2f); lineTo(19.5f, 8f)
            }
            else -> Unit
        }
        onDrawBehind {
            scale(scale, scale, Offset.Zero) {
                when (icon) {
                    TerraceIcon.PLAY -> {
                        drawCircle(color, 11.2f, Offset(12f, 12f))
                        drawPath(path, Color.White)
                    }
                    TerraceIcon.MARKET -> for (i in 0..2) {
                        val height = 7f + 6f * i
                        drawRoundRect(color, Offset(3f + 7f * i, 21f - height),
                            Size(4.1f, height), CornerRadius(.85f))
                    }
                    TerraceIcon.HOME -> drawPath(path, color)
                    TerraceIcon.QUESTS -> {
                        drawPath(path, color, style = stroke)
                        drawRoundRect(Paper, Offset(8f, 2f), Size(8f, 4f), CornerRadius(2f))
                        drawRoundRect(color, Offset(8f, 2f), Size(8f, 4f), CornerRadius(2f), style = stroke)
                    }
                    else -> drawPath(path, color, style = stroke)
                }
            }
        }
    })
}

@Composable
internal fun Modifier.terraceClick(
    motion: Boolean, label: String? = null, enabled: Boolean = true, click: () -> Unit
): Modifier {
    val source = remember { MutableInteractionSource() }
    return terracePress(source, motion).clickable(source, null, enabled = enabled, role = Role.Button,
        onClickLabel = label, onClick = click)
}

@Composable
internal fun IconControl(
    icon: TerraceIcon, name: String, motion: Boolean, onTap: () -> Unit
) {
    Box(Modifier.size(48.dp).semantics { contentDescription = name }.terraceClick(motion, click = onTap),
        contentAlignment = Alignment.Center) {
        if (LocalCove.current!=null) Symbol(icon, if(icon==TerraceIcon.GEAR)26 else 23,coveText)
        else if (icon == TerraceIcon.SCAN || icon == TerraceIcon.GEAR) {
            Box(Modifier.size(39.dp).background(Color(0x36002181), CircleShape)
                .border(.8.dp, Color.White.copy(.37f), CircleShape),contentAlignment=Alignment.Center) {
                Symbol(icon, 22)
            }
        } else Symbol(icon, 24)
    }
}

@Composable
internal fun ZecCoin() {
    Canvas(Modifier.size(23.dp)) {
        drawCircle(Color(0xffffbb23))
        val s=size.width
        fun bar(x:Float,y:Float,a:Float,b:Float,w:Float) =
            drawLine(Ink, Offset(x*s,y*s), Offset(a*s,b*s),w*s)
        bar(.5f,.12f,.5f,.27f,.109f)
        bar(.25f,.275f,.75f,.275f,.134f)
        bar(.705f,.276f,.295f,.724f,.139f)
        bar(.25f,.725f,.75f,.725f,.134f)
        bar(.5f,.72f,.5f,.88f,.109f)
    }
}

internal fun Mood.terraceTitle(ru: Boolean): String = when (this) {
    Mood.SUN -> if (ru) "Радость" else "Sunny"
    Mood.RAIN -> if (ru) "Грусть" else "Sad"
    Mood.STORM -> if (ru) "Тревога" else "Nervous"
    Mood.BREEZE -> if (ru) "Штиль" else "Calm"
    Mood.CURIOUS -> if (ru) "Интерес" else "Curious"
    Mood.NAP -> if (ru) "Сон" else "Sleepy"
}

@Composable
internal fun PipBadge(pet: Pet, size: Int) {
    val head = pipPortrait(pet, Mood.BREEZE, 272)
    val stage = Growth.at(pet.xp).shape
    Canvas(Modifier.size(size.dp).clip(CircleShape).background(Color(0xff97ddfc))
        .border(1.6.dp, Color.White, CircleShape)) {
        if (head != null) {
            val crop = (head.width * (.50f - .025f * stage)).roundToInt()
            val midpoint = head.height * (.33f - .075f * stage)
            val origin = IntOffset((head.width - crop) / 2, (midpoint - crop * .49f).roundToInt().coerceAtLeast(0))
            drawImage(head, srcOffset = origin, srcSize = IntSize(crop, crop),
                dstSize = IntSize(this.size.width.roundToInt(), this.size.height.roundToInt()),
                filterQuality = FilterQuality.Medium)
        }
    }
}

/** Reserve the age first. A second label is useful only if it fits as a whole. */
@Composable
internal fun ProfileStatus(age: String, mood: String, size: Int) {
    val full = "$age · $mood"
    Layout(
        modifier = Modifier.clearAndSetSemantics { stateDescription = full },
        content = {
            TerraceText(full, size, weight = 800)
            TerraceText(age, size, weight = 800)
        }
    ) { children, bounds ->
        val natural = children[0].measure(bounds.copy(minWidth = 0, maxWidth = Constraints.Infinity))
        val line = if (natural.width <= bounds.maxWidth) natural else children[1].measure(bounds)
        layout(bounds.constrainWidth(line.width), line.height) { line.placeRelative(0, 0) }
    }
}

@Composable
internal fun Identity(
    cheeky: Boolean, pet: Pet, mood: Mood, ru: Boolean, motion: Boolean, dense: Boolean, modifier: Modifier, profile: () -> Unit
) {
    val age = Growth.at(pet.xp).title(ru)
    Row(modifier.heightIn(min = 48.dp).terraceClick(motion,
        if (ru) "Профиль · ${pet.name}" else "${pet.name}’s profile", click = profile),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val stage = Growth.at(pet.xp)
        val fraction by animateFloatAsState(stage.progress(pet.xp), if (motion) tween(490) else snap(), label = "Growth")
        Box(Modifier.drawWithCache {
            val weight = 3.dp.toPx()
            val inset = Offset(weight * .5f, weight * .5f)
            val arcSize = Size(size.width - weight, size.height - weight)
            val bar = Stroke(weight, cap = StrokeCap.Round)
            val color = if (pet.night) DuoYellow else DuoGreen
            onDrawBehind {
                drawArc(if (pet.night) DuoNightBorder else Paper.copy(.68f), 0f, 360f, false,
                    inset, arcSize, style = bar)
                if (fraction > 0f) drawArc(color, -90f, fraction * 360f, false, inset, arcSize, style = bar)
            }
        }.padding(3.dp)) {
            PipBadge(pet, if (dense) 32 else 37)
        }
        Column(Modifier.weight(1f, fill = false)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TerraceText(pet.name, if (dense) 19 else 25, weight = 900, modifier = Modifier.weight(1f, fill = false))
                Spacer(Modifier.width(4.dp))
                Symbol(TerraceIcon.NEXT, 16, coveText)
            }
            ProfileStatus(age, mood.terraceTitle(ru), if (dense) 11 else 12)
        }
    }
}

@Composable
private fun QuickTools(g: Garden, motion: Boolean, cancel: () -> Unit) {
    Row {
        IconControl(TerraceIcon.SCAN, g.l("Token scanner", "Сканер токена"), motion) {
            cancel()
            g.buzz()
            g.page = 2
        }
        IconControl(TerraceIcon.GEAR, g.l("Settings", "Настройки"), motion) {
            cancel()
            g.buzz()
            g.panel = "settings"
        }
    }
}

internal data class TerraceQuote(
    val source: String, val value: String, val daily: String?, val units: String?, val coverage: String?
)

internal fun terraceQuote(report: Forecast, focus: String?, hidden: Boolean, ru: Boolean): TerraceQuote {
    fun l(en: String, rus: String) = if (ru) rus else en
    val token = report.coins.firstOrNull()
    val wallet = report.wallet != null
    val priced = report.coins.size
    val limited = wallet && priced > 0 && priced < report.totalHeld
    val source = when {
        !wallet -> if(token?.mint==ZEC || focus==ZEC) "Zcash · ZEC" else report.marketTitle(focus,ru)
        report.wallet == Basket -> l("Demo portfolio", "Демо-портфель")
        report.demo -> l("Public example", "Пример из сети")
        else -> l("My wallet", "Мой кошелёк")
    }
    if (hidden) return TerraceQuote(source, "••••••", null, null, null)
    if (token == null) {
        val empty = wallet && !report.demo && report.time > 0 && report.totalHeld == 0
        return TerraceQuote(source, if(empty) money(0.0) else "—", null, null, null)
    }
    val coverage = when {
        limited -> l("Priced $priced of ${report.totalHeld}", "Оценено $priced из ${report.totalHeld}")
        wallet -> l("Portfolio · USD", "Портфель · USD")
        else -> null
    }
    val day = l("24h", "24 ч")
    val subject = when {
        !wallet -> token.symbol
        limited || report.partial -> l("History ${report.historical.size}/$priced", "История ${report.historical.size}/$priced")
        else -> l("Portfolio", "Портфель")
    }
    return TerraceQuote(source, if (wallet) money(report.total) else unitQuote(token.price),
        "$subject · $day", report.solQuantity(), coverage)
}

internal fun Garden.setHomePrivacy(hide: Boolean) {
    hidden = hide
    if(hide) {
        val nm=host.getSystemService(android.app.NotificationManager::class.java)
        nm.cancel(TOKEN_NOTICE);nm.cancel(WALLET_NOTICE)
    }
    prefs.edit { putBoolean("private", hide) }
    refreshWidget(host)
}

@Composable
private fun Dashboard(
    g: Garden, motion: Boolean, dense: Boolean, modifier: Modifier, cancel: () -> Unit, hint: @Composable () -> Unit
) {
    val report = g.report
    val focus = g.prefs.getString("focus", ZEC)
    val ru = g.ru
    val hidden = g.hidden
    val quote = remember(report, focus, hidden, ru) { terraceQuote(report, focus, hidden, ru) }
    val stale = report.time > 0 && (g.error || report.fromCache || g.now - report.time > 3_600_000)
    val eye = if (hidden) g.l("Show amounts", "Показать суммы") else g.l("Hide amounts", "Скрыть суммы")
    val wallet = g.l("Zcash price", "Открыть кошелёк")
    val market = g.l("Open adventures", "Открыть рынок")
    val small = if (dense) 11 else 13
    val dark = LocalCove.current == true
    val source = when {
        report.demo -> g.l("Example", "Пример")
        report.wallet != null -> g.l("Wallet", "Кошелёк")
        else -> report.coins.firstOrNull()?.symbol ?: coinBook[focus]?.second ?: focus?.short().orEmpty()
    }
    val priceSize = when {
        quote.value.length > 14 -> if (dense) 16 else 21
        quote.value.length > 10 -> if (dense) 20 else 25
        dense -> 26
        else -> 39
    }

    Column(modifier, horizontalAlignment = Alignment.Start) {
        // Keep the eye's 48 dp target, including when the source has a short symbol.
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f, fill = false).heightIn(min = 48.dp).terraceClick(motion, wallet) {
                    cancel()
                    g.buzz()
                    g.panel = "wallet"
                }, contentAlignment = Alignment.CenterStart) {
                    Row(Modifier.background(if (dark) DuoNightCard else Paper, CircleShape)
                        .border(2.dp, if (dark) DuoNightBorder else DuoBorder, CircleShape)
                        .padding(start = 6.dp, end = 9.dp, top = 5.dp, bottom = 5.dp),
                        verticalAlignment=Alignment.CenterVertically, horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                        if (report.wallet != null || (report.coins.firstOrNull()?.mint ?: focus) == ZEC) ZecCoin()
                        TerraceText(source, if (dense) 12 else 14, Modifier.weight(1f, fill = false)
                            .clearAndSetSemantics { contentDescription = quote.source })
                        Symbol(TerraceIcon.NEXT, 13, coveText)
                    }
                }
                IconControl(if (hidden) TerraceIcon.CLOSED else TerraceIcon.EYE, eye, motion) {
                    cancel()
                    g.buzz()
                    g.setHomePrivacy(!hidden)
                }
            }
            hint()
        }
        Column(Modifier.heightIn(min = 48.dp)
            .terraceClick(motion, market) { cancel(); g.buzz(); g.openDetail() }) {
            if (hidden) {
                TerraceText(quote.value, priceSize, weight = 900, modifier = Modifier.clearAndSetSemantics {
                    contentDescription = if (ru) "Суммы скрыты" else "Values hidden"
                })
            } else {
                FlowRow(Modifier, verticalArrangement = Arrangement.spacedBy(1.dp),
                    itemVerticalAlignment = Alignment.CenterVertically) {
                    TerraceText(quote.value, priceSize, weight = 900, modifier = Modifier.padding(end = 8.dp))
                    quote.coverage?.let {
                        TerraceText(it, small, weight = 900, color = if (dark) Sunbeam else CoveInk)
                    }
                }
                val change = report.change
                if (quote.daily != null) {
                    FlowRow(verticalArrangement = Arrangement.spacedBy(2.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                        val accent = when {
                            change == null || change == 0.0 -> coveText
                            change < 0.0 -> if (dark) Coral else Color(0xffa42538)
                            else -> if (dark) DuoGreenShine else Color(0xff286307)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(end = 6.dp)) {
                            if (change != null && change != 0.0) {
                                Symbol(TerraceIcon.ARROW, if (dense) 15 else 19, accent, if (change > 0.0) 0f else 90f)
                                Spacer(Modifier.width(3.dp))
                            }
                            TerraceText(pct(change).trimStart('+', '-'), if (dense) 16 else 19, weight = 900, color = accent,
                                modifier = Modifier.clearAndSetSemantics { contentDescription = pct(change) })
                        }
                        TerraceText(quote.daily, small, weight = 800)
                    }
                }
                if (quote.units != null) TerraceText(quote.units, small, weight = 900)
            }
            val state = when {
                g.busy -> g.l("Updating…", "Обновляем…")
                stale -> g.l("Cached · ", "Сохранено · ") + quoteTime(report.time)
                g.error -> g.l("No connection", "Нет связи")
                report.coins.isEmpty() -> g.l("No price yet", "Пока нет цены")
                else -> null
            }
            if (state != null) TerraceText(state, small, weight = 800)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Profile(g: Garden, sample: Int, motion: Boolean, dismiss: () -> Unit) {
    val pet = g.p
    val age = Growth.at(pet.xp)
    val night=pet.night
    val ink=if(night) snow else CoveInk
    val soft=if(night) Color(0xffc7c6ea) else Soft
    val f=g.report
    val mood=g.pipMood
    val next=age.next
    val fill=animateFloatAsState(age.progress(pet.xp), if(motion) tween(360) else snap(),label="Growth")
    ModalBottomSheet(onDismissRequest=dismiss, sheetState=rememberModalBottomSheetState(skipPartiallyExpanded=true),
        containerColor=if(night)NightSea else snow, contentColor=ink,
        shape=RoundedCornerShape(topStart=32.dp,topEnd=32.dp),
        dragHandle={Box(Modifier.padding(vertical=14.dp).size(38.dp,4.dp).background(soft.copy(.23f),CircleShape))}) {
        Column(Modifier.widthIn(max=530.dp).fillMaxWidth().align(Alignment.CenterHorizontally)
            .verticalScroll(rememberScrollState()).padding(start=22.dp,end=22.dp,bottom=22.dp),
            verticalArrangement=Arrangement.spacedBy(15.dp)) {
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,
                horizontalArrangement=Arrangement.spacedBy(16.dp)) {
                Box(Modifier.size(100.dp).clip(CircleShape).background(Brush.verticalGradient(
                    if(night) listOf(Color(0xff5634cc),Color(0xffe5a7ff))
                    else listOf(Color(0xffb4eaff),Color(0xffffedc7))))) {
                    val portrait=pipPortrait(pet,mood,450)
                    if(portrait!=null) Image(portrait,null,Modifier.align(Alignment.Center)
                        .requiredSize(162.dp).offset(y=34.dp))
                }
                Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(4.dp)) {
                    Label(pet.name,29,900,ink)
                    Label(age.title(false)+if(g.hidden) "" else "  ·  "+mood.terraceTitle(false),16,800,soft)
                    val hearts=pet.hearts(g.now)
                    Row(Modifier.semantics {contentDescription="Fullness $hearts of 3"},
                        horizontalArrangement=Arrangement.spacedBy(3.dp)) {
                        repeat(3) { QuestArt(Toy.HEART,Modifier.size(22.dp).alpha(if(it<hearts)1f else .17f)) }
                    }
                }
                Box(Modifier.align(Alignment.Top).size(48.dp).semantics{contentDescription="Close"}
                    .terraceClick(motion){dismiss()},contentAlignment=Alignment.Center) {
                    Canvas(Modifier.size(32.dp).background(soft.copy(.09f),CircleShape)) {
                        val a=size.width*.327f
                        val b=size.width-a
                        drawLine(ink,Offset(a,a),Offset(b,b),2.dp.toPx(),StrokeCap.Round)
                        drawLine(ink,Offset(a,b),Offset(b,a),2.dp.toPx(),StrokeCap.Round)
                    }
                }
            }
            Column(verticalArrangement=Arrangement.spacedBy(7.dp)) {
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Label("${pet.xp} XP",16,900,ink,Modifier.weight(1f))
                    Label(if(next==null)"Fully grown" else "${next.title(false)} at ${next.xp} XP",14,800,soft)
                }
                Box(Modifier.fillMaxWidth().height(10.dp).clip(CircleShape).background(soft.copy(.11f))
                    .progressSemantics(age.progress(pet.xp))) {
                    Box(Modifier.fillMaxHeight().fillMaxWidth(fill.value).background(
                        Brush.horizontalGradient(listOf(Color(0xff6552ef),Color(0xffa776fa))),CircleShape))
                }
                if(age==Growth.HATCHLING)Label("Feed "+pet.name+" for 15 XP and pet for 10 XP. At 25 XP, your hatchling earns a scarf.",15,800,soft)
                GrowthEntry(pet, motion, g::tickFeedback)
            }
            Key("Island friends  ·  ${g.island.count}/3",DuoPurpleTint,Modifier.fillMaxWidth()) {
                dismiss();g.panel="friends"
            }
        }
    }
}

internal fun selectedWeather(report: Forecast, points: List<Double>, sample: Int): Mood {
    if (sample !in points.indices || sample == points.lastIndex) return report.mood
    return replayMood(changeSince(points.first(), points[sample]) ?: 0.0)
}

/** The pointer can travel continuously. Labels and weather switch only at real observations. */
@Composable
internal fun TerracePlot(
    values: List<Double>, selected: Int, readout: String, ru: Boolean, modifier: Modifier,
    onSelect: (Int) -> Unit
) {
    val chartColor=when {
        LocalCove.current==true->Color(0xffcfbcff)
        values.last()<values.first()->Color(0xffed5164)
        values.last()>values.first()->Color(0xff00ad85)
        else->coveAccent
    }
    val thumb = remember(values) { ScrubCursor() }
    val last = values.lastIndex
    val label = if (ru) "Котировки за день" else "Day prices"
    val previous = if (ru) "Предыдущая точка" else "Previous point"
    val next = if (ru) "Следующая точка" else "Next point"
    Box(modifier.testTag("terrace-plot").graphicsLayer()
        .semantics {
            customActions = buildList {
                if (selected > 0) add(CustomAccessibilityAction(previous) { thumb.reset(); onSelect(selected - 1); true })
                if (selected < last) add(CustomAccessibilityAction(next) { thumb.reset(); onSelect(selected + 1); true })
            }
        }
        .scrubSamples(last, selected, label, readout, onSelect = onSelect, thumb = thumb)
        .drawWithCache {
            val inset = 12.dp.toPx()
            val top = min(12.dp.toPx(), size.height * .27f)
            val height = max(2f, size.height - top - 7.dp.toPx())
            val width = max(1f, size.width - 2f * inset)
            val lo = values.min()
            val range = values.max() - lo
            val y = FloatArray(values.size) {
                top + height * if (range > 0.0) (1.0 - (values[it] - lo) / range).toFloat() else .5f
            }
            val path = Path().apply {
                moveTo(inset, y.first())
                for (i in 1..last) lineTo(inset + width * i / last, y[i])
            }
            val under = Path().apply {
                addPath(path)
                lineTo(inset + width, size.height)
                lineTo(inset, size.height)
                close()
            }
            val lit = Brush.verticalGradient(listOf(chartColor.copy(.27f), chartColor.copy(0f)), top, size.height)
            val ink = Stroke(2.38.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            val outline = Stroke(5.1.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            val ring = 4.dp.toPx()
            val flare = Brush.radialGradient(listOf(chartColor.copy(.33f), chartColor.copy(0f)), Offset.Zero, ring * 3.3f)
            onDrawBehind {
                val p = thumb.at(selected.toFloat()).coerceIn(0f, last.toFloat())
                val anchor = p.toInt()
                val h = y[anchor] + (y[min(anchor + 1, last)] - y[anchor]) * (p - anchor)
                val x = inset + p * width / last
                clipRect(right = x) { drawPath(under, lit) }
                if (selected != last) {
                    drawLine(chartColor.copy(.65f), Offset(x, 0f), Offset(x, size.height), 1.dp.toPx())
                }
                drawPath(path, chartColor.copy(.13f), style = outline)
                drawPath(path, chartColor.copy(.71f), style = ink)
                clipRect(right = x) { drawPath(path, chartColor, style = ink) }
                translate(x, h) {
                    drawCircle(flare, ring * 3.3f, Offset.Zero)
                    drawCircle(Color.White, ring * 1.18f, Offset.Zero)
                    drawCircle(chartColor, ring, Offset.Zero)
                }
            }
        })
}

@Composable
internal fun HomeNavigation(g: Garden, motion: Boolean, dense: Boolean, modifier: Modifier, reset: () -> Unit) {
    val chosen = when (g.page) {
        5 -> 2
        2, 4 -> -1
        else -> g.page
    }
    NavigationStrip(g.ru, LocalCove.current == true, motion, dense, chosen, modifier) { index ->
        reset()
        g.buzz()
        when (index) {
            0 -> g.page = 0
            1 -> g.openDetail()
            2 -> g.page = 5
            3 -> g.page = 3
        }
    }
}

@Composable
internal fun NavigationStrip(
    ru: Boolean, night: Boolean, motion: Boolean, dense: Boolean, chosen: Int,
    modifier: Modifier, select: (Int) -> Unit
) {
    val compact = dense || LocalDensity.current.fontScale > 1.15f
    val names = remember(ru, compact) {
        if (ru) listOf("Дом", "Рынок", if (compact) "Стиль" else "Гардероб", "Задания")
        else listOf("Home", "Island", "Closet", "Quests")
    }
    val icons = remember { listOf(TerraceIcon.HOME,TerraceIcon.MARKET,TerraceIcon.CLOSET,TerraceIcon.QUESTS) }
    val active = if (night) Color(0xff81f6ce) else Color(0xff5630cb)
    val passive = if (night) Color(0xffdfdaf8) else Color(0xff514766)
    val line = if (night) DuoNightBorder else DuoBorder
    val tab = animateFloatAsState(chosen.toFloat(),
        if (motion && chosen >= 0) spring(.83f, 505f) else snap(), label = "Tab position")
    val shell=RoundedCornerShape(38.dp)
    Row(modifier.shadow(10.dp,shell,ambientColor=CoveInk,spotColor=CoveInk.copy(.31f))
        .background(if(night) Color(0xff211b41) else Color(0xfffffcf8),shell)
        .border(1.dp,Color.White.copy(if(night).16f else .85f),shell)
        .padding(horizontal=7.dp)
        .drawWithCache {
            val step=size.width/4f
            val inset=6.dp.toPx()
            val h=size.height-inset*2f
            onDrawBehind {
                if(chosen>=0){
                    val x=tab.value.coerceIn(0f,3f)
                    val l=if(layoutDirection==LayoutDirection.Ltr)x else 3f-x
                    drawRoundRect(if(night) Color(0xff34305c) else Color(0xffece6ff),
                        Offset(l*step,inset),Size(step,h),CornerRadius(h*.455f))
                }
            }
        }) {
        icons.forEachIndexed { index, glyph ->
            val current = index == chosen
            val press = remember { MutableInteractionSource() }
            Column(Modifier.weight(1f).fillMaxHeight().testTag("home-tab-$index")
                .semantics { selected = current }
                .clickable(press, null, role = Role.Tab) { select(index) }
                .terracePress(press, motion, .94f),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                val rise = remember { Animatable(if (current && motion) 0f else 1f) }
                LaunchedEffect(current, motion) {
                    if (!motion || !current) rise.snapTo(1f)
                    else {
                        rise.snapTo(0f)
                        rise.animateTo(1f, spring(.44f, 545f))
                    }
                }
                Box(Modifier.graphicsLayer {
                    val t = if (motion && current) rise.value else 1f
                    scaleX = .87f + .13f * t
                    scaleY = scaleX
                    translationY = (1f - t) * 4.dp.toPx()
                }) {
                    val iconSize=if(compact)22 else 25
                    if(index==1) Canvas(Modifier.size(iconSize.dp)) {
                        val u=size.minDimension/24f
                        drawCircle(if(current)active else passive)
                        drawCircle(Color.White.copy(.92f),9.3f*u)
                        rotate(40f){
                            fun needle(y:Float, tint:Color) {
                                drawPath(Path().apply{
                                    moveTo(12*u,y*u)
                                    lineTo(15.7f*u,12*u);lineTo(8.3f*u,12*u);close()
                                },tint)
                            }
                            needle(3.5f,Color(0xffff505e));needle(20.5f,Ink)
                            drawCircle(Color.White,1.55f*u)
                        }
                    } else Symbol(glyph, iconSize, if(current)active else passive)
                }
                Label(names[index], if (compact) 11 else 13, 900, if (current) active else passive,
                    lines = 1, center = true)
            }
        }
    }
}

// Only protect the three-button strip. Gesture handles keep their transparent backdrop.
@Composable
private fun homeBarHeight(): Dp {
    val taps = WindowInsets.tappableElement.asPaddingValues().calculateBottomPadding()
    val nav = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    return minOf(taps, nav)
}

private fun Modifier.barProtection(night: Boolean, height: Dp): Modifier {
    if (!night || height <= 0.dp) return this
    return drawWithContent {
        drawContent()
        val h = height.toPx().coerceAtMost(size.height)
        drawRect(Color(0xffaec6d1), Offset(0f, size.height - h), Size(size.width, h))
    }
}

@Composable
internal fun HomeScreen(g: Garden, state: WalletUiState) {
    val bars = homeBarHeight()
    @Suppress("DEPRECATION")
    DisposableEffect(g.host, g.p.night, bars) {
        val window = g.host.window
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        val previous = controller.isAppearanceLightStatusBars
        val nav = controller.isAppearanceLightNavigationBars
        val contrast = if (android.os.Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced else false
        val navigationColor = window.navigationBarColor
        controller.isAppearanceLightStatusBars = !g.p.night
        val blueFloor = Runnable {
            controller.isAppearanceLightNavigationBars = !g.p.night || bars > 0.dp
            window.navigationBarColor = android.graphics.Color.TRANSPARENT
        }
        if (android.os.Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false
        // Oreo can keep the launcher's dark buttons when the initial light window and the scene
        // arrive in the same traversal. Apply the tint and its matching backdrop together.
        if (android.os.Build.VERSION.SDK_INT <= 27 && nav) window.decorView.postOnAnimation(blueFloor)
        else blueFloor.run()
        onDispose {
            window.decorView.removeCallbacks(blueFloor)
            controller.isAppearanceLightStatusBars = previous
            controller.isAppearanceLightNavigationBars = nav
            if (android.os.Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = contrast
            window.navigationBarColor = navigationColor
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize().barProtection(g.p.night, bars)) { Home(g, maxHeight, maxWidth) }
}

@Composable
fun Home(g: Garden, h: Dp, w: Dp) {
    CompositionLocalProvider(LocalCove provides g.p.night) { CoveControls(systemMotionEnabled() && (w>h || h<620.dp)){ Terrace(g, h, w) } }
}

@Composable
private fun Terrace(g: Garden, h: Dp, w: Dp) {
    val density = LocalDensity.current
    val insets = WindowInsets.safeDrawing.asPaddingValues()
    val safeTop = insets.calculateTopPadding()
    val safeBottom = insets.calculateBottomPadding()
    val pad = if (w < 350.dp) 11.dp else 16.dp
    val start = pad + insets.calculateStartPadding(LocalLayoutDirection.current)
    val end = pad + insets.calculateEndPadding(LocalLayoutDirection.current)
    val settings=systemMotionEnabled()
    val mood=g.pipMood
    val scene=remember(g){SceneMotion(Growth.at(g.p.xp).shape,mood)}
    val actions=remember(g){TerraceActions()}
    var profile by rememberSaveable { mutableStateOf(false) }
    val active=!profile && g.panel.isEmpty()
    val dispatch:(TerraceItem)->Unit={item->
        if(active && g.page==0 && g.panel.isEmpty()) when(item) {
            TerraceItem.FEED -> g.react(Move.EAT,"feed")
            TerraceItem.PLAY -> g.openArcade()
            TerraceItem.DROPS -> g.page=3
        }
    }
    Lagoon(g,scene,actions,mood,settings,active,dispatch,w,h,safeTop+2.dp,safeBottom,start,end) {
        actions.cancel();g.buzz();profile=true
    }
    if(profile)Profile(g,0,settings){profile=false}
}

// Sleep lasts longer than a normal reaction bubble. End the caption with the pose,
// including when a gesture or a sheet interrupts it.
internal fun pipReply(bubble: String?, action: Move): String? =
    bubble ?: if (action == Move.SLEEP) "Zzz…" else null

@Composable
private fun TerraceHint(
    g: Garden, scene: SceneMotion, motion: Boolean, visible: Boolean, compact: Boolean, modifier: Modifier
) {
    var first by rememberSaveable { mutableStateOf(g.p.xp == 0 && !g.prefs.getBoolean("hintSeen", false)) }
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(first, visible, owner) {
        if (first && visible) owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            delay(6200)
            first = false
            g.prefs.edit { putBoolean("hintSeen", true) }
        }
    }
    val message = pipReply(g.bubble, scene.action) ?: if (first && g.p.xp == 0 && g.report.wallet == null)
        g.l("Pet me and feed me!", "Погладь и покорми меня!") else null
    if (message != null) PipSpeech(message, g.p.night, motion && visible,
        if (compact) 11 else 13, modifier)
}

/** Draw the speech and tail with one continuous outline, including when the line wraps. */
@Composable
internal fun PipSpeech(
    message: String, night: Boolean, motion: Boolean, size: Int, modifier: Modifier = Modifier,
    announce: Boolean = true
) {
    val show = remember { Animatable(if (motion) 0f else 1f) }
    LaunchedEffect(message, motion) {
        if (!motion) show.snapTo(1f)
        else {
            // A second message can interrupt the first spring without hiding the whole caption.
            show.snapTo(minOf(show.value, .34f))
            show.animateTo(1f, spring(.61f, 525f))
        }
    }
    val fill = if (night) DuoNightCard else Paper
    val edge = if (night) DuoNightBorder else DuoBorder
    Box(modifier.testTag("pip-speech").graphicsLayer {
        val t = if (motion) show.value else 1f
        alpha = t.coerceIn(0f, 1f)
        transformOrigin = TransformOrigin(.5f, 1f)
        scaleX = .86f + .14f * t
        scaleY = scaleX
    }.drawWithCache {
        val stroke = 2.dp.toPx()
        val s = stroke * .5f
        val tail = 8.dp.toPx()
        val right = this.size.width - s
        val bottom = this.size.height - tail - s
        val mid = this.size.width * .5f
        val r = minOf(16.dp.toPx(), (bottom - s) * .5f, mid * .52f).coerceAtLeast(0f)
        val half = minOf(9.dp.toPx(), mid - r - s).coerceAtLeast(0f)
        val outline = Path().apply {
            moveTo(s + r, s)
            lineTo(right - r, s)
            quadraticTo(right, s, right, s + r)
            lineTo(right, bottom - r)
            quadraticTo(right, bottom, right - r, bottom)
            lineTo(mid + half, bottom)
            lineTo(mid + s, bottom + tail - s)
            quadraticTo(mid, bottom + tail, mid - s, bottom + tail - s)
            lineTo(mid - half, bottom)
            lineTo(s + r, bottom)
            quadraticTo(s, bottom, s, bottom - r)
            lineTo(s, s + r)
            quadraticTo(s, s, s + r, s)
            close()
        }
        val border = Stroke(stroke, join = StrokeJoin.Round)
        onDrawBehind {
            drawPath(outline, fill)
            drawPath(outline, edge, style = border)
        }
    }.then(if (announce) Modifier.semantics { liveRegion = LiveRegionMode.Polite } else Modifier)
        .padding(start = 14.dp, end = 14.dp, top = 7.dp, bottom = 15.dp)) {
        Label(message, size, 900, if (night) Paper else Ink, lines = 2, center = true)
    }
}

@Composable
internal fun HomeXp(xp: Int, night: Boolean, compact: Boolean, motion: Boolean, click: () -> Unit) {
    val shade = if (night) DuoNightCard else DuoYellowTint
    Box(Modifier.heightIn(min = 48.dp).testTag("home-xp").terraceClick(motion, click = click),
        contentAlignment = Alignment.Center) {
        Row(Modifier.background(shade, CircleShape).border(2.dp, DuoYellow, CircleShape)
            .padding(horizontal = if (compact) 7.dp else 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            Glyph("star", if (compact) 17 else 21)
            Label("$xp XP", if (compact) 12 else 14, 900, if (night) DuoYellow else Ink, lines = 1)
        }
    }
}

/** The portfolio stays native and accessible. Price, watch selector and privacy use distinct targets. */
