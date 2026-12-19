package com.solagotchi

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import androidx.core.graphics.withTranslation
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.*
import kotlin.math.*

private val colors = listOf(Color(0xffaff323), Color(0xffffac3d), Color(0xffbf97ff),
    Color(0xff43ceff), Color(0xff6255b0), Color(0xffff97bd))
private val coatsEn = listOf("Mint", "Mango", "Lilac", "Tide", "Midnight", "Sakura")
private val coatsRu = listOf("Мята", "Манго", "Сирень", "Волна", "Ночь", "Сакура")
private val hatsEn = listOf("Bare", "Crown", "Cap", "Mage", "DJ")
private val hatsRu = listOf("Без шапки", "Корона", "Кепка", "Маг", "Диджей")
private val Backstage = Color(0xff273aa4)

@Composable
fun Wardrobe(g: Garden, state: WalletUiState) {
    val store = remember(g) {

        WearStore(g.prefs, { state }, { null })
    }
    WardrobeEditor(g.p, store.access(state, g.report.wallet), g.ru, systemMotionEnabled(),
        g.scope, g::buzz, { g.tilt }, { g.page = 0 }) { look ->
        store.wear(look).also { result ->
            if (result is WearResult.Worn || result is WearResult.Locked) g.p = g.host.pet()
            if (result is WearResult.Worn && result.changed) refreshWidget(g.host)
        }
    }
}

@Composable
internal fun WardrobeEditor(
    pet: Pet, access: WearAccess, ru: Boolean, motion: Boolean, scope: CoroutineScope,
    buzz: () -> Unit, tilt: () -> Float, dismiss: () -> Unit, persist: suspend (Look) -> WearResult
) {
    fun l(en: String, rus: String) = if (ru) rus else en
    val coats = if (ru) coatsRu else coatsEn
    val hats = if (ru) hatsRu else hatsEn
    val current = Look.from(pet)
    var selected by rememberSaveable { mutableIntStateOf(current.id) }
    val look = remember(selected) { Look.restore(selected) }
    val preview = remember(pet, look) { look.preview(pet) }
    var saving by remember { mutableStateOf(false) }
    var result by remember(selected) { mutableStateOf<WearResult?>(null) }
    var checkedAccess by remember { mutableStateOf<WearAccess?>(null) }
    val grant = (result as? WearResult.Locked)?.access?.takeIf { checkedAccess == access } ?: access
    val success = result is WearResult.Worn
    val worn = current == look
    val locked = !grant.allows(look)
    val available = LocalWindowInfo.current.containerSize.height
    val height = with(LocalDensity.current) { available.toDp() }
    val compact = height < 804.dp
    val large = LocalDensity.current.fontScale > 1.32f

    fun choose(next: Look) {
        if (saving || next == look) return
        selected = next.id
        buzz()
    }
    fun confirm(fromButton: Boolean) {
        if (saving || worn || locked || success || selected != look.id) return
        saving = true
        checkedAccess = access
        result = null
        if (fromButton) buzz()
        scope.launch {
            try {
                result = persist(look)
            } finally {
                saving = false
            }
        }
    }

    val description = "${coats[look.skin]} · ${hats[look.hat]}"
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val split = maxWidth >= 498.dp && compact
        val gap = when {
            split -> 7.dp
            compact || large -> 9.dp
            else -> 12.dp
        }
        val roomHeight = when {
            split -> with(LocalDensity.current) { (available.toDp() - 185.dp).coerceIn(138.dp, 222.dp) }
            compact || large -> (height - 505.dp).coerceIn(187.dp, 291.dp)
            else -> (height*.418f).coerceIn(300.dp,400.dp)
        }
        val stage: @Composable () -> Unit = {
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                itemVerticalAlignment = Alignment.CenterVertically) {
                Label(l("Wardrobe", "Гардероб"), if (split) 20 else if (large) 25 else 28, 900)
                XpCount(pet.xp)
            }
            FittingRoom(preview, description, ru, motion, tilt, buzz,
                Modifier.fillMaxWidth().height(roomHeight))
        }
        val buttons: @Composable () -> Unit = {
            val stack = LocalDensity.current.fontScale > 1.4f || maxWidth < 320.dp
            when {
                saving -> Spacer(Modifier.height(49.dp))
                success -> Key(l("Done", "Готово"), Cobalt, Modifier.fillMaxWidth(), action = dismiss)
                worn -> {
                    val alternatives = remember(grant, current) {
                        coats.indices.flatMap { color -> hats.indices.map { hat -> Look(color, hat) } }
                            .filter { it != current && grant.allows(it) }
                    }
                    if(alternatives.isNotEmpty()) Key(l("Surprise me","Случайный образ"),Cobalt,
                        Modifier.fillMaxWidth(),"star",16) { choose(alternatives.random()) }
                    else Key(l("Done","Готово"),Cobalt,Modifier.fillMaxWidth(),action=dismiss)
                }
                locked -> WearActions(ru, stack, l("Reset", if (split) "Сброс" else "Сбросить"),
                    { choose(current) }, dismiss)
                !motion -> WearActions(ru, stack, l("Wear", "Надеть"), { confirm(true) }, dismiss)
                else -> Key(l("Cancel", "Отмена"), snow, Modifier.fillMaxWidth(), action = dismiss)
            }
        }
        val choices: @Composable () -> Unit = {
            OutfitPickers(look, grant, !saving, ru, ::choose)
            Column(Modifier.fillMaxWidth().testTag("wardrobe-actions"),
                verticalArrangement = Arrangement.spacedBy(9.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                val slotHeight = if (large) 68.dp else 62.dp
                when {
                    success || saving || (!locked && !worn) -> {
                        if (result == WearResult.Failed) Label(
                            l("Couldn’t save. Try again.", "Не удалось сохранить. Попробуй снова."),
                            14, 900, Red, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, center = true)
                        if (motion) {
                            key(result == WearResult.Failed) {
                                WearSwipe(look, ru, saving, success, true, buzz) { confirm(false) }
                            }
                        } else if (success || saving) {
                            val status = if (saving) l("Saving…", "Сохраняем…") else l("Look saved", "Надето")
                            Label(status, 15, 900, Ink, Modifier.testTag("wear-status").semantics {
                                stateDescription = status
                                liveRegion = LiveRegionMode.Polite
                                disabled()
                            }, center = true)
                        }
                    }
                    worn -> Unit
                    else -> {
                        val info = buildList {
                            if (!grant.canUseSkin(look.skin)) add(coats[look.skin] + " · ${grant.skinXp(look.skin)} XP" +
                                if (look.skin == 4) l(" or solve a case", " или SKR на балансе") else "")
                            if (!grant.canUseHat(look.hat)) add(hats[look.hat] +
                                if (look.hat == 4) l(" · finish an adventure", " · подписанная связь")
                                else " · ${grant.hatXp(look.hat)} XP")
                        }
                        DuoCard(Modifier.fillMaxWidth().heightIn(min = slotHeight), DuoPurpleTint, Color(0xffCBB4FF), Color(0xffCBB4FF), r = 18, lipDp = 2) {
                            Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)
                                .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
                                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                                Label(l("Preview only", "Только примерка"), 15, 900, DuoPurple)
                                for (line in info) Label(line, if (large) 12 else 13, 800, Ink, center = true)
                            }
                        }
                    }
                }
            }
        }
        if (split) {
            val controlsWidth = maxOf(303.dp, maxWidth * .53f)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(gap)) {
                    stage()
                    buttons()
                }
                Column(Modifier.width(controlsWidth),
                    verticalArrangement = Arrangement.spacedBy(gap)) { choices() }
            }
        } else Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(gap)) {
            stage()
            choices()
            buttons()
        }
    }
}

@Composable
private fun OutfitPickers(look: Look, grant: WearAccess, enabled: Boolean, ru: Boolean, choose: (Look) -> Unit) {
    val coats = if (ru) coatsRu else coatsEn
    val hats = if (ru) hatsRu else hatsEn
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        LookLabel(if (ru) "Цвет" else "Color", coats[look.skin])
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val swatchWidth = maxOf(48.dp, (maxWidth - 15.dp) / coats.size)
            Row(Modifier.fillMaxWidth().selectableGroup().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                for (i in coats.indices) {
                    val allowed = grant.canUseSkin(i)
                    val condition = if (allowed) "" else "${grant.skinXp(i)} XP" +
                        if (i == 4) (if (ru) " или SKR" else " or solve a case") else if(i==5) " or finish 3 adventures" else ""
                    LookChoice(coats[i], look.skin == i, enabled, allowed, condition, ru, colors[i],
                        Modifier.width(swatchWidth).testTag("coat-$i"),
                        { choose(look.copy(skin = i)) }) {
                        Swatch(i)
                    }
                }
            }
        }
    }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        LookLabel(if (ru) "Аксессуар" else "Headwear", hats[look.hat])
        Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            for (i in hats.indices) {
                val allowed = grant.canUseHat(i)
                val condition = if (allowed) "" else if (i == 4) (if (ru) "Подписанная связь" else "Finish an adventure")
                    else "${grant.hatXp(i)} XP"
                LookChoice(hats[i], look.hat == i, enabled, allowed, condition, ru, Butter,
                    Modifier.weight(1f).testTag("hat-$i"), { choose(look.copy(hat = i)) }) {
                    HatIcon(i)
                }
            }
        }
    }
}

@Composable
private fun WearActions(ru: Boolean, large: Boolean, action: String, invoke: () -> Unit, dismiss: () -> Unit) {
    val cancel = if (ru) "Отмена" else "Cancel"
    if (large) {
        Key(action, Mint, Modifier.fillMaxWidth(), action = invoke)
        Key(cancel, snow, Modifier.fillMaxWidth(), action = dismiss)
    } else Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Key(cancel, snow, Modifier.weight(1f), action = dismiss)
        Key(action, Mint, Modifier.weight(1f), action = invoke)
    }
}

@Composable
private fun LookLabel(label: String, choice: String) {
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
        itemVerticalAlignment = Alignment.CenterVertically) {
        Label(label, 17, 900)
        Label(choice, 15, 800, Cobalt)
    }
}

@Composable
private fun LookChoice(
    name: String, selected: Boolean, enabled: Boolean, unlocked: Boolean, condition: String, ru: Boolean,
    tint: Color, modifier: Modifier, onSelect: () -> Unit, icon: @Composable () -> Unit
) {
    val source = remember { MutableInteractionSource() }
    val dye = tint != Butter
    val shape = if (dye) CircleShape else RoundedCornerShape(21.dp)
    val fill by animateColorAsState(when {
        dye -> Color.Transparent
        selected -> DuoPurpleTint
        else -> Color(0xfff1edf5)
    }, tween(145), label = "Swatch")
    val size by animateFloatAsState(if (selected) 1.07f else .94f,
        spring(dampingRatio = .62f, stiffness = 490f), label = "Try on")
    val status = if (unlocked) { if (ru) "Доступно" else "Available" }
        else (if (ru) "Можно примерить, для сохранения нужно " else "Preview, unlock with ") + condition
    val frame = if (dye) Modifier.size(50.dp) else Modifier.fillMaxSize()
    Box(modifier.height(if(dye)54.dp else 65.dp).pressMotion(source)
        .semantics { contentDescription = name; stateDescription = status }
        .selectable(selected, source, null, enabled, Role.RadioButton, onClick = onSelect),
        contentAlignment = Alignment.Center) {
        Spacer(frame.clip(shape).background(fill).then(if(selected) Modifier.border(2.4.dp,Cobalt,shape) else Modifier))
        Box(Modifier.size(if(dye)39.dp else 49.dp).graphicsLayer { scaleX = size; scaleY = size }, contentAlignment = Alignment.Center) {
            icon()
        }
        if (!unlocked) Canvas(Modifier.align(Alignment.BottomEnd).padding(2.dp).size(19.dp)) {
            val u = this.size.width
            drawCircle(Ink)
            drawArc(Paper, 178f, 184f, false, Offset(u * .36f, u * .23f),
                Size(u * .28f, u * .35f), style = Stroke(1.45.dp.toPx(), cap = StrokeCap.Round))
            drawRoundRect(Paper, Offset(u * .265f, u * .43f), Size(u * .47f, u * .34f), CornerRadius(.072f * u))
        }
    }
}

@Composable
private fun Swatch(index: Int) {
    Spacer(Modifier.size(33.dp).drawWithCache {
        val color = colors[index]
        val enamel = Brush.radialGradient(listOf(lerp(color, snow, .38f), color, lerp(color, Ink, .16f)),
            center = Offset(size.width * .35f, size.height * .22f), radius = size.width * .82f)
        onDrawBehind {
            val r = size.width * .47f
            drawCircle(enamel, r)
            drawCircle(Ink.copy(.12f), r, style = Stroke(1.dp.toPx()))
            drawArc(snow.copy(.83f), 202f, 41f, false, center - Offset(r * .67f, r * .67f),
                Size(r * 1.34f, r * 1.34f), style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
        }
    })
}

@Composable
private fun HatIcon(index: Int) {
    Spacer(Modifier.fillMaxSize().drawWithCache {
        val stroke = Stroke(1.8f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val crown = Path().apply {
            moveTo(5f, 12f)
            lineTo(13f, 19f)
            lineTo(20f, 7f)
            lineTo(27f, 19f)
            lineTo(35f, 12f)
            lineTo(31f, 30f)
            lineTo(9f, 30f)
            close()
        }
        val cap = Path().apply {
            moveTo(5f, 24f)
            cubicTo(3f, 5f, 30f, 1f, 31f, 22f)
            lineTo(36f, 25f)
            quadraticTo(38f, 29f, 30f, 29f)
            lineTo(21f, 27f)
            lineTo(6f, 28f)
            close()
        }
        val peak = Path().apply {
            moveTo(9f, 26f)
            quadraticTo(17f, 13f, 13f, 5f)
            cubicTo(22f, 7f, 25f, 11f, 31f, 28f)
            close()
        }
        val ratio = size.minDimension / 40f
        onDrawBehind {
            fun disk(color: Color, x: Float, y: Float, r: Float) {
                drawCircle(color, r, Offset(x, y))

            }
            fun enamel(shape: Path, color: Color) {
                drawPath(shape, color)

            }
            scale(ratio, ratio, Offset.Zero) {
                when (index) {
                    0 -> {
                        drawCircle(Soft, 12.5f, Offset(20f, 20f), style = Stroke(2.4f))
                        drawLine(Soft, Offset(11f, 29f), Offset(29f, 11f), 2.4f, StrokeCap.Round)
                    }
                    1 -> {
                        enamel(crown, Butter)
                        drawLine(Ink, Offset(9f, 26f), Offset(31f, 26f), 1.7f)
                        disk(Pink, 20f, 19f, 3.15f)
                        disk(Butter, 5f, 12f, 2.3f)
                        disk(Butter, 35f, 12f, 2.3f)
                        disk(Butter, 20f, 7f, 2.3f)
                    }
                    2 -> {
                        disk(Purple, 17f, 8.5f, 2.6f)
                        enamel(cap, Color(0xffff7976))
                        drawLine(Ink, Offset(13f, 25f), Offset(31f, 22f), 1.8f, StrokeCap.Round)
                        sprite("star", 21f, 17f, 10.6f)
                    }
                    3 -> {
                        enamel(peak, Purple)
                        drawLine(Butter, Offset(14f, 21f), Offset(27.3f, 22f), 3.2f)
                        drawOval(Purple, Offset(4f, 23f), Size(32f, 9f))
                        drawOval(Ink, Offset(4f, 23f), Size(32f, 9f), style = stroke)
                        sprite("star", 13f, 7f, 10.5f)
                    }
                    else -> {
                        drawArc(Ink, 180f, 180f, false, Offset(5f, 6f),
                            Size(30f, 32f), style = Stroke(3f))
                        for (side in intArrayOf(-1, 1)) {
                            disk(Butter, 20f + side * 15f, 23f, 4f)
                            val x = 20f + side * 7f
                            disk(Backstage, x, 23f, 7.3f)
                            drawLine(Mint, Offset(x - 4f, 23f), Offset(x - 1f, 20f), 1.9f, StrokeCap.Round)
                        }
                    }
                }
            }
        }
    })
}

internal fun wrapTurn(value: Float): Float =
    if (!value.isFinite()) 0f else ((value % 360f + 540f) % 360f) - 180f

@Stable
internal class FittingTurn(initial: Float = 0f) {
    var degrees by mutableFloatStateOf(wrapTurn(initial))
        private set
    var dragging by mutableStateOf(false)
    private var coast: Job? = null
    private var remainder = 0f

    fun stop() {
        coast?.cancel()
        coast = null
        remainder = 0f
        dragging = false
    }

    fun drag(delta: Float) {
        if (!delta.isFinite()) return
        stop()
        dragging = true
        degrees = wrapTurn(degrees + delta)
    }

    fun rotate(scope: CoroutineScope, delta: Float, motion: Boolean, accumulate: Boolean = false) {
        if (!delta.isFinite()) return
        // Button taps add complete 45° steps. Dragging and facing forward discard queued travel.
        val distance = if (accumulate) remainder + delta else delta
        stop()
        val start = degrees
        if (!motion || abs(distance) < 1f) {
            degrees = wrapTurn(start + distance)
            return
        }
        if (accumulate) remainder = distance
        coast = scope.launch {
            val duration = (194 + abs(distance) * 1.35f).toInt().coerceAtMost(575)
            animate(0f, distance, animationSpec = tween(duration, easing = LinearOutSlowInEasing)) { x, _ ->
                degrees = wrapTurn(start + x)
                if (accumulate) remainder = distance - x
            }
            remainder = 0f
        }
    }

    companion object {
        val saver = Saver<FittingTurn, Float>(save = { it.degrees }, restore = { FittingTurn(it) })
    }
}

@Composable
private fun TurnButton(side: Int, ru: Boolean, motion: Boolean, modifier: Modifier, turn: () -> Unit) {
    val left = side < 0
    val action = if (left) {
        if (ru) "Повернуть влево" else "Turn left"
    } else if (ru) "Повернуть вправо" else "Turn right"
    val press = remember { MutableInteractionSource() }
    val held by press.collectIsPressedAsState()
    val pressProgress = animateFloatAsState(
        if (held) 1f else 0f,
        if (!motion) snap() else if (held) tween(56) else spring(dampingRatio = .65f, stiffness = 660f),
        label = "Turn button"
    )
    Canvas(modifier.size(48.dp)
        .semantics { contentDescription = action }
        .clickable(press, null, role = Role.Button, onClick = turn)) {
        val lip = 4.dp.toPx()
        val radius = 20.dp.toPx()
        val depth = if (motion) pressProgress.value.coerceIn(-.08f, 1f) else 0f
        val origin = center + Offset(0f, lip * (depth * .86f - .5f))
        drawCircle(Color(0x0d422276), radius + 2.dp.toPx(), center + Offset(0f, lip * .5f))
        drawCircle(Color(0x175B489B), radius, center + Offset(0f, lip * .5f))
        drawCircle(Color(0xfffaf6ff), radius, origin)
        drawCircle(if (held) DuoBlueTint else Color.White, radius - 2.dp.toPx(), origin)
        val point = origin + Offset(side * 3.4.dp.toPx(), 0f)
        for (dy in -1..1 step 2) drawLine(Cobalt, point,
            point + Offset(-side * 7.dp.toPx(), dy * 7.dp.toPx()), 3.1.dp.toPx(), StrokeCap.Round)
    }
}

@Composable
private fun TurnHint(modifier: Modifier) {
    Row(modifier.clip(CircleShape).background(Ink.copy(.57f))
        .border(1.dp, Color(0x24ffffff), CircleShape).padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Canvas(Modifier.size(15.dp)) {
            val stroke = Stroke(1.55.dp.toPx(), cap = StrokeCap.Round)
            drawArc(DuoBlueTint, 51f, 300f, false, Offset(1.dp.toPx(), 3.dp.toPx()),
                Size(13.dp.toPx(), 9.dp.toPx()), style = stroke)
            val tip = Offset(14.dp.toPx(), 7.5.dp.toPx())
            drawLine(DuoBlueTint, tip, tip - Offset(3.dp.toPx(), 1.5.dp.toPx()), stroke.width, StrokeCap.Round)
        }
        Label("360°", 12, 900, Color.White)
    }
}

internal fun turnSector(degrees: Float) = (wrapTurn(degrees) / 45f).roundToInt().mod(8)

@Composable
private fun FittingRoom(
    pet: Pet, description: String, ru: Boolean, motion: Boolean, tilt: () -> Float, buzz: () -> Unit,
    modifier: Modifier
) {
    val turn = rememberSaveable(saver = FittingTurn.saver) { FittingTurn() }
    val scope = rememberCoroutineScope()
    var visible by remember { mutableStateOf(false) }
    var learned by rememberSaveable { mutableStateOf(false) }
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val active = visible && lifecycle.isAtLeast(Lifecycle.State.RESUMED) && LocalWindowInfo.current.isWindowFocused
    val freshBuzz by rememberUpdatedState(buzz)
    val light = animateColorAsState(colors[pet.skin], if (motion && active) tween(230) else snap(),
        label = "Fitting room light")
    val drag = Modifier.pointerInput(turn, motion, active) {
        if (!active) return@pointerInput
        val velocity = VelocityTracker()
        detectHorizontalDragGestures(
            onDragStart = { learned = true; turn.stop(); velocity.resetTracking() },
            onDragCancel = turn::stop,
            onDragEnd = {
                val vx = velocity.calculateVelocity().x / size.width.coerceAtLeast(1)
                turn.rotate(scope, if (motion) (vx * 31f).coerceIn(-91f, 91f) else 0f, motion)
            }
        ) { point, distance ->
            velocity.addPosition(point.uptimeMillis, point.position)
            turn.drag(distance * 365f / size.width.coerceAtLeast(1))
            point.consume()
        }
    }
    LifecycleResumeEffect(turn, motion, active) { onPauseOrDispose { turn.stop() } }
    Box(modifier.testTag("fitting-room")
        .onGloballyPositioned {
            val bounds = it.boundsInWindow()
            visible = bounds.height > 1f && bounds.width > 1f
        }.then(drag), contentAlignment = Alignment.Center) {
        FittingLights({ light.value }, tilt, motion && active, Modifier.matchParentSize())
        val source = remember { MutableInteractionSource() }
        val face = if (ru) "Повернуть к себе" else "Face forward"
        val label = if (ru) "Примерка · $description" else "Preview · $description"
        val sector by remember(turn) { derivedStateOf { turnSector(turn.degrees) } }
        val image = Modifier.matchParentSize().pressMotion(source).semantics {
            contentDescription = label
            stateDescription = when (sector) {
                0 -> if (ru) "Лицом" else "Front"
                4 -> if (ru) "Спиной" else "Back"
                else -> "${sector * 45}°"
            }
        }.clickable(source, null, onClickLabel = face, role = Role.Button) {
            turn.rotate(scope, -turn.degrees, motion)
            freshBuzz()
        }
        FittingPortrait(pet, turn, motion, active, tilt, image)
        if (!learned) TurnHint(Modifier.align(Alignment.TopStart).padding(top = 6.dp))
        for (side in -1..1 step 2) {
            val alignment = if (side < 0) Alignment.CenterStart else Alignment.CenterEnd
            TurnButton(side, ru, motion, Modifier.align(alignment)) {
                learned = true
                freshBuzz()
                turn.rotate(scope, 45f * side, motion, accumulate = true)
            }
        }
    }
}

@Composable
private fun FittingLights(color: () -> Color, tilt: () -> Float, motion: Boolean, modifier: Modifier) {
    Spacer(modifier.drawWithCache {
        val w = size.width
        val h = size.height
        val platform = Offset(w * .5f,h*.86f)
        val halo = Brush.radialGradient(listOf(Color(0xffffffff),Color(0xbaffffff),Color.Transparent),
            Offset(w*.5f,h*.48f),minOf(w,h)*.5f)
        val rim = Brush.horizontalGradient(listOf(Color(0xffad8fe8),Color(0xffe2ccff),Color(0xffba9bef)))
        val surface = Brush.verticalGradient(listOf(Color(0xfffff2fb),Paper),.73f*h,h)
        val podiumWidth = minOf(w*.79f,h*.87f)
        val podiumHeight = podiumWidth * .215f
        val dim = Size(podiumWidth,podiumHeight)
        val origin=platform-Offset(podiumWidth*.5f,podiumHeight*.5f)
        val star = Path().apply {
            moveTo(0f,-1f);quadraticTo(.135f,-.118f,.83f,0f)
            quadraticTo(.135f,.118f,0f,1f);quadraticTo(-.135f,.118f,-.83f,0f)
            quadraticTo(-.135f,-.118f,0f,-1f)
        }
        val points=listOf(Offset(w*.16f,h*.31f),Offset(w*.88f,h*.13f),Offset(w*.82f,h*.235f),
            Offset(w*.91f,h*.70f),Offset(w*.155f,h*.77f),Offset(w*.095f,h*.68f),Offset(w*.095f,h*.25f))
        onDrawBehind {
            val side=if(motion)tilt().coerceIn(-1f,1f) else 0f
            drawRect(halo)
            val glow = minOf(h,w)*.413f
            drawCircle(Paper.copy(.36f),glow,Offset(w*.5f,h*.45f))
            drawCircle(Paper.copy(.6f),glow,Offset(w*.5f,h*.45f),style=Stroke(1.5.dp.toPx()))
            drawOval(Ink.copy(.055f), origin+Offset(0f,podiumHeight*.29f),dim)
            drawOval(rim,origin+Offset(0f,podiumHeight*.20f),dim)
            drawRect(rim, origin+Offset(0f,podiumHeight*.5f),Size(podiumWidth,podiumHeight*.2f))
            drawOval(surface,origin,dim)
            drawOval(color(), origin, dim, alpha=.092f)
            drawOval(Paper,origin,dim,style=Stroke(2.dp.toPx()))
            points.forEachIndexed { i, p ->
                val r=h*(.010f+.008f*(i%4))
                translate(p.x+side*12.dp.toPx()*(.34f+.177f*(i%4)),p.y) {
                    scale(r,r,Offset.Zero){drawPath(star,if(i%3==1)Color(0xffffb532)else Paper)}
                }
            }
            contactShadow(platform.x,platform.y,h*.93f,1f)
        }
    })
}

/** 3D fitting room with independent lighting, turn gesture and try-on celebration. */
@Composable
private fun FittingPortrait(
    pet: Pet, turn: FittingTurn, motion: Boolean, visible: Boolean, tilt: () -> Float, modifier: Modifier
) {
    val owner = LocalLifecycleOwner.current
    val shape = Growth.at(pet.xp).shape
    val shimmer = remember { mutableFloatStateOf(1f) }
    val tryOnPhase = remember { mutableFloatStateOf(0f) }
    var tryOnActive by remember { mutableStateOf(false) }
    var previous by remember { mutableIntStateOf(Look.from(pet).id) }
    var time by remember { mutableFloatStateOf(.1f) }

    LaunchedEffect(owner, visible, motion) {
        if (!visible || !motion) return@LaunchedEffect
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var prev = withFrameNanos { it }
            while (isActive) {
                val now = withFrameNanos { it }
                time += min(.05f, (now - prev) / 1e9f)
                prev = now
            }
        }
    }
    LaunchedEffect(pet.skin, pet.hat, motion, visible) {
        val selected = Look.from(pet).id
        val changed = previous != selected
        previous = selected
        if (!motion || !visible || !changed) {
            shimmer.floatValue = 1f
            tryOnActive = false
            tryOnPhase.floatValue = 0f
        } else {
            tryOnPhase.floatValue = 0f
            shimmer.floatValue = 0f
            tryOnActive = true
            val start = withFrameNanos { it }
            do {
                val now = withFrameNanos { it }
                val elapsed = (now - start) / 1_000_000_000f
                shimmer.floatValue = (elapsed / .48f).coerceIn(0f, 1f)
                tryOnPhase.floatValue = (elapsed / 1.05f).coerceIn(0f, 1f)
            } while (tryOnPhase.floatValue < 1f)
            tryOnActive = false
            tryOnPhase.floatValue = 0f
        }
    }

    BoxWithConstraints(modifier) {
        val density = LocalDensity.current
        val widthPx = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
        val heightPx = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)
        val side = min(widthPx * .97f, heightPx * (if (pet.hat == 0) 1.025f else .97f))
        val sideDp = with(density) { side.toDp() }

        LimeLayer(pet, visible,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .requiredSize(sideDp)
                    .graphicsLayer {
                        transformOrigin = TransformOrigin(.5f, PipSole)
                        translationY = heightPx * .86f - size.height * PipSole + max(0f,size.height-heightPx)*.5f
                    },
        ) {
            LimePose(if(motion) time else 0f,Mood.BREEZE,if(tryOnActive) Move.WIN else Move.IDLE,
                tryOnPhase.floatValue,if(motion) tilt()*.32f else 0f,turn.degrees,shape,still=!motion)
        }

        // Try-on sparkle burst overlay
        Canvas(Modifier.fillMaxSize().graphicsLayer()) {
            val t = shimmer.floatValue
            if (t > 0f && t < 1f) {
                val head = Offset(center.x, size.height * (.36f - .09f * shape))
                for (i in 0..7) {
                    val a = i * .7854f + t * .27f - .12f
                    val distance = side * (.189f + t * .132f)
                    val spot = head + Offset(cos(a), sin(a) * .69f) * distance
                    val d = sin(PI.toFloat() * t) * side * (.018f + .006f * (i % 3))
                    val glow = if (i % 3 == 0) DuoYellow else if (i % 3 == 1) DuoGreen else snow
                    drawLine(glow, spot - Offset(0f, d), spot + Offset(0f, d), d * .42f, StrokeCap.Round)
                    drawLine(glow, spot - Offset(.8f * d, 0f), spot + Offset(.8f * d, 0f), d * .42f, StrokeCap.Round)
                }
            }
        }
    }
}
