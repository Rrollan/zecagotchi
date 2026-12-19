package com.solagotchi

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import androidx.core.content.edit

internal val SkyInk = Color(0xff2B2640)
internal val CloudLine = Color(0xffE5E5E5)

internal fun nextStep(done: Set<String>, claimed: Boolean, quotes: Boolean): String = when {
    !claimed && dailyCount(done) >= DropGoal -> "drop"
    "feed" !in done -> "feed"
    "pat" !in done -> "pat"
    quotes && "read" !in done -> "read"
    "play" !in done -> "play"
    "scan" !in done -> "scan"
    else -> "care"
}

@Composable
internal fun TodayQuote(
    g: Garden, samples: List<Double>, index: Int, motion: Boolean, compact: Boolean,
    select: (Int) -> Unit
) {
    val f = g.report
    val focus = g.prefs.getString("focus", SOL)
    val quote = terraceQuote(f, focus, g.hidden, g.ru)
    val scrub = index in samples.indices && index != samples.lastIndex
    val price = if (scrub) {
        if (f.wallet == null) unitQuote(samples[index]) else money(samples[index])
    } else quote.value
    val name = if (f.wallet == null) f.coins.firstOrNull()?.symbol ?: coinBook[focus]?.second ?: quote.source else quote.source
    val delta = if (scrub) changeSince(samples.first(), samples[index]) else f.change
    val absDay = f.measured - f.previous
    val night = g.p.night
    val muted = if (night) Color(0xffB9C9D4) else DuoMuted
    val hasData = f.coins.isNotEmpty()
    val fresh = when {
        g.hidden -> ""
        g.busy -> g.l("Updating…", "Обновляю…")
        !hasData -> g.l("No price", "Нет цены")
        g.error || f.fromCache || g.now - f.time > 3600000L -> g.l("Cached ", "Кэш ") + quoteTime(f.time)
        else -> ""
    }
    val wallet = f.wallet != null
    val detail = when {
        g.hidden -> ""
        scrub && wallet -> g.l("Chart ", "График ") + f.replayCoins.size + "/" + maxOf(f.totalHeld, f.coins.size)
        scrub -> g.l("vs start", "от начала")
        wallet && (f.partial || f.hasUnpricedAssets) -> g.l("24h · ", "24 ч · ") + f.historical.size + "/" + maxOf(f.totalHeld, f.coins.size)
        else -> g.l("24h", "24 ч")
    }
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier.heightIn(min = 48.dp).widthIn(max = if (wallet) 154.dp else 112.dp)
                    .terraceClick(motion, g.l("Open wallet", "Открыть кошелёк")) { g.panel = "wallet" },
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (wallet) Glyph("wallet", 23) else if ((f.coins.firstOrNull()?.mint ?: focus) == SOL) ZecCoin()
                TerraceText(name, if (compact) 15 else 17, Modifier.weight(1f, false), 900)
                Symbol(TerraceIcon.NEXT, 14, coveText)
            }
            Spacer(Modifier.width(8.dp))
            if (!g.hidden && hasData) {
                val up = delta != null && delta > 0.0
                val down = delta != null && delta < 0.0
                val pillFill = when {
                    down -> if (night) Color(0xff4A2230) else DuoRedTint
                    up -> if (night) Color(0xff1E4222) else DuoGreenTint
                    else -> if (night) DuoNightCard else DuoSurface
                }
                val tint = when {
                    down -> if (night) Color(0xffFF9AA2) else DuoRedEdge
                    up -> if (night) DuoGreenShine else Green
                    else -> muted
                }
                Row(
                    Modifier
                        .clip(CircleShape)
                        .background(pillFill)
                        .padding(horizontal = 9.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    TerraceText(pct(delta), if (compact) 13 else 15, weight = 900, color = tint)
                    TerraceText(detail, 11, weight = 800, color = muted, lines = 1)
                }
                Spacer(Modifier.weight(1f))
            } else Spacer(Modifier.weight(1f))
            IconControl(
                if (g.hidden) TerraceIcon.CLOSED else TerraceIcon.EYE,
                if (g.hidden) g.l("Show amounts", "Показать суммы") else g.l("Hide amounts", "Скрыть суммы"), motion
            ) {
                g.hidden = !g.hidden
                g.prefs.edit { putBoolean("private", g.hidden) }
                refreshWidget(g.host)
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(
                Modifier.weight(if (price.length > 9) 1.45f else 1f).heightIn(min = 48.dp)
                    .terraceClick(motion, g.l("Open market", "Открыть рынок")) {
                        if (scrub) select(samples.lastIndex) else g.openDetail()
                    }, verticalArrangement = Arrangement.Center
            ) {
                val size = when {
                    price.length > 13 -> 18
                    price.length > 9 -> 23
                    compact -> 29
                    else -> 36
                }
                TerraceText(price, size, weight = 900)
                val sub = if (scrub) sampleLabel(index, g.ru)
                else listOfNotNull(
                    if (delta != null && !g.hidden) signedUsd(absDay) + g.l(" in 24h", " за сутки") else null,
                    quote.coverage?.takeIf { f.hasUnpricedAssets }, fresh.takeIf { it.isNotBlank() }
                ).joinToString(" · ")
                if (sub.isNotEmpty()) TerraceText(sub, 13, weight = 800, color = muted, lines = 2)
            }
            if (samples.isNotEmpty()) {
                TerracePlot(
                    samples, index, "$name · $detail · $price", g.ru,
                    Modifier.weight(1f).height(if (compact) 55.dp else 74.dp), select
                )
            } else Box(
                Modifier.heightIn(min = 48.dp).terraceClick(motion) {
                    if (g.hidden) {
                        g.hidden = false; g.prefs.edit { putBoolean("private", false) }; refreshWidget(g.host)
                    } else if (!g.busy) g.refresh(true)
                }, contentAlignment = Alignment.Center
            ) {
                TerraceText(if (g.hidden) g.l("Reveal", "Показать") else g.l("Refresh", "Обновить"), 14, weight = 900, color = DuoBlue)
            }
        }
        if (!g.hidden && hasData && !compact) {
            val drop = remember(samples) { drawdown(samples) }
            val mover = f.mover()
            val text = when {
                scrub && !wallet && drop != null && index == drop.low -> unitQuote(samples[drop.peak]) + " → " + unitQuote(samples[drop.low]) + "   " + pct(drop.percent)
                scrub && ((!wallet && drop != null) || (wallet && mover != null)) -> g.l("Back to current price", "К последней цене")
                wallet && mover != null -> {
                    val subject = if ((f.change ?: 0.0) < 0) g.l("Biggest drag", "Тянет вниз") else g.l("Leads gains", "Лидер роста")
                    "$subject   ${mover.symbol}   ${signedUsd(mover.delta!!)}"
                }
                !wallet && drop != null -> g.l("Largest dip", "Макс. просадка") + "   " + pct(drop.percent)
                else -> null
            }
            if (text != null) {
                val shape = RoundedCornerShape(16.dp)
                val cardBg = if (night) DuoNightCard else DuoSurface
                val cardBorder = if (night) DuoNightBorder else DuoBorder
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp)
                        .heightIn(min = 48.dp)
                        .terraceClick(motion) {
                            if (scrub) select(samples.lastIndex)
                            else if (!wallet && drop != null && drop.low != samples.lastIndex) select(drop.low)
                            else g.openDetail()
                        }
                        .clip(shape)
                        .background(cardBg, shape)
                        .border(2.dp, cardBorder, shape)
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Glyph("chart", 21)
                    Spacer(Modifier.width(9.dp))
                    TerraceText(text, 14, Modifier.weight(1f), 900, lines = 2)
                    Symbol(TerraceIcon.NEXT, 17, if (night) DuoBlue else DuoBlueEdge, -90f)
                }
            }
        }
        if (!g.hidden && hasData) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            CompositionLocalProvider(LocalContentColor provides muted) {
            }
            if (samples.isNotEmpty()) Row(
                Modifier.heightIn(min = 48.dp).terraceClick(motion) {
                    if (scrub) select(samples.lastIndex) else g.panel = "rewind"
                }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Symbol(TerraceIcon.PLAY, 20, DuoBlue)
                TerraceText(if (scrub) g.l("Latest", "Сейчас") else g.l("Replay day", "Повтор дня"), if (compact) 12 else 14, weight = 900, color = DuoBlue)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NextAction(
    g: Garden, scene: SceneMotion, actions: TerraceActions, motion: Boolean,
    compact: Boolean, dispatch: (TerraceItem) -> Unit
) {
    val count = dailyCount(g.p.done)
    val day = localDropDay()
    val receipt by produceState(false, day, g.page, count) {
        value = DropStore(g.prefs, { g.host.pet().done }).load()[day] != null
    }
    val target = if (receipt) quests.size else DropGoal
    val step = nextStep(g.p.done, receipt, g.report.coins.isNotEmpty())
    val label = when (step) {
        "drop" -> g.l("Open daily gift", "Забрать подарок")
        "feed" -> g.l("Feed " + g.p.name, if (g.p.name in listOf("Pip", "Пип")) "Покормить Пипа" else "Покормить")
        "pat" -> g.l("Pet " + g.p.name, if (g.p.name in listOf("Pip", "Пип")) "Погладить Пипа" else "Погладить")
        "read" -> g.l("Check the market", "Открыть рынок")
        "scan" -> g.l("Inspect a token", "Проверить токен")
        "play" -> g.l("Catch 3 stars", "Поймать 3 звезды")
        else -> g.l("Play with " + g.p.name, "Поиграть")
    }
    val (ctaFill, ctaEdge) = when (step) {
        "drop" -> DuoPurple to DuoPurpleEdge
        "read", "scan" -> DuoBlue to DuoBlueEdge
        else -> DuoGreen to DuoGreenEdge
    }
    val ctaFg = duoButtonInk(ctaFill)
    var menu by remember { mutableStateOf(false) }
    var origin by remember { mutableStateOf(Offset.Zero) }
    fun run(key: String) {
        menu = false
        actions.cancel()
        when (key) {
            "feed" -> { actions.origin = origin; actions.activate(TerraceItem.FEED, scene.time, motion, dispatch) }
            "pat" -> g.react(Move.HEART, "pat")
            "drop" -> { g.buzz(); dispatch(TerraceItem.DROPS) }
            "read" -> { g.buzz(); g.openDetail() }
            "scan" -> { g.buzz(); g.page = 2 }
            else -> { g.buzz(); dispatch(TerraceItem.PLAY) }
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        val shape = RoundedCornerShape(18.dp)
        Box(
            Modifier.weight(1f).heightIn(min = 60.dp)
                .duoFace(shape, ctaFill, ctaEdge, motion) { run(step) }
                .padding(horizontal = 10.dp),
            contentAlignment = Alignment.Center
        ) {
            Row(
                Modifier.heightIn(min = 54.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(Modifier.size(34.dp).onGloballyPositioned { origin = it.boundsInRoot().center }, contentAlignment = Alignment.Center) {
                    when (step) {
                        "feed" -> Image(painterResource(R.drawable.terrace_feed), null, Modifier.fillMaxSize())
                        "drop" -> Image(painterResource(R.drawable.terrace_drops), null, Modifier.fillMaxSize())
                        else -> Glyph(when (step) { "pat" -> "heart"; "read" -> "chart"; "scan" -> "scan"; else -> "play" }, 28)
                    }
                }
                Label(label, if (compact) 15 else 17, 900, ctaFg, Modifier.weight(1f, false), lines = 2, center = true)
                if (!compact && step != "drop") Label(
                    "${count.coerceAtMost(target)}/$target", 13, 900, ctaFg,
                    Modifier.background(Color.White.copy(.22f), CircleShape).padding(horizontal = 9.dp, vertical = 4.dp)
                )
            }
        }
        val night = g.p.night
        val moreFill = if (night) DuoNightCard else snow
        val moreEdge = if (night) DuoNightBorder else DuoBorderDark
        val moreBorder = if (night) DuoNightBorder else DuoBorder
        Box(
            Modifier.size(60.dp)
                .semantics { contentDescription = g.l("More actions", "Другие действия") }
                .duoFace(shape, moreFill, moreEdge, motion) { menu = true }
                .border(2.dp, moreBorder, shape),
            contentAlignment = Alignment.Center
        ) {
            Canvas(Modifier.size(33.dp)) {
                val dotColor = if (night) DuoBlue else DuoPurple
                for (i in -1..1) drawCircle(dotColor, 3.2.dp.toPx(), center + Offset(i * 9.5.dp.toPx(), 0f))
            }
        }
    }
    if (menu) ModalBottomSheet(
        onDismissRequest = { menu = false },
        containerColor = snow,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            Modifier.navigationBarsPadding().padding(horizontal = 20.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Label(g.l("Care for ${g.p.name}", "Забота о ${g.p.name}"), 24, 900)
            for (item in TerraceItem.entries) {
                val (bg, bd) = when (item) {
                    TerraceItem.FEED -> DuoYellowTint to DuoYellow
                    TerraceItem.PLAY -> DuoBlueTint to DuoBlue
                    TerraceItem.DROPS -> DuoPurpleTint to Color(0xffCBB4FF)
                }
                DuoCard(
                    Modifier.fillMaxWidth(),
                    fill = bg,
                    border = bd,
                    lip = bd,
                    r = 18,
                    lipDp = 3,
                    click = {
                        run(when (item) { TerraceItem.FEED -> "feed"; TerraceItem.PLAY -> "play"; TerraceItem.DROPS -> "drop" })
                    }
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Image(
                            painterResource(when (item) {
                                TerraceItem.FEED -> R.drawable.terrace_feed
                                TerraceItem.PLAY -> R.drawable.terrace_play
                                TerraceItem.DROPS -> R.drawable.terrace_drops
                            }), null, Modifier.size(48.dp)
                        )
                        Label(item.title(g.ru), 18, 900, Ink, Modifier.weight(1f))
                        Symbol(TerraceIcon.NEXT, 18, Ink, -90f)
                    }
                }
            }
        }
    }
}
