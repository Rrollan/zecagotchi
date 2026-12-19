package com.solagotchi

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import kotlin.math.*

/** Shape-preserving cubics stay within the range of each pair of observed prices. */
internal class ValueCurve(values: List<Double>) {
    private val low = values.min()
    private val range = values.max() - low
    val high = values.indexOf(values.max())
    val last = values.lastIndex
    private val y = FloatArray(values.size) { if (range == 0.0) .5f else 1f - ((values[it] - low) / range).toFloat() }
    private val slope = FloatArray(values.size) { i ->
        val a = y[i] - y[(i - 1).coerceAtLeast(0)]
        val b = y[(i + 1).coerceAtMost(last)] - y[i]
        when {
            i == 0 -> b
            i == last -> a
            a * b <= 0 -> 0f
            else -> 2 * a * b / (a + b)
        }
    }
    fun height(position: Float): Float {
        val x = position.coerceIn(0f, last.toFloat())
        val i = min(x.toInt(), last - 1)
        val t = x - i
        return y[i] + (y[i + 1] - y[i]) * t * t * (3 - 2 * t) +
            t * (1 - t) * ((1 - t) * slope[i] - t * slope[i + 1])
    }
}

@Composable
internal fun PortfolioTrace(
    points: List<Double>, at: Int, scene: SceneMotion, night: Boolean, motion: Boolean,
    ru: Boolean, reading: String, modifier: Modifier, choose: (Int) -> Unit
) {
    val curve = remember(points) { ValueCurve(points) }
    val thumb = remember(points) { ScrubCursor() }
    val marker by rememberUpdatedState(at)
    val label = if (ru) "Стоимость портфеля" else "Portfolio value"
    Canvas(modifier.testTag("terrace-plot").graphicsLayer()
        .scrubSamples(curve.last, at, label, reading, onSelect = choose, thumb = thumb)
        .drawWithCache {
            val d = density
            val inset = 12.dp.toPx()
            val step = (size.width - 2 * inset).coerceAtLeast(1f) / curve.last
            val amplitude = (size.height - 25 * d).coerceAtLeast(1f)
            fun location(n: Float) = Offset(inset + n * step, inset + curve.height(n) * amplitude)
            val path = Path().apply {
                for (i in 0..curve.last * 10) {
                    val p = location(i / 10f)
                    if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y)
                }
            }
            val area = Path().apply {
                addPath(path)
                lineTo(size.width - inset, size.height)
                lineTo(inset, size.height)
                close()
            }
            val colors = if (night) listOf(Color(0xffaf91ff), Color(0xff84c5ff), Color(0xff72fbdc))
                else listOf(Color(0xff8856df), Color(0xff6046d8), Color(0xff4351c7))
            val line = Brush.horizontalGradient(colors)
            val core = Stroke(3.1f*d, cap = StrokeCap.Round, join = StrokeJoin.Round)
            val fill = Brush.verticalGradient(listOf(colors[0].copy(.26f), colors[1].copy(0f)))
            val hair = PathEffect.dashPathEffect(floatArrayOf(3*d, 4*d))
            onDrawBehind {
                val n = thumb.at(marker.toFloat()).coerceIn(0f, curve.last.toFloat())
                val dot = location(n)
                val live = marker == curve.last
                drawPath(path, line, .23f, style = core)
                clipRect(right = dot.x) {
                    drawPath(area, fill)
                    drawPath(path, line, style = core)
                }
                val ink = colors.last()
                if (!live) drawLine(ink, Offset(dot.x,0f), Offset(dot.x,size.height), d, pathEffect = hair)
                val pulse = if (motion && live) .5f + .5f * sin(scene.time * 3.4f) else 0f
                drawCircle(ink, (8f + 4f*pulse)*d, dot, .24f - .13f*pulse)
                drawCircle(Color.White, 6.5f*d, dot)
                drawCircle(ink, 4.55f*d, dot)
            }
        }) {}
}
