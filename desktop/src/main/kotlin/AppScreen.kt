package com.solagotchi

import org.lwjgl.glfw.GLFW.*
import kotlin.math.*

internal enum class Page(val label:String){
    HOME("Home"),ISLANDS("Islands"),PLAY("Play"),CLOSET("Closet"),QUESTS("Quests"),STORIES("Stories"),ZCASH("Zcash"),
    PROFILE("Pip"),MINI("Mini"),ALBUM("Album"),CASE("Daily case"),TALE("Story"),STARS("Star Catch"),RUSH("Cove Rush"),REEF("Secret Reef"),TIDE("Habitat")
}
internal class AppScreen(val window:Long,val renderer:Renderer,val journal:Journal,val audio:Chimes,
                         val sail:(Int)->Unit,val current:()->Int,val medals:()->Int,val crossReef:()->Unit){
    val ui=Desk()
    val pet get()=journal.pet
    val log get()=journal.islands
    val wallet=Requests(window)
    var page=Page.HOME
        private set
    var clock=0f
    private var move=Move.IDLE
    private var started=-1f
    private var variant=0
    var mx=0;var my=0
    private var look=0f
    private var asleep=false
    private var coat=pet.skin;private var hat=pet.hat
    private var rename:String?=null
    var miniChange:(Boolean)->Unit={}
    private var menu=false
    private var preview=-1
    private var nextDayCheck=0f
    private var lastTap=-1f
    private var petX=0
    private var petY=0
    private var patStart=-1f
    private var friendAt=-10f
    fun unfocus(){
        patStart=-1f
        games.unfocus()
    }
    private val games=Arcades(this)
    private val adventures=AdventuresDesk(this)
    private val today get()=dailyCount(pet.done)
    fun go(next:Page,i:Int=-1){
        if((next==Page.MINI)!=(page==Page.MINI))miniChange(next==Page.MINI)
        page=next;menu=false;rename=null;ui.invalidate();preview=-1
        if(next==Page.ALBUM)selected=-1
        when(next){
            Page.ISLANDS->sail(if(i<0)current() else i)
            Page.CLOSET->{coat=pet.skin;hat=pet.hat;asleep=false}
            Page.CASE,Page.TALE->adventures.enter(next,i)
            Page.TIDE,Page.REEF,Page.RUSH,Page.STARS->games.enter(next,i)
            Page.ZCASH->wallet.reset()
            else->{}
        }
    }
    fun back()=go(when(page){
        Page.CASE,Page.TIDE,Page.REEF,Page.RUSH,Page.STARS->Page.PLAY
        Page.TALE->Page.STORIES
        Page.ALBUM->Page.QUESTS
        else->Page.HOME
    })
    fun action(m:Move){
        if(m==move && clock-lastTap<.29f)return
        lastTap=clock;started=clock;variant=(variant+1)%3;move=m
        asleep=m==Move.SLEEP && !asleep
        if(!asleep && m==Move.SLEEP)move=Move.WIN
        when(m){
            Move.EAT->journal.update(pet.copy(fed=System.currentTimeMillis()).earn("feed"))
            Move.HEART,Move.SCRATCH,Move.SPIN,Move.TAIL->journal.earn("pat")
            else->{}
        }
        audio.note(variant);ui.revision++
    }
    fun key(k:Int,mods:Int){
        val name=rename
        if(name!=null){
            when(k){
                GLFW_KEY_ESCAPE->rename=null
                GLFW_KEY_ENTER->{if(name.isNotBlank())journal.update(pet.copy(name=name.trim()));rename=null}
                GLFW_KEY_BACKSPACE->rename=name.dropLast(1)
            }
        }else if(page==Page.ZCASH && wallet.key(k,mods))Unit
        else when(k){
            GLFW_KEY_ESCAPE->if(menu)menu=false else back()
            GLFW_KEY_M->audio.muted=!audio.muted
            GLFW_KEY_SPACE->if(page==Page.HOME)action(Move.SPIN) else games.key(k)
            else->games.key(k)
        }
        ui.revision++
    }
    fun type(s:String){
        val n=rename
        if(n!=null && s.length==1 && (s[0].isLetterOrDigit() || s==" ") && n.length<14)rename=n+s
        if(page==Page.ZCASH)wallet.type(s)
        ui.revision++
    }
    fun point(x:Double,y:Double):Boolean{
        mx=ui.x(x);my=ui.y(y);ui.hot=ui.hit(mx,my)
        games.aim(mx,my,false)
        return ui.hot!=-1
    }
    fun mouse(press:Boolean){
        if(press){
            if(page==Page.HOME && !menu && mx in 383..806 && my in 151..561){
                patStart=clock;petX=mx;petY=my
            }
            ui.down=ui.hot;games.aim(mx,my,true)
        } else {
            games.release()
            if(patStart>=0f && (petY-my>48 || abs(petX-mx)>62 || clock-patStart>.48f)){
                ui.down=-1
                action(when{petY-my>48->Move.WIN;abs(petX-mx)>62->Move.SPIN;else->Move.SLEEP})
            }else ui.release()
            patStart=-1f
        }
    }
    fun tick(dt:Float,keys:Set<Int>){
        clock+=dt
        if(clock>=nextDayCheck){
            nextDayCheck=clock+10f;journal.rollover();ui.revision++
        }
        look+=(((mx-if(page==Page.HOME)590 else 374)/270f).coerceIn(-1f,1f)-look)*(1f-exp(-8f*dt))
        if(page==Page.HOME){
            val frame=if(move==Move.EAT)((clock-started)*14).toInt().coerceIn(0,15) else 0
            if(ui.iconFrame!=frame){ui.iconFrame=frame;ui.revision++}
        }
        games.tick(dt,keys)
    }
    fun draw(w:Int,h:Int){
        ui.mini=page==Page.MINI
        val active=games.moving
        if(page==Page.TIDE)games.scene(w,h)
        ui.paint(w,h,active,page==Page.TIDE){
            if(page!=Page.TIDE && page!=Page.MINI && page!=Page.HOME && page!=Page.RUSH && page!=Page.STARS)nav()
            when(page){
                Page.HOME,Page.CLOSET->home()
                Page.PROFILE->profile()
                Page.MINI->mini()
                Page.PLAY->games.menu()
                Page.QUESTS,Page.ALBUM->questsView()
                Page.TALE,Page.STORIES,Page.CASE->adventures.draw()
                Page.ZCASH->wallet.draw(ui)
                else->games.draw()
            }
        }
        if(page==Page.PROFILE){
            val p=pet.copy(xp=if(preview<0)pet.xp else Growth.entries[preview].xp)
            renderer.hero(p,LimePose(clock,Mood.SUN,Move.IDLE,1f,look,look*6f,Growth.at(p.xp).shape),
                ui.px(305),h-ui.py(552),(ui.scale*425).toInt())
        }else if(page==Page.HOME || page==Page.CLOSET){
            val duration=if(move==Move.SPIN)1.15f else 1.48f
            val t=((clock-started)/duration).coerceIn(0f,1f)
            val a=if(t==1f)Move.IDLE else move
            val p=if(page==Page.CLOSET)pet.copy(skin=coat,hat=hat) else pet
            val pose=LimePose(clock,if(asleep)Mood.NAP else Mood.SUN,a,t,look,look*8f,
                Growth.at(pet.xp).shape,variant,focus=1f,watch=look)
            val home=page==Page.HOME
            val cx=if(home)590 else 379
            renderer.hero(p,pose,ui.px(cx),h-ui.py(if(home)566 else 555),(ui.scale*if(home)563 else 498).toInt())
            if(log.companion in 0..2){
                val hit=(1-(clock-friendAt)).coerceIn(0f,1f)
                renderer.buddy(ui.px(if(home)818 else 594),h-ui.py(if(home)503 else 483),(ui.scale*198).roundToInt(),
                    TidePose(log.companion,clock,TideMode.FRIEND,tilt=look*.28f,impulse=hit,mood=1))
            }
        }else games.overlay(h)
    }
    private fun nav()=with(ui){
        roundKey(37,22,"back"){back()}
        val parent=when(page){
            Page.TALE->"Stories"
            Page.ALBUM->"Quests"
            Page.CASE,Page.REEF->"Play"
            else->"Home"
        }
        text(parent,108,58,22,ink)
        zone(96,25,127,53){back()}
        if(page!=Page.QUESTS && page!=Page.ALBUM){
            pill(1018,23,126,50,0xffedb9)
            pic("quest_toys",1027,31,33,tile=6)
            text(""+pet.xp+" XP",1095,55,18,ink,76,true)
            zone(1018,23,126,50){go(Page.QUESTS)}
        }
    }
    private fun home()=with(ui){
        if(page==Page.CLOSET){
            pic(if(pet.night)"cove_night" else "cove_day",29,91,705,617,36,anchor=.87)
            shadow(381,555,169)
            zone(143,147,473,428){action(Move.SPIN)}
            button("Spin",100,615,207,white){action(Move.SPIN)}
            button("Try another look",326,615,330,gold){coat=(coat+1)%6;hat=(hat+1)%5;action(Move.WIN)}
            wardrobe()
            return@with
        }
        val l=edgeX;val top=edgeY
        val bg=asset(if(pet.night)"cove_night" else "cove_day")
        val line=(bg.height*.325).toInt()
        g.drawImage(bg,l-32,top-28,1212-l,764-top,0,line,bg.width,bg.height,null)
        shadow(590,566,188)
        zone(378,143,418,430){
            action(if(mx>714)Move.TAIL else if(my<240)Move.SCRATCH else Move.HEART)
            if(mx in 505..655 && my in 327..461)variant=if(my<412)3 else 4
        }
        if(log.companion>=0)zone(764,429,164,147){friendAt=clock;action(Move.WIN)}
        val leftShift=zone(l,top,213,68){go(Page.PROFILE)}
        val y=top+leftShift
        pill(l,y,213,68)
        pic("cheeky_badge",l+7,y+5,57,r=27)
        text(pet.name,l+74,y+29,22,ink,124)
        repeat(3){i->if(i<pet.hearts(System.currentTimeMillis()))pic("quest_toys",l+73+i*25,y+35,22,tile=1)
            else box(l+75+i*25,y+38,17,17,0xf0e7e9,9)}
        val right=1180-l
        val o=zone(right-202,top+5,126,56){go(Page.QUESTS)}
        pill(right-202,top+5+o,126)
        pic("quest_toys",right-191,top+14+o,37,tile=6)
        text(""+pet.xp+" XP",right-121,top+40+o,19,ink,74,true)
        val mo=zone(right-56,top+5,56,56){menu=!menu}
        pill(right-56,top+mo+5,56)
        for(i in 0..2)box(right-43+i*12,top+30+mo,7,7,ink,4)
        val base=612
        pill(230,base,720,101)
        listOf("Feed","Play","Islands","Closet","Quests").forEachIndexed{i,s->
            val cx=310+i*140
            val dy=zone(cx-64,base+3,128,96){
                when(i){
                    0->action(Move.EAT)
                    1->go(Page.PLAY)
                    2->go(Page.ISLANDS)
                    3->go(Page.CLOSET)
                    else->go(Page.QUESTS)
                }
            }
            if(dy!=0)box(cx-55,base+7,110,87,lilac,38)
            val iy=base+6+dy
            when(i){
                0,1->pic(if(i==0)"cove_feed" else "cove_play",cx-29,iy,58,tile=if(dy!=0)4 else if(i==0)iconFrame else 0,cols=4,rows=4)
                2->pic("sail_0",cx-27,iy+1,54,r=27)
                3->pic("pip_editions",cx-27,iy+1,54,r=27,tile=pet.skin,rows=2)
                else->{
                    pic("quest_toys",cx-27,iy+1,54,tile=8)
                    if(today>=DropGoal && journal.album[journal.day]==null)box(cx+14,iy+1,15,15,0xff526a,8)
                }
            }
            text(s,cx,base+85+dy,19,if(dy==0)ink else purple,110,true)
        }
        if(menu){
            zone(l-32,top-30,1244-2*l,796-2*top){menu=false}
            val x=right-232
            card(x,top+78,232,280)
            listOf("Island stories","Zcash","Mini window",if(pet.night)"Day sky" else "Night sky",if(asleep)"Wake Pip" else "Take a nap").forEachIndexed{i,s->
                val v=top+88+i*52
                val d=zone(x+8,v,216,50){
                    menu=false
                    when(i){
                        0->go(Page.STORIES)
                        1->go(Page.ZCASH)
                        2->go(Page.MINI)
                        3->journal.update(pet.copy(night=!pet.night))
                        4->action(Move.SLEEP)
                    }
                }
                if(d!=0)box(x+8,v,216,50,lilac)
                text(s,x+24,v+33,20)
            }
        }
    }
    private fun profile()=with(ui){
        val current=Growth.at(pet.xp)
        val stage=Growth.entries.getOrNull(preview) ?: current
        pic(if(pet.night)"cove_night" else "cove_day",31,98,549,603,36,anchor=1.0)
        shadow(305,552,146)
        box(58,123,209,49,white,24)
        text(stage.title(false),162,156,23,purple,179,true)
        button("Back to "+pet.name,109,609,391,white){go(Page.HOME)}
        text(rename?.plus("|") ?: pet.name,625,152,42,ink,323)
        button(if(rename==null)"Rename" else "Save",964,110,161,lilac,44){
            if(rename==null)rename="" else key(GLFW_KEY_ENTER,0)
        }
        text("Growth",625,228,28)
        text(if(stage.xp>pet.xp)"Preview" else "Unlocked",984,227,20,if(stage.xp>pet.xp)muted else green)
        Growth.entries.forEachIndexed{i,s->
            val x=626+i%2*253;val y=254+i/2*73
            button(s.title(false)+"   ·   "+s.xp+" XP",x,y,244,if(stage==s)purple else lilac,55){preview=i}
        }
        text("Settings",625,452,27)
        button(if(audio.muted)"Sound off" else "Sound on",626,481,242,lilac){key(GLFW_KEY_M,0)}
        button("Mini window",881,481,242,lilac){go(Page.MINI)}
        text("Swipe up to jump. Hold to nap.",625,591,21,muted)
        text("Swipe sideways to spin. Tap the tail to tickle.",625,625,21,muted,500)
    }
    private fun mini()=with(ui){
        val frame=postcard(java.time.LocalTime.now().hour,pet.done,System.currentTimeMillis()-pet.fed<90_000,
            if(asleep)Mood.NAP else Mood.SUN,false)
        pic("pip_stories",10,10,340,r=27,tile=if(asleep)3 else frame.tile)
        zone(10,10,340,340){action(Move.EAT)}
        button(if("feed" in pet.done)"Fed" else "Feed",11,362,135,lilac,44){action(Move.EAT)}
        button("Open game",157,362,191,gold,44){go(Page.HOME)}
    }
    private fun wardrobe()=with(ui){
        val chapters=(0..2).count{journal.endings shr (it*4) and 15!=0}
        val costs=listOf(0,0,0,25,if(journal.detective)0 else 75,if(chapters>=3)0 else 100)
        val hats=listOf(0,50,15,100,0)
        text("Closet",778,144,40)
        text("Coat",779,192,22,muted)
        Edition.entries.forEachIndexed{i,e->
            button(e.title(false),778+i%3*126,211+i/3*62,116,if(coat==i)purple else lilac,46){coat=i;action(Move.HEART)}
        }
        text("Headwear",779,370,22,muted)
        listOf("Bare","Crown","Cap","Mage","DJ").forEachIndexed{i,s->
            button(s,778+i%3*126,388+i/3*62,116,if(hat==i)purple else lilac,46){hat=i;action(Move.SPIN)}
        }
        val need=max(hats[hat],costs[coat])
        val lock=when{
            need>pet.xp->"Reach $need XP to save this look"
            hat==4 && chapters==0->"Finish a story to unlock DJ"
            else->null
        }
        text(lock ?: "Try it on with a spin",778,547,20,muted,366)
        button(if(lock==null)"Wear this look" else if(need>pet.xp)"Go to quests" else "Read a story",778,578,366,gold){
            if(lock==null){journal.update(pet.copy(skin=coat,hat=hat));go(Page.HOME);action(Move.WIN)}
            else go(if(need>pet.xp)Page.QUESTS else Page.STORIES)
        }
    }
    private var selected=-1
    private fun openDrop(){
        val card=journal.draw() ?: return
        go(Page.ALBUM);selected=card.edition.ordinal;audio.note(3)
    }
    private fun questsView()=with(ui){
        if(page==Page.ALBUM){
            text("Card album   "+journal.album.collected+"/6",39,147,37)
            val i=selected
            if(i in 0..5){
                val e=Edition.entries[i]
                pic("pip_editions",101,189,481,r=37,tile=i,rows=2)
                text("CARD "+e.serial,651,293,20,purple)
                text(e.title(false),649,365,58)
                text(e.foil.title(false)+"   ·   ×"+journal.album.count(e),652,415,25,muted)
                button("See collection",650,511,335,gold){selected=-1}
            }else Edition.entries.forEachIndexed{j,e->
                val x=40+j%3*375;val y=195+j/3*247
                val count=journal.album.count(e)
                val o=if(count==0)0 else zone(x,y,349,224){selected=j;ui.revision++}
                card(x,y+o,349,222)
                if(count>0)pic("pip_editions",x+11,y+11+o,199,r=20,tile=j,rows=2)
                else {box(x+11,y+11,199,199,lilac);text("?",x+110,y+142,82,purple,100,true)}
                text(e.title(false),x+225,y+90+o,24,ink,115)
                text(if(count==0)"Not found" else e.foil.title(false),x+225,y+125+o,18,purple,110)
                if(count>0)text("×$count",x+225,y+160+o,19,muted)
            }
            return@with
        }
        text("Daily quests",41,147,39)
        text("$today / 5",558,145,26,purple)
        val labels=listOf("Feed "+pet.name,"Pet "+pet.name,"Play an arcade game","Win an island game","Solve a Zcash case")
        quests.keys.forEachIndexed{i,k->
            val y=180+i*105
            val done=k in pet.done
            card(40,y,601,88)
            pic("quest_toys",57,y+10,65,tile=i)
            text(labels[i],138,y+52,23,ink,279)
            text("+"+quests[k]+" XP",428,y+51,18,purple,83)
            button(if(done)"Done" else "Go",521,y+21,102,if(done)green else lilac,43){
                when(i){
                    0,1->{go(Page.HOME);action(if(i==0)Move.EAT else Move.HEART)}
                    2->go(Page.PLAY)
                    3->go(Page.TIDE,log.next)
                    else->go(Page.CASE)
                }
            }
        }
        val claimed=journal.album[journal.day]!=null
        pic("pip_stories",679,101,457,319,28,8)
        text("Daily drop",682,472,34)
        text(if(claimed)"Collected" else ""+today.coerceAtMost(3)+"/3",1010,470,21,purple,127)
        meter(681,495,452,today/3f)
        button(if(claimed)"View today’s card" else if(today>=3)"Open pack" else "Complete 3 quests",681,542,453,gold){
            if(claimed || today>=3)openDrop() else {
                val i=quests.keys.indexOfFirst{it !in pet.done}
                if(i<2){go(Page.HOME);action(if(i==0)Move.EAT else Move.HEART)} else go(Page.PLAY)
            }
        }
        button("Card album",681,616,453,lilac){selected=-1;go(Page.ALBUM)}
    }
}
