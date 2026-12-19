package com.solagotchi

import kotlin.math.*
import kotlin.random.Random

internal enum class Inlet(val title:String, val buddy:String, val order:String, val habit:String) {
    COVE("Shell Beach", "Mango", "Catch 6 shells", "Mango loves to dance in the sand."),
    ECHO("Echo Cave", "Lumi", "Play 3 melodies", "Lumi sings back every note you play."),
    LIGHT("Beacon Hill", "Puff", "Fly through 5 rings", "Puff helps lost boats find the island.")
}

internal data class IslandLog(
    val stars:List<Int> = listOf(0,0,0),
    val hatched:Int = 0,
    val companion:Int = -1,
    val daily:String = "",
    val reefDay:String = ""
) {
    val total get() = stars.sum()
    val count get() = (hatched and 7).countOneBits()
    val pending get() = stars.indices.firstOrNull { stars[it]>0 && !has(it) }
    val next get() = pending ?: stars.indexOfFirst { it==0 }.takeIf { it>=0 }
        ?: stars.indices.minBy { stars[it] }
    fun has(i:Int) = i in 0..2 && hatched and (1 shl i) != 0
    fun unlocked(i:Int) = i in 0..2 && (i==0 || has(i-1))
    fun win(i:Int,points:Int,today:String):Pair<IslandLog,Int> {
        require(unlocked(i) && points in 1..3)
        val best = stars.toMutableList()
        val gain = max(0,points-best[i])
        val xp = gain * 5 + (if(best[i]==0) 15 else 0) + (if(daily!=today) 10 else 0)
        best[i]+=gain
        return copy(stars=best,daily=today) to xp
    }
    fun hatch(i:Int):IslandLog {
        require(pending==i)
        return copy(hatched=hatched or (1 shl i),companion=i)
    }
    fun equip(i:Int):IslandLog {
        require(i == -1 || has(i))
        return copy(companion=i)
    }
    companion object
}

internal fun islandPattern(seed:Int,round:Int):List<Int> {
    val rng=Random(seed xor (round*149))
    val path=mutableListOf(rng.nextInt(4))
    repeat(2+round) { path.add((path.last()+rng.nextInt(1,4))%4) }
    return path
}
internal fun islandStars(errors:Int) = when(errors) {0 -> 3;1,2 -> 2;else -> 1}
internal fun lightBoat(t:Float,round:Int):Float = .5f+.415f*sin(t*(1.9f+.37f*round)-1.5707963f)
internal fun lightGoal(round:Int) = listOf(.70f,.29f,.56f)[round]
internal fun lightHit(t:Float,round:Int,misses:Int) =
    abs(lightBoat(t,round)-lightGoal(round)) <= beamWidth(misses)
internal fun beamWidth(misses:Int)=.105f+.02f*misses.coerceIn(0,5)


internal fun reefDeck(seed:Int):List<Int> = (0..5).flatMap{listOf(it,it)}.shuffled(Random(seed))

/** A repeatable shuffle of nine cells. A new wave cannot begin where the last one ended. */
internal fun shellAt(seed:Int,turn:Int):Int {
    val wave=turn/9
    val slots=(0..8).shuffled(Random(seed xor (wave*9239))).toMutableList()
    if(wave>0 && slots.first()==(0..8).shuffled(Random(seed xor ((wave-1)*9239))).last()){
        slots[0]=slots[1].also{slots[1]=slots[0]}
    }
    return slots[turn%9]
}
