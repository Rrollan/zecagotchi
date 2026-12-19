package com.solagotchi

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import java.lang.ref.SoftReference
import kotlin.math.roundToInt

/** Atlas order is shared by the daily tasks, the game HUD and the falling objects. */
internal enum class Toy { ORANGE, HEART, PAD, WALLET, LENS, MAGNET, STAR, GEM, BOOK }

private var sheet = SoftReference<ImageBitmap>(null)

@Composable
internal fun toySheet(): ImageBitmap {
    val resources = LocalResources.current
    return remember(resources) {
        sheet.get() ?: ImageBitmap.imageResource(resources, R.drawable.quest_toys)
            .also { sheet = SoftReference(it) }
    }
}

internal fun DrawScope.toy(sheet:ImageBitmap, icon:Toy, at:Offset, diameter:Float) {
    val cell=sheet.width/3
    val side=diameter.roundToInt().coerceAtLeast(1)
    drawImage(sheet, srcOffset=IntOffset(icon.ordinal%3*cell,icon.ordinal/3*cell),
        srcSize=IntSize(cell,cell),
        dstOffset=IntOffset((at.x-side*.5f).roundToInt(), (at.y-side*.5f).roundToInt()),
        dstSize=IntSize(side,side),filterQuality=FilterQuality.Medium)
}

@Composable
internal fun QuestArt(icon:Toy, modifier:Modifier) {
    val sheet=toySheet()
    Canvas(modifier) { toy(sheet,icon,center,size.minDimension) }
}
