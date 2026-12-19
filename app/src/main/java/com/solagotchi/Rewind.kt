package com.solagotchi

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlin.math.roundToInt

private val ReplayInk = Color.White

@Composable
private fun compactReplay() = LocalConfiguration.current.screenHeightDp < 790 ||
    LocalDensity.current.fontScale > 1.15f

private val Mood.replayColor get() = when (this) {
    Mood.SUN -> DuoGreen
    Mood.RAIN -> DuoRed
    else -> DuoBlue
}

@Composable
fun Rewind(g: Garden) {
    // Pin one sample set, even if the same source refreshes during playback.
    val live = g.report
    val report = remember(live.wallet, live.replayCoins.map { it.mint }) { live }
    val enabled = systemMotionEnabled()
    ReplayBody(report, g.hidden, g.ru, enabled, g::tickFeedback, { g.panel = "" }) { mood ->
        val ratio = if (LocalDensity.current.fontScale > 1.15f) 1.83f else 1.61f
        val limit = when {
            compactReplay() && LocalDensity.current.fontScale > 1.15f -> 126.dp
            compactReplay() -> 156.dp
            else -> 228.dp
        }
        val viewport = Modifier.fillMaxWidth().height(minOf(limit, (LocalConfiguration.current.screenWidthDp - 40).coerceAtLeast(120).dp / ratio))
        if (enabled) Habitat(g, viewport, mood) else ReplayStill(g.p, mood, viewport)
    }
}

@Composable
internal fun ReplayBody(
    report: Forecast, hidden: Boolean, ru: Boolean, enabled: Boolean,
    onMoodChange: () -> Unit, onClose: () -> Unit, scene: @Composable (Mood) -> Unit
) {
    fun l(en: String, rus: String) = if (ru) rus else en
    val title = l("Sky replay", "Погода за день")
    val series = remember(report, hidden) { if (hidden) emptyList() else report.timeline() }
    if (!series.canReplay()) {
        Title(title)
        Label(if (hidden) l("Values hidden", "Суммы скрыты") else
            l("No complete day of prices yet.", "Пока нет данных за полный день."), 15, 800, Soft)
        DuoButton(l("Close", "Закрыть"), DuoPurple, DuoPurpleEdge, ReplayInk,
            Modifier.fillMaxWidth(), action = onClose)
        return
    }

    val haptic by rememberUpdatedState(onMoodChange)
    var restoredIndex by rememberSaveable(report.time) { mutableIntStateOf(-1) }
    val motion = remember(report) {
        ReplayMotion(series, restoredIndex.coerceAtLeast(0), restoredIndex < 0 && enabled) { haptic() }
    }
    val thumb = remember(motion) { ScrubCursor() }
    val index = motion.index
    SideEffect { restoredIndex = index }
    ReplayClock(motion, enabled)

    val mood = motion.mood
    val tint = animateColorAsState(mood.replayColor, if (enabled) tween(185) else snap(),
        label = "Weather line and frame")
    val summary = when (mood) {
        Mood.SUN -> l("Sunny", "Солнечно")
        Mood.RAIN -> l("Rain", "Дождь")
        else -> l("Calm", "Штиль")
    }
    val amount = if (report.wallet == null) unitQuote(motion.value) else money(motion.value)
    val change = pct(motion.delta)
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(if (compactReplay()) 6.dp else 9.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Label(title, 21, 900, modifier = Modifier.weight(1f).semantics { heading() })
            if (enabled) {
                val label = when {
                    motion.playing -> l("Pause", "Пауза")
                    index == motion.last -> l("Replay", "Повтор")
                    else -> l("Play", "Пуск")
                }
                ReplayControl(label, motion.playing, index == motion.last) {
                    thumb.reset()
                    if (motion.playing) motion.pause() else motion.play()
                }
            }
        }

        // The actor, weather, and border keep their own clocks. A finger never remounts the scene.
        val frame = remember { RoundedCornerShape(23.dp) }
        Box(Modifier.fillMaxWidth().testTag("replay-stage").clip(frame)
            .drawWithCache {
                val line = 2.dp.toPx()
                val stroke = Stroke(line)
                val edge = CornerRadius(23.dp.toPx() - line * .5f)
                val inset = Offset(line * .5f, line * .5f)
                val bounds = Size(size.width - line, size.height - line)
                onDrawWithContent {
                    drawContent()
                    if (bounds.minDimension > 0f)
                        drawRoundRect(if (enabled) tint.value else mood.replayColor, inset, bounds, edge, style = stroke)
                }
            }) { scene(mood) }

        ReplayQuote(report, mood, summary, amount, change, motion.delta, ru)
        if (report.hasUnpricedAssets) {
            val complete = report.replayCoins.size
            val priced = report.coins.size
            Label(report.pricedCaption(ru), 13, 800, Soft)
            Label(l("Chart includes $complete of $priced priced assets",
                "На графике $complete из $priced оценённых активов"), 14, 900)
        }
        DuoCard(Modifier.fillMaxWidth(), fill = DuoSurface, border = DuoBorder, r = 21, lipDp = 3) {
            Column(Modifier.fillMaxWidth().padding(start = 9.dp, end = 9.dp, top = 9.dp, bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Label(l("Drag along the chart to pick a time", "Веди пальцем по графику"),
                    12, 800, Soft, Modifier.fillMaxWidth(), center = true)
                ReplayPlot(series, motion, thumb, tint, l("Day chart", "График за день"),
                    "$summary, $amount, $change", enabled)
                SampleSteps(index, motion.last, ru) { thumb.reset(); motion.seek(it) }
            }
        }

        if (report.wallet != null && !report.hasUnpricedAssets) {
            Label(l("Showing ${report.replayCoins.size} of ${report.coins.size} priced tokens with complete history.",
                "Полная история есть у ${report.replayCoins.size} из ${report.coins.size} оценённых токенов. Показаны только они."), 14, 900)
        }
        val note = if (report.wallet != null)
            l("24 hourly samples and the latest quote. Change from the first sample uses current holdings.",
                "24 часовых замера и последняя цена. Изменение от первой точки при текущих остатках.")
        else l("24 hourly samples and the latest price. Change is from the first sample.",
            "24 часовых замера и последняя цена. Изменение от первой точки.")
        Label(note, 12, 800, Soft)
        ReplayFooter(ru) {
            motion.pause()
            onClose()
        }
    }
}

@Composable
private fun ReplayQuote(
    report: Forecast, mood: Mood, summary: String, amount: String, change: String, delta: Double, ru: Boolean
) {
    val source = when {
        report.demo -> if (ru) "Пример" else "Example"
        report.wallet != null -> if (ru) "Кошелёк" else "Wallet"
        else -> report.replayCoins.first().symbol + " · USD"
    }
    val badge = when (mood) {
        Mood.SUN -> DuoGreenTint
        Mood.RAIN -> DuoRedTint
        else -> DuoBlueTint
    }
    val ink = when (mood) {
        Mood.SUN -> Color(0xff225009)
        Mood.RAIN -> Color(0xff961a31)
        else -> Color(0xff054a74)
    }
    val direction = when {
        delta > 0 -> Color(0xff25640f)
        delta < 0 -> Color(0xffad2037)
        else -> Ink
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        // Keep the timestamp and source in their own column. A longer weather name must not
        // move the touch surface while the finger is still tracking a sample.
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f)) {
                Label(source, 13, 900)
                if (report.time > 0) {
                    val prefix = when {
                        report.fromCache -> if (ru) "Сохранено " else "Cached "
                        else -> if (ru) "На " else "As of "
                    }
                    Label(prefix + quoteTime(report.time), 12, 800, Soft)
                }
            }
            DuoBadge(summary, badge, ink, mood.replayColor)
        }
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(4.dp), itemVerticalAlignment = Alignment.CenterVertically) {
            Label(amount, if (amount.length > 12) 19 else 24, 900, modifier = Modifier.padding(end = 7.dp))
            Label(change, 17, 900, direction)
        }
    }
}

/** Match the graph's 12 dp end insets. The 25 stops show which prices are observations. */
@Composable
private fun ReplayPlot(
    series: List<Double>, motion: ReplayMotion, thumb: ScrubCursor,
    tint: State<Color>, description: String, reading: String, enabled: Boolean
) {
    val last = motion.last
    val index = motion.index
    val color = if (enabled) tint.value else motion.mood.replayColor
    val point = remember(motion, thumb, enabled) {
        { if (enabled) thumb.at(motion.marker) else motion.index.toFloat() }
    }
    SampleGraph(series, point, color,
        Modifier.fillMaxWidth().height(if (compactReplay()) 62.dp else 91.dp).scrubSamples(
            last, index, description, reading, motion::pause, motion::seek, if (enabled) thumb else null
        ))
    Canvas(Modifier.fillMaxWidth().height(10.dp)) {
        val pad = 12.dp.toPx()
        val step = (size.width - pad * 2) / last
        val width = 2.5.dp.toPx().coerceAtMost(step * .5f)
        for (i in 0..last) {
            val half = if (i % 6 == 0) size.height * .36f else size.height * .16f
            val x = pad + i * step
            drawLine(if (i <= index) color else DuoBorderDark,
                Offset(x, center.y - half), Offset(x, center.y + half), width, StrokeCap.Round)
        }
        val head = Offset(pad + step * point(), center.y)
        drawCircle(Ink, 4.8.dp.toPx(), head)
        drawCircle(DuoYellow, 3.1.dp.toPx(), head)
    }
}

/** One fixed hit area for all three actions. The symbol springs in without shifting the title. */
@Composable
private fun ReplayControl(label: String, playing: Boolean, atEnd: Boolean, click: () -> Unit) {
    val input = remember { MutableInteractionSource() }
    val pressed by input.collectIsPressedAsState()
    val drop = animateFloatAsState(if (pressed) 1f else 0f,
        if (pressed) tween(55) else spring(.68f, 640f), label = "Transport press")
    val pop = remember { Animatable(1f) }
    LaunchedEffect(label) {
        pop.snapTo(.8f)
        pop.animateTo(1f, spring(.55f, 570f))
    }
    val shape = remember { RoundedCornerShape(17.dp) }
    Box(Modifier.testTag("replay-action").width(108.dp).height(52.dp)
        .clickable(input, null, role = Role.Button, onClick = click)
        .background(DuoPurpleEdge, shape).padding(bottom = 4.dp), contentAlignment = Alignment.Center) {
        Row(Modifier.matchParentSize().graphicsLayer {
            translationY = 3.6.dp.toPx() * drop.value.coerceIn(0f, 1f)
        }.background(DuoPurple, shape).padding(horizontal = 7.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
            val playMark = remember { Path() }
            Canvas(Modifier.size(16.dp).graphicsLayer {
                scaleX = pop.value
                scaleY = scaleX
            }) {
                val w = size.minDimension
                val unit = w * .17f
                when {
                    playing -> for (i in 0..1) {
                        val x = (.31f + .38f * i) * w
                        drawLine(ReplayInk, Offset(x, .2f * w), Offset(x, .8f * w), unit * 1.35f, StrokeCap.Round)
                    }
                    atEnd -> {
                        drawArc(ReplayInk, -100f, 294f, false, Offset(w * .14f, w * .14f),
                            Size(w * .72f, w * .72f), style = Stroke(unit, cap = StrokeCap.Round))
                        drawLine(ReplayInk, Offset(.11f * w, .15f * w), Offset(.15f * w, .42f * w), unit, StrokeCap.Round)
                        drawLine(ReplayInk, Offset(.15f * w, .42f * w), Offset(.4f * w, .34f * w), unit, StrokeCap.Round)
                    }
                    else -> {
                        val triangle = playMark.apply {
                            rewind()
                            moveTo(.23f * w, .19f * w)
                            lineTo(.8f * w, .5f * w)
                            lineTo(.23f * w, .81f * w)
                            close()
                        }
                        drawPath(triangle, ReplayInk)
                        drawPath(triangle, ReplayInk, style = Stroke(unit, join = StrokeJoin.Round))
                    }
                }
            }
            Spacer(Modifier.width(5.dp))
            Label(label, 14, 900, ReplayInk, lines = 1)
        }
    }
}

@Composable
private fun ReplayFooter(ru: Boolean, close: () -> Unit) {
    val uri = LocalUriHandler.current
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(6.dp), itemVerticalAlignment = Alignment.CenterVertically) {
        DuoButton(if (ru) "Готово" else "Done", DuoPurple, DuoPurpleEdge, ReplayInk,
            size = 15, action = close)
    }
}

/** Reduced motion still follows the selected weather, without requesting a continuous scene. */
@Composable
internal fun ReplayStill(pet: Pet, mood: Mood, modifier: Modifier) {
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        ShoreInset(pet.night, remember { SceneMotion() }, Modifier.matchParentSize())
        val veil = when {
            pet.night -> Color(0x681e195a)
            mood == Mood.RAIN -> Color(0x41423069)
            mood == Mood.SUN -> Butter.copy(.12f)
            else -> Color.Transparent
        }
        Box(Modifier.matchParentSize().background(veil).drawWithCache {
            val feet = Offset(size.width * .5f, size.height * (.5f + .84f * .4f))
            val radius = size.height * .29f * Growth.bodyWidth(Growth.at(pet.xp).shape)
            val shade = Brush.radialGradient(listOf(Color(0x86413833), Color.Transparent), feet, radius)
            onDrawBehind {
                scale(1f, .16f, feet) { drawCircle(shade, radius, feet) }
            }
        })
        Still(pet, (maxHeight.value * .84f).roundToInt(), mood)
    }
}

@Composable
internal fun ReplayClock(motion: ReplayMotion, enabled: Boolean) {
    LifecycleResumeEffect(motion) {
        onPauseOrDispose { motion.pause() }
    }
    LaunchedEffect(motion, enabled, motion.playing) {
        if (!enabled) motion.pause()
        if (!motion.playing) return@LaunchedEffect
        // A zero-duration tween jumps to the final quote before the settings observer runs.
        // For this timeline the cursor is a user selection. Freeze it on the current sample.
        val duration = coroutineContext[MotionDurationScale]
        var previous = withFrameNanos { it }
        while (motion.playing) {
            val frame = withFrameNanos { it }
            motion.advanceFrame(frame - previous, duration?.scaleFactor ?: 1f)
            previous = frame
        }
    }
}
