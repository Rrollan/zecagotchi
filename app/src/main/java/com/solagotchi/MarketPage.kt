package com.solagotchi

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import java.util.Locale

@Composable
fun MarketPage(g: Garden, s: WalletUiState) {
    val report = g.report
    val focus = g.marketMint ?: g.prefs.getString("focus", SOL)
    val ru = g.ru
    val motion = systemMotionEnabled()
    val single = g.marketMint != null
    Row(Modifier.fillMaxWidth(), verticalAlignment=Alignment.CenterVertically) {
        if (single) Box(Modifier.size(48.dp).terraceClick(motion, g.l("Portfolio", "Портфель")) {
            g.overview()
        }, contentAlignment = Alignment.Center) { Symbol(TerraceIcon.NEXT, 22, Ink, 90f) }
        Column(Modifier.weight(1f)) {
            Label(if(single) g.l("Prices","Курсы") else g.l("Market","Рынок"),28,900,Ink)
            if (!g.hidden && report.coins.isNotEmpty()) {
            }
        }
        Row(Modifier.heightIn(min=48.dp).terraceClick(motion) {g.panel="wallet"}
            .background(Paper.copy(.82f),RoundedCornerShape(32.dp)).padding(horizontal=14.dp,vertical=10.dp),
            horizontalArrangement=Arrangement.spacedBy(7.dp),verticalAlignment=Alignment.CenterVertically) {
            Glyph("wallet",21)
            Label(s.address?.short()?:g.l("Connect","Подключить"),14,900,Cobalt)
        }
    }
    if (single) {
        MarketSources(null, focus, ru, { g.browse(it) }, { g.overview() }, aggregate = true)
        if (report.coins.isEmpty()) MarketWaiting(g,report)
        else {
            val coin = report.coins.first()
            QuoteInspector(g,coin)
            MarketFooter(g,report)
        }
    } else {
        if (report.coins.isEmpty()) {
            MarketWaiting(g,report)
            Key(g.l("View prices","Все курсы"),Cobalt, Modifier.fillMaxWidth()) { g.browse(SOL) }
        } else {
            AllocationView(g,report)
            MarketFooter(g,report)
        }
        if (report.newMint != null) {
            Key(g.l("Inspect new token","Проверить новый токен"), Mint, Modifier.fillMaxWidth(), "scan") {
                g.page = 2
                g.scan(report.newMint)
                g.host.acknowledge(report)
                g.tick()
            }
        }
    }
}

@Composable
private fun MarketFooter(g: Garden, report: Forecast) {
    val stale = g.error || report.fromCache || (report.time > 0 && g.now - report.time > 3600000)
    val status = when {
        g.busy -> g.l("Updating…", "Обновляем…")
        stale -> g.l("Cached", "Сохранено") + " " + quoteTime(report.time)
        else -> quoteTime(report.time)
    }
    Row(Modifier.fillMaxWidth(),verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
        }
        MarketRefresh(status,g.l("Refresh prices","Обновить цены"),g.busy) {g.refresh(true)}
    }
    if(g.error && !g.busy) Label(g.l("Couldn’t refresh prices","Не удалось обновить цены"),14,800,Red)
    if(!g.hidden) Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(9.dp)) {
        Key(g.l("Breakdown","Подробнее"),snow,Modifier.weight(1f),size=14) { g.panel="analysis" }
        if(report.replayCoins.isNotEmpty()) Key(g.l("Replay day","Повтор дня"),Cobalt,Modifier.weight(1f),size=14) { g.panel="rewind" }
    }
}

@Composable
internal fun PriceStory(g: Garden) {
    if (!g.hidden && g.report.coins.isNotEmpty()) {
        Label(g.report.marketTitle(g.marketMint,g.ru),22,900)
        WalletDifference(g,g.report)
        DayStory(g,g.report)
        MoodGuide(g.ru) { g.panel = "preview" }
    }
}

@Composable
internal fun MoodGuide(ru: Boolean, preview: () -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    val press = remember { MutableInteractionSource() }
    val fraction by animateFloatAsState(if (open) 1f else 0f, tween(205), label = "Rules")
    val state = if (ru) {
        if (open) "Развёрнуто" else "Свёрнуто"
    } else if (open) "Expanded" else "Collapsed"
    DuoCard(Modifier.fillMaxWidth(), r = 27) {
        Column(Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).pressMotion(press)
                .semantics { stateDescription = state }
                .clickable(press, null, role = Role.Button) { open = !open }
                .padding(horizontal = 15.dp), verticalAlignment = Alignment.CenterVertically) {
                Glyph("moon", 24)
                Label(if (ru) "Правила прогноза" else "Mood rules", 16, 900,
                    modifier = Modifier.weight(1f).padding(horizontal = 9.dp, vertical = 10.dp))
                MarketChevron { fraction }
            }
            AnimatedVisibility(open) {
                Column(Modifier.padding(start = 15.dp, end = 15.dp, bottom = 15.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    MoodRule(DuoYellow, if (ru) "Солнце" else "Sunshine",
                        if (ru) "От +1% за сутки." else "+1% or more in 24h.")
                    MoodRule(DuoBlue, if (ru) "Под пледом" else "Under the blanket",
                        if (ru) "−1% и ниже за сутки." else "Down 1% or more in 24h.")
                    MoodRule(DuoGreen, if (ru) "С лупой" else "Magnifying glass",
                        if (ru) "В кошельке появился новый токен." else "A new token arrived in the wallet.")
                    MoodRule(DuoPurple, if (ru) "Гроза" else "Storm",
                        if (ru) "От 45% оценённой суммы в кошельке приходится на токены с размахом за сутки от 12%, " +
                            "движением от 8% в любую сторону или резервами меньше 100 тыс. $."
                        else "At least 45% of the priced wallet value is in tokens with a daily range of 12% or more, " +
                            "a move of at least 8% either way or reserves under $100k.")
                    Label(if (ru) "Пробелы в данных не гарантируют безопасность."
                        else "Missing data does not mean low risk.", 13, 800, Soft)
                    Key(if (ru) "Примерить погоду" else "Preview moods", Purple,
                        Modifier.fillMaxWidth(), icon = "moon", action = preview)
                }
            }
        }
    }
}

@Composable
private fun MoodRule(tint: Color, title: String, detail: String) {
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(9.dp)) {
        Canvas(Modifier.padding(top = 3.dp).size(16.dp)) {
            drawCircle(tint)
            drawCircle(Paper.copy(.68f), size.width * .13f, center * .67f)
        }
        Column(Modifier.weight(1f)) {
            Label(title, 15, 900)
            Label(detail, 14, 800, Soft)
        }
    }
}

internal fun Forecast.marketTitle(focus: String?, ru: Boolean): String {
    if (wallet == Basket) return if (ru) "Демо-портфель" else "Demo portfolio"
    if (demo) return if (ru) "Пример из сети" else "Public example"
    if (wallet != null) return if (ru) "Мой кошелёк" else "My wallet"
    val symbol = coins.firstOrNull()?.symbol ?: coinBook[focus]?.second ?: focus?.short().orEmpty()
    return if (ru) "Цена $symbol · USD" else "$symbol price · USD"
}

internal fun Forecast.solQuantity(): String? {
    if (wallet == null) return null
    val units = coins.firstOrNull { it.mint == SOL }?.units ?: return null
    if (!units.isFinite() || units <= 0.0) return null
    val value = "%,.9f".format(Locale.US, units).trimEnd('0').trimEnd('.')
    return "$value SOL"
}

// A quote, a comparable price 24 hours ago and a complete series are independent.
internal val Forecast.hasUnpricedAssets: Boolean
    get() = wallet != null && coins.isNotEmpty() && coins.size < totalHeld

internal fun Forecast.pricedCaption(ru: Boolean): String =
    if (ru) "Оценено ${coins.size} из $totalHeld" else "Priced ${coins.size} of $totalHeld"

@Composable
internal fun MarketAmounts(report: Forecast, hidden: Boolean, ru: Boolean) {
    if (hidden) {
        Label(if (ru) "Суммы скрыты" else "Values hidden", 20, 900)
        return
    }
    val token = report.coins.firstOrNull() ?: return
    val portfolio = report.wallet != null
    val value = if (portfolio) money(report.total) else unitQuote(token.price)
    val title = when {
        report.hasUnpricedAssets -> if (ru) "Стоимость оценённых активов · USD" else "Value of priced assets · USD"
        portfolio -> if (ru) "Стоимость портфеля · USD" else "Portfolio value · USD"
        else -> null
    }
    if (title != null && (report.hasUnpricedAssets || report.partial)) {
        // Keep each figure with its own denominator, including in TalkBack traversal.
        Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
            verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Label(title, 13, 800, Soft)
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(3.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                QuoteValue(value)
                if (report.hasUnpricedAssets) {
                    DuoBadge(report.pricedCaption(ru), DuoYellowTint, Ink, DuoYellow)
                }
            }
        }
        FlowRow(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
            horizontalArrangement = Arrangement.SpaceBetween, verticalArrangement = Arrangement.spacedBy(2.dp),
            itemVerticalAlignment = Alignment.CenterVertically) {
            val history = report.historical.size
            val count = report.coins.size
            Label(if (ru) "История за 24 ч · $history из $count" else "24h history · $history of $count",
                13, 800, Soft, Modifier.padding(end = 8.dp))
            ChangeBadge(pct(report.change), report.change)
        }
    } else {
        if (title != null) Label(title, 13, 800, Soft)
        val subject = if (portfolio) { if (ru) "Портфель" else "Portfolio" } else token.symbol
        MarketQuote(value, report.change, ru, subject)
    }
    if (portfolio && report.coins.size > 1 && report.total > 0) {
        val palette = remember { listOf(DuoPurple, Color(0xff15c59e), Color(0xffffbb33), Color(0xff9b9bad)) }
        val top = remember(report) { report.coins.sortedByDescending { it.value }.take(3) }
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp).height(8.dp).clip(RoundedCornerShape(8.dp))
            .background(palette.last())) {
            top.forEachIndexed { i, c ->
                Box(Modifier.fillMaxHeight().weight((c.value / report.total).toFloat().coerceAtLeast(.0001f)).background(palette[i]))
            }
            val rest = 1.0 - top.sumOf { it.value } / report.total
            if (rest > 0.0001) Spacer(Modifier.weight(rest.toFloat()))
        }
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)) {
            top.forEachIndexed { i, c ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Box(Modifier.size(8.dp).background(palette[i], RoundedCornerShape(8.dp)))
                    Label(c.symbol + " " + portfolioWeight(c.value, report.total).orEmpty(), 12, 850, Ink)
                }
            }
        }
    }
    if (portfolio && (report.coins.size == 1 || report.wallet == SOL)) {
        val units = remember(report) { report.solQuantity() }
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
            itemVerticalAlignment = Alignment.CenterVertically) {
            Label(if (ru) "Количество SOL" else "SOL balance", 13, 800, Soft, Modifier.padding(end = 8.dp))
            Label(units ?: "—", 14, 900)
        }
    }
}

@Composable
private fun MarketWaiting(g: Garden, report: Forecast) {
    val retry = !g.busy && g.error
    val caption = when {
        g.busy -> g.l("Loading prices…", "Загружаем цены…")
        retry -> g.l("I couldn’t get a price. Check your connection and try again.",
            "Не получилось загрузить цену. Проверьте связь и попробуйте снова.")
        g.hidden -> g.l("Values hidden", "Суммы скрыты")
        else -> report.story(g.ru)
    }
    Row(Modifier.fillMaxWidth().heightIn(min = 88.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        // Maintain the panel height while waiting, without a fake or zero balance.
        Still(g.p, 82, Mood.NAP)
        Label(caption, 15, 800, Ink, Modifier.weight(1f))
    }
    if (retry) Key(g.l("Try again", "Попробовать снова"), Mint, Modifier.fillMaxWidth()) { g.refresh(true) }
}

@Composable
private fun MarketRefresh(status: String, refresh: String, busy: Boolean, request: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val turn = remember { Animatable(0f) }
    LaunchedEffect(busy) {
        // One turn per request. A slow connection must not start an endless spinner.
        if (busy || turn.value > 0) {
            turn.animateTo(360f, tween(if (busy) 530 else 190))
            turn.snapTo(0f)
        }
    }
    Row(Modifier.heightIn(min = 48.dp).pressMotion(source).clip(RoundedCornerShape(15.dp))
        .clickable(source, null, enabled = !busy, role = Role.Button, onClickLabel = refresh, onClick = request)
        .padding(horizontal = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        Label(status, 12, 800, Soft, Modifier.weight(1f, fill = false))
        Spacer(Modifier.width(8.dp))
        Canvas(Modifier.size(19.dp).semantics { contentDescription = refresh }
            .graphicsLayer { rotationZ = turn.value }) {
            val r = size.minDimension * .34f
            val line = 1.9.dp.toPx()
            val leading = center + Offset(r, 0f)
            drawArc(Ink, 0f, 292f, false, center - Offset(r, r), Size(r * 2, r * 2),
                style = Stroke(line, cap = StrokeCap.Round))
            drawLine(Ink, leading, leading + Offset(-r * .48f, r * .37f), line, StrokeCap.Round)
            drawLine(Ink, leading, leading + Offset(r * .33f, r * .46f), line, StrokeCap.Round)
        }
    }
}

@Composable
internal fun MarketSources(
    wallet: String?, focus: String?, ru: Boolean, onToken: (String) -> Unit, onWallet: () -> Unit, aggregate: Boolean = false
) {
    val scale = LocalDensity.current.fontScale
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = sourceColumns(maxWidth.value, scale)
        FlowRow(Modifier.fillMaxWidth(), maxItemsInEachRow = columns,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            coinBook.entries.take(4).forEach { (mint, data) ->
                // Leave BONK room for its fourth letter before falling back to two lines of tabs.
                val weight = if (columns == 5 && mint == BONK) 1.22f else 1f
                MarketSource(data.second, wallet == null && focus == mint, Modifier.weight(weight)) {
                    onToken(mint)
                }
            }
            SourceTab(if (aggregate) { if (ru) "Все" else "All" } else if (ru) "Мои" else "Mine",
                wallet != null && (aggregate || wallet != SOL), true,
                Modifier.weight(if (columns == 5) 1.08f else 1f), onWallet)
        }
    }
}

internal fun sourceColumns(widthDp: Float, fontScale: Float): Int {
    val cell = (37f * fontScale + 6f).coerceAtLeast(48f)
    return when {
        widthDp >= 5.3f * cell + 24f -> 5
        widthDp >= 3f * cell + 12f -> 3
        else -> 2
    }
}

@Composable
internal fun MarketQuote(value: String, change: Double?, ru: Boolean, subject: String) {
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(4.dp), itemVerticalAlignment = Alignment.CenterVertically) {
        QuoteValue(value)
        ChangeBadge("$subject · " + pct(change) + if (ru) " · 24 ч" else " · 24h", change)
    }
}

@Composable
private fun QuoteValue(value: String) {
    Label(value, if (value.length > 10) 24 else 34, 900, Ink, Modifier.padding(end = 4.dp))
}

@Composable
private fun ChangeBadge(text: String, change: Double?) {
    val ink = quoteInk(change)
    val direction = quoteDirection(change)
    val fill = when (direction) {
        QuoteDirection.NEUTRAL -> DuoSurface
        QuoteDirection.DOWN -> DuoRedTint
        QuoteDirection.UP -> DuoGreenTint
    }
    Row(Modifier.background(fill, RoundedCornerShape(50)).padding(horizontal = 9.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        if (direction != QuoteDirection.NEUTRAL) {
            Canvas(Modifier.size(13.dp)) {
                val h = size.height * if (direction == QuoteDirection.UP) .34f else -.34f
                val tip = center - Offset(0f, h)
                val line = 2.dp.toPx()
                drawLine(ink, center + Offset(0f, h), tip, line, StrokeCap.Round)
                val dx = size.width * .26f
                drawLine(ink, tip, tip + Offset(dx, h * .8f), line, StrokeCap.Round)
                drawLine(ink, tip, tip + Offset(-dx, h * .8f), line, StrokeCap.Round)
            }
        }
        Label(text, 12, 900, ink)
    }
}

@Composable
internal fun ReplayButton(pet: Pet, mood: Mood, ru: Boolean, play: () -> Unit) {
    MarketKey(Modifier.fillMaxWidth(), DuoPurple, DuoPurpleEdge,
        depth = 4, radius = 20, onClick = play) { press ->
        Row(Modifier.fillMaxWidth().padding(start = 7.dp, end = 14.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            Box(Modifier.size(66.dp), contentAlignment = Alignment.Center) {
                val sizeDp = if (pet.hat == 0) 61 else 55
                Box(Modifier.requiredSize(sizeDp.dp).graphicsLayer {
                    // Still places the feet at 90% for every age. Align them to the same baseline.
                    translationY = (26 - .4f * sizeDp - 6 * press()).dp.toPx()
                    rotationZ = -4f + 12f * press()
                }) { Still(pet, sizeDp, mood) }
            }
            Label(if (ru) "Погода за день" else "Replay the day", 16, 900, Paper,
                Modifier.weight(1f).padding(vertical = 11.dp))
            val triangle = remember { Path() }
            Canvas(Modifier.size(35.dp)) {
                drawCircle(DuoYellow)
                triangle.rewind()
                triangle.moveTo(size.width * .42f, size.height * .31f)
                triangle.lineTo(size.width * .71f, center.y)
                triangle.lineTo(size.width * .42f, size.height * .69f)
                triangle.close()
                drawPath(triangle, Ink)
            }
        }
    }
}
