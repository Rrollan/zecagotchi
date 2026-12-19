package com.solagotchi

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.AlignmentLine
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.VerticalAlignmentLine
import androidx.compose.ui.unit.Constraints
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import java.util.Locale
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.roundToInt

private val unfold = CubicBezierEasing(.22f, .76f, .22f, 1f)

internal fun sampleAt(x: Float, width: Float, last: Int, inset: Float = 0f): Float {
    if (last < 1 || width <= inset * 2 || !width.isFinite() || !inset.isFinite() || !x.isFinite()) return 0f
    return ((x - inset) / (width - 2 * inset)).coerceIn(0f, 1f) * last
}

/** Drawing follows the finger between observations. Prices never interpolate. */
@Stable
internal class ScrubCursor {
    private var finger by mutableFloatStateOf(Float.NaN)
    private var settle: Job? = null

    fun at(observed: Float) = if (finger.isFinite()) finger else observed

    fun track(position: Float) {
        settle?.cancel()
        settle = null
        finger = position
    }

    fun reset() = track(Float.NaN)

    fun release(scope: CoroutineScope) {
        val start = finger
        if (!start.isFinite() || start == start.roundToInt().toFloat()) return reset()
        settle = scope.launch {
            animate(start, start.roundToInt().toFloat(), animationSpec = tween(100, easing = unfold)) { x, _ ->
                finger = x
            }
            finger = Float.NaN
        }
    }
}

internal fun changeSince(first: Double, value: Double): Double? {
    if (first <= 0 || !first.isFinite() || !value.isFinite()) return null
    return ((value / first - 1) * 100).takeIf { it.isFinite() }
}

internal fun Coin.tickerHistory(hidden: Boolean) =
    spark.takeIf { !hidden && it.size >= 2 && it.all { price -> price.isFinite() && price > 0 } }.orEmpty()

// At cent precision, a full day of stablecoin observations can read as the same price.
internal fun unitQuote(value: Double): String {
    if (value < .01 || value >= 10.0 || !value.isFinite()) return money(value.takeIf { it.isFinite() })
    val digits = if (value < .1) 7 else 6
    val formatted = ("%." + digits + "f").format(Locale.US, value)
    return "$" + formatted.dropLast(digits - 2) + formatted.takeLast(digits - 2).trimEnd('0')
}

internal fun portfolioWeight(amount: Double, total: Double): String? {
    if (amount <= 0 || !amount.isFinite() || total <= 0 || !total.isFinite()) return null
    val percent = (amount / total).coerceAtMost(1.0) * 100
    return if (percent < 1) "<1%" else "${percent.roundToInt()}%"
}

internal fun movementColor(delta: Double?) = when {
    delta == null || delta == 0.0 -> Soft
    delta < 0 -> Red
    else -> Green
}

@Composable
internal fun Modifier.pressMotion(source: MutableInteractionSource): Modifier {
    val pressed by source.collectIsPressedAsState()
    val motion = marketMotion()
    val scale by animateFloatAsState(
        if (pressed && motion) .973f else 1f,
        if (pressed) tween(74) else spring(dampingRatio = .69f, stiffness = 530f),
        label = "Market press"
    )
    return graphicsLayer { scaleX = scale; scaleY = scale }
}

internal enum class QuoteDirection { UP, DOWN, NEUTRAL }

internal fun quoteDirection(delta: Double?) = when {
    delta == null || !delta.isFinite() || delta == 0.0 -> QuoteDirection.NEUTRAL
    delta < 0 -> QuoteDirection.DOWN
    else -> QuoteDirection.UP
}

// Line colours are vivid. Smaller labels need more contrast against white and tinted pills.
internal fun quoteInk(delta: Double?) = when (quoteDirection(delta)) {
    QuoteDirection.NEUTRAL -> Soft
    QuoteDirection.DOWN -> Color(0xFFAA1B34)
    QuoteDirection.UP -> Color(0xFF266808)
}

internal fun quoteLine(delta: Double?) = when (quoteDirection(delta)) {
    QuoteDirection.NEUTRAL -> DuoBlue
    QuoteDirection.DOWN -> DuoRed
    QuoteDirection.UP -> DuoGreen
}

/** Reuse Compose's live duration scale instead of registering a settings observer per ticker. */
@Composable
private fun marketMotion(): Boolean {
    val duration = rememberCoroutineScope().coroutineContext[MotionDurationScale]
    return duration?.let { it.scaleFactor > 0f } ?: android.animation.ValueAnimator.areAnimatorsEnabled()
}

/** The hit area and bottom lip stay fixed. Only the face moves, even during a reversal. */
@Composable
internal fun MarketKey(
    modifier: Modifier, fill: Color, edge: Color, border: Color = edge,
    depth: Int = 3, radius: Int = 16, enabled: Boolean = true, role: Role = Role.Button,
    onClick: () -> Unit, content: @Composable BoxScope.(travel: () -> Float) -> Unit
) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val motion = marketMotion()
    val down = enabled && pressed
    val press = animateFloatAsState(
        if (motion && down) 1f else 0f,
        if (!motion) snap() else if (down) tween(58) else spring(.6f, 720f),
        label = "Market key"
    )
    val shape = RoundedCornerShape(radius.dp)
    Box(modifier.heightIn(min = 48.dp)
        .clickable(source, null, enabled, role = role, onClick = onClick)
        .drawBehind {
            val y = depth.dp.toPx()
            drawRoundRect(edge, Offset(0f, y), Size(size.width, size.height - y), CornerRadius(radius.dp.toPx()))
        }, propagateMinConstraints = true) {
        Box(Modifier.padding(bottom = depth.dp).graphicsLayer {
            translationY = depth.dp.toPx() * press.value.coerceIn(0f, 1f)
        }.clip(shape).background(if (!motion && down) lerp(fill, Ink, .12f) else fill)
            .border(1.dp, border, shape), contentAlignment = Alignment.Center) {
            content { press.value }
        }
    }
}

@Composable
internal fun MarketSource(text: String, active: Boolean, modifier: Modifier, onClick: () -> Unit) {
    SourceTab(text, active, false, modifier, onClick)
}

@Composable
internal fun SourceTab(text: String, active: Boolean, wallet: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val face = if (wallet) DuoPurple else Ink
    val edge = if (wallet) DuoPurpleEdge else Ink
    val tint by animateColorAsState(if (active) face else snow, tween(145), label = "Source")
    MarketKey(modifier.widthIn(min = 48.dp).semantics { selected = active },
        tint, if (active) edge else DuoBorder, if (active) edge else DuoBorder, depth=1, radius=24,
        role = Role.Tab, onClick = onClick) {
        val ink = when {
            wallet && active -> Paper
            wallet -> DuoPurpleEdge
            active -> Paper
            else -> Ink
        }
        Label(text, 13, 900, ink, Modifier.fillMaxWidth().padding(horizontal = 3.dp, vertical = 7.dp), center = true)
    }
}

private data class UnitPoint(val price: String, val move: Double?, val change: String)

/** Most rows never open. Share readouts between the visible quote and accessibility. */
private class UnitTable(private val values: List<Double>) {
    private val quotes by lazy(LazyThreadSafetyMode.NONE) { values.map(::unitQuote) }
    val longest by lazy(LazyThreadSafetyMode.NONE) { quotes.maxOf { it.length } }
    private val labels = arrayOfNulls<UnitPoint>(values.size)

    operator fun get(index: Int): UnitPoint {
        labels[index]?.let { return it }
        val move = changeSince(values.first(), values[index])
        return UnitPoint(quotes[index], move, pct(move)).also { labels[index] = it }
    }
}

@Composable
internal fun TickerCard(
    coin: Coin, portfolio: Double?, expanded: Boolean, hidden: Boolean, ru: Boolean,
    onExpand: () -> Unit, onPoint: () -> Unit, onInspect: () -> Unit
) {
    fun l(en: String, rus: String) = if (ru) rus else en
    val samples = remember(coin.spark, hidden) { coin.tickerHistory(hidden) }
    val table = remember(samples) { UnitTable(samples) }
    val thumb = remember(samples) { ScrubCursor() }
    var index by remember(samples) { mutableIntStateOf(samples.lastIndex) }
    val open by animateFloatAsState(if (expanded) 1f else 0f, tween(300, easing = unfold), label = "Ticker")
    val press = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(21.dp)
    val requester = remember { BringIntoViewRequester() }
    var revealOnTap by remember { mutableStateOf(false) }
    LaunchedEffect(expanded) {
        if (expanded && revealOnTap) {
            snapshotFlow { open }.first { it >= 1f }
            revealOnTap = false
            requester.bringIntoView()
        }
    }
    val wallet = portfolio != null
    val headerValue = if (hidden) "••••" else if (wallet) money(coin.value) else unitQuote(coin.price)
    val day = coin.change?.takeIf { it.isFinite() }
    val dailyTint = if (hidden) Soft else quoteInk(day)
    val fold = l("Collapse chart", "Свернуть график")
    val show = l("Show details", "Показать детали")
    val select: (Int) -> Unit = { next ->
        if (index != next && next in samples.indices) {
            index = next
            onPoint()
        }
    }
    Column(
        Modifier.fillMaxWidth()
            .bringIntoViewRequester(requester)
            .pressMotion(press).clip(shape).background(snow)
            .drawWithCache {
                val stroke = Stroke(2.dp.toPx())
                val inset = stroke.width / 2
                val corner = CornerRadius(21.dp.toPx() - inset)
                val bounds = Size(size.width - stroke.width, size.height - stroke.width)
                onDrawWithContent {
                    drawContent()
                    drawRoundRect(lerp(DuoBorder, DuoBlue, open), Offset(inset, inset),
                        bounds, corner, style = stroke)
                }
            }.padding(vertical = 2.dp)
    ) {
        val caption = when {
            hidden -> l("Values hidden", "Суммы скрыты")
            wallet -> coin.mint.short() + portfolioWeight(coin.value, portfolio)?.let { " · $it" }.orEmpty()
            coin.range != null -> l("Range ", "Размах ") + pct(coin.range).removePrefix("+")
            else -> l("Unit price", "За единицу")
        }
        TickerHeader(
            Modifier.fillMaxWidth()
                .semantics { stateDescription = if (expanded) l("Expanded", "Развёрнуто") else l("Collapsed", "Свёрнуто") }
                .clickable(press, null, role = Role.Button, onClickLabel = if (expanded) fold else show) {
                    if (!expanded) index = samples.lastIndex
                    revealOnTap = !expanded
                    onExpand()
                },
            progress = { open },
            hasPlot = samples.isNotEmpty(),
            title = {
                Label(coin.symbol, 18, 900)
                Label(caption, 12, 800, Soft)
                if (!hidden && wallet && (coin.thin || coin.volatile)) {
                    Label(if (coin.thin) l("Low reserves", "Малые резервы")
                        else l("High movement", "Резкое движение"), 12, 800, Red)
                }
            },
            quote = {
                Label(headerValue, 17, 900)
                if (!hidden) Label(pct(day) + l(" · 24h", " · 24 ч"), 13, 900, dailyTint)
            },
            readout = {
                if (samples.isNotEmpty()) {
                    AnimatedVisibility(expanded,
                        enter = expandVertically(tween(260, 40, unfold), expandFrom = Alignment.Top) + fadeIn(tween(165, 80)),
                        exit = shrinkVertically(tween(240, easing = unfold), shrinkTowards = Alignment.Top) + fadeOut(tween(100))
                    ) {
                        UnitReadout(coin.symbol, table.longest, table[index], ru)
                    }
                }
            }
        ) {
            if (samples.isNotEmpty()) {
                val selected = if (expanded) table[index] else null
                val touch = if (selected != null) Modifier.scrubSamples(
                    samples.lastIndex, index,
                    l("${coin.symbol} unit price", "Цена ${coin.symbol} за единицу"),
                    "${selected.price}, ${selected.change}", onSelect = select, thumb = thumb
                ) else Modifier
                SampleGraph(samples, { if (expanded) thumb.at(index.toFloat()) else samples.lastIndex.toFloat() },
                    quoteLine(if (selected != null) selected.move else day), touch, reveal = { open })
            }
        }
        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(tween(300, easing = unfold), expandFrom = Alignment.Top) + fadeIn(tween(175, 70)),
            exit = shrinkVertically(tween(270, easing = unfold), shrinkTowards = Alignment.Top) + fadeOut(tween(95))
        ) {
            Column(
                Modifier.fillMaxWidth().padding(start = 15.dp, end = 15.dp, bottom = 12.dp, top = 4.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                if (!hidden) {
                    if (samples.isEmpty()) {
                        Label(l("Price per ${coin.symbol}", "Цена за 1 ${coin.symbol}") + " · " + unitQuote(coin.price), 16, 900)
                        Label(l("No price history available", "История цены недоступна"), 13, 800, Soft)
                    } else {
                        SampleSteps(index, samples.lastIndex, ru) { thumb.reset(); select(it) }
                    }
                    if (wallet) Label(l("Current position", "Стоимость позиции сейчас") + " · " + money(coin.value), 14, 900)
                }
                DuoButton(l("Inspect ${coin.symbol}", "Проверить ${coin.symbol}"),
                    fill = DuoGreen, edge = DuoGreenEdge, textColor = Color(0xFF153D09),
                    modifier = Modifier.fillMaxWidth(), icon = "scan", border = DuoGreenEdge, action = onInspect)
                if (!hidden) {
                }
            }
        }
    }
}

/** Put the changing numbers above the hand. Choose the layout for the whole series,
 * so an extra decimal place cannot shift the chart during a drag. */
@Composable
private fun UnitReadout(symbol: String, longest: Int, point: UnitPoint, ru: Boolean) {
    val priceLabel = if (ru) "Цена за 1 $symbol" else "Price per $symbol"
    val returnLabel = if (ru) "С первой точки" else "From first sample"
    val scale = LocalDensity.current.fontScale
    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 15.dp, vertical = 4.dp)) {
        val stacked = maxWidth.value < scale * (maxOf(8, longest) * 13 + 122)
        if (stacked) {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Label(priceLabel, 12, 800, Soft)
                Label(point.price, 21, 900)
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                    itemVerticalAlignment = Alignment.CenterVertically) {
                    Label(returnLabel, 12, 800, Soft, Modifier.padding(end = 6.dp))
                    Label(point.change, 16, 900, quoteInk(point.move))
                }
            }
        } else {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                Column(Modifier.weight(1f)) {
                    Label(priceLabel, 12, 800, Soft)
                    Label(point.price, 21, 900)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Label(returnLabel, 12, 800, Soft)
                    Label(point.change, 17, 900, quoteInk(point.move))
                }
            }
        }
    }
}

@Composable
internal fun Modifier.scrubSamples(
    last: Int, selected: Int, description: String, value: String,
    onDown: () -> Unit = {}, onSelect: (Int) -> Unit, thumb: ScrubCursor? = null
): Modifier {
    val scope = rememberCoroutineScope()
    DisposableEffect(thumb) { onDispose { thumb?.reset() } }
    val pause by rememberUpdatedState(onDown)
    val choose by rememberUpdatedState(onSelect)
    return semantics {
        contentDescription = description
        stateDescription = value
        progressBarRangeInfo = ProgressBarRangeInfo(selected.toFloat(), 0f..last.toFloat(), (last - 1).coerceAtLeast(0))
        setProgress { target ->
            if (!target.isFinite()) false else {
                pause()
                thumb?.reset()
                choose(target.roundToInt().coerceIn(0, last))
                true
            }
        }
    }.pointerInput(last, thumb) {
        val inset = 12.dp.toPx()
        awaitEachGesture {
            val down = awaitFirstDown()
            pause()
            thumb?.reset()
            var dragging = false
            while (true) {
                val event = awaitPointerEvent()
                val p = event.changes.firstOrNull { it.id == down.id } ?: break
                if (p.isConsumed || event.changes.size > 1) break
                if (!dragging) {
                    val distance = p.position - down.position
                    if (distance.getDistance() >= viewConfiguration.touchSlop) {
                        // Only a committed horizontal gesture belongs to the graph.
                        if (abs(distance.y) >= abs(distance.x)) break
                        dragging = true
                    }
                }
                if (dragging || !p.pressed) {
                    val position = sampleAt(p.position.x, size.width.toFloat(), last, inset)
                    if (dragging) thumb?.track(position)
                    choose(position.roundToInt())
                    p.consume()
                }
                if (!p.pressed) break
            }
            if (dragging) thumb?.release(scope)
        }
    }
}

/** Reuse native paths when the ticker changes size, and keep them intact while scrubbing. */
private class GraphPaths(samples: List<Double>) {
    val line = Path()
    val area = Path()
    private val normalized: FloatArray
    val y = FloatArray(samples.size)
    private var extent = Size.Unspecified
    private var padding = -1f
    var step = 0f
        private set

    init {
        val low = samples.min()
        val high = samples.max()
        normalized = FloatArray(samples.size) {
            if (low == high) .5f else ((high - samples[it]) / (high - low)).toFloat()
        }
    }

    fun fit(size: Size, pad: Float) {
        if (size == extent && pad == padding) return
        extent = size
        padding = pad
        step = (size.width - pad * 2) / y.lastIndex
        val height = (size.height - pad * 2).coerceAtLeast(1f)
        line.rewind()
        for (i in y.indices) {
            y[i] = pad + height * normalized[i]
            if (i == 0) line.moveTo(pad, y[i]) else line.lineTo(pad + i * step, y[i])
        }
        area.rewind()
        area.addPath(line)
        area.lineTo(size.width - pad, size.height)
        area.lineTo(pad, size.height)
        area.close()
    }
}

@Composable
internal fun SampleGraph(
    samples: List<Double>, cursor: () -> Float, color: Color, modifier: Modifier,
    reveal: () -> Float = { 1f }
) {
    if (samples.size < 2) return
    val paths = remember(samples) { GraphPaths(samples) }
    val points = paths.y
    val last = samples.lastIndex
    val density = LocalDensity.current
    val dotted = remember(density) {
        with(density) { PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 4.dp.toPx())) }
    }
    val fade = remember(color) { Brush.verticalGradient(listOf(color.copy(.23f), color.copy(.01f))) }
    Spacer(modifier.drawWithCache {
        val pad = 12.dp.toPx()
        val left = pad
        paths.fit(size, pad)
        val step = paths.step
        val stroke = Stroke(3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        val quiet = Soft.copy(.35f)
        val hairline = 1.dp.toPx()
        onDrawBehind {
            val progress = reveal()
            val position = cursor().coerceIn(0f, last.toFloat())
            val i = position.toInt()
            val next = (i + 1).coerceAtMost(last)
            val mark = Offset(left + position * step, points[i] + (points[next] - points[i]) * (position - i))
            if (progress > 0) {
                drawLine(Soft.copy(.32f * progress), Offset(left, points[0]),
                    Offset(size.width - pad, points[0]), hairline, pathEffect = dotted)
            }
            drawPath(paths.line, quiet, style = stroke)
            clipRect(right = mark.x + .5f) {
                drawPath(paths.area, fade)
                drawPath(paths.line, color, style = stroke)
            }
            if (progress > 0) {
                drawLine(Ink.copy(.48f * progress), Offset(mark.x, 0f), Offset(mark.x, size.height), hairline)
                drawCircle(color.copy(.24f * progress), 12.dp.toPx(), mark)
            }
            val radius = (3.5f + 4f * progress).dp.toPx()
            drawCircle(Paper, radius, mark)
            drawCircle(Ink, radius * .68f, mark)
        }
    })
}

@Composable
internal fun SampleSteps(index: Int, last: Int, ru: Boolean, select: (Int) -> Unit) {
    Row(
        Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        StepButton(ru, back = true, enabled = index > 0) { select(index - 1) }
        val caption = when (index) {
            last -> if (ru) "Последняя цена" else "Latest quote"
            else -> if (ru) "Замер ${index + 1} из $last" else "Sample ${index + 1} of $last"
        }
        Label(caption, 13, 900, modifier = Modifier.weight(1f), center = true)
        StepButton(ru, back = false, enabled = index < last) { select(index + 1) }
    }
}

@Composable
private fun StepButton(ru: Boolean, back: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val label = if (back) {
        if (ru) "Предыдущая точка" else "Previous point"
    } else if (ru) "Следующая точка" else "Next point"
    MarketKey(Modifier.size(48.dp).semantics { contentDescription = label },
        if (enabled) snow else DuoSurface,
        if (enabled) DuoPurpleTint else DuoBorder,
        if (enabled) DuoPurpleTint else DuoBorder,
        enabled = enabled, onClick = onClick) {
        Canvas(Modifier.size(24.dp)) {
            val dx = 3.dp.toPx() * if (back) -1f else 1f
            val tint = if (enabled) Ink else Soft.copy(.5f)
            for (direction in -1..1 step 2) {
                drawLine(tint, Offset(center.x - dx, center.y + 6.dp.toPx() * direction),
                    Offset(center.x + dx, center.y), 3.dp.toPx(), StrokeCap.Round)
            }
        }
    }
}

@Composable
internal fun MarketChevron(progress: () -> Float) {
    Canvas(Modifier.size(16.dp).graphicsLayer { rotationZ = 180f * progress() }) {
        val apex = Offset(center.x, size.height * .67f)
        drawLine(Ink, Offset(2.dp.toPx(), size.height * .35f), apex, 2.dp.toPx(), StrokeCap.Round)
        drawLine(Ink, apex, Offset(size.width - 2.dp.toPx(), size.height * .35f), 2.dp.toPx(), StrokeCap.Round)
    }
}

private val SparkStart = VerticalAlignmentLine { left, _ -> left }
private val SparkEnd = VerticalAlignmentLine { right, _ -> right }

/**
 * The symbol and quote keep their natural widths. Their alignment lines mark the safe
 * slot for a sparkline. Keep the expanded chart outside the button's hit target.
 */
@Composable
private fun TickerHeader(
    modifier: Modifier, progress: () -> Float, hasPlot: Boolean,
    title: @Composable ColumnScope.() -> Unit, quote: @Composable ColumnScope.() -> Unit,
    readout: @Composable () -> Unit, plot: @Composable () -> Unit
) {
    Layout(content = {
        Layout(modifier = modifier, content = {
            Column(content = title)
            Column(horizontalAlignment = Alignment.End, content = quote)
            MarketChevron(progress)
        }) { children, constraints ->
            val w = constraints.maxWidth
            val inset = 13.dp.roundToPx()
            val gap = 8.dp.roundToPx()
            val arrow = children[2].measure(constraints.copy(minWidth = 0))
            val room = (w - arrow.width - gap - inset * 2).coerceAtLeast(1)
            val label = children[0].measure(Constraints(maxWidth = room))
            val amount = children[1].measure(Constraints(maxWidth = room))
            val free = room - label.width - amount.width
            val stacked = free < gap
            val top = 18.dp.roundToPx() + if (stacked) label.height + amount.height + gap / 2
                else maxOf(label.height, amount.height, 43.dp.roundToPx())
            val extra = if (hasPlot && free < 68.dp.roundToPx()) 43.dp.roundToPx() else 0
            val slots = mapOf<AlignmentLine, Int>(SparkStart to inset + label.width, SparkEnd to inset + room - amount.width)
            layout(w, top + extra, slots) {
                label.place(inset, if (stacked) gap else (top - label.height) / 2)
                amount.place(inset + room - amount.width,
                    if (stacked) top - amount.height - gap else (top - amount.height) / 2)
                arrow.place(w - inset - arrow.width, (top - arrow.height) / 2)
            }
        }
        Box { readout() }
        plot()
    }) { children, constraints ->
        val header = children.first().measure(constraints)
        val w = header.width
        val gap = header[SparkEnd] - header[SparkStart]
        val inline = gap >= 68.dp.roundToPx()
        val pad = 5.dp.roundToPx()
        val preview = 43.dp.roundToPx()
        val full = 132.dp.roundToPx()
        val fraction = progress()
        // Descend clear of the text before widening, and reverse from the current position.
        val descend = (fraction / .38f).coerceAtMost(1f)
        val widen = if (inline) ((fraction - .38f) / .62f).coerceIn(0f, 1f) else fraction
        val x = if (inline) header[SparkStart] else pad
        val y = if (inline) (header.height - preview) / 2 else header.height - preview
        val baseWidth = if (inline) gap else w - pad * 2
        val width = (baseWidth + (w - 2 * pad - baseWidth) * widen).roundToInt()
        val height = (preview + (full - preview) * widen).roundToInt()
        val numbers = children[1].measure(Constraints.fixedWidth(w))
        val chart = children.getOrNull(2)?.measure(Constraints.fixed(width.coerceAtLeast(1), height))
        val plotX = (x + (pad - x) * widen).roundToInt()
        val labelY = if (inline) header.height else y
        val plotY = (if (inline) (y + (header.height - y) * descend).roundToInt() else y) + numbers.height
        layout(w, if (chart != null) maxOf(header.height, plotY + height) else header.height) {
            header.place(0, 0)
            numbers.place(0, labelY)
            chart?.place(plotX, plotY)
        }
    }
}
