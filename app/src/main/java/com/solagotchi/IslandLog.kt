package com.solagotchi

import android.content.SharedPreferences
import java.time.LocalDate

internal fun IslandLog.write(editor:SharedPreferences.Editor) {
    editor.putInt("park.stars",stars[0]+4*stars[1]+16*stars[2])
        .putInt("park.hatched",hatched).putInt("park.friend",companion).putString("park.day",daily).putString("park.reef",reefDay)
}

internal fun IslandLog.Companion.read(prefs:SharedPreferences):IslandLog {
    val s=prefs.getInt("park.stars",0)
    val log=IslandLog(List(3){ (s shr (it*2)) and 3 },prefs.getInt("park.hatched",0) and 7,
        prefs.getInt("park.friend",-1),prefs.getString("park.day","").orEmpty(),prefs.getString("park.reef","").orEmpty())
    return if(log.has(log.companion)) log else log.copy(companion=-1)
}

internal val Garden.pipMood get() = when {
    p.hearts(now)==0 -> Mood.RAIN
    island.pending!=null -> Mood.CURIOUS
    "feed" in p.done || "pat" in p.done || island.daily==LocalDate.now().toString() -> Mood.SUN
    else -> Mood.BREEZE
}

internal fun Garden.keepIsland(log:IslandLog,xp:Int=0,editor:SharedPreferences.Editor=prefs.edit()) {
    val pet=host.pet().let{it.copy(xp=it.xp+xp)}
    log.write(editor)
    // Claim and XP share one preferences write. Reopening a hatch never awards the stars twice.
    editor.putInt("xp",pet.xp).apply()
    island=log
    p=pet
    refreshWidget(host)
}
