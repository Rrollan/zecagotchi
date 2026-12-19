package com.solagotchi

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*

@Composable internal fun PracticeLink(g:Garden) {
    Row(Modifier.fillMaxWidth().heightIn(min=58.dp).clip(RoundedCornerShape(19.dp))
        .background(Brush.horizontalGradient(listOf(Color(0xff16153f),Color(0xff433095))))
        .terraceClick(systemMotionEnabled()){g.buzz();g.panel="pay-practice"}.padding(horizontal=14.dp),
        verticalAlignment=Alignment.CenterVertically) {
        Image(androidx.compose.ui.res.painterResource(R.drawable.cheeky_badge),null,
            Modifier.size(42.dp).clip(CircleShape).background(Color(0xffbfaaff)))
        Label("Try a demo transfer",16,900,snow,Modifier.weight(1f).padding(start=12.dp))
        Symbol(TerraceIcon.NEXT,18,snow,-90f)
    }
}

@Composable fun Settings(g: Garden) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Label(g.l("Settings", "Настройки"), 26, 900, Ink, Modifier.weight(1f))
        Box(
            Modifier.size(48.dp).clip(CircleShape).background(DuoSurface).border(2.dp, DuoBorder, CircleShape)
                .semantics { contentDescription = g.l("Close", "Закрыть") }
                .clickable(role = Role.Button) { g.panel = "" }, contentAlignment = Alignment.Center
        ) {
            Symbol(TerraceIcon.NEXT, 20, Ink)
        }
    }

    var name by remember { mutableStateOf(g.p.name) }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            name, { name = it.filter { c -> c.isLetterOrDigit() || c == ' ' }.take(9) }, Modifier.weight(1f),
            label = { Text(g.l("Pet name", "Имя")) }, singleLine = true, shape = RoundedCornerShape(16.dp)
        )
        Key(g.l("Save", "Сохранить"), Cobalt) { if (name.isNotBlank()) { g.save(g.p.copy(name = name.trim())); g.panel = "" } }
    }
    DuoCard(Modifier.fillMaxWidth(), snow, DuoBorder, DuoBorder, r = 20, lipDp = 3) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp)) {
            Option(g.l("Haptics", "Вибрация"), g.haptics) { g.haptics = it; g.prefs.edit().putBoolean("haptics", it).apply(); g.buzz() }
            Spacer(Modifier.fillMaxWidth().height(1.dp).background(DuoBorder))
            Option("Pip alerts", g.alerts) { g.host.setAlerts(it) }
            Option(g.l("Night sky", "Ночное небо"), g.p.night) { g.save(g.p.copy(night = it)); g.note = "" }
        }
    }
    Key(if (g.finding) g.l("Looking…", "Определяю…") else g.l("Match my local sky", "Определить день или ночь"), Purple, Modifier.fillMaxWidth(), icon = "moon") { if (!g.finding) g.host.locate() }
    if (g.note != "") Label(g.note, 14, 900)
    Label(
        g.l(
            "Optional approximate location is used once on this device to estimate sunlight. Coordinates are never saved or sent by Zecagotchi.",
            "Примерное местоположение нужно один раз для расчёта освещённости. Zecagotchi не сохраняет и не отправляет координаты."
        ), 13, 700, Soft
    )
    Key(g.l("Widgets","Виджеты"),DuoPurpleTint,Modifier.fillMaxWidth(),icon="home"){ g.panel="widgets" }
    Key(g.l("Preview moods", "Примерить погоду"), Butter, Modifier.fillMaxWidth(), icon = "star") { g.panel = "preview" }
    Label(
        g.l(
            "Android checks for widget and alert updates about every 30 minutes.",
            "Android обновляет виджет и проверяет уведомления примерно раз в полчаса."
        ), 14, 700, Soft
    )
}

@Composable fun Option(s: String, on: Boolean, change: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
            .toggleable(value = on, role = Role.Switch, onValueChange = change).padding(horizontal = 4.dp)
            .heightIn(min = 50.dp), verticalAlignment = Alignment.CenterVertically
    ) {
        Label(s, 16, 800, modifier = Modifier.weight(1f))
        Switch(
            checked = on,
            onCheckedChange = null,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = Cobalt,
                uncheckedThumbColor = Color.White,
                uncheckedTrackColor = DuoBorderDark,
                uncheckedBorderColor = DuoBorderDark
            )
        )
    }
}

@Composable fun PreviewWeather(g: Garden) {
    var mood by remember { mutableStateOf(Mood.SUN) }
    Title(g.l("Mood preview", "Примерка погоды"))
    Label(g.l("Animation preview only. Your live data and widget stay unchanged.", "Здесь только анимация. Цены и виджет не меняются."), 14, 800, Soft)
    DuoCard(Modifier.fillMaxWidth(), DuoBlueTint, DuoBlue, DuoBlueEdge, r = 24, lipDp = 4) {
        Habitat(g, Modifier.fillMaxWidth().aspectRatio(1.1f), mood)
    }
    val labels = if (g.ru) listOf("Рост", "Штиль", "Спад", "Риск", "Новинка", "Сон") else listOf("Rally", "Calm", "Dip", "Risk", "New mint", "Nap")
    Mood.entries.chunked(3).forEach { group ->
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            group.forEach { v -> Pill(labels[v.ordinal], mood == v, Modifier.weight(1f)) { mood = v; g.buzz() } }
        }
    }
    Key(g.l("Back home", "Домой"), Mint, Modifier.fillMaxWidth()) { g.page = 0; g.panel = "" }
}

@Composable internal fun PostcardShelf(g: Garden) {
    val context=LocalContext.current
    val pet=g.p
    val cards=Postcard.entries
    val default=postcard(java.time.LocalTime.now().hour,pet.done,false,g.pipMood,false)
    val pager=androidx.compose.foundation.pager.rememberPagerState(initialPage=default.ordinal) {cards.size}
    var compact by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(true) }
    val quote=WidgetQuote("","",emptyList(),false,false)
    Label(g.l("Widgets", "Виджеты"), 25, 900)
    SectionSwitch(listOf(g.l("Pip · 2×2","Пип · 2×2"),"Growth · 4×2"),if(compact)0 else 1){
        compact=it==0
        g.tickFeedback()
    }
    androidx.compose.foundation.pager.HorizontalPager(
        state=pager,modifier=Modifier.fillMaxWidth(),pageSpacing=10.dp,
        contentPadding=PaddingValues(horizontal=if(compact) 58.dp else 7.dp)
    ) { index ->
        val card=cards[index]
        val ru=g.ru
        val privateMode=g.hidden
        key(compact,privateMode,ru,card) {
            val picture by produceState<ImageBitmap?>(null,pet,quote) {
                value=if(compact) withContext(Dispatchers.Default) { card.paint(context.resources).asImageBitmap() }
                    else widgetSample(context,pet,ru,false,privateMode,card,quote).asImageBitmap()
            }
            val modifier=Modifier.fillMaxWidth().aspectRatio(if(compact)1f else 326f/158)
            val caption=card.description
            picture?.let { Image(it,caption,modifier.clip(RoundedCornerShape(if(compact)36.dp else 27.dp))) } ?: Spacer(modifier.clip(RoundedCornerShape(28.dp)).background(DuoPurpleTint))
        }
    }
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp,Alignment.CenterHorizontally)) {
        repeat(cards.size) { idx ->
            val selected=idx==pager.currentPage
            Spacer(Modifier.size(if(selected) 19.dp else 7.dp,7.dp)
                .background(if(selected)Cobalt else DuoBorderDark,CircleShape))
        }
    }
    Label(if("feed" in pet.done) "Pip changes throughout the day." else "Tap Pip to feed him.",
        14,700,Soft,Modifier.fillMaxWidth(),center=true)
    Key("Add widget", Cobalt, Modifier.fillMaxWidth(), icon = "home") { g.host.pin(compact) }
}
