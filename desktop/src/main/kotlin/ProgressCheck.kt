package com.solagotchi

import java.util.prefs.Preferences

/** This check runs across two separate launches and never uses the player's preferences. */
internal fun progressCheck(id:String,write:Boolean) {
    require(id.matches(Regex("[a-zA-Z0-9-]{5,48}")))
    val store=Preferences.userRoot().node("com.zecagotchi.qa/$id")
    val j=Journal(store)
    if(write){
        check(j.pet.xp==0)
        j.update(j.pet.copy(name="Lemon",skin=2,night=true))
        j.earn("feed");j.earn("pat");j.earn("scan")
        check(j.pet.xp==55)
        j.win(0,3);j.hatch(0)
        j.meters=87;j.endings=129;j.update()
        check(j.draw()!=null)
        store.flush()
    }else{
        check(j.pet.name=="Lemon" && j.pet.skin==2 && j.pet.night)
        check(j.meters==87 && j.endings==129 && j.islands.companion==0)
        check(j.pet.xp==115 && j.album.collected==1 && j.album[j.day]!=null)
        j.earn("scan");j.win(0,3);j.draw()
        check(j.pet.xp==115 && j.album.collected==1)
        j.rollover(j.day+1)
        check(j.pet.done.isEmpty() && j.pet.xp==115 && j.draw()==null && j.islands.has(0))
        store.removeNode();store.flush()
    }
    println(if(write)"Wrote isolated game save" else "Restart, daily rollover and reward deduplication OK")
}
