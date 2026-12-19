package com.solagotchi

import java.util.prefs.Preferences
import kotlin.random.Random

/** The original desktop saves live under the same node. Never overwrite their race records. */
internal class Journal(private val prefs:Preferences?) {
    private fun number(key:String,default:Int=0)=prefs?.getInt(key,default) ?: default
    var day=localDropDay()
        private set
    private fun daily()=if(prefs?.getLong("day",-1)==day)
        prefs.get("done","").split(',').filter { it.isNotBlank() }.toSet() else emptySet()
    var pet=Pet(number("skin").coerceIn(0,5),number("hat").coerceIn(0,4),number("xp"),
        daily(),prefs?.get("petName","Pip") ?: "Pip", prefs?.getLong("fed",0) ?: 0,
        number("high"),prefs?.getBoolean("night",false) ?: false)
        private set
    var islands=IslandLog(List(3){number("stars$it")},number("hatch"),number("buddy",-1),
        prefs?.get("isleDay","") ?: "",prefs?.get("reefDay","") ?: "")
        private set
    private val cards=prefs?.node("cards")
    private val receipts=cards?.keys()?.map{cards.get(it,"")}?.toMutableSet() ?: mutableSetOf<String>()
    var album=DropAlbum(receipts)
        private set
    var endings=number("endings")
    var detective=prefs?.getBoolean("detective",false) ?: false
    var meters=number("meters")
    var reefBest=number("reefBest")
    private var bonuses=0
    fun rollover(now:Long=localDropDay()){
        if(now==day)return
        day=now;bonuses=0;update(pet.copy(done=emptySet()))
    }
    fun update(p:Pet=pet){
        pet=p
        prefs?.apply{
            putInt("xp",p.xp);putLong("fed",p.fed);putBoolean("night",p.night)
            put("petName",p.name);putInt("skin",p.skin);putInt("hat",p.hat)
            putInt("high",p.high);putInt("meters",meters);putInt("reefBest",reefBest)
            putInt("endings",endings);putBoolean("detective",detective)
            putLong("day",day);put("done",p.done.joinToString(","))
            putInt("hatch",islands.hatched);putInt("buddy",islands.companion)
            put("isleDay",islands.daily);put("reefDay",islands.reefDay)
            islands.stars.forEachIndexed{i,n->putInt("stars$i",n)}
        }
    }
    fun earn(key:String,extra:Int=0){
        val p=pet.earn(key)
        update(p.copy(xp=p.xp+extra))
    }
    fun equip(i:Int){islands=islands.equip(i);update()}
    fun hatch(i:Int){islands=islands.hatch(i);update()}
    fun win(i:Int,stars:Int) {
        val (next,xp)=islands.win(i,stars,day.toString())
        islands=next;earn("read",xp)
    }
    fun award(i:Int,trail:Boolean):Int{
        rollover()
        val before=pet.xp
        val k=i+if(trail)0 else 6
        if(trail && i<3){
            if(islands.unlocked(i) && !islands.has(i) && islands.pending==null)win(i,1)
            else earn("read")
        }
        if(bonuses and (1 shl k)==0 && prefs?.getLong("win$k",-1)!=day){
            bonuses=bonuses or (1 shl k)
            prefs?.putLong("win$k",day);earn("",10)
        }
        return pet.xp-before
    }
    fun reef(turns:Int){
        if(reefBest==0 || turns<reefBest)reefBest=turns
        val bonus=if(islands.reefDay==day.toString())0 else 20
        islands=islands.copy(reefDay=day.toString());earn("",bonus)
    }
    fun draw():DropReceipt? {
        album[day]?.let{return it}
        if(dailyCount(pet.done)<DropGoal)return null
        val card=album.draw(day){Random.nextInt(it)}
        cards?.put(day.toString(),card.encode())
        receipts.add(card.encode());album=DropAlbum(receipts)
        return card
    }
}
