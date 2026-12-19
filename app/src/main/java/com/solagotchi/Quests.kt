package com.solagotchi

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.testTag
import kotlin.math.sin
import androidx.compose.animation.core.*
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import java.time.Duration
import java.time.ZonedDateTime
import kotlin.math.roundToInt

private const val TrialRoute = "sample"
private const val TodayRoute = "today"
private val GiftInk = Color(0xff153d09)

@Composable
fun Quests(g: Garden) {
    val pet = g.p
    val ru = g.ru
    val store = remember(g) { DropStore(g.prefs, { g.host.pet().done }) }
    val owner = LocalLifecycleOwner.current
    var day by remember { mutableLongStateOf(localDropDay()) }
    var album by remember { mutableStateOf<DropAlbum?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    var route by rememberSaveable { mutableStateOf("") }
    var requestedDay by rememberSaveable { mutableLongStateOf(day) }
    var albumTab by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(owner, store, attempt) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (isActive) {
                val now = ZonedDateTime.now()
                val next = now.toLocalDate().plusDays(1).atStartOfDay(now.zone)
                day = now.toLocalDate().toEpochDay()
                album = store.load()
                delay(Duration.between(now, next).toMillis().coerceAtLeast(1_000L))
                g.tick()
            }
        }
    }
    // The Activity's minute tick also covers manual system time and timezone changes.
    LaunchedEffect(g.now) { day = localDropDay() }

    val motion = systemMotionEnabled()
    val done = dailyCount(pet.done)
    val book = album
    // Do not generate banner or grid thumbnails for a newly saved card
    // while its full-size portrait is being rendered in the dialog.
    val backdrop = if (route.isEmpty() || book == null) book else remember(route, requestedDay) { book }
    val claimed = backdrop?.get(day)
    fun present(name: String) {
        if (book == null || route.isNotEmpty()) return
        requestedDay = day
        route = name
    }
    if (route.isNotEmpty() && book?.readable == true) {
        key(route, requestedDay) {
            val inspect = Edition.entries.firstOrNull { it.name == route }
            DailyPack(pet, ru, requestedDay, book, route == TrialRoute, inspect, { g.tilt }, g::buzz,
                claim = { selectedDay, example ->
                    store.claim(selectedDay, example).also { result ->
                        if (result is DropResult.Ready && !example) album = result.album
                        if (result == DropResult.NewDay || result == DropResult.NotReady) g.tick()
                    }
                },
                dismiss = {
                    route = ""
                })
        }
    }

    BackHandler(albumTab && route.isEmpty()) { albumTab = false }
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        if (albumTab) {
            Box(Modifier.size(48.dp).background(Paper.copy(.78f),CircleShape)
                .semantics { contentDescription = "Back to quests" }
                .terraceClick(motion) { g.tickFeedback(); albumTab = false }, contentAlignment = Alignment.Center) {
                Symbol(TerraceIcon.NEXT, 24, Ink, 90f)
            }
            Spacer(Modifier.width(10.dp))
        }
        Label(if (albumTab) "Album" else "Quests", 29, 900, Ink,
            Modifier.weight(1f).semantics { heading() })
        Row(Modifier.background(Paper.copy(.84f), CircleShape).padding(start=8.dp,end=13.dp,top=6.dp,bottom=6.dp)
            .semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            QuestArt(Toy.STAR,Modifier.size(30.dp))
            Label("${pet.xp} XP", 15, 900)
        }
    }
    if (book?.readable == false) {
        Label(g.l("Couldn’t read your album. It hasn’t been changed.",
            "Не удалось прочитать альбом. Данные оставлены без изменений."),
            15, 800, Red, Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        Key(g.l("Try again", "Повторить"), Butter, Modifier.fillMaxWidth()) {
            album = null
            attempt++
        }
    }
    AnimatedContent(albumTab,transitionSpec={
        val dir=if(targetState) 1 else -1
        (fadeIn(tween(160,70)) + slideInHorizontally(tween(230)) { dir*it/9 }) togetherWith
            (fadeOut(tween(100)) + slideOutHorizontally(tween(140)) { -dir*it/11 })
    },label="Quest journal") { inAlbum ->
      Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(12.dp)) {
        if (inAlbum) {
            GrowthAlbum(pet, ru, motion, g::tickFeedback)
            GrowthEntry(pet, motion, g::tickFeedback)
            if (backdrop?.readable==true) {
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                    Label(g.l("Cards","Карточки")+"  ${backdrop.collected}/${Edition.entries.size}",19,900,
                        modifier=Modifier.weight(1f))
                    Label(g.l("Try a pack","Пробное открытие"),14,900,Cobalt,
                        Modifier.terraceClick(motion){ present(TrialRoute) }.padding(vertical=15.dp))
                }
                CollectionGrid(backdrop, pet, ru) { present(it.name) }
            }
        } else {
            if (book?.readable != false) DropBanner(pet,done,claimed?.edition,book!=null,ru,motion) {
                g.buzz()
                present(TodayRoute)
            }
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                Label("Today",21,900, Ink, Modifier.semantics { heading() })
                Label("$done/${quests.size}",15,900,Soft, Modifier.padding(start=8.dp).weight(1f))
                Row(Modifier.heightIn(min = 48.dp).testTag("quest-album").terraceClick(motion) {
                    g.tickFeedback()
                    albumTab=true
                },verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(3.dp)) {
                    QuestArt(Toy.BOOK,Modifier.size(34.dp))
                    Label("Album",16,900,Cobalt)
                    Symbol(TerraceIcon.NEXT,16,Cobalt,-90f)
                }
            }
            val labels=mapOf("feed" to "Feed ${pet.name}", "pat" to "Pet or shake", "play" to "Play a game",
                "read" to "Win an island game", "scan" to "Solve a Zcash case")
            val art=mapOf("feed" to ("food" to DuoYellowTint), "pat" to ("heart" to DuoRedTint),
                "play" to ("play" to DuoPurpleTint), "read" to ("star" to DuoGreenTint), "scan" to ("scan" to DuoBlueTint))
            Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(10.dp)) {
                quests.entries.sortedBy { it.key in pet.done }.forEach { (id,reward) ->
                    val (icon,tint)=art.getValue(id)
                    key(id) {
                        QuestRow(labels.getValue(id),icon,tint,id in pet.done,reward,ru,motion) {
                            g.tickFeedback()
                            when (id) {
                                "feed", "pat" -> g.page = 0
                                "play" -> g.openArcade()
                                "read" -> g.openDetail()
                                "scan" -> g.visitIsland("case")
                            }
                        }
                    }
                }
            }
        }
      }
    }
}

@Composable
internal fun QuestRow(
    label: String, icon: String, tint: Color, done: Boolean, xp: Int,
    ru: Boolean, motion: Boolean, act: () -> Unit
) {
    val completion = remember { Animatable(if (done && motion) 0f else 1f) }
    LaunchedEffect(done, motion) {
        if (done && motion) completion.animateTo(1f, tween(275, easing = LinearOutSlowInEasing))
        else completion.snapTo(1f)
    }
    val status = if (done) {
        if (ru) "Выполнено" else "Complete"
    } else if (ru) "Осталось выполнить" else "To do"
    val art=when (icon) {
        "food" -> Toy.ORANGE
        "heart" -> Toy.HEART
        "play" -> Toy.PAD
        "chart" -> Toy.WALLET
        else -> Toy.LENS
    }
    val shape=RoundedCornerShape(23.dp)
    val press=remember { MutableInteractionSource() }
    val held by press.collectIsPressedAsState()
    val push by animateFloatAsState(if (held) 1f else 0f, if (!motion) snap() else spring(.61f,640f),label="Quest touch")
    val ink=if(done) Color(0xff606182) else Ink
    val line=if(done) Color(0xffdaede6) else Color(0xffe3e3f4)
    val large=LocalDensity.current.fontScale>1.2f
    Box(Modifier.fillMaxWidth().semantics { stateDescription=status }
        .clickable(press,null,role=Role.Button,onClick=act).background(line,shape).padding(bottom=if(done)1.dp else 3.dp)) {
        Row(Modifier.fillMaxWidth().graphicsLayer { translationY=push*2.dp.toPx() }
            .background(if(done) Color(0xfff3fcf8) else Paper,shape)
            .border(1.4.dp,line,shape).heightIn(min=71.dp)
            .padding(start=10.dp,end=15.dp,top=7.dp,bottom=7.dp),
            horizontalArrangement=Arrangement.spacedBy(10.dp),verticalAlignment=Alignment.CenterVertically) {
            Box(Modifier.size(53.dp).background(if(done) Paper else tint,RoundedCornerShape(17.dp)),
                contentAlignment=Alignment.Center) {
                QuestArt(art,Modifier.size(53.dp).graphicsLayer {
                    rotationZ= -11f*push
                    scaleX=1.04f+.10f*push
                    scaleY=scaleX
                })
            }
            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(3.dp)) {
                Label(label,17,900,ink)
                if(large && !done) Label("+$xp XP",14,900,Cobalt)
            }
            if (done) Canvas(Modifier.size(28.dp)) {
                val v = completion.value
                val w = size.width
                val c = Offset(.74f*w,.337f*w)
                val a = Offset(.257f*w,.50f*w)
                val b = Offset(.44f*w,.676f*w)
                drawCircle(Color(0xff13bd83),w*.5f)
                val stroke=w*.109f
                drawLine(Paper,a,a+(b-a)*(v/.35f).coerceAtMost(1f),stroke,StrokeCap.Round)
                if(v>.35f) drawLine(Paper,b,b+(c-b)*((v-.35f)/.65f),stroke,StrokeCap.Round)
            } else Row(verticalAlignment=Alignment.CenterVertically) {
                if(!large) Label("+$xp XP",14,900,Cobalt,Modifier.padding(end=3.dp))
                Symbol(TerraceIcon.NEXT,15,Cobalt,-90f)
            }
        }
    }
}

/** The counter is capped at the gift goal. The daily checklist still shows every completed quest. */
internal fun giftSegments(completed: Int): Int = completed.coerceIn(0, DropGoal)

@Composable
private fun GiftMeter(count: Int, motion: Boolean, ink: Color) {
    val value = animateFloatAsState(count.toFloat(), if (motion) tween(305) else snap(), label = "Gift stamps")
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.weight(1f).height(13.dp)) {
            val gap = 4.dp.toPx()
            val span = ((size.width - gap * (DropGoal - 1)) / DropGoal).coerceAtLeast(0f)
            val y = size.height
            val radius = CornerRadius(y / 2f)
            repeat(DropGoal) { i ->
                val x = i * (span + gap)
                drawRoundRect(snow.copy(.23f), Offset(x, 0f), Size(span, y), radius)
                val filled = span * (value.value - i).coerceIn(0f, 1f)
                if (filled > 0f) {
                    clipRect(left = x, right = x + filled) {
                        drawRoundRect(Butter, Offset(x, 0f), Size(span, y), radius)
                        val inset = minOf(y * .34f, span * .18f)
                        drawRoundRect(Color(0xffffed93), Offset(x + inset, y * .15f),
                            Size(span - 2 * inset, .29f * y), radius)
                    }
                }
            }
        }
        Label("$count/$DropGoal", 14, 900, ink)
    }
}

@Composable
internal fun DropBanner(
    pet: Pet, completed: Int, collected: Edition?, loaded: Boolean, ru: Boolean,
    motion: Boolean, act: () -> Unit
) {
    val count = giftSegments(completed)
    val ready = loaded && count == DropGoal && collected == null
    val active = loaded && (ready || collected != null)
    val action = if (collected != null) {
        if (ru) "Посмотреть" else "View card"
    } else if (ru) "Открыть" else "Open"
    val press=remember { MutableInteractionSource() }
    val touch=if(active) Modifier.pressMotion(press).clickable(press,null,role=Role.Button,
        onClickLabel=action,onClick=act) else Modifier.semantics(mergeDescendants=true){}
    val large=LocalDensity.current.fontScale>1.18f
    val shape=RoundedCornerShape(28.dp)
    val burst=remember(ready,collected) { Animatable(if(motion)0f else 1f) }
    LaunchedEffect(burst,motion) {
        if(motion) burst.animateTo(1f,tween(1100,easing=LinearEasing)) else burst.snapTo(1f)
    }
    BoxWithConstraints(Modifier.fillMaxWidth().then(touch).clip(shape).background(Color(0xff0638ae))) {
        val w=maxWidth
        val minH=(w*.445f).coerceIn(151.dp,225.dp)
        Box(Modifier.matchParentSize()) {
            Image(painterResource(R.drawable.star_lagoon),null,Modifier.fillMaxSize(),
                alignment=androidx.compose.ui.BiasAlignment(0f,.48f),contentScale=ContentScale.Crop)
            Box(Modifier.matchParentSize().background(Brush.horizontalGradient(listOf(
                Color(0xff251464),Color(0xee352290),Color(0x27232380)))))
            // The unclaimed gift shows the sealed packet. Afterwards show exactly
            // the print in the album, with all four corners inside the banner.
            val cardW=minOf(106.dp,w*.264f)
            Box(Modifier.align(Alignment.CenterEnd).width(w*.46f).fillMaxHeight(),
                contentAlignment=Alignment.Center) {
                Canvas(Modifier.matchParentSize()) {
                    drawCircle(Brush.radialGradient(listOf(Color(0x99ffe392),Color.Transparent),
                        center,size.minDimension*.52f),size.minDimension*.52f)
                }
                val card=Modifier.width(cardW).height(cardW*1.278f).graphicsLayer {
                    val t=burst.value
                    rotationZ=9f-13f*(1f-t)*(1f-t)
                    translationY=(1f-t)*(1f-t)*size.height*.12f
                }
                if(collected!=null) {
                    CollectionCard(collected,pet,ru,{burst.value},{Offset.Zero},
                        card.shadow(7.dp,RoundedCornerShape(14.dp)).clearAndSetSemantics { },tile=true)
                } else FoilWrapper(pet,{0f},card,small=true)
                QuestArt(Toy.STAR,Modifier.align(Alignment.TopEnd).padding(top=10.dp,end=9.dp)
                    .size(w*.081f).rotate(14f))
                QuestArt(Toy.STAR,Modifier.align(Alignment.BottomStart).padding(start=6.dp,bottom=16.dp)
                    .size(w*.063f).rotate(-18f))
            }
        }
        // Keep the text side legible when large type requires a tighter crop.
        Box(Modifier.matchParentSize().background(Brush.horizontalGradient(listOf(
            Color(0x72172072),Color(0x24172072),Color.Transparent),endX=with(LocalDensity.current){(w*.59f).toPx()})))
        Canvas(Modifier.matchParentSize()) {
            val t=burst.value
            for(i in 0..9) {
                val life=((t-i*.036f)*1.56f).coerceIn(0f,1f)
                if(life<=0f || life>=1f) continue
                val a=i*2.4f
                val r=sin(life*3.14159f)*(if(i%3==0)3.8f else 2.4f)*density
                val c=Offset(size.width*(.793f+sin(a)*life*.23f),size.height*(.83f-(.2f+i%4*.18f)*life))
                drawLine(MoonMilk,c-Offset(0f,2f*r),c+Offset(0f,2f*r),r,StrokeCap.Round)
                drawLine(Butter,c-Offset(r,0f),c+Offset(r,0f),r,StrokeCap.Round)
            }
        }
        Column(Modifier.width(w*(if(large).53f else .49f)).heightIn(min=minH)
            .padding(start=18.dp,end=5.dp,top=15.dp,bottom=16.dp),
            verticalArrangement=Arrangement.spacedBy(9.dp,Alignment.CenterVertically)) {
            Label(if(ru) "Подарок дня" else "Daily drop",if(large)18 else 23,900,snow)
            when {
                !loaded -> Label("Loading…",14,800,MoonMilk)
                collected!=null -> Label(collected.title(ru)+if(ru)" · В альбоме" else " · Saved",14,900,MoonMilk)
                else -> {
                    if(!ready) Label(if(ru)"Выполни 3 задания" else "Finish 3 quests",14,800,snow)
                    GiftMeter(count,motion,snow)
                }
            }
            if(active) GiftAction(action,ready,motion,press)
        }
    }
}

/** One focus target for the whole banner. The drawn face follows the same press as the cover. */
@Composable
private fun GiftAction(text: String, ready: Boolean, motion: Boolean, source: MutableInteractionSource) {
    val held by source.collectIsPressedAsState()
    val pulse = remember { Animatable(1f) }
    LaunchedEffect(ready, motion) {
        pulse.snapTo(1f)
        if (ready && motion) {
            pulse.animateTo(1.045f, tween(158))
            pulse.animateTo(1f, spring(.42f, 420f))
        }
    }
    val depression = animateFloatAsState(if (held && motion) 1f else 0f,
        if (!motion) snap() else if (held) tween(56) else spring(.61f, 640f), label = "Gift press")
    val shape = RoundedCornerShape(16.dp)
    Box(Modifier.graphicsLayer {
        scaleX = if (held || !motion) 1f else pulse.value
        scaleY = scaleX
    }.drawBehind {
        val lip = 4.dp.toPx()
        drawRoundRect(DuoYellowEdge, Offset(0f, lip), Size(size.width, size.height - lip),
            CornerRadius(16.dp.toPx()))
    }.padding(bottom = 4.dp).graphicsLayer {
        translationY = 3.6.dp.toPx() * depression.value.coerceIn(0f, 1f)
    }.background(if (held && !motion) DuoYellowEdge else DuoYellow, shape)
        .heightIn(min = 44.dp).padding(horizontal = 24.dp, vertical = 7.dp), contentAlignment = Alignment.Center) {
        Label(text, 14, 900, Ink, center = true)
    }
}

@Composable
internal fun CollectionGrid(album: DropAlbum, pet: Pet, ru: Boolean, inspect: (Edition) -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        val columns = if (LocalDensity.current.fontScale > 1.31f) 2 else 3
        Edition.entries.chunked(columns).forEach { editions ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                editions.forEach { edition ->
                    val copies = album.count(edition)
                    val unlocked = copies > 0
                    val status = if (unlocked) {
                        if (ru) "В альбоме · $copies" else "Collected · $copies"
                    } else if (ru) "Пока нет" else "Not collected"
                    val touch = if (unlocked) {
                        val source = remember { MutableInteractionSource() }
                        Modifier.pressMotion(source).clickable(source, null, role = Role.Button) { inspect(edition) }
                    } else Modifier
                    Column(Modifier.weight(1f).semantics(mergeDescendants = true) { stateDescription = status }
                        .then(touch),
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        CollectionTile(edition, pet, unlocked, ru, Modifier.fillMaxWidth().aspectRatio(.8f))
                        Label(edition.title(ru) + if (copies > 1) " ×$copies" else "", 13, 900,
                            if (unlocked) Ink else Soft, Modifier.padding(top = 4.dp), center = true)
                    }
                }
            }
        }
    }
}

@Composable
private fun CollectionTile(edition: Edition, pet: Pet, unlocked: Boolean, ru: Boolean, modifier: Modifier) {
    if (unlocked) {
        CollectionCard(edition, pet, ru, { 1f }, { Offset.Zero }, modifier, tile = true)
        return
    }
    val shape = RoundedCornerShape(19.dp)
    val tint = edition.deep
    val light = lerp(Paper, edition.light,.24f)
    Box(modifier.clip(shape).background(Brush.linearGradient(listOf(light,lerp(Paper,edition.light,.44f))))
        .border(2.dp,lerp(Paper,edition.light,.37f),shape), contentAlignment=Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
            drawRoundRect(Paper.copy(.62f),Offset(5.dp.toPx(),5.dp.toPx()),
                Size(size.width-10.dp.toPx(),size.height-10.dp.toPx()),CornerRadius(14.dp.toPx()),style=Stroke(1.25.dp.toPx()))
            val r=size.width*.26f
            rotate(18f) {
                for(i in -3..3) for(j in -4..4) {
                    val c=center+Offset(i*r+(j%2)*r*.5f,j*r)
                    drawCircle(Paper.copy(.34f),r*.09f,c)
                }
            }
            drawCircle(edition.light.copy(.19f),r)
            drawCircle(Paper.copy(.57f),r,style=Stroke(1.6.dp.toPx()))
        }
        Label("?",32,900,tint.copy(.80f),Modifier.rotate(-10f))
        Label("№ ${edition.serial}", 10, 900, tint,
            Modifier.align(Alignment.TopStart).padding(start = 10.dp, top = 7.dp))
        Canvas(Modifier.align(Alignment.TopEnd).padding(top = 8.dp, end = 9.dp).size(15.dp)) {
            val u = size.width / 16f
            drawArc(tint, 180f, 180f, false, Offset(4f * u, 2f * u), Size(8f * u, 10f * u),
                style = Stroke(2f * u))
            drawRoundRect(tint, Offset(1.5f * u, 6f * u), Size(13f * u, 9f * u), CornerRadius(3f * u))
            drawCircle(Paper, 1.3f * u, Offset(8f * u, 10.3f * u))
        }
        Label(edition.foil.title(ru), 10, 900, tint, Modifier.align(Alignment.BottomCenter)
            .padding(bottom = 8.dp).background(Paper, CircleShape)
            .padding(horizontal = 8.dp, vertical = 2.dp), center = true)
    }
}

/** A view over lifetime XP. No drop store, day key or second source of progress. */
internal class GrowthHistory(private val pet: Pet) {
    val current = Growth.at(pet.xp)
    val remaining = current.next?.let { current.remaining(pet.xp) }
    val progress = current.next?.let { current.progress(pet.xp) }

    fun caption(ru: Boolean) = when {
        remaining == null -> if (ru) "Все этапы открыты" else "All stages unlocked"
        ru -> "Ещё $remaining XP"
        else -> "$remaining XP to go"
    }

    /** A portrait keeps today's outfit. Looking back never changes the actual pet. */
    fun portrait(age: Growth): Pet? =
        if (age <= current) pet.copy(xp = age.xp) else null
}

private val SeaGlass = DuoGreenTint
private val Pine = Color(0xff0d604e)
private val PhotoBlue = Color(0xfface1ff)

@Composable
internal fun GrowthAlbum(pet: Pet, ru: Boolean, motion: Boolean, tick: () -> Unit) {
    val history = remember(pet) { GrowthHistory(pet) }
    var open by rememberSaveable { mutableStateOf(false) }
    // Returning from Feed can change age without leaving the Quests composition.
    // Only the disclosure survives a new milestone. A portrait is a temporary preview.
    var memory by remember(history.current) { mutableStateOf<Growth?>(null) }
    val press = remember { MutableInteractionSource() }
    val transition = remember { MutableTransitionState(open) }.also { it.targetState = open }
    val reveal = remember { BringIntoViewRequester() }
    var showOnTap by remember { mutableStateOf(false) }
    LaunchedEffect(open) {
        if (open && showOnTap) {
            snapshotFlow { transition.isIdle && transition.currentState }.first { it }
            showOnTap = false
            reveal.bringIntoView()
        }
    }
    val fraction by animateFloatAsState(if (open) 1f else 0f,
        tween(if (motion) 215 else 0), label = "Open growth album")
    val disclosure = if (ru) {
        if (open) "Развёрнуто" else "Свёрнуто"
    } else if (open) "Expanded" else "Collapsed"
    DuoCard(Modifier.fillMaxWidth().bringIntoViewRequester(reveal), r = 22, lipDp = 3) {
        Column(Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth().terracePress(press, motion, .965f)
                .semantics { stateDescription = disclosure }
                .clickable(press, null, role = Role.Button,
                    onClickLabel = if (ru) {
                        if (open) "Свернуть хронологию" else "Показать хронологию"
                    } else if (open) "Hide timeline" else "Show timeline") {
                    tick()
                    memory = null
                    showOnTap = !open
                    open = !open
                }
                .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                GrowthPrint(pet) { fraction }
                Column(Modifier.weight(1f)) {
                    Label(if (ru) "Альбом роста" else "Growth album", 13, 900, Pine)
                    Label(history.current.title(ru), 19, 900)
                    Label(history.caption(ru), 13, 800, Pine)
                    history.progress?.let { stageProgress ->
                        val filled by key(history.current) {
                            animateFloatAsState(stageProgress, tween(if (motion) 280 else 0), label = "XP in stage")
                        }
                        DuoProgressBar(filled, Modifier.padding(top = 6.dp), height = 11.dp)
                    }
                }
                Box(Modifier.size(32.dp).background(DuoBlueTint, CircleShape), contentAlignment = Alignment.Center) {
                    MarketChevron { fraction }
                }
            }
            AnimatedVisibility(transition,
                enter = if (motion) expandVertically(tween(244)) + fadeIn(tween(148)) else EnterTransition.None,
                exit = if (motion) shrinkVertically(tween(204)) + fadeOut(tween(118)) else ExitTransition.None) {
                Column(Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, bottom = 8.dp)
                    .clip(RoundedCornerShape(19.dp)).background(DuoSurface).padding(vertical = 5.dp)) {
                    if (pet.xp == 0) Label(if (ru) "Накорми и погладь" else "Feed and pet Pip",
                        14, 900, Pine, Modifier.padding(start = 16.dp, top = 6.dp, bottom = 2.dp))
                    Growth.entries.forEach { age ->
                        GrowthRow(history, age, memory == age, ru, motion, reveal) {
                            tick()
                            memory = if (memory == age) null else age
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GrowthPrint(pet: Pet, fraction: () -> Float) {
    val print = RoundedCornerShape(11.dp)
    Box(Modifier.size(65.dp), contentAlignment = Alignment.Center) {
        Box(Modifier.size(55.dp, 60.dp).rotate(10f).background(Butter, print))
        Box(Modifier.graphicsLayer { rotationZ = -7f + 7f * fraction() }
            .clip(print).background(snow).border(2.dp, DuoBorder, print).padding(4.dp, 4.dp, 4.dp, 8.dp)) {
            Box(Modifier.clip(RoundedCornerShape(8.dp)).background(PhotoBlue)) {
                key(Growth.at(pet.xp)) { Still(pet, 51) }
            }
        }
        Box(Modifier.align(Alignment.BottomEnd).rotate(12f)) { Glyph("star", 21) }
    }
}

@Composable
private fun GrowthRow(
    history: GrowthHistory, age: Growth, enlarged: Boolean, ru: Boolean, motion: Boolean,
    album: BringIntoViewRequester, preview: () -> Unit
) {
    val portrait = history.portrait(age)
    val zoom = remember { MutableTransitionState(false) }.also { it.targetState = enlarged }
    val frame = remember { BringIntoViewRequester() }
    LaunchedEffect(enlarged) {
        if (enlarged) {
            snapshotFlow { zoom.isIdle && zoom.currentState }.first { it }
            album.bringIntoView()
            // In landscape the whole album can be taller than the available space.
            frame.bringIntoView()
        }
    }
    val past = age < history.current
    val current = age == history.current
    val title = age.title(ru)
    val hint = when {
        current -> if (ru) "Сейчас" else "Current"
        past && enlarged -> if (ru) "Свернуть" else "Close"
        past -> if (ru) "Смотреть" else "View"
        else -> if (ru) "Впереди" else "Locked"
    }
    val press = remember { MutableInteractionSource() }
    val touch = if (past) Modifier.terracePress(press, motion, .975f)
        .semantics { stateDescription = if (ru) {
            if (enlarged) "Воспоминание открыто" else "Воспоминание"
        } else if (enlarged) "Memory open" else "Memory" }
        .clickable(press, null, role = Role.Button, onClickLabel = hint, onClick = preview)
        else Modifier
    val color = when {
        current -> Pine
        past -> Ink
        else -> Soft
    }
    Column(Modifier.fillMaxWidth().bringIntoViewRequester(frame).padding(horizontal = 6.dp)
        .clip(RoundedCornerShape(14.dp))
        .background(if (current) SeaGlass.copy(.47f) else Color.Transparent)
        .semantics(mergeDescendants = true) {}.then(touch)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 62.dp).padding(horizontal = 9.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.size(51.dp).clip(CircleShape)
                .background(when {
                    current -> Mint
                    past -> PhotoBlue
                    else -> Color(0xffedf1f8)
                }), contentAlignment = Alignment.Center) {
                if (portrait != null) {
                    Still(portrait, 48)
                } else {
                    val silhouette = pipPortrait(Pet(xp = age.xp), Mood.BREEZE, 116)
                    if (silhouette != null) Image(silhouette, null, Modifier.size(50.dp),
                        colorFilter = ColorFilter.tint(Soft.copy(.54f)))
                }
            }
            Column(Modifier.weight(1f)) {
                Label(title, 16, 900, color)
                Label("${age.xp} XP", 13, 800, Soft)
            }
            val tag = when {
                current -> DuoGreen
                past -> DuoBlue
                else -> DuoSurface
            }
            val text = when {
                current -> GiftInk
                past -> Color(0xff072e4a)
                else -> Soft
            }
            Label(hint, 12, 900, text, Modifier.background(tag, CircleShape)
                .padding(horizontal = 9.dp, vertical = 6.dp))
        }
        AnimatedVisibility(zoom,
            enter = if (motion) expandVertically(tween(218)) + fadeIn(tween(160)) else EnterTransition.None,
            exit = if (motion) shrinkVertically(tween(180)) + fadeOut(tween(110)) else ExitTransition.None) {
            if (portrait != null) GrowthPhoto(portrait)
        }
    }
}

/** Line up the original terrace rug and the soles in Still, including on wide screens. */
@Composable
private fun GrowthPhoto(pet: Pet) {
    val floor = rememberTerraceArt()?.floor
    Box(Modifier.fillMaxWidth().padding(start = 9.dp, end = 9.dp, bottom = 8.dp)
        .clip(RoundedCornerShape(15.dp)).background(PhotoBlue), contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
            if (floor != null) {
                val h = (size.width * floor.height / floor.width).roundToInt()
                val y = (size.height * .86f - h * .58f).roundToInt()
                drawImage(floor, dstOffset = IntOffset(0, y), dstSize = IntSize(size.width.roundToInt(), h))
            }
            val span = size.height * .53f
            drawOval(Ink.copy(.12f), Offset(center.x - span / 2f, size.height * .84f),
                Size(span, size.height * .095f))
        }
        Still(pet, 151)
        Box(Modifier.align(Alignment.TopEnd).padding(10.dp).rotate(12f)) { Glyph("star", 24) }
    }
}
