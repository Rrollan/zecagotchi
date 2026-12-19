package com.solagotchi

import android.content.res.Resources
import android.graphics.*
import androidx.core.graphics.createBitmap

/** Coordinates in the nine-scene master. English descriptions are spoken by TalkBack only. */
internal enum class Postcard(val tile:Int, val base:Long, val description:String) {
    RISE(0,0xff104997,"Pip waves hello"),
    LUNCH(1,0xff9b3418,"Pip tries to catch an orange"),
    SIGNAL(2,0xff8d135d,"Pip is pressed against the screen"),
    DROWSY(3,0xff29216a,"Pip sleeps under a starry blanket"),
    FULL(4,0xff931d3e,"Pip enjoyed his snack"),
    SHOWER(5,0xff143977,"Pip shelters from the rain"),
    GAINS(6,0xff005d69,"Pip celebrates a win"),
    FOUND(7,0xff512b90,"Pip hunts for clues"),
    TREASURE(8,0xff773694,"Pip guards the daily reward");

    @Suppress("DEPRECATION")
    fun paint(res:Resources):Bitmap {
        // Only decode the single square in use. Never send a full texture sheet to the launcher.
        return res.openRawResource(R.raw.pip_stories).use { raw ->
            val atlas=checkNotNull(BitmapRegionDecoder.newInstance(raw,false))
            try {
                val side=atlas.width/3
                val x=(tile%3)*side
                val y=(tile/3)*side
                checkNotNull(atlas.decodeRegion(Rect(x+1,y+1,x+side-1,y+side-1),null))
            } finally { atlas.recycle() }
        }
    }
    fun backdrop():Bitmap {
        val panel=createBitmap(64,64)
        val ink=Paint(Paint.ANTI_ALIAS_FLAG)
        ink.shader=LinearGradient(0f,0f,0f,64f,base.toInt(),Color.rgb(
            (Color.red(base.toInt())*.68).toInt(),(Color.green(base.toInt())*.65).toInt(),
            (Color.blue(base.toInt())*.76).toInt()),Shader.TileMode.CLAMP)
        Canvas(panel).drawRect(0f,0f,64f,64f,ink)
        return panel
    }
}

internal fun postcard(hour:Int,done:Set<String>,fed:Boolean,mood:Mood,hidden:Boolean):Postcard = when {
    fed -> Postcard.FULL
    !hidden && (mood==Mood.CURIOUS || mood==Mood.STORM) -> Postcard.FOUND
    "feed" !in done && hour>=21 -> Postcard.DROWSY
    "feed" !in done && hour>=17 -> Postcard.SIGNAL
    "feed" !in done && hour>=12 -> Postcard.LUNCH
    dailyCount(done)>=DropGoal && hour%2==0 -> Postcard.TREASURE
    !hidden && mood==Mood.RAIN -> Postcard.SHOWER
    !hidden && mood==Mood.SUN -> Postcard.GAINS
    "feed" in done -> Postcard.FULL
    else -> Postcard.RISE
}

/** A companion reacts to care. The wider tile keeps its market cue beside the chart. */
internal fun widgetScene(regular:Postcard,mood:Mood,compact:Boolean,hidden:Boolean):Postcard {
    if (compact || hidden) return regular
    return when (mood) {
        Mood.SUN -> Postcard.GAINS
        Mood.RAIN -> Postcard.SHOWER
        Mood.CURIOUS, Mood.STORM -> Postcard.FOUND
        else -> regular
    }
}
