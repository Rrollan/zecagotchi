package com.solagotchi

import android.graphics.*
import androidx.compose.ui.graphics.asAndroidBitmap

internal fun compactGarden(width: Int, height: Int, fontScale: Float) =
    width in 1..251 || height in 1..109 || (fontScale > 1.4f && height in 1..151)

internal data class WidgetQuote(
    val value: String, val detail: String, val graph: List<Double>,
    val spotSource: Boolean, val terminal: Boolean
)

/** A real, tiny move must not look like a flat day in a one-line RemoteViews label. */
internal fun widgetPercent(change: Double?, ru: Boolean): String? {
    if (change == null || !change.isFinite()) return null
    if (change == 0.0) return "0%"
    val number = when {
        kotlin.math.abs(change) < .00005 -> if (change < 0) "↓ <0.01%" else "↑ <0.01%"
        else -> pct(change).replace('-', '−')
    }
    return if (ru) number.replace('.', ',') else number
}

internal fun widgetQuote(f: Forecast, hidden: Boolean, ru: Boolean, now: Long): WidgetQuote {
    val none = WidgetQuote(if (ru) "Нет цены" else "No price",
        if (ru) "Открыть Пипа" else "Open Pip", emptyList(), false, false)
    if (hidden) return none.copy(value="••••", detail=if (ru) "Суммы скрыты" else "Values hidden")
    val first = f.coins.firstOrNull() ?: return none
    if (f.time <= 0L) return none
    val stamp = if (f.fromCache || now - f.time !in 0..3_600_000L)
        (if(ru) "Кэш " else "Cached ") + timeText(f.time) else timeText(f.time)
    val value = when {
        f.wallet == null -> first.symbol + "  " + unitQuote(first.price)
        f.demo -> (if (ru) "Пример " else "Demo ") + money(f.total)
        f.hasUnpricedAssets -> (if (ru) "Часть " else "Partial ") + money(f.total)
        else -> money(f.total)
    }
    val scope = when {
        f.hasUnpricedAssets || f.partial -> "${f.historical.size}/${f.totalHeld.coerceAtLeast(f.coins.size)}"
        ru -> "24 ч"
        else -> "24h"
    }
    val move = widgetPercent(f.change, ru)?.let { "$it $scope" } ?: if (ru) "Нет 24 ч" else "No 24h"
    val points = if (f.replayCoins.size == f.coins.size && !f.hasUnpricedAssets) f.timeline() else emptyList()
    return WidgetQuote(value, "$move  ·  $stamp", points, f.coins.any { it.mint==ZEC || it.mint in coinBook },
        f.coins.any { (it.mint!=ZEC && it.mint !in coinBook) || it.reserve != null })
}

internal fun widgetTrend(points: List<Double>): Bitmap? {
    if (points.size < 2 || points.any { !it.isFinite() }) return null
    val bitmap=Bitmap.createBitmap(432,152,Bitmap.Config.ARGB_8888)
    val canvas=Canvas(bitmap)
    val low=points.min()
    val range=points.max()-low
    fun y(v:Double) = if (range == 0.0) 76f else 138f-124f*((v-low)/range).toFloat()
    val path=Path()
    path.moveTo(4f,y(points.first()))
    points.forEachIndexed { i,v -> if (i>0) path.lineTo(4f+414f*i/points.lastIndex,y(v)) }
    val brush=Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style=Paint.Style.STROKE
        strokeWidth=5f
        strokeCap=Paint.Cap.ROUND
        strokeJoin=Paint.Join.ROUND
        color=0xffffed54.toInt()
    }
    canvas.drawPath(path,brush)
    brush.style=Paint.Style.FILL
    canvas.drawCircle(418f,y(points.last()),8.5f,brush)
    path.lineTo(418f,152f)
    path.lineTo(4f,152f)
    path.close()
    brush.shader=LinearGradient(0f,0f,0f,152f,0x5affea4b,0x00ffea4b,Shader.TileMode.CLAMP)
    canvas.drawPath(path,brush)
    return bitmap
}

/** A small, precomposed terrace for RemoteViews. Keep the sky, horizon and floor at one scale. */
internal fun widgetTerrace(art: TerraceArt, compact: Boolean, night: Boolean): Bitmap {
    val w=if (compact) 344 else 664
    val h=344
    val image=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
    val canvas=Canvas(image)
    val brush=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    val floor=art.floor.asAndroidBitmap()
    val edge=if (compact) 344f else 460f
    val x=if (compact) w*.5f else w*.766f
    val top=h*.681f-edge*floor.height/floor.width*MatY
    canvas.drawColor(0xff0653d6.toInt())
    canvas.drawBitmap(floor,null,RectF(x-edge/2,top,x+edge/2,top+edge*floor.height/floor.width),brush)
    if (!compact) {
        brush.shader=LinearGradient(0f,0f,w*.76f,0f,
            intArrayOf(0xff0737bf.toInt(),0xff0653d6.toInt(),0x000653d6),floatArrayOf(0f,.65f,1f),Shader.TileMode.CLAMP)
        canvas.drawRect(0f,0f,w.toFloat(),h.toFloat(),brush)
    }
    brush.shader=LinearGradient(0f,0f,0f,h.toFloat(),
        intArrayOf(0xe000369f.toInt(),0x00042b8a,0x06072b89,0xaa022277.toInt()),
        floatArrayOf(0f,.34f,.63f,1f),Shader.TileMode.CLAMP)
    canvas.drawRect(0f,0f,w.toFloat(),h.toFloat(),brush)
    val ground = h * .716f
    brush.shader = RadialGradient(x,ground,74f,0x98392513.toInt(),0x00392513,Shader.TileMode.CLAMP)
    canvas.save()
    canvas.scale(1f,.14f,x,ground)
    canvas.drawCircle(x,ground,74f,brush)
    canvas.restore()
    if (night) canvas.drawColor(0x60141a64)
    return image
}

internal fun widgetPortrait(frame: Bitmap): Bitmap {
    val edges=Rect(frame.width,frame.height,0,0)
    val pixels=IntArray(frame.width*frame.height)
    frame.getPixels(pixels,0,frame.width,0,0,frame.width,frame.height)
    for (i in pixels.indices) {
        if (pixels[i] ushr 24 > 64) edges.union(i%frame.width,i/frame.width)
    }
    if (edges.isEmpty) return frame
    edges.inset(-7,-7)
    edges.intersect(0,0,frame.width,frame.height)
    return Bitmap.createBitmap(frame,edges.left,edges.top,edges.width(),edges.height())
}
