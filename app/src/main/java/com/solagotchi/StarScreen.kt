package com.solagotchi

import android.view.KeyEvent as AndroidKey
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.isActive
import kotlinx.coroutines.delay
import kotlin.math.*

private val PaleStar = Color(0xffc6cafa)
private val Indigo = Color(0xff343868)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun StarScreen(g: Garden, height: Dp) {
    val game = g.game
    val state = game.state
    val playing = state == RoundState.Playing
    val owner = LocalLifecycleOwner.current
    val motion = systemMotionEnabled()
    var rules by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    val back = {
        if (g.active) game.pause() else g.leaveGame()
    }
    BackHandler(rules) { rules = false }
    LifecycleResumeEffect(game) {
        onPauseOrDispose { game.pause() }
    }
    LaunchedEffect(owner, state, game.run) {
        if (!playing) return@LaunchedEffect
        focus.requestFocus()
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var last = withFrameNanos { it }
            while (isActive && g.active) {
                val now = withFrameNanos { it }
                g.advance((now - last) * 1e-9)
                last = now
            }
        }
    }
    val go = {
        if (game.state == RoundState.Paused) game.resume() else g.start()
    }
    val controls = Modifier.fillMaxSize().testTag("star-game")
        .onPreviewKeyEvent {
            if (!g.active || it.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
            when (it.nativeKeyEvent.keyCode) {
                AndroidKey.KEYCODE_DPAD_LEFT -> game.move(-1)
                AndroidKey.KEYCODE_DPAD_RIGHT -> game.move(1)
                AndroidKey.KEYCODE_SPACE -> game.pause()
                else -> return@onPreviewKeyEvent false
            }
            true
        }.focusRequester(focus).focusable(playing)
    BoxWithConstraints(controls) {
        val width = maxWidth
        val wide = width > height
        val small = height < 660.dp || LocalDensity.current.fontScale > 1.18f
        val header: @Composable () -> Unit = {
            Column {
                GameBar(g, state, back) {
                    if (playing) game.pause() else rules = true
                }
                Canvas(Modifier.fillMaxWidth().height(6.dp).graphicsLayer()) {
                    if (playing || state == RoundState.Paused) {
                        val t = 1f - game.frame.elapsed / StarSeconds
                        val left = 5.dp.toPx()
                        val span = size.width - 2 * left
                        val weight = 4.dp.toPx()
                        val start = Offset(left, center.y)
                        drawLine(Indigo, start, Offset(left + span, center.y), weight, StrokeCap.Round)
                        drawLine(if (t > .25f) SeaMint else Butter, start,
                            Offset(left + span * t, center.y), weight, StrokeCap.Round)
                    }
                }
            }
        }
        val footer: @Composable () -> Unit = {
            GameControls(g, state, small, go)
        }
        if (wide) {
            Row(Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                NightField(g, motion, Modifier.weight(1f).fillMaxHeight())
                Column(Modifier.width((width * .4f).coerceIn(268.dp, 364.dp))
                    .fillMaxHeight().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.SpaceBetween) {
                    header()
                    footer()
                }
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                Box(Modifier.padding(horizontal=16.dp)) { header() }
                NightField(g, motion, Modifier.weight(1f).fillMaxWidth())
                Box(Modifier.padding(horizontal=18.dp)) { footer() }
            }
        }
    }
    if (rules) ModalBottomSheet(
        onDismissRequest = { rules = false }, containerColor = Paper, contentColor = Ink,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
            .padding(start = 22.dp, end = 22.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Label(g.l("How to catch stars", "Как ловить звёзды"), 24, 900)
            Label(g.l("Drag, tap the sky, hold an arrow or tilt your phone. You have 20 seconds.",
                "Веди пальцем, жми на стрелки или наклоняй телефон. У тебя 20 секунд."), 16)
            Row(horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) {
                QuestArt(Toy.STAR,Modifier.size(35.dp))
                Label(g.l("Star · 1 point", "Звезда · 1 очко"))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) {
                QuestArt(Toy.GEM,Modifier.size(35.dp))
                Label(g.l("Crystal · 3 points", "Кристалл · 3 очка"))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) {
                QuestArt(Toy.MAGNET,Modifier.size(35.dp))
                Label("Catch 3 in a row to charge a magnet. It pulls in one near miss.")
            }
            Label(g.l("Score 3 points and finish the round for today’s quest.",
                "Для задания дня набери 3 очка и закончи раунд."), 15)
            Key(g.l("Got it", "Понятно"), Mint, Modifier.fillMaxWidth()) { rules = false }
        }
    }
}

private fun StarSession.move(sign: Int) = steer(run.player + .175f * sign, false)

@Composable
private fun RoundIcon(name: String, tag: String, click: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val down by source.collectIsPressedAsState()
    Box(Modifier.size(48.dp).pressMotion(source).clip(CircleShape)
        .background(if (down) Cobalt else Indigo).testTag("star-$tag")
        .semantics { contentDescription = name }
        .clickable(source, null, role = Role.Button, onClick = click), contentAlignment = Alignment.Center) {
        when (tag) {
            "help" -> Label("?", 20, 900, snow, Modifier.clearAndSetSemantics {})
            "pause" -> Canvas(Modifier.size(20.dp)) {
                for (fraction in listOf(.32f, .68f)) {
                    val x = size.width * fraction
                    drawLine(snow, Offset(x, size.height * .18f), Offset(x, size.height * .82f),
                        size.width * .19f, StrokeCap.Round)
                }
            }
            else -> Arrow(-1)
        }
    }
}

@Composable
private fun Arrow(sign: Int) {
    Canvas(Modifier.size(24.dp)) {
        val mid = center
        val x = size.width * .335f * sign
        val y = size.height * .28f
        val tip = mid + Offset(x, 0f)
        val stem = mid - Offset(x, 0f)
        val weight = size.width * .116f
        drawLine(snow, stem, tip, weight, StrokeCap.Round)
        drawLine(snow, mid + Offset(x * .16f, -y), tip, weight, StrokeCap.Round)
        drawLine(snow, mid + Offset(x * .16f, y), tip, weight, StrokeCap.Round)
    }
}

@Composable
private fun GameBar(g: Garden, state: RoundState, back: () -> Unit, action: () -> Unit) {
    val live = state == RoundState.Playing
    val game = g.game
    Row(Modifier.fillMaxWidth().heightIn(min = 60.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        val leave = if(game.from==ArcadePage) "Back to games" else if (game.from == 3) g.l("Back to quests", "К заданиям") else g.l("Go home", "Домой")
        if (live) {
            Row(Modifier.weight(1f).padding(start = 6.dp).testTag("star-score")
                .clearAndSetSemantics {
                    contentDescription = g.l("Score ${game.score}", "Очки ${game.score}")
                }, verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                QuestArt(Toy.STAR,Modifier.size(34.dp))
                Label(game.score.toString(), 24, 900, MoonMilk)
            }
            val seconds = game.seconds
            Label(g.l("$seconds s", "$seconds с"), 20, 900, if (seconds <= 5) Butter else snow,
                Modifier.weight(1f).testTag("star-time"), center = true)
            if ("play" !in g.p.done) {
                val n=min(StarGoal,game.score)
                Column(Modifier.weight(.74f).clearAndSetSemantics {
                    contentDescription=if(n==StarGoal) "Finish the round for quest XP" else "Daily quest $n of $StarGoal"
                },horizontalAlignment=Alignment.CenterHorizontally) {
                    Label("Quest",11,900,if (n==StarGoal) SeaMint else PaleStar)
                    Row(Modifier.padding(top=4.dp),horizontalArrangement=Arrangement.spacedBy(3.dp)) {
                        repeat(StarGoal) { i ->
                            Box(Modifier.size(11.dp,6.dp).background(if(i<n) SeaMint else Indigo,CircleShape))
                        }
                    }
                }
            } else Spacer(Modifier.weight(.47f))
        } else {
            RoundIcon(leave, "leave", back)
            val title = when (state) {
                RoundState.Paused -> g.l("Paused", "Пауза")
                RoundState.Result -> if (game.record) "New best!" else "Time’s up"
                else -> "Best  ${g.p.high}"
            }
            Label(title, 21, 900, snow, Modifier.weight(1f).semantics { heading() }, center = true)
        }
        if (live) RoundIcon(g.l("Pause", "Пауза"), "pause", action)
        else RoundIcon(g.l("How to play", "Как играть"), "help", action)
    }
}

@Composable
private fun NightField(g: Garden, motion: Boolean, modifier: Modifier) {
    val game = g.game
    val state = game.state
    val playing = state == RoundState.Playing
    Box(modifier.clipToBounds().testTag("star-field")) {
        val fill = Modifier.matchParentSize()
        Habitat(g, fill, Mood.BREEZE, game = true)
        when(state) {
            RoundState.Playing -> if(motion) CatchPoints(game,fill)
            RoundState.Result -> Splash(game, motion, fill, true)
            RoundState.Ready -> Splash(game, motion, fill, false)
            RoundState.Paused -> {
                Box(fill.background(MidnightSea.copy(.23f)))
                Label("${game.score} pts  ·  ${game.seconds} s",21,900,MoonMilk,
                    Modifier.align(Alignment.Center).background(MidnightSea.copy(.85f),CircleShape)
                        .padding(horizontal=19.dp,vertical=12.dp))
            }
        }

    }
}

@Composable
private fun CatchPoints(game: StarSession, modifier: Modifier) {
    val hit = game.run.lastCatch
    if (game.score == 0 || hit == null) return
    BoxWithConstraints(modifier) {
        val badge=if(hit.pulled)74.dp else 42.dp
        val x = (maxWidth * hit.x - badge/2).coerceIn(4.dp, maxOf(4.dp,maxWidth - badge-4.dp))
        val y = maxHeight * (min(game.run.crown,hit.y) - .10f)
        Label(if(hit.pulled)"Save +${hit.points}" else "+${hit.points}", if(hit.pulled)14 else 18, 900, if(hit.pulled) Color(0xffff99e2) else if (hit.bonus) SeaMint else MoonMilk,
            Modifier.offset(x, y).graphicsLayer {
                val t = ((game.frame.elapsed - hit.caughtAt) / .52f).coerceIn(0f, 1f)
                alpha = minOf(1f, (1f - t) * 3f)
                translationY = -28.dp.toPx() * (2f - t) * t
            }.background(MidnightSea.copy(.74f), CircleShape).width(badge)
                .clearAndSetSemantics {}, center = true)
    }
}

@Composable
private fun GameControls(
    g: Garden, state: RoundState, small: Boolean, go: () -> Unit
) {
    val game = g.game
    val playing = state == RoundState.Playing
    val gap = if (small) 7.dp else 12.dp
    val complete = "play" in g.p.done
    val motion = systemMotionEnabled()
    Column(Modifier.fillMaxWidth().padding(vertical = gap),verticalArrangement=Arrangement.spacedBy(gap),
        horizontalAlignment=Alignment.CenterHorizontally) {
        when(state) {
            RoundState.Ready -> {
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,
                    horizontalArrangement=Arrangement.SpaceEvenly) {
                    Prize(Toy.STAR,"+1")
                    Prize(Toy.GEM,"+3")
                    Prize(Toy.MAGNET,"3 in a row")
                }
                Label(if(complete) "Drag or tilt to catch" else "Drag or tilt · Score 3 for +${quests.getValue("play")} XP",
                    if(small)14 else 15,800,PaleStar,center=true)
            }
            RoundState.Result -> {
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceEvenly) {
                    Prize(Toy.STAR,"Best ${g.p.high}")
                    Prize(Toy.MAGNET,"${game.run.chain.saves} saved")
                }
                when {
                    game.earned>0 -> Label("Quest complete  +${game.earned} XP",16,900,SeaMint)
                    !complete -> Label("Score 3 for today’s quest",15,800,PaleStar)
                    else -> Label("Daily quest complete",15,800,SeaMint)
                }
            }
            else -> MagnetBar(game,small)
        }
        if (playing) {
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                for (direction in listOf(-1, 1)) {
                    val name = if (direction < 0) "Move left" else "Move right"
                    val source = remember { MutableInteractionSource() }
                    val down by source.collectIsPressedAsState()
                    // A short tap stays a single step, including TalkBack activation.
                    // Once held, integrate travel against the frame clock until release.
                    var travelling by remember { mutableStateOf(false) }
                    LaunchedEffect(down, game.run) {
                        if (!down) return@LaunchedEffect
                        travelling=false
                        delay(155)
                        val round=game.run
                        travelling=true
                        g.tickFeedback()
                        try {
                            var last=withFrameNanos { it }
                            while(isActive && g.active) {
                                val now=withFrameNanos { it }
                                val dt=((now-last)*1e-9f).coerceIn(0f,.05f)
                                game.steer(round.player+direction*dt*1.24f,true)
                                last=now
                            }
                        } finally {
                            round.release()
                        }
                    }
                    val shape=RoundedCornerShape(21.dp)
                    Box(Modifier.weight(1f).height(if(small) 51.dp else 59.dp).pressMotion(source)
                        .background(Color(0xff3334a1),shape).padding(bottom=if(down) 1.dp else 4.dp)
                        .clip(shape).background(Brush.verticalGradient(listOf(Color(0xff7865f3),Color(0xff5846dc))))
                        .semantics { contentDescription = name }
                        .clickable(source,null,role=Role.Button) {
                            if(!travelling) {
                                game.move(direction)
                                g.tickFeedback()
                            }
                            travelling=false
                        },contentAlignment=Alignment.Center) { Arrow(direction) }
                }
            }
        } else {
            val action = when (state) {
                RoundState.Paused -> "Resume"
                RoundState.Result -> "Play again"
                else -> "Start"
            }
            val source=remember { MutableInteractionSource() }
            val down by source.collectIsPressedAsState()
            val shape=RoundedCornerShape(22.dp)
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(10.dp),
                verticalAlignment=Alignment.CenterVertically) {
                if(state==RoundState.Result && (game.from==3 || game.earned>0 || g.arcadeOrigin==3)) {
                    Row(Modifier.heightIn(min=57.dp).terraceClick(motion) { g.leaveGame(); g.page=3 }
                        .background(Indigo,shape).padding(horizontal=13.dp,vertical=10.dp),
                        verticalAlignment=Alignment.CenterVertically) {
                        Label("Quests",16,900,snow)
                    }
                }
                Box(Modifier.weight(1f).heightIn(min=if(small)53.dp else 62.dp).pressMotion(source)
                    .testTag("star-start").clickable(source,null,role=Role.Button,onClick=go)
                    .background(Color(0xffeb8816),shape).padding(bottom=if(down)1.dp else 5.dp)
                    .clip(shape).background(Brush.verticalGradient(listOf(Color(0xffffe764),Color(0xffffc422)))),
                    contentAlignment=Alignment.Center) {
                    Row(Modifier.padding(vertical=9.dp),verticalAlignment=Alignment.CenterVertically,
                        horizontalArrangement=Arrangement.spacedBy(7.dp)) {
                        Symbol(TerraceIcon.PLAY,20,MidnightSea)
                        Label(action,19,900,MidnightSea)
                        if(state==RoundState.Ready) Label("·  ${StarSeconds}s",17,900,MidnightSea)
                    }
                }
            }
        }
    }
}

@Composable
private fun Prize(art:Toy, text:String) {
    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(4.dp),
        modifier=Modifier.semantics(mergeDescendants=true) {
            contentDescription=when(art){Toy.MAGNET->"Magnet";Toy.GEM->"Crystal";else->"Star"}
        }) {
        QuestArt(art,Modifier.size(32.dp))
        Label(text,15,900,snow)
    }
}

@Composable
private fun MagnetBar(game:StarSession,small:Boolean) {
    val charged=game.charge==MagnetGoal
    val pink=Color(0xffff86cb)
    val t by animateFloatAsState(if(charged)1f else 0f,spring(.5f,500f),label="Magnet charge")
    Row(Modifier.fillMaxWidth().padding(horizontal=6.dp).semantics(mergeDescendants=true) {
        stateDescription=if(charged) "Magnet charged" else "Magnet ${game.charge} of $MagnetGoal"
    },verticalAlignment=Alignment.CenterVertically, horizontalArrangement=Arrangement.spacedBy(7.dp)) {
        QuestArt(Toy.MAGNET,Modifier.size(if(small)30.dp else 36.dp).graphicsLayer {
            rotationZ= -18f*t
            scaleX=1f+t*.18f
            scaleY=scaleX
        })
        Row(horizontalArrangement=Arrangement.spacedBy(4.dp)) {
            repeat(MagnetGoal) { i ->
                val fill by animateFloatAsState(if(game.charge>i)1f else 0f,tween(120),label="Magnet light")
                Box(Modifier.size(if(small)15.dp else 21.dp,10.dp).background(lerp(Indigo,pink,fill),CircleShape))
            }
        }
        if(charged) Label("Ready",if(small)13 else 15,900,pink)
        Spacer(Modifier.weight(1f))
        val hint=when {
            game.combo>0 -> "Streak ${game.combo}"
            charged -> "Magnet on"
            else -> "Catch 3 in a row"
        }
        Label(hint,if(small)13 else 15,900,if(game.combo>=3)SeaMint else PaleStar)
    }
}

@Composable
private fun Splash(session:StarSession, motion:Boolean, modifier:Modifier, result:Boolean) {
    val enter=remember(result,motion) { Animatable(if(motion)0f else 1f) }
    LaunchedEffect(enter) { if(motion) enter.animateTo(1f,spring(.57f,175f)) }
    val score=session.score
    val sheet=toySheet()
    val celebrate=result && motion && (session.earned>0 || session.record)
    val confetti=remember(celebrate) { Animatable(0f) }
    LaunchedEffect(confetti) {
        if(celebrate) confetti.animateTo(1f,tween(1750,delayMillis=170,easing=LinearEasing))
    }
    BoxWithConstraints(modifier.clearAndSetSemantics {
        contentDescription=if(result) "Score $score out of 32. Longest streak ${session.run.best}" else "Star Catch"
        if(result) liveRegion=LiveRegionMode.Polite
    }) {
        val unit=minOf(maxWidth,maxHeight*.84f,464.dp)
        val scale=LocalDensity.current.fontScale
        val at=maxHeight*.221f
        val textSize=(unit.value*.16f/scale).roundToInt().coerceAtLeast(10)
        val title=if(result) score.toString() else "Star"
        val bottom=if(result) "Best streak  ${session.run.best}" else "Catch"
        Canvas(Modifier.matchParentSize().graphicsLayer()) {
            val t=enter.value
            val u=unit.toPx()
            val w=size.width
            val y=at.toPx()
            for(i in 0..5) {
                val right=i%2==1
                val side=if(right)1f else -1f
                val f=if(i<2).19f else if(i<4).105f else .076f
                val x=w*.5f+side*u*(if(i<2).33f else if(i<4).258f else .40f)*t
                val p=Offset(x, y+u*when(i) { 0->-.035f; 1->.072f; 2->.207f; 3->-.126f; 4->.119f; else->-.035f })
                rotate(side*(t*43f-25f),p) {
                    toy(sheet,if(i==1 || i==2)Toy.GEM else Toy.STAR,p,u*f*t)
                }
            }
        }
        if(celebrate) Canvas(Modifier.matchParentSize()) {
            val t=confetti.value
            for(i in 0..35) {
                val u=(t*1.18f-(i%6)*.035f).coerceIn(0f,1f)
                if(u<=0f || u>=1f) continue
                val side=if(i%2==0) 1f else -1f
                val amp=.21f+(.26f*(i*31%41)/41)
                val x=center.x+side*size.width*(amp*(1f-u)+.55f*u+.044f*sin(u*9f+i))
                val y=size.height*(.31f-(.55f+i%9*.092f)*u+1.90f*u*u)
                val a=9f*u+i*4.62f
                val v=Offset(sin(a),cos(a))*(size.minDimension*.013f)
                val tint=when(i%4) {0->Butter;1->SeaMint;2->Pink;else->MoonMilk}
                drawLine(tint,Offset(x,y)-v,Offset(x,y)+v,size.minDimension*.011f,
                    StrokeCap.Round,alpha=min(1f,(1f-u)*3f))
            }
        }
        Column(Modifier.align(Alignment.TopCenter).offset(y=at-unit*.178f)
            .graphicsLayer {
                val t=enter.value
                rotationZ=if(result) 0f else -5f-(1f-t)*10f
                scaleX=.48f+t*.52f
                scaleY=scaleX
                alpha=t.coerceIn(0f,1f)
            },horizontalAlignment=Alignment.CenterHorizontally) {
            Marquee(title,if(result) (textSize*1.26f).roundToInt() else textSize,Color(0xffffdf4d),unit)
            if(result) Label(bottom,(textSize*.28f).roundToInt().coerceAtLeast(10),900,MoonMilk,
                Modifier.background(MidnightSea.copy(.65f),CircleShape).padding(horizontal=14.dp,vertical=5.dp))
            else Marquee(bottom,textSize,snow,unit,Modifier.offset(y=unit*(-.051f)))
        }
    }
}

@Composable
private fun Marquee(text:String, size:Int, color:Color, unit:Dp, modifier:Modifier=Modifier) {
    Box(modifier) {
        Label(text,size,900,Color(0xff241052),Modifier.offset(y=unit*.023f))
        Label(text,size,900,if(color==snow)Color(0xff7997ff) else Color(0xffff8d15),Modifier.offset(y=unit*.012f))
        Label(text,size,900,color)
    }
}
