package com.solagotchi

import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri

private val DeepWater = Color(0xff0b3286)
private val Shallows = Color(0xffaff1ff)

/** Keep the selectable value intact while avoiding a short orphaned suffix. */
internal object DisplayMint : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        if (text.length !in 32..44) return TransformedText(text, OffsetMapping.Identity)
        val split = (text.length + 1) / 2
        val shown = buildAnnotatedString {
            append(text, 0, split)
            append('\n')
            append(text, split, text.length)
        }
        return TransformedText(shown, object : OffsetMapping {
            override fun originalToTransformed(offset: Int) = if (offset <= split) offset else offset + 1
            override fun transformedToOriginal(offset: Int) = if (offset <= split) offset else offset - 1
        })
    }
}

internal class ScoutActions(
    val camera: () -> Unit, val gallery: () -> Unit, val nfc: () -> Unit,
    val edit: (String) -> Unit, val inspect: (String) -> Unit,
    val watch: (Coin) -> Unit, val pass: (Coin) -> Unit, val open: (String) -> Unit
)

@Composable
internal fun ScoutPage(
    pet: Pet, ru: Boolean, input: String, step: ScoutStep, motion: Boolean, actions: ScoutActions
) {
    val focus = LocalFocusManager.current
    val listening = step is ScoutStep.Listening
    val busy = step == ScoutStep.Searching || step == ScoutStep.Photo
    val error = (step as? ScoutStep.Problem)?.reason
    fun inspect(value: String) {
        if (value.isBlank()) return
        focus.clearFocus()
        actions.inspect(value)
    }

    val result = step is ScoutStep.Result
    var keepTools by remember { mutableStateOf(false) }
    SideEffect { if (!busy) keepTools = result }
    val compact = result || (busy && keepTools)
    val openCamera = { focus.clearFocus(); actions.camera() }
    val top = remember { BringIntoViewRequester() }
    LaunchedEffect(compact) {
        if (compact) {
            withFrameNanos { }
            top.bringIntoView()
        }
    }
    Column(Modifier.fillMaxWidth()) {
        Spacer(Modifier.fillMaxWidth().bringIntoViewRequester(top).height(1.dp))
        AnimatedVisibility(
            visible = !compact,
            enter = expandVertically(tween(if (motion) 240 else 0), expandFrom = Alignment.Top) +
                fadeIn(tween(if (motion) 180 else 0)),
            exit = shrinkVertically(tween(if (motion) 230 else 0), shrinkTowards = Alignment.Top) +
                fadeOut(tween(if (motion) 110 else 0))
        ) {
            Column(Modifier.fillMaxWidth().padding(bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                    itemVerticalAlignment = Alignment.CenterVertically) {
                    val compactType = LocalDensity.current.fontScale > 1.17f
                    Label(if (ru) "Сканер токенов" else "Token scout", if (compactType) 21 else 26, 900)
                    DuoBadge("Solana", DuoPurpleTint, DuoPurple, Color(0xffCBB4FF))
                }
                ScoutCamera(pet, ru, motion, openCamera)
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(if (compact) 7.dp else 10.dp)) {
            if (compact) {
                ScoutButton(if (ru) "Камера" else "Scan QR", motion, Modifier.weight(1.2f),
                    DeepWater, snow, size = 13, icon = ScoutIcon.PASS,
                    clickLabel = if (ru) "Открыть камеру" else "Open camera", action = openCamera)
            }
            val photos = if (!ru) "Photos" else if (compact) "Фото" else "Галерея"
            ScoutButton(photos, motion, Modifier.weight(1f), snow, Ink, size = if (compact) 13 else 14,
                icon = ScoutIcon.PHOTO, clickLabel = if (ru) "Выбрать QR из галереи" else "Choose a QR from photos") {
                focus.clearFocus()
                actions.gallery()
            }
            val nfcTitle = when {
                listening -> if (ru) "Стоп" else "Stop"
                compact -> "NFC"
                else -> if (ru) "Метка NFC" else "NFC tag"
            }
            ScoutButton(nfcTitle, motion, Modifier.weight(if (compact) .82f else 1f),
                if (listening) Butter else snow, Ink, size = if (compact) 13 else 14,
                icon = ScoutIcon.NFC, clickLabel = when {
                    listening -> if (ru) "Остановить NFC" else "Stop NFC"
                    ru -> "Прочитать метку NFC"
                    else -> "Read an NFC tag"
                }) {
                focus.clearFocus()
                actions.nfc()
            }
        }
    }
    if (listening) {
        Label(if (ru) "Поднеси метку NDEF с адресом токена к телефону." else
            "Hold an NDEF tag with the token address near the phone.", 14, 800, DeepWater,
            Modifier.semantics { liveRegion = LiveRegionMode.Polite })
    }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(input, actions.edit, Modifier.fillMaxWidth(),
            label = { Label(if (ru) "Адрес токена Solana" else "Solana token address", 14, 800, Soft) },
            textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 13.sp, lineHeight = 18.sp),
            visualTransformation = if (result || step === ScoutStep.Searching ||
                error == ScoutProblem.MARKET || error == ScoutProblem.EMPTY) DisplayMint else VisualTransformation.None,
            maxLines = 3, shape = RoundedCornerShape(18.dp), isError = error == ScoutProblem.ADDRESS,
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Uri,
                imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { inspect(input) }),
            trailingIcon = if (input.isEmpty()) null else ({
                val press = remember { MutableInteractionSource() }
                Box(Modifier.size(48.dp).terracePress(press, motion).clip(CircleShape)
                    .semantics { contentDescription = if (ru) "Очистить адрес" else "Clear address" }
                    .clickable(press, null, role = Role.Button) { actions.edit("") },
                    contentAlignment = Alignment.Center) {
                    ScoutMark(ScoutIcon.CLEAR, Soft)
                }
            }))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val submit = when {
                busy -> if (ru) "Отмена" else "Cancel"
                error == ScoutProblem.MARKET -> if (ru) "Повторить" else "Retry"
                else -> if (ru) "Проверить" else "Inspect"
            }
            val active = busy || input.isNotBlank()
            ScoutButton(submit, motion, Modifier.weight(1.9f),
                if (active) Cobalt else Color(0xffe8eaf6), if (active) snow else Soft, enabled = active) {
                if (busy) actions.edit(input) else inspect(input)
            }
            for (mint in listOf(SKR, JUP)) {
                val symbol = coinBook.getValue(mint).second
                ScoutButton(symbol, motion, Modifier.weight(.85f), Lilac, DeepWater,
                    clickLabel = if (ru) "Проверить $symbol" else "Inspect $symbol") { inspect(mint) }
            }
        }
        if (busy || error != null) {
            val text = when {
                error != null -> error.text(ru)
                step == ScoutStep.Photo -> if (ru) "Читаю QR…" else "Reading QR…"
                else -> if (ru) "Запрашиваю цену и резервы…" else "Checking price and reserves…"
            }
            val shape = RoundedCornerShape(16.dp)
            val alert = error != null
            Row(Modifier.fillMaxWidth().background(if (alert) DuoRedTint else DuoBlueTint, shape)
                .border(2.dp, if (alert) Color(0xffffb9bf) else Color(0xff9cdbff), shape)
                .padding(horizontal = 12.dp, vertical = 9.dp)
                .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically) {
                if (busy && motion) CircularProgressIndicator(Modifier.size(20.dp), DeepWater, 2.5.dp)
                Label(text, 14, 800, if (alert) Color(0xff9f1726) else DeepWater, Modifier.weight(1f))
            }
        }
    }
    if (step is ScoutStep.Result) {
        key(step.coin.mint) { ScoutResult(step.coin, ru, motion, actions) }
    }
    Label(if (ru) "Для проверки передаётся только адрес токена. Платёжные ссылки не открываются."
        else "Only the public token address is sent for lookup. No payment links are opened.", 13, 700, Soft)
}

@Composable
private fun ScoutCamera(pet: Pet, ru: Boolean, motion: Boolean, open: () -> Unit) {
    val press = remember { MutableInteractionSource() }
    Row(Modifier.fillMaxWidth().terracePress(press, motion, .975f)
        .clip(RoundedCornerShape(24.dp)).background(Color(0xff071d61))
        .padding(bottom = 4.dp).clip(RoundedCornerShape(24.dp)).background(DeepWater)
        .border(2.dp, Color(0xff1449ae), RoundedCornerShape(24.dp))
        .clickable(press, null, role = Role.Button,
            onClickLabel = if (ru) "Открыть камеру" else "Open camera", onClick = open)
        .padding(horizontal = 15.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        val sweep = remember { Animatable(if (motion) 0f else 1f) }
        LaunchedEffect(motion) {
            if (motion) sweep.animateTo(1f, tween(880, delayMillis = 150)) else sweep.snapTo(1f)
        }
        Box(Modifier.size(82.dp).clip(RoundedCornerShape(17.dp)).background(Shallows),
            contentAlignment = Alignment.Center) {
            Still(pet, 81, Mood.CURIOUS)
            Canvas(Modifier.matchParentSize()) {
                val inset = 8.dp.toPx()
                val end = 20.dp.toPx()
                repeat(4) { i ->
                    rotate(i * 90f) {
                        drawLine(DeepWater, Offset(inset, inset), Offset(inset, end), 2.6.dp.toPx(), StrokeCap.Round)
                        drawLine(DeepWater, Offset(inset, inset), Offset(end, inset), 2.6.dp.toPx(), StrokeCap.Round)
                    }
                }
                val t = sweep.value
                if (t > 0f && t < 1f) {
                    val y = size.height * t
                    val alpha = minOf(t, 1f - t, .14f) / .14f
                    drawLine(snow.copy(alpha), Offset(0f, y), Offset(size.width, y), 2.dp.toPx())
                }
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                Label(if (ru) "Скан QR" else "Scan QR", 20, 900, snow)
                Symbol(TerraceIcon.NEXT, 18, Mint, angle = -90f)
            }
            Label(if (ru) "Узнать цену и резервы в пулах" else "Check the price and pool reserves", 13, 800, Shallows)
        }
    }
}

@Composable
private fun ScoutResult(coin: Coin, ru: Boolean, motion: Boolean, actions: ScoutActions) {
    val arrival = remember { Animatable(if (motion) 0f else 1f) }
    LaunchedEffect(motion) {
        if (motion) arrival.animateTo(1f, tween(210, easing = LinearOutSlowInEasing)) else arrival.snapTo(1f)
    }
    Column(Modifier.fillMaxWidth().graphicsLayer {
        alpha = .65f + .35f * arrival.value
        translationY = 9.dp.toPx() * (1f - arrival.value)
    }.clip(RoundedCornerShape(23.dp)).background(DuoBorderDark)
        .padding(bottom = 3.dp).clip(RoundedCornerShape(23.dp)).background(snow)
        .border(2.dp, DuoBorder, RoundedCornerShape(23.dp))
        .padding(horizontal = 15.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }) {
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                itemVerticalAlignment = Alignment.CenterVertically) {
                Label(coin.symbol, 18, 900, DeepWater, Modifier.padding(end = 8.dp))
                Label(coin.mint.short(), 13, 800, Soft)
            }
            Label(unitQuote(coin.price), 26, 900)
            val move = coin.change?.takeIf { it.isFinite() }
            if (move != null) {
                val period = if (coin.marketScan) "Market · 24h" else if (ru) "Пул · 24 ч" else "Pool · 24h"
                val fill = if (move > 0) DuoGreenTint else if (move < 0) DuoRedTint else DuoSurface
                val ink = if (move > 0) Color(0xff276D05) else if (move < 0) Color(0xff9f1726) else Ink
                Label("$period  ${pct(move)}", 14, 900, ink,
                    Modifier.background(fill, CircleShape).padding(horizontal = 10.dp, vertical = 4.dp))
            }
        }
        val reserve = coin.reserve?.takeIf { it.isFinite() && it >= 0 }
        if (reserve != null) {
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                itemVerticalAlignment = Alignment.CenterVertically) {
                Label(if (ru) "Общие резервы" else "Total reserves", 14, 800, Soft, Modifier.padding(end = 8.dp))
                Label(money(reserve), 15, 900)
            }
        }
        val note = when {
            reserve == null -> if (ru) "Нет данных о ликвидности." else "Liquidity is unknown."
            coin.thin -> if (ru) "Малые резервы. Даже небольшая сделка может сильно изменить цену."
                else "Low reserves. Small trades can move the price sharply."
            ru -> "Резервы не подтверждают подлинность токена."
            else -> "High reserves don’t verify the token’s identity."
        }
        Label(note, 13, 800, if (reserve != null && coin.thin) Color(0xff9f1726) else Soft)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ScoutButton(if (ru) "Следить" else "Watch", motion, Modifier.weight(1.44f), DuoGreen, Color(0xff193e03),
                icon = ScoutIcon.WATCH) { actions.watch(coin) }
            ScoutButton("QR", motion, Modifier.weight(1f), Butter, Ink, icon = ScoutIcon.PASS,
                clickLabel = if (ru) "Открыть пропуск" else "Open Pip pass") { actions.pass(coin) }
        }
    }
}

private enum class ScoutIcon { PHOTO, NFC, CLEAR, WATCH, PASS }

/** The 48 dp hit area never moves, including while the face springs back. */
@Composable
private fun ScoutButton(
    text: String, motion: Boolean, modifier: Modifier, fill: Color, ink: Color, size: Int = 14,
    enabled: Boolean = true, icon: ScoutIcon? = null, clickLabel: String? = null, action: () -> Unit
) {
    val press = remember { MutableInteractionSource() }
    val down by press.collectIsPressedAsState()
    val held = enabled && down
    val pressure = animateFloatAsState(
        if (held) 1f else 0f,
        if (!motion) snap() else if (held) tween(55) else spring(.69f, 585f),
        label = "Scout press"
    )
    val edge = when (fill) {
        Color.Transparent -> Color.Transparent
        DuoYellow -> DuoYellowEdge
        DuoGreen -> DuoGreenEdge
        DuoPurple -> DuoPurpleEdge
        DuoPurpleTint -> Color(0xffCBB4FF)
        DeepWater -> Color(0xff071d61)
        else -> DuoBorderDark
    }
    val rim = when (fill) {
        snow -> DuoBorder
        DuoPurpleTint -> Color(0xffD7C6FF)
        else -> Color.Transparent
    }
    val shape = RoundedCornerShape(17.dp)
    val lip = if (fill == Color.Transparent) 0.dp else 3.dp
    Box(modifier.heightIn(min = 48.dp).clip(shape).background(edge)
        .clickable(press, null, enabled, clickLabel, Role.Button, action)) {
        Row(Modifier.fillMaxWidth().padding(bottom = lip).graphicsLayer {
            val t = pressure.value.coerceIn(0f, 1f)
            if (motion) translationY = lip.toPx() * t * .92f
            if (!motion || lip == 0.dp) alpha = 1f - .28f * t
        }.heightIn(min = 48.dp - lip).clip(shape).background(fill)
            .then(if (rim == Color.Transparent) Modifier else Modifier.border(2.dp, rim, shape))
            .padding(horizontal = 6.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) ScoutMark(icon, ink)
            Label(text, size, 900, ink, center = true)
        }
    }
}

@Composable
private fun ScoutMark(icon: ScoutIcon, color: Color) {
    when (icon) {
        ScoutIcon.WATCH -> Glyph("heart", 20)
        ScoutIcon.PASS -> Symbol(TerraceIcon.SCAN, 20, color)
        else -> Canvas(Modifier.size(21.dp)) {
            val stroke = Stroke(2.1f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            scale(size.width / 24f, pivot = Offset.Zero) {
                when (icon) {
                    ScoutIcon.CLEAR -> {
                        drawLine(color, Offset(5f, 5f), Offset(19f, 19f), 2.4f, StrokeCap.Round)
                        drawLine(color, Offset(5f, 19f), Offset(19f, 5f), 2.4f, StrokeCap.Round)
                    }
                    ScoutIcon.PHOTO -> {
                        drawRoundRect(color, Offset(2f, 3f), Size(20f, 18f), CornerRadius(4f), style = stroke)
                        drawCircle(color, 2f, Offset(8f, 9f))
                        drawLine(color, Offset(4f, 19f), Offset(14f, 10f), 2f, StrokeCap.Round)
                        drawLine(color, Offset(14f, 10f), Offset(21f, 17f), 2f, StrokeCap.Round)
                    }
                    ScoutIcon.NFC -> {
                        drawCircle(color, 1.9f, Offset(3f, 12f))
                        repeat(3) { i ->
                            val r = 6f + i * 5f
                            drawArc(color, -38f, 76f, false, Offset(4f - r, 12f - r), Size(2f * r, 2f * r), style = stroke)
                        }
                    }
                }
            }
        }
    }
}
