package com.solagotchi

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*

// === Duolingo Brand System + Zcash / Pip Accents ===
val DuoGreen = Color(0xff81d52c)
val DuoGreenEdge = Color(0xff54a626)
val DuoGreenTint = Color(0xffD7FFB8)
val DuoGreenShine = Color(0xff89E219)

val DuoBlue = Color(0xff1CB0F6)
val DuoBlueEdge = Color(0xff1899D6)
val DuoBlueTint = Color(0xffDDF4FF)

val DuoYellow = Color(0xffFFC800)
val DuoYellowEdge = Color(0xffE5A400)
val DuoYellowTint = Color(0xffFFF5CC)

val DuoOrange = Color(0xffFF9600)
val DuoOrangeEdge = Color(0xffCD7900)

val DuoRed = Color(0xffFF4B4B)
val DuoRedEdge = Color(0xffEA2B2B)
val DuoRedTint = Color(0xffFFDFE0)

val DuoPurple = Color(0xff683ddf)
val DuoPurpleEdge = Color(0xff4b27aa)
val DuoPurpleTint = Color(0xffefe9ff)

val DuoInk = Color(0xff3C3C3C)
val DuoMuted = Color(0xff6b6075)
val DuoBorder = Color(0xffece6e3)
val DuoBorderDark = Color(0xffded5d7)
val DuoSurface = Color(0xfffff7ed)
val DuoNightBg = Color(0xff131F24)
val DuoNightCard = Color(0xff202F36)
val DuoNightBorder = Color(0xff37464F)

// Legacy aliases harmonized with the Duolingo design system (preserves every existing caller)
val Ink = Color(0xff2C2348)
val Paper = Color(0xffffffff)
val Soft = Color(0xff665b70)
val Mint = DuoGreen
val Purple = DuoBlue
val Butter = DuoYellow
val Pink = Color(0xffFF86D0)
val Green = Color(0xff46A302)
val Red = Color(0xffEA2B2B)
val Lilac = DuoPurpleTint
val Cobalt = DuoPurple
val Cream = Color(0xffFFF8EC)
val snow = Color(0xffffffff)

@OptIn(ExperimentalTextApi::class)
private val family = FontFamily(*(listOf(600, 700, 800, 900).map {
    Font(R.font.nunito, FontWeight(it), variationSettings = FontVariation.Settings(FontVariation.weight(it)))
}.toTypedArray()))

@Composable
fun Label(
    s: String, size: Int = 15, bold: Int = 800, color: Color = Ink, modifier: Modifier = Modifier,
    lines: Int = Int.MAX_VALUE, center: Boolean = false
) {
    Text(
        s, modifier, color,
        fontSize = size.sp, fontFamily = family, fontWeight = FontWeight(bold),
        lineHeight = (size * 1.19).sp,
        letterSpacing = when {
            size >= 23 -> (-.032).em
            size >= 16 -> (-.015).em
            else -> 0.em
        },
        maxLines = lines, overflow = TextOverflow.Ellipsis,
        textAlign = if (center) TextAlign.Center else TextAlign.Start
    )
}

// Compose already tracks the window's duration scale. No settings query per button.
@Composable
private fun duoMotion(): Boolean {
    val scale = rememberCoroutineScope().coroutineContext[MotionDurationScale]
    return scale?.let { it.scaleFactor > 0f } ?: android.animation.ValueAnimator.areAnimatorsEnabled()
}

internal fun duoButtonInk(fill: Color): Color = when (fill) {
    DuoGreen -> Color(0xff153D09)
    DuoBlue -> Color(0xff072E4A)
    DuoRed -> Color(0xff2D0509)
    DuoPurple -> Color.White
    DuoPurpleTint -> DuoPurpleEdge
    else -> Ink
}

/**
 * Reserve the bottom lip once. Only the surface translates, so the pressed control keeps
 * the same hit target and a spring crossing zero cannot produce negative layout padding.
 */
@Composable
internal fun Modifier.duoFace(
    shape: Shape, fill: Color, edge: Color, motion: Boolean,
    depth: Dp = 4.dp, enabled: Boolean = true, card: Boolean = false, click: (() -> Unit)?
): Modifier {
    val lip = depth.coerceAtLeast(0.dp)
    val interactions = if (click == null) null else remember { MutableInteractionSource() }
    val down = interactions?.collectIsPressedAsState()?.value == true && enabled
    val sink = if (motion && interactions != null) animateFloatAsState(
        if (down) 1f else 0f,
        when {
            down -> tween(if (card) 55 else 50)
            card -> spring(.62f, 620f)
            else -> spring(.58f, 680f)
        },
        label = "Face travel"
    ) else null
    val base = if (click == null) this else clickable(interactions, null, enabled, role = Role.Button, onClick = click)
    return base.drawWithCache {
        val y = lip.toPx().coerceAtMost(size.height)
        val outline = shape.createOutline(Size(size.width, size.height - y), layoutDirection, this)
        onDrawBehind { translate(top = y) { drawOutline(outline, edge) } }
    }.padding(bottom = lip).graphicsLayer {
        this.shape = shape
        clip = true
        translationY = lip.toPx() * (if (card) .78f else .85f) * (sink?.value ?: 0f).coerceIn(0f, 1f)
    }.background(if (!motion && down) lerp(fill, Ink, .10f) else fill)
}

/**
 * Tactile Duolingo card with crisp 2dp border and solid bottom lip instead of blurry Material shadows.
 */
@Composable
fun DuoCard(
    modifier: Modifier = Modifier,
    fill: Color = snow,
    border: Color = DuoBorder,
    lip: Color = border,
    r: Int = 20,
    lipDp: Int = 3,
    click: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val shape = RoundedCornerShape(r.dp)
    Box(
        modifier.duoFace(shape, fill, lip, motion = click != null && duoMotion(),
            depth = (if (click==null) minOf(1,lipDp) else minOf(lipDp,2)).dp, card = true, click = click)
            .border(1.dp, border, shape),
        content = content
    )
}

@Composable
fun Panel(
    modifier: Modifier = Modifier, fill: Color = snow, r: Int = 20, depth: Int = 3,
    click: (() -> Unit)? = null, content: @Composable BoxScope.() -> Unit
) {
    val border = when (fill) {
        snow, Paper -> DuoBorder
        Lilac -> Color(0xffD5C4FF)
        Mint, DuoGreen -> DuoGreenEdge
        Butter, DuoYellow -> DuoYellowEdge
        else -> Color(0x22000000)
    }
    val lip = when (fill) {
        snow, Paper -> DuoBorder
        Lilac -> Color(0xffCBB4FF)
        else -> border
    }
    DuoCard(modifier, fill, border, lip, r, depth.coerceIn(0, 4), click, content)
}

/**
 * Iconic Duolingo 3D tactile push-down button: crisp 4dp darker bottom lip compresses physically on press.
 */
@Composable
fun DuoButton(
    text: String,
    fill: Color = DuoGreen,
    edge: Color = DuoGreenEdge,
    textColor: Color = duoButtonInk(fill),
    modifier: Modifier = Modifier,
    icon: String = "",
    size: Int = 15,
    border: Color? = null,
    enabled: Boolean = true,
    action: () -> Unit
) {
    val shape = RoundedCornerShape(18.dp)
    val surfaceColor = if (enabled) fill else DuoBorder
    val lipColor = if (enabled) edge else DuoBorderDark
    val fgColor = if (enabled) textColor else DuoMuted

    Box(
        modifier.duoFace(shape, surfaceColor, lipColor, motion = enabled && duoMotion(),
            enabled = enabled, click = action)
            .then(if (border != null) Modifier.border(2.dp, border, shape) else Modifier)
    ) {
        Row(
            Modifier
                .then(if (modifier != Modifier) Modifier.fillMaxWidth() else Modifier)
                .defaultMinSize(minHeight = 48.dp)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (icon.isNotEmpty()) {
                val badgeBg = if (surfaceColor == snow) Color.Transparent else Color.White.copy(.22f)
                Box(Modifier.size(28.dp).background(badgeBg, CircleShape), contentAlignment = Alignment.Center) {
                    Glyph(icon, 20)
                }
                Spacer(Modifier.width(8.dp))
            }
            Label(text, size, 900, fgColor, lines = 2, center = true)
        }
    }
}

@Composable
fun Key(s: String, fill: Color = Butter, modifier: Modifier = Modifier, icon: String = "", size: Int = 15, action: () -> Unit) {
    when (fill) {
        Mint, DuoGreen -> DuoButton(s, DuoGreen, DuoGreenEdge, duoButtonInk(DuoGreen), modifier, icon, size, action = action)
        Cobalt, DuoPurple -> DuoButton(s, DuoPurple, DuoPurpleEdge, duoButtonInk(DuoPurple), modifier, icon, size, action = action)
        Purple, DuoBlue -> DuoButton(s, DuoBlue, DuoBlueEdge, duoButtonInk(DuoBlue), modifier, icon, size, action = action)
        Butter, DuoYellow -> DuoButton(s, DuoYellow, DuoYellowEdge, Ink, modifier, icon, size, action = action)
        Red, DuoRed -> DuoButton(s, DuoRed, DuoRedEdge, duoButtonInk(DuoRed), modifier, icon, size, action = action)
        Lilac -> DuoButton(s, DuoPurpleTint, Color(0xffCBB4FF), duoButtonInk(DuoPurpleTint), modifier, icon, size, border = Color(0xffD7C6FF), action = action)
        snow, Paper -> DuoButton(s, snow, DuoBorderDark, Ink, modifier, icon, size, border = DuoBorder, action = action)
        else -> DuoButton(s, fill, fill.copy(red = fill.red * .82f, green = fill.green * .82f, blue = fill.blue * .82f), Ink, modifier, icon, size, action = action)
    }
}

/**
 * Glossy Duolingo rounded progress bar with inner top specular highlight strip.
 */
@Composable
fun DuoProgressBar(
    progress: Float,
    modifier: Modifier = Modifier,
    fill: Color = DuoGreen,
    shine: Color = DuoGreenShine,
    track: Color = DuoBorder,
    height: Dp = 14.dp
) {
    val clamped = progress.coerceIn(0f, 1f)
    Canvas(modifier.fillMaxWidth().height(height).clip(CircleShape)) {
        val r = CornerRadius(size.height * .5f)
        drawRoundRect(track, cornerRadius = r)
        if (clamped > 0.005f) {
            val w = (size.width * clamped).coerceAtLeast(size.height)
            drawRoundRect(fill, size = Size(w, size.height), cornerRadius = r)
            // Signature Duolingo glossy inner highlight pill
            val padX = size.height * .28f
            val padY = size.height * .20f
            val shineW = (w - padX * 2f).coerceAtLeast(0f)
            if (shineW > 2f) {
                drawRoundRect(
                    shine,
                    topLeft = Offset(padX, padY),
                    size = Size(shineW, size.height * .28f),
                    cornerRadius = CornerRadius(size.height * .2f)
                )
            }
        }
    }
}

/**
 * Tactile Duolingo pill badge (XP counters, streak counters, movement deltas).
 */
@Composable
fun DuoBadge(
    text: String,
    fill: Color = DuoYellowTint,
    textColor: Color = Color(0xffB27400),
    border: Color = DuoYellow,
    icon: String = "",
    modifier: Modifier = Modifier
) {
    Row(
        modifier
            .clip(CircleShape)
            .background(fill)
            .border(2.dp, border, CircleShape)
            .padding(horizontal = 11.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        if (icon.isNotEmpty()) Glyph(icon, 18)
        Label(text, 14, 900, textColor, lines = 1)
    }
}

private val curves by lazy {
    mapOf(
        "star" to "M10 2.8 Q12 -1 14 2.8 L16 6.8 L21 7.6 Q24 8.1 22 11.1 L18.5 14.9 L19.3 20 Q19.6 23 16.6 22 L12 19.6 L7.4 22 Q4.4 23 4.7 20 L5.5 14.9 L2 11.1 Q0 8.1 3 7.6 L8 6.8Z",
        "heart" to "M12 21.9 C-4.6 12 1 2.7 6.8 2.8 Q9.8 2.8 12 5.6 Q14.2 2.8 17.2 2.8 C23 2.7 28.6 12 12 21.9Z",
        "food" to "M12 6 C-1 4 -2 22 11 22 C25 23 26 4 12 6Z",
        "leaves" to "M11 7 Q12 1 20 2 Q17 8 11 7Z",
        "play" to "M8 5 Q12 6 16 5 C21 4 22 9 23 17 Q23 22 19 20 L15 16.5 H9 L5 20 Q1 22 1 17 C2 9 3 4 8 5Z",
        "style" to "M8 2 Q12 7 16 2 L22 6 Q24 7 22 10 L20 12 L17.8 11 V20 Q17.8 22 16 22 H8 Q6.2 22 6.2 20 V11 L4 12 L2 10 Q0 7 2 6Z",
        "home" to "M2 11 Q1 9 3 8 L10 2 Q12 0 14 2 L21 8 Q24 10 20 12 V19 Q20 22 17 22 H7 Q4 22 4 19 V12Z",
        "roof" to "M1.7 10 L10 2 Q12 0 14 2 L22.3 10 Q23.8 12 21 13 L12 6 L3 13 Q.2 12 1.7 10Z",
        "quest" to "M4 5 Q4 3 6 3 H18 Q20 3 20 5 V20 Q20 22 18 22 H6 Q4 22 4 20Z",
        "wallet" to "M2 7 Q2 4 6 4 H18 V8 H20 Q22 8 22 10 V19 Q22 21 19 21 H5 Q2 21 2 18Z",
        "gem" to "M2 8 L6 3 H18 L22 8 Q23 10 21 12 L13 21 Q12 22 11 21 L3 12 Q1 10 2 8Z",
        "moon" to "M10 2 C-4 4 1 26 15 21 Q20 20 22 14 Q9 17 10 2Z"
    ).mapValues { PathParser().parsePathString(it.value).toPath() }
}

// Active stars share the same small vector brushes throughout a round.
private val starGold = Brush.verticalGradient(listOf(Color(0xffFFEC6B), Color(0xffFF9600)), 2f, 21f)
private val gemBlue = Brush.verticalGradient(listOf(Color(0xffA3F0FF), DuoBlue), 2f, 21f)

fun DrawScope.sprite(id: String, x: Float, y: Float, width: Float, muted: Boolean = false) {
    if (width < 1f) return
    val red = Color(0xffff5069)
    val shell = if (muted) Soft else Ink
    withTransform({
        translate(x - width / 2, y - width / 2)
        scale(width / 24, width / 24, Offset.Zero)
    }) {
        fun body(key: String, a: Color, b: Color) {
            val path = curves.getValue(key)
            drawPath(
                path,
                if (muted) Brush.verticalGradient(listOf(Color(0xffdadeeb), Color(0xffb4bcda)), 1f, 23f)
                else when (key) {
                    "star" -> starGold
                    "gem" -> gemBlue
                    else -> Brush.verticalGradient(listOf(a, b), 2f, 21f)
                }
            )
        }
        fun line(x1: Float, y1: Float, x2: Float, y2: Float, k: Color = shell, weight: Float = 1.9f) {
            drawLine(k, Offset(x1, y1), Offset(x2, y2), weight, StrokeCap.Round)
        }
        fun square(x: Float, y: Float, w: Float, h: Float, k: Color, r: Float = 1.6f) {
            drawRoundRect(if (muted) Lilac else k, Offset(x, y), Size(w, h), CornerRadius(r))
        }
        fun slab(x: Float, y: Float, w: Float, h: Float, color: Color, r: Float = 2.4f) {
            square(x, y + 1.4f, w, h, color.copy(red = color.red * .79f, green = color.green * .76f, blue = color.blue * .88f), r)
            square(x, y, w, h, color, r)
        }
        when (id) {
            "heart" -> { body(id, Color(0xffff8099), Color(0xffFF4B4B)); line(4.8f, 9f, 6.6f, 6.9f, snow, 2f) }
            "star" -> { body(id, Color(0xffFFEC6B), Color(0xffFF9600)); line(9.3f, 9f, 11.5f, 5.1f, Color.White, .98f) }
            "food" -> {
                body(id, DuoYellow, Color(0xffFF7A00)); body("leaves", DuoGreenShine, DuoGreen)
                line(6.2f, 11.8f, 8f, 10.2f, snow); line(9.5f, 14f, 9.5f, 15f); line(15f, 14f, 15f, 15f)
            }
            "play" -> {
                body(id, Color(0xffC8B6FF), DuoPurple)
                line(5.1f, 11f, 9.4f, 11f); line(7.3f, 8.8f, 7.3f, 13.2f)
                drawCircle(snow, 1.45f, Offset(16f, 12.3f)); drawCircle(red, 1.5f, Offset(18.2f, 9.7f))
            }
            "style" -> {
                rotate(8f, Offset(12f, 12f)) {
                    translate(0f, 1.5f) { drawPath(curves.getValue(id), Color(0xffC92D60)) }
                    body(id, Color(0xffFF8970), Color(0xffFF4B4B))
                    drawCircle(DuoYellow, 4f, Offset(12f, 12f))
                    drawCircle(Color(0xffFFED7B), 3.5f, Offset(12f, 11.6f))
                    line(10.8f, 11.7f, 12.8f, 10.6f, Color.White, 1.4f)
                    line(8.9f, 19f, 15.1f, 19f, Color(0xffDA325D), 1.4f)
                }
            }
            "home" -> {
                slab(3.5f, 9f, 17f, 12.3f, DuoYellow, 3.3f)
                slab(8.6f, 13f, 6.8f, 8.2f, Color(0xffBD5A34), 3.4f)
                drawCircle(Color(0xffFFED98), .79f, Offset(13.6f, 17.6f))
                translate(0f, 1.4f) { drawPath(curves.getValue("roof"), DuoRedEdge) }
                body("roof", Color(0xffFF7B61), DuoRed)
                line(4f, 9.6f, 9.4f, 5f, Color(0xffFFB48C), 1.45f)
            }
            "wallet" -> { slab(2f, 3f, 17f, 14f, DuoPurpleEdge); slab(2f, 7f, 20f, 13f, DuoPurple); slab(14f, 10f, 9f, 6f, DuoYellow); drawCircle(shell, 1f, Offset(17f, 13f)) }
            "chart" -> {
                slab(1f, 12.6f, 6f, 8.2f, DuoGreen)
                slab(9f, 7.3f, 6f, 13.5f, DuoBlue)
                slab(17f, 2f, 6f, 18.8f, DuoPurple)
                line(19.2f, 5.3f, 19.2f, 9f, Color(0xffB9A7FF), 1.6f)
            }
            "quest" -> {
                rotate(-7f, Offset(12f, 12f)) {
                    slab(3f, 3f, 18f, 18f, DuoOrange, 4f)
                    square(5.2f, 5.1f, 13.6f, 14f, Color(0xffFFF9E2), 2.3f)
                    slab(7.8f, 1.1f, 8.4f, 4.2f, DuoPurple)
                    line(8.3f, 12.6f, 11.2f, 15.4f, DuoGreen, 2.3f)
                    line(11.2f, 15.4f, 16f, 9.7f, DuoGreen, 2.3f)
                }
            }
            "scan" -> {
                for (i in 0..3) rotate(i * 90f, Offset(12f, 12f)) { line(2f, 7f, 2f, 2f); line(2f, 2f, 7f, 2f) }
                square(6f, 6f, 12f, 12f, DuoGreen, 3f); line(3f, 12f, 21f, 12f)
            }
            "gem" -> { body(id, Color(0xffA3F0FF), DuoBlue); line(2f, 9f, 22f, 9f); line(8f, 9f, 12f, 20f, snow, 1.4f) }
            "moon" -> body(id, DuoYellow, DuoOrange)
        }
    }
}

@Composable
fun Glyph(id: String, size: Int = 24, muted: Boolean = false) {
    Canvas(Modifier.size(size.dp)) { sprite(id, center.x, center.y, this.size.width, muted) }
}
