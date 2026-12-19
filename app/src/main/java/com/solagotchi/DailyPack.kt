package com.solagotchi

import android.animation.ValueAnimator
import android.database.ContentObserver
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Trace
import android.provider.Settings
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Rect as AndroidRect
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.*
import kotlin.math.*

internal const val TearThreshold = .65f
internal const val RevealDuration = 1210
// A single long frame must not skip from a sealed pack to a finished card.
// Normal displays keep the 1210 ms timeline. Allow the final sparkle to catch up.
internal fun revealStep(elapsed: Float, frameMs: Float, durationScale: Float): Float {
    if (durationScale <= 0f || !durationScale.isFinite()) return RevealDuration.toFloat()
    val budget = if (elapsed < 616f) 62f else 140f
    val step = if (frameMs.isFinite()) (frameMs / durationScale).coerceIn(0f, budget) else 0f
    return (elapsed + step).coerceAtMost(RevealDuration.toFloat())
}

private val Ocean = Color(0xff0c214b)
private val Foam = Color(0xffb7fafe)
private val Flash = Color(0xffffe68c)

internal fun tearProgress(start: Float, distance: Float, width: Float): Float {
    if (!start.isFinite() || width <= 0 || !width.isFinite() || !distance.isFinite()) return 0f
    return (start + distance / (width * .78f)).coerceIn(0f, 1f)
}

internal fun canConfirmPull(progress: Float, threshold: Float, cancelled: Boolean) =
    !cancelled && progress.isFinite() && progress >= threshold

private fun section(fraction: Float, start: Int, duration: Int): Float =
    ((fraction * RevealDuration - start) / duration).coerceIn(0f, 1f)

internal fun foilFlight(t: Float, start: Offset, control: Offset, target: Offset): Offset {
    val u = t.coerceIn(0f, 1f)
    return start * ((1f - u) * (1f - u)) + control * (2f * u * (1f - u)) + target * (u * u)
}

/** Also stop tilt and continuous previews when Android switches off animator duration. */
@Composable
internal fun systemMotionEnabled(): Boolean {
    val resolver = LocalContext.current.contentResolver
    var enabled by remember { mutableStateOf(ValueAnimator.areAnimatorsEnabled()) }
    var revision by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(resolver) {
        val watcher = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) { revision++ }
        }
        resolver.registerContentObserver(Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE), false, watcher)
        revision++
        onPauseOrDispose { resolver.unregisterContentObserver(watcher) }
    }
    LaunchedEffect(resolver, revision) {
        // On Oreo the callback can precede ValueAnimator's cached scale update.
        enabled = withContext(Dispatchers.IO) {
            val fallback = if (ValueAnimator.areAnimatorsEnabled()) 1f else 0f
            Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, fallback) > 0f
        }
    }
    return enabled
}

@Stable
internal class CollectionPull {
    var progress by mutableFloatStateOf(0f)
        private set
    private var returning: Job? = null

    fun pull(next: Float) {
        returning?.cancel()
        returning = null
        progress = next.coerceIn(0f, 1f)
    }

    fun settle(scope: CoroutineScope, motion: Boolean, target: Float = 0f) {
        returning?.cancel()
        if (!motion || progress == target) return pull(target)
        returning = scope.launch {
            animate(progress, target, animationSpec = spring(dampingRatio = .77f, stiffness = 470f)) { x, _ ->
                progress = x.coerceIn(0f, 1f)
            }
            progress = target
        }
    }
}

@Composable
internal fun Modifier.tearEdge(
    seam: CollectionPull, motion: Boolean, buzz: () -> Unit, open: () -> Unit
): Modifier {
    return followPull(seam, motion, TearThreshold, buzz, open,
        // A second pull may catch a moving tab during spring-back.
        grip = { x, width, _, start -> x <= width * max(.4f, .28f + start * .808f) },
        advance = { start, dx, width, _ -> tearProgress(start, dx, width) })
}

/** A vertical scroll, second pointer, pointer cancellation or leaving composition always rolls back. */
@Composable
internal fun Modifier.followPull(
    pull: CollectionPull, motion: Boolean, threshold: Float, buzz: () -> Unit, open: () -> Unit,
    grip: (Float, Float, Float, Float) -> Boolean,
    advance: (Float, Float, Float, Float) -> Float
): Modifier {
    val scope = rememberCoroutineScope()
    val confirm by rememberUpdatedState(open)
    val feedback by rememberUpdatedState(buzz)
    return pointerInput(pull, motion, threshold) {
        awaitEachGesture {
            val first = awaitFirstDown()
            val width = size.width.toFloat()
            val origin = pull.progress
            val height = size.height.toFloat()
            if (!grip(first.position.x, width, height, origin)) return@awaitEachGesture
            pull.pull(origin)
            var tracking = false
            var pulsed = false
            var cancelled = true
            try {
                while (true) {
                    val event = awaitPointerEvent()
                    val point = event.changes.singleOrNull() ?: break
                    if (point.isConsumed || point.id != first.id) break
                    val distance = point.position - first.position
                    if (!tracking && distance.getDistance() >= viewConfiguration.touchSlop) {
                        if (distance.x <= abs(distance.y)) break
                        tracking = true
                    }
                    if (tracking) {
                        val progress = advance(origin, distance.x, width, height)
                        pull.pull(progress)
                        if (progress >= threshold && !pulsed) {
                            feedback()
                            pulsed = true
                        }
                        point.consume()
                    }
                    if (!point.pressed) {
                        cancelled = !tracking
                        break
                    }
                }
            } finally {
                if (canConfirmPull(pull.progress, threshold, cancelled)) confirm()
                else pull.settle(scope, motion)
            }
        }
    }
}

@Composable
internal fun DailyPack(
    pet: Pet, ru: Boolean, day: Long, album: DropAlbum, example: Boolean,
    inspect: Edition?, tilt: () -> Float, buzz: () -> Unit,
    claim: suspend (Long, Boolean) -> DropResult, dismiss: () -> Unit
) {
    fun l(en: String, rus: String) = if (ru) rus else en
    val motion = systemMotionEnabled()
    val scope = rememberCoroutineScope()
    val seam = remember { CollectionPull() }
    var elapsed by remember { mutableFloatStateOf(0f) }
    val artwork = remember { CardReady() }
    var resumed by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var playing by remember { mutableStateOf(false) }
    var issue by remember { mutableStateOf<DropResult?>(null) }
    // A restored screen reads the persisted receipt and skips the celebration.
    var demoOpened by rememberSaveable { mutableStateOf(false) }
    var receipt by remember {
        mutableStateOf(when {
            inspect != null -> DropReceipt(day, inspect, false)
            example -> if (demoOpened) DropReceipt(day, Edition.TIDE, false) else null
            else -> album[day]
        })
    }
    val card = receipt?.edition
    val instant = !motion || !resumed
    val phase = { if (playing) elapsed / RevealDuration else if (card == null) 0f else 1f }
    LifecycleResumeEffect(Unit) {
        resumed = true
        onPauseOrDispose {
            resumed = false
            playing = false
            seam.pull(0f)
        }
    }
    LaunchedEffect(playing, instant) {
        if (!playing) return@LaunchedEffect
        if (!instant) {
            // The receipt is already durable. Keep the wrapper on screen until the
            // selected portrait and foil have joined the composition.
            artwork.await()
            val duration = coroutineContext[MotionDurationScale]
            var previous = withFrameNanos { it }
            while (elapsed < RevealDuration) {
                val now = withFrameNanos { it }
                elapsed = revealStep(elapsed, (now - previous) / 1_000_000f, duration?.scaleFactor ?: 1f)
                previous = now
            }
        }
        playing = false
    }

    fun open(button: Boolean) {
        if (saving || receipt != null || !resumed) return
        saving = true
        issue = null
        if (button) buzz()
        scope.launch {
            try {
                val result = claim(day, example)
                if (result is DropResult.Ready) {
                    demoOpened = example
                    receipt = result.receipt
                    playing = resumed && motion && (result.fresh || example)
                } else {
                    issue = result
                    seam.settle(scope, motion)
                }
            } finally {
                saving = false
            }
        }
    }

    Dialog(onDismissRequest = { if (!saving) dismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val view = LocalView.current
        SideEffect {
            val window = (view.parent as? DialogWindowProvider)?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = false
                isAppearanceLightNavigationBars = false
            }
        }
        DailyPackLayout(
            header = {
                Row(Modifier.fillMaxWidth().padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    val close = l("Close", "Закрыть")
                    val source = remember { MutableInteractionSource() }
                    Canvas(Modifier.size(48.dp).pressMotion(source).clip(CircleShape)
                        .background(Color.White.copy(.13f)).semantics { contentDescription = close }
                        .clickable(source, null, enabled = !saving, role = Role.Button, onClick = dismiss)) {
                        val d = 7.dp.toPx()
                        drawLine(Paper, center - Offset(d, d), center + Offset(d, d), 2.6.dp.toPx(), StrokeCap.Round)
                        drawLine(Paper, center + Offset(-d, d), center + Offset(d, -d), 2.6.dp.toPx(), StrokeCap.Round)
                    }
                    Label(when {
                        example -> l("Preview", "Пример")
                        inspect != null -> l("Collection", "Коллекция")
                        else -> "Daily Drop"
                    }, 21, 900, Paper, Modifier.weight(1f), center = true)
                    Spacer(Modifier.width(48.dp))
                }
            },
            art = { modifier ->
                PackStage(pet, card, ru, album.collected, example, phase, seam, playing, saving,
                    motion && resumed, tilt, buzz, { open(false) }, modifier, artwork)
            },
            caption = { short ->
                val ready by remember { derivedStateOf { seam.progress >= TearThreshold } }
                val message = when {
                    issue == DropResult.NewDay -> l("A new day has started. Check today's quests.", "Начался новый день. Проверь сегодняшние задания.")
                    issue == DropResult.NotReady -> l("Complete three quests to open this pack.", "Для открытия нужны три задания.")
                    issue == DropResult.Failed -> l("Couldn’t save the card. Try again.", "Не получилось сохранить карточку. Попробуй снова.")
                    saving -> l("Saving the card…", "Сохраняем карточку…")
                    playing -> l("Opening…", "Открываем…")
                    card == null && ready -> l("Release to open", "Отпусти, чтобы открыть")
                    card == null && short -> l("Pull to the right", "Тяни вправо")
                    card == null -> l("Pull the gold tab to the right", "Потяни золотой край вправо")
                    example && short -> l("No changes", "Без изменений")
                    example -> l("Your album is unchanged", "Коллекция не изменилась")
                    inspect != null -> l("Copies in your album · ${album.count(card)}", "В альбоме · ${album.count(card)} шт.")
                    receipt?.repeat == true -> l("Another copy for your album", "Ещё один экземпляр в альбоме")
                    else -> l("In your collection", "В твоей коллекции")
                }
                Label(message, 18, 900, Paper,
                    Modifier.semantics { liveRegion = LiveRegionMode.Polite }, center = true)
                if (short) {
                    if (card != null && !playing && motion && LocalDensity.current.fontScale < 1.62f) {
                        Label(l("Tilt or drag the card", "Наклони карточку"), 14, 800, Foam, center = true)
                    }
                } else if (card == null) {
                    Label(if (example) l("Your album stays the same.", "Альбом не изменится.")
                        else l("One free card per day", "Одна бесплатная карточка в день"),
                        14, 800, Foam, center = true)
                } else if (!playing && motion) {
                    Label(l("Tilt your phone or drag the card to move the light",
                        "Наклони телефон или проведи по карточке"), 14, 800, Foam, center = true)
                }
            },
            controls = {
                val cta = Modifier.fillMaxWidth().padding(horizontal = 13.dp)
                Spacer(Modifier.height(8.dp))
                when {
                    saving -> Spacer(Modifier.height(52.dp))
                    playing -> DuoButton(l("Skip", "Пропустить"), DuoBlue, DuoBlueEdge, Ocean,
                        cta, border = DuoBlueEdge) { playing = false }
                    card != null || issue == DropResult.NewDay || issue == DropResult.NotReady ->
                        DuoButton(l("Done", "Готово"), DuoGreen, DuoGreenEdge, Color(0xff153d09),
                            cta, border = DuoGreenEdge, action = dismiss)
                    else -> DuoButton(l("Open", "Открыть"), DuoYellow, DuoYellowEdge, Ocean,
                        cta, border = DuoYellowEdge) { open(true) }
                }
                Spacer(Modifier.height(14.dp))
            }
        )
    }
}

@Composable
private fun DailyPackLayout(
    header: @Composable () -> Unit, art: @Composable (Modifier) -> Unit,
    caption: @Composable (Boolean) -> Unit, controls: @Composable () -> Unit
) {
    BoxWithConstraints(Modifier.fillMaxSize().background(Ocean).safeDrawingPadding(), contentAlignment = Alignment.Center) {
        val available = maxHeight
        val large = LocalDensity.current.fontScale > 1.2f
        val split = maxWidth >= 586.dp && (maxWidth > maxHeight || available < 510.dp)
        if (split) {
            Row(Modifier.width(minOf(966.dp, maxWidth)).fillMaxHeight().padding(horizontal = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(15.dp), verticalAlignment = Alignment.CenterVertically) {
                art(Modifier.weight(1f).height(available.coerceIn(195.dp, 536.dp)))
                Column(Modifier.weight(1.05f).fillMaxHeight()) {
                    header()
                    Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically)) {
                        caption(false)
                    }
                    controls()
                }
            }
        } else {
            val window = minOf(maxWidth, 510.dp)
            val maxStage = ((window - 32.dp) * 1.17f + 78.dp).coerceIn(318.dp, 526.dp)
            val reserve = when {
                LocalDensity.current.fontScale >= 1.62f -> 337.dp
                large -> 296.dp
                else -> 249.dp
            }
            val short = available < 592.dp
            val floor = if (short) 278.dp else 318.dp
            val stageHeight = (available - reserve).coerceIn(floor, maxStage)
            Column(Modifier.width(window).fillMaxHeight().padding(horizontal = 16.dp)) {
                header()
                val extra = ((available - 770.dp) * .24f).coerceIn(0.dp, 34.dp)
                Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(top = extra),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(if (short) 6.dp else 13.dp)) {
                    art(Modifier.fillMaxWidth().height(stageHeight))
                    caption(short)
                    Spacer(Modifier.height(6.dp))
                }
                controls()
            }
        }
    }
}

@Composable
private fun PackStage(
    pet: Pet, card: Edition?, ru: Boolean, count: Int, example: Boolean, phase: () -> Float,
    seam: CollectionPull, playing: Boolean, saving: Boolean, motion: Boolean, tilt: () -> Float,
    buzz: () -> Unit, open: () -> Unit, modifier: Modifier, artwork: CardReady
) {
    val oldCount = remember { count }
    var touch by remember { mutableStateOf(Offset.Zero) }
    val scope = rememberCoroutineScope()
    var springBack by remember { mutableStateOf<Job?>(null) }
    val sheen = {
        if (!motion) Offset.Zero
        else if (touch != Offset.Zero) touch
        else Offset(tilt().coerceIn(-1f, 1f), 0f)
    }
    val rotateCard = if (card != null && !playing && motion) Modifier.pointerInput(card) {
        awaitEachGesture {
            val down = awaitFirstDown()
            var engaged = false
            try {
                while (true) {
                    val point = awaitPointerEvent().changes.singleOrNull() ?: break
                    if (point.id != down.id || !point.pressed || point.isConsumed) break
                    val delta = point.position - down.position
                    if (!engaged && delta.getDistance() >= viewConfiguration.touchSlop) {
                        if (abs(delta.y) >= abs(delta.x)) break
                        engaged = true
                        springBack?.cancel()
                    }
                    if (engaged) {
                        touch = Offset((point.position.x / size.width * 2 - 1f).coerceIn(-1f, 1f),
                            (point.position.y / size.height * 2 - 1f).coerceIn(-1f, 1f))
                        point.consume()
                    }
                }
            } finally {
                if (engaged) {
                    val initial = touch
                    springBack = scope.launch {
                        animate(1f, 0f, animationSpec = spring(dampingRatio = .73f, stiffness = 290f)) { t, _ ->
                            touch = initial * t
                        }
                        touch = Offset.Zero
                    }
                }
            }
        }
    } else Modifier
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val h = minOf(maxHeight - 68.dp, maxWidth * 1.17f, 432.dp)
        val w = h * .705f
        val margin = 21.dp
        val art = Modifier.offset(y = margin).size(w, h)
        val halo = card?.light ?: Color(0xff1a85ed)
        Canvas(Modifier.matchParentSize().drawWithCache {
            val light = Brush.radialGradient(listOf(halo.copy(.68f), halo.copy(.39f), Color.Transparent),
                center = size.center, radius = size.minDimension * .5f)
            onDrawBehind { drawRect(light) }
        }) {
            for (i in 0..18) {
                val a = i * 2.39996f
                val x = center.x + cos(a) * size.width * (.4f + (i % 4) * .024f)
                val y = center.y + sin(a) * size.height * .41f
                drawCircle(Foam.copy(.7f), ((i % 3) * .6f + .8f).dp.toPx(), Offset(x, y))
            }
        }
        if (card != null) {
            Box(art.then(rotateCard).graphicsLayer {
                // Transform the cached card as one surface, including its live labels.
                compositingStrategy = CompositingStrategy.Offscreen
                val arrival = section(phase(), 142, 362)
                val face = 1f - (1 - arrival) * (1 - arrival)
                val look = sheen()
                cameraDistance = 17f * density
                rotationY = -83f * (1 - face) + 11f * look.x
                rotationX = 6f * (1 - face) - 8f * look.y
                rotationZ = 8f * (1 - face)
                val settle = section(phase(), 362, 284)
                val bounce = sin(2f * PI.toFloat() * settle) * (1f - settle)
                scaleX = .73f + .27f * face + .055f * bounce
                scaleY = scaleX
                alpha = section(phase(), 116, 128)
            }) {
                CardArt(card, pet, ru, phase, sheen, Modifier.fillMaxSize(), tile = false, ready = artwork)
            }
        }
        if (card == null || playing) {
            val tear = { seam.progress + (1f - seam.progress) * section(phase(), 0, 110) }
            val drift = { section(phase(), 89, 264) }
            // Leave transparent room for the peeled tab above the printed edge.
            val tabSpace = h * .065f
            Box(Modifier.offset(y = margin - tabSpace / 2).size(w, h + tabSpace).graphicsLayer {
                compositingStrategy = CompositingStrategy.Offscreen
                val fall = drift()
                val stretch = tear()
                cameraDistance = 15f * density
                rotationZ = -3f + 4f * stretch - 14f * fall
                rotationY = -3.5f + stretch * 6f
                scaleX = 1f - .032f * stretch
                scaleY = 1f + .028f * stretch
                translationY = h.toPx() * fall * fall * .48f
                alpha = 1f - fall
            }.padding(top = tabSpace)) {
                FoilWrapper(pet, tear, Modifier.fillMaxSize())
                if (!playing && !saving) {
                    val hint = if (ru) "Разорвать пакет" else "Tear the pack"
                    Box(Modifier.fillMaxWidth().offset(y = h * .045f)
                        .height(maxOf(62.dp, h * .24f)).testTag("pack-seam")
                        .semantics { contentDescription = hint; onClick { buzz(); open(); true } }
                        .tearEdge(seam, motion, buzz, open))
                }
            }
        }
        if (playing && card != null) FoilBurst(phase, w, h, margin, card.foil,
            added = !example && count > oldCount, modifier = Modifier.matchParentSize())
        Row(Modifier.align(Alignment.TopEnd).heightIn(min = 41.dp)
            .graphicsLayer {
                val arrive = if (playing && count > oldCount) section(phase(), 994, 216) else 0f
                val pulse = sin(PI.toFloat() * arrive) * .095f
                scaleX = 1f + pulse
                scaleY = scaleX
            }
            .background(DuoYellowTint, CircleShape).border(2.dp, DuoYellow, CircleShape)
            .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            Glyph("star", 21)
            val tally = if (playing) oldCount else count
            Label("$tally / ${Edition.entries.size}", 14, 900)
        }
        if (example) Label(if (ru) "Без награды" else "No reward", 13, 900, Foam,
            Modifier.align(Alignment.TopStart).padding(start = 4.dp, top = 10.dp))
    }
}

/** Travel is ballistic. Shared elapsed time keeps the two jets synchronized on slower frames. */
internal fun confettiPoint(progress: Float, start: Offset, velocity: Offset, fall: Float): Offset {
    val t = if (progress.isFinite()) progress.coerceIn(0f, 1f) else 0f
    return start + velocity * t + Offset(0f, fall * t * t)
}

internal fun Foil.confettiPairs() = when (this) {
    Foil.CLASSIC -> 6
    Foil.RARE -> 9
    Foil.PRISM -> 12
}

@Composable
private fun FoilBurst(
    phase: () -> Float, width: Dp, height: Dp, top: Dp,
    foil: Foil, added: Boolean, modifier: Modifier
) {
    Spacer(modifier.drawWithCache {
        val w = width.toPx()
        val h = height.toPx()
        val tl = Offset(size.center.x - w / 2, size.center.y + top.toPx() - h / 2)
        val palette = arrayOf(DuoGreen, DuoYellow, DuoBlue, DuoPurple, Paper)
        val jets = foil.confettiPairs() * 2
        val origins = Array(jets) { i ->
            tl + Offset(if (i % 2 == 0) .1f * w else .9f * w, h * (.3f + .027f * (i % 5)))
        }
        // Keep the arcs beside the face. Cache each velocity for the entire reveal.
        val velocities = Array(jets) { i ->
            val side = if (i % 2 == 0) -1f else 1f
            Offset(side * w * (.18f + .032f * (i * 3 % 7)), -h * (.7f + .063f * (i * 5 % 8)))
        }
        val pieces = 44
        val starts = Array(pieces) { i -> tl + Offset(w * (.07f + .86f * ((i * 7 % pieces) / pieces.toFloat())), h * .15f) }
        val controls = Array(pieces) { i ->
            size.center + Offset(cos(i * 2.4f) * w * .76f, sin(i * 2.4f) * h * .56f - .32f * h)
        }
        val targets = Array(pieces) { i ->
            val t = (i % 11 + .5f) / 11f
            tl + when (i / 11) {
                0 -> Offset(w * t, 0f)
                1 -> Offset(w, h * t)
                2 -> Offset(w * (1 - t), h)
                else -> Offset(0f, h * (1 - t))
            }
        }
        val badge = Offset(size.width - 41.dp.toPx(), 20.dp.toPx())
        val radius = CornerRadius(1.dp.toPx())
        val seal = Stroke(3.dp.toPx())
        val corner = CornerRadius(25.dp.toPx())
        val outline = Brush.sweepGradient(listOf(DuoYellow, Foam, DuoBlue, DuoPurple, DuoGreen, DuoYellow))
        val frameSize = Size(w, h)
        onDrawBehind {
            val clock = phase()
            if (BuildConfig.DEBUG && Build.VERSION.SDK_INT >= 29 && Trace.isEnabled()) {
                Trace.setCounter("Pip.packMs", (clock * RevealDuration).toLong())
            }
            val lift = section(clock, 38, 207)
            if (lift > 0f && lift < 1f) {
                val from = tl + Offset(w * lift, h * .15f)
                val alpha = sin(lift * PI.toFloat())
                drawCircle(DuoYellow, w * .083f * alpha, from, alpha * .32f)
                drawCircle(Paper, w * .03f * alpha, from, alpha)
            }
            val travel = section(clock, 110, 350)
            if (travel > 0f && travel < 1f) {
                for (i in 0 until pieces) {
                    val f = ((travel - (i % 4) * .03f) / .91f).coerceIn(0f, 1f)
                    val p = foilFlight(f, starts[i], controls[i], targets[i])
                    val s = w * (.012f + i % 4 * .0038f) * minOf(1f, f * 9f, (1f - f) * 16f)
                    rotate(i * 17f + 265 * f, p) {
                        drawRoundRect(palette[i % palette.size], p - Offset(s * .5f, s), Size(s, s * 2), radius)
                    }
                }
            }
            val fuse = section(clock, 401, 215)
            if (fuse > 0f && fuse < 1f) {
                val alpha = sin(fuse * PI.toFloat())
                drawRoundRect(outline, tl, frameSize, corner, style = seal, alpha = alpha)
                for (i in targets.indices) {
                    drawCircle(palette[i % palette.size], w * .011f * alpha, targets[i], alpha = alpha)
                }
            }
            // The first wave builds the border. The second falls around the card on touchdown.
            for (i in origins.indices) {
                val f = section(clock, 358 + (i % 4) * 32, 651)
                if (f <= 0f || f >= 1f) continue
                val p = confettiPoint(f, origins[i], velocities[i], h * 1.42f)
                val s = w * (.013f + i % 3 * .004f)
                val alpha = minOf(1f, f * 8f, (1f - f) * 4f)
                val color = palette[i % palette.size]
                if (i % 3 == 0) drawCircle(color, s, p, alpha)
                else rotate(i * 21f + 375f * f, p) {
                    val x = s * (.16f + .48f * abs(cos(i + f * 11f)))
                    drawRoundRect(color, p - Offset(x, s), Size(x * 2f, s * 2f), radius, alpha = alpha)
                }
            }
            // A preview or duplicate must not suggest that the unique-card counter increased.
            if (added) repeat(3) { i ->
                val f = section(clock, 790 + i * 75, 270)
                if (f > 0f && f < 1f) {
                    val p = foilFlight(f, tl + Offset(w * (.28f + i * .18f), h * .42f),
                        tl + Offset(w * .35f, -h * .23f), badge)
                    sprite("star", p.x, p.y, sin(f * PI).toFloat() * 25.dp.toPx())
                }
            }
        }
    })
}

private fun DrawScope.paintWrapper() {
    val w = size.width
    val h = size.height
    val wrapper = Path().apply {
        moveTo(0f, .02f * h)
        repeat(18) { i ->
            lineTo(w * (i + .5f) / 18f, .008f * h)
            lineTo(w * (i + 1) / 18f, .02f * h)
        }
        lineTo(.977f * w, h * .115f)
        quadraticTo(w * 1.02f, h * .55f, w * .981f, h * .90f)
        lineTo(w, h * .982f)
        repeat(18) { i ->
            lineTo(w * (17.5f - i) / 18f, .994f * h)
            lineTo(w * (17 - i) / 18f, .982f * h)
        }
        lineTo(.025f * w, .89f * h)
        quadraticTo(-.023f * w, h * .53f, w * .023f, h * .115f)
        close()
    }
    val metal = Brush.horizontalGradient(
        0f to Color(0xff1b3473), .038f to Color(0xff58dcff), .071f to Color(0xff238bee),
        .19f to Color(0xff125fdd), .38f to Color(0xff137afb), .70f to Color(0xff0651c3),
        .88f to Color(0xff113b9b), .94f to Color(0xff328eff), .975f to Color(0xff97edff), 1f to Color(0xff193875))
    val glint = Brush.linearGradient(listOf(Color.Transparent, Foam.copy(.61f), Color.Transparent),
        Offset(w * .06f, h * .12f), Offset(w * .64f, h * .45f))
    // Keep the ends inside the folded edge even on older GPUs that approximate a path clip.
    val rays = Path().apply {
        val o = Offset(w * .51f, h * .54f)
        for (i in 0..17) {
            val a = i * PI.toFloat() / 9f
            val dx = cos(a)
            val dy = sin(a)
            val reach = min(w * .435f / max(.001f, abs(dx)),
                h * (if (dy > 0f) .36f else .439f) / max(.001f, abs(dy)))
            val tip = o + Offset(dx * reach, dy * reach)
            val wing = w * (.009f + (i % 3) * .006f)
            moveTo(o.x, o.y)
            lineTo(tip.x + wing * dy, tip.y - wing * dx)
            lineTo(tip.x - wing * dy, tip.y + wing * dx)
            close()
        }
    }
    val seamLight = Brush.verticalGradient(listOf(Color(0xfffff6c5), Butter, Color(0xffffa82b)), .125f * h, .19f * h)
    val line = Stroke(w * .004f)
    val fold = Path()
    val y = .158f * h
    drawPath(wrapper, metal)
    clipPath(wrapper) {
        drawPath(rays, Foam.copy(.17f))
        drawRect(glint)
        for (i in 0..7) {
            val side = if (i % 2 == 0) 0f else w
            val dx = if (side == 0f) w else -w
            val yy = h * (.22f + (i / 2) * .205f)
            fold.rewind()
            fold.moveTo(side, yy)
            fold.lineTo(side + dx * (.065f + i % 3 * .033f), yy - h * .033f)
            fold.lineTo(side, yy + .05f * h)
            fold.close()
            drawPath(fold, if (i % 3 == 1) Foam.copy(.24f) else Ocean.copy(.27f))
        }
        for (i in 0..4) {
            val sy = (.026f + i * .011f) * h
            drawLine(Foam.copy(.47f), Offset(0f, sy), Offset(w, sy), h * .004f)
            drawLine(Ocean.copy(.56f), Offset(0f, h - sy), Offset(w, h - sy), h * .005f)
        }
        drawRect(seamLight, Offset(0f, .124f * h), Size(w, .068f * h))
        repeat(21) { i ->
            val start = w * (.025f + i * .046f)
            drawLine(Ocean.copy(.54f), Offset(start, y), Offset(start + w * .024f, y), .004f * h)
        }
        drawCircle(Ocean.copy(.55f), .315f * w, Offset(.5f * w, .548f * h))
        drawCircle(Flash, .317f * w, Offset(.5f * w, .54f * h), style = Stroke(.016f * w))
        drawCircle(Foam.copy(.88f), .337f * w, Offset(.5f * w, .54f * h), style = line)
        for (i in 0..7) {
            val a = i * .7854f + .32f
            sprite("star", w * (.5f + cos(a) * .388f), h * (.54f + sin(a) * .264f), w * (.057f + i % 3 * .016f))
        }
    }
    drawPath(wrapper, Foam.copy(.78f), style = line)
}

@Composable
internal fun FoilWrapper(pet: Pet, tear: () -> Float, modifier: Modifier, small: Boolean = false) {
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val printHeight = maxHeight
        val print = rememberPrint(maxWidth, maxHeight, if (small) 288 else 768, small) { paintWrapper() }
        if (print == null) return@BoxWithConstraints
        Image(print, null, Modifier.matchParentSize(), contentScale = ContentScale.FillBounds)
        Spacer(Modifier.matchParentSize().drawWithCache {
            val w = size.width
            val h = size.height
            val line = Stroke(w * .004f)
            val tab = Path()
            onDrawBehind {
                val tension = tear()
                val x = w * (.096f + tension * .808f)
                val y = .158f * h
                if (tension > 0f) {
                    tab.rewind()
                    tab.moveTo(0f, y - .026f * h)
                    tab.quadraticTo(x * .4f, y + tension * h * .13f, x, y)
                    tab.lineTo(0f, y + .019f * h)
                    tab.close()
                    drawPath(tab, Ocean)
                    drawLine(Paper, Offset(0f, y - .015f * h), Offset(x, y), w * .006f)
                }
                val handle = Offset(x, y)
                drawCircle(Ocean, w * .083f, handle)
                drawCircle(if (tension >= TearThreshold) Mint else Flash, w * .073f, handle)
                drawLine(Ocean, handle - Offset(.023f * w, 0f), handle + Offset(.024f * w, 0f), w * .013f, StrokeCap.Round)
                for (dy in -1..1 step 2) {
                    drawLine(Ocean, handle + Offset(.024f * w, 0f), handle + Offset(0f, dy * .023f * w), w * .013f, StrokeCap.Round)
                }
                if (tension > .01f) {
                    val lift = h * (.052f + tension * .12f)
                    tab.rewind()
                    tab.moveTo(x, y - h * .03f)
                    tab.quadraticTo(x - w * .08f, y - lift * .85f, x * .18f, y - lift)
                    tab.lineTo(x * .18f, y - lift - h * .038f)
                    tab.quadraticTo(x - w * .15f, y - lift, x, y - h * .03f)
                    tab.close()
                    drawPath(tab, Flash)
                    drawPath(tab, Paper, style = line)
                }
            }
        })
        val seal = rememberPipPrint(null, small)
        if (seal != null) Image(seal, null,
            Modifier.offset(y = printHeight * .034f).fillMaxWidth(if(small) .72f else .686f)
                .aspectRatio(1f).clip(CircleShape).border(if(small) 1.5.dp else 3.dp, Flash, CircleShape)
                .testTag("pack-portrait"), filterQuality = FilterQuality.Medium)
        if (!small) {
            // These two marks are printed on the wrapper. The controls use system text sizes.
            val unit = printHeight.value
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1f)) {
                Label("PIP", (unit * .057f).roundToInt(), 900, Paper, Modifier.align(Alignment.TopCenter)
                    .offset(y = printHeight * .197f).clearAndSetSemantics { }, center = true)
                Label("DAILY DROP", (unit * .043f).roundToInt(), 900, Paper,
                    Modifier.align(Alignment.BottomCenter).padding(bottom = printHeight * .097f)
                        .clearAndSetSemantics { }, center = true)
            }
        }
    }
}

// Each collectible has one permanent print, independent of the player's current outfit.
// Decode a single square at a time and keep thumbnails at quarter memory cost.
@Suppress("DEPRECATION")
@Composable
private fun rememberPipPrint(edition: Edition?, small: Boolean): ImageBitmap? {
    val resources = LocalContext.current.resources
    val print by key(edition,small) {
        produceState<ImageBitmap?>(null, resources, edition, small) {
            value = withContext(Dispatchers.Default) {
                val opts = BitmapFactory.Options().apply { inSampleSize = if (small) 2 else 1 }
                val frame = if (edition == null) {
                    resources.openRawResource(R.raw.pip_seal).use {
                        checkNotNull(BitmapFactory.decodeStream(it, null, opts))
                    }
                } else resources.openRawResource(R.raw.pip_editions).use {
                    val decoder = checkNotNull(BitmapRegionDecoder.newInstance(it, false))
                    try {
                        val w = decoder.width / 3
                        val h = decoder.height / 2
                        val x = edition.ordinal % 3 * w
                        val y = edition.ordinal / 3 * h
                        checkNotNull(decoder.decodeRegion(AndroidRect(x+1, y+1, x+w-1, y+h-1), opts))
                    } finally { decoder.recycle() }
                }
                frame.prepareToDraw()
                frame.asImageBitmap()
            }
        }
    }
    return print
}

private class CardReady {
    val portrait = CompletableDeferred<Unit>()
    suspend fun await() = portrait.await()
}

// Rasterize just the printed ink once at the actual card size, off the UI
// thread. Never tessellate these paths again as the perspective changes.
@Composable
private fun rememberPrint(
    width: Dp, height: Dp, limit: Int, key: Any, paint: DrawScope.() -> Unit
): ImageBitmap? {
    val density = LocalDensity.current.density
    val w = (width.value * density).roundToInt().coerceIn(1, limit)
    val h = (height.value * w / width.value.coerceAtLeast(1f)).roundToInt().coerceIn(1, limit * 2)
    var print by remember(width, height, w, h, key) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(width, height, w, h, key) {
        print = withContext(Dispatchers.Default) {
            val bitmap = ImageBitmap(w, h)
            val scaled = Density(w / width.value.coerceAtLeast(1f))
            CanvasDrawScope().draw(scaled, LayoutDirection.Ltr, Canvas(bitmap), Size(w.toFloat(), h.toFloat()), paint)
            bitmap.prepareToDraw()
            bitmap
        }
    }
    return print
}

@Composable
internal fun CollectionCard(
    edition: Edition, pet: Pet, ru: Boolean, phase: () -> Float, look: () -> Offset,
    modifier: Modifier, tile: Boolean = false
) {
    CardArt(edition, pet, ru, phase, look, modifier, tile, null)
}

@Composable
private fun CardArt(
    edition: Edition, pet: Pet, ru: Boolean, phase: () -> Float, look: () -> Offset,
    modifier: Modifier, tile: Boolean, ready: CardReady?
) {
    val shape = RoundedCornerShape(if (tile) 14.dp else 26.dp)
    val art = rememberPipPrint(edition, tile)
    val foil = when (edition.foil) {
        Foil.CLASSIC -> listOf(edition.accent, snow, edition.light, edition.accent)
        Foil.RARE -> listOf(Flash, snow, edition.accent, Flash, snow)
        Foil.PRISM -> listOf(Color(0xff70ffe2), Flash, snow, Color(0xffc1acff), Color(0xffffc7ff), Flash)
    }
    BoxWithConstraints(modifier.testTag("collection-art").clip(shape)
        .background(Brush.linearGradient(listOf(edition.light, edition.deep, edition.deep)))
        .border(if (tile) 2.dp else 3.dp, Brush.linearGradient(foil), shape)) {
        val font = LocalDensity.current.fontScale
        val inset = maxWidth * .034f
        val inner = RoundedCornerShape(if(tile) 11.dp else 19.dp)
        val side = minOf(maxWidth - inset * 2f, maxHeight * (if(tile) .76f else .68f))
        val titleSize = minOf(25f, maxWidth.value / (9.3f * font)).roundToInt().coerceAtLeast(8)
        val fine = minOf(13f, maxWidth.value / (14.8f * font)).roundToInt().coerceAtLeast(6)
        val scene = when (edition) {
            Edition.MINT -> "Pip blows a mint bubble"
            Edition.MANGO -> "Pip tastes a mango ice pop"
            Edition.LILAC -> "Pip conjures a star"
            Edition.TIDE -> "Pip dances in headphones"
            Edition.MIDNIGHT -> "Pip lounges on a crescent moon"
            Edition.SAKURA -> "Pip balances a blossom on his nose"
        }
        if (art != null) {
            Image(art, if(tile) null else scene, Modifier.align(Alignment.TopCenter)
                .padding(top=inset).size(side).clip(inner).testTag("pack-portrait")
                .border(if(tile) 1.dp else 1.5.dp, snow.copy(.57f), inner),
                filterQuality=FilterQuality.Medium)
            if (ready != null) SideEffect { ready.portrait.complete(Unit) }
        }
        // The card and foil rotate as a single layer. Keep the moving reflection
        // out of the captions and weak enough to see the expression underneath.
        Spacer(Modifier.matchParentSize().drawWithCache {
            val w = size.width
            val h = size.height
            val beam = Brush.horizontalGradient(listOf(Color.Transparent, Foam.copy(.43f),
                snow, Flash.copy(.46f), Color.Transparent), -w*.17f, w*.17f)
            onDrawBehind {
                val t = section(phase(), 460, 460)
                val offset = look().x
                val enabled = t < 1f || abs(offset) > .01f
                if (enabled) clipRect(bottom = h * .72f) {
                    translate(w * (if(t < 1f) 2f*t-.5f else .5f + offset*.84f), 0f) {
                        rotate(18f, Offset(0f,h*.5f)) {
                            drawRect(beam, Offset(-.2f*w, -.2f*h), Size(.4f*w, h*1.5f),
                                alpha=if(t<1f) .38f else .31f*abs(offset))
                        }
                    }
                }
            }
        })
        val cardWidth = maxWidth
        val textArea = Modifier.align(Alignment.BottomCenter).fillMaxWidth()
            .height(maxHeight - side - inset).padding(horizontal = inset)
        if (tile) {
            Box(textArea, contentAlignment = Alignment.Center) {
                val tileSize=minOf(12f, cardWidth.value / (8f * font)).roundToInt().coerceAtLeast(6)
                Label(edition.foil.title(ru), tileSize, 900, snow, lines=1)
            }
        } else {
            Column(textArea, horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center) {
                Label(edition.title(ru), titleSize, 900, snow, lines=1, center=true)
                Spacer(Modifier.height(cardWidth*.01f))
                Row(verticalAlignment=Alignment.CenterVertically, horizontalArrangement=Arrangement.spacedBy(cardWidth*.036f)) {
                    Label("PIP  /  "+edition.serial, fine, 900, snow.copy(.88f), lines=1)
                    Label(edition.foil.title(ru), fine, 900, Ocean, Modifier
                        .background(Brush.linearGradient(foil), CircleShape)
                        .padding(horizontal=cardWidth*.04f, vertical=cardWidth*.01f), lines=1)
                }
            }
        }
    }
}
