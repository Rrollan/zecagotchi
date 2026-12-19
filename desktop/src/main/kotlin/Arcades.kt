package com.solagotchi

import org.lwjgl.glfw.GLFW.*
import java.awt.Color
import kotlin.random.Random
import kotlin.math.*

internal class Arcades(private val app:AppScreen){
    private val page get()=app.page
    private val j get()=app.journal
    private val ui get()=app.ui
    private val pet get()=j.pet
    private val log get()=j.islands
    private var stars=StarRound(null,0)
    private var rush=RushRun(0)
    private var tide=TideRun(0,0,false)
    private var deck=reefDeck(0)
    private var first=-1
    private var second=-1
    private var seen=0
    private var showUntil=0f
    private var turns=0
    private var started=false
    private var paused=false
    private var finished=false
    private var gain=0
    private var held=false
    private var height=736
    private var width=1180
    private val arcade get()=page==Page.STARS || page==Page.RUSH
    val moving get()=arcade && started && !finished && !paused
    private val titles=listOf("Shell scoop","Echo song","Ring flight")
    fun enter(next:Page,index:Int){
        started=false;paused=false;finished=false;held=false;gain=0
        val seed=Random.nextInt()
        when(next){
            Page.TIDE->{
                val i=if(log.unlocked(index))index else log.next
                tide=TideRun(i,seed,false,log.pending==i){e,n->
                    app.audio.note(if(e==TideEvent.MISS)4 else n%4)
                    if(e==TideEvent.HATCH)j.hatch(i)
                    if(e==TideEvent.WON){
                        val before=pet.xp;j.win(i,islandStars(tide.missed));gain=pet.xp-before
                    }
                    ui.revision++
                }
            }
            Page.RUSH->rush=RushRun(seed)
            Page.STARS->{stars=StarRound(null,seed);stars.resize(1180,736)}
            Page.REEF->{deck=reefDeck(seed);seen=0;first=-1;second=-1;turns=0}
            else->Unit
        }
    }
    fun menu()=with(ui){
        text("Play",590,69,34,ink,400,true)
        val pages=listOf(Page.STARS,Page.RUSH,Page.CASE,Page.REEF)
        pages.forEachIndexed{i,p->
            val x=41+i*280
            val locked=i==3 && log.count<3
            val o=zone(x,124,257,300){app.go(if(locked)Page.TIDE else p,log.next)}
            card(x,124+o,257,300)
            pic("pip_stories",x+8,132+o,241,220,20,listOf(3,6,7,0)[i],anchor=.42)
            text(p.label,x+129,if(locked)384+o else 397+o,24,ink,225,true)
            if(locked)text("Hatch 3 friends to unlock",x+129,409+o,16,muted,221,true)
        }
        text("Hatch a friend",46,501,28)
        for(i in 0..2){
            val x=41+i*373
            val ready=log.unlocked(i)
            val egg=log.pending==i
            val own=log.has(i)
            val buddy=log.companion==i
            val dy=zone(x,528,349,153){app.go(Page.TIDE,if(ready)i else log.next)}
            card(x,528+dy,349,153,if(buddy)lilac else white)
            pic(if(own)friends[i] else "shell_$i",x+6,541+dy,123)
            val subtitle=when{
                own->if(buddy)"At home  ·  Rest" else "Take home"
                egg->"Ready to hatch!"
                ready->Inlet.entries[i].order
                else->"Hatch "+names[i-1]+" first"
            }
            text(titles[i],x+137,if(own)584+dy else 598+dy,24,if(ready)ink else muted,196)
            if(own)button(subtitle,x+135,606+dy,186,if(buddy)white else lilac,40){j.equip(if(buddy)-1 else i)}
            else text(subtitle,x+137,634+dy,18,if(ready)purple else muted,194)
        }
    }
    private fun flip(i:Int){
        if(first==i || second>=0 || seen and (1 shl i)!=0)return
        app.audio.note(deck[i]%4)
        if(first<0)first=i else{second=i;turns++;showUntil=app.clock+if(deck[first]==deck[i]).34f else .85f}
    }
    private fun reef()=with(ui){
        text("Secret Reef",42,154,40)
        text("Match all six pairs",45,198,23,muted)
        text(""+(seen.countOneBits()/2)+" of 6",43,295,37,purple)
        text("$turns turns",44,350,25)
        if(j.reefBest>0)text("Best   "+j.reefBest,45,395,22,muted)
        if(finished){
            text("Reef restored!",42,463,29,green)
            if(gain>0)text("+$gain XP",44,502,23,purple)
        }
        button("New board",43,546,258,gold){app.go(Page.REEF)}
        button("All games",43,625,258,lilac){app.go(Page.PLAY)}
        for(i in deck.indices){
            val x=345+i%4*201;val y=105+i/4*202
            val done=seen and (1 shl i)!=0
            val o=zone(x,y,185,185){flip(i)}
            val shown=done || first==i || second==i
            card(x,y+o,185,185,if(done)0xdaf8e8 else if(shown)white else purple)
            if(shown)pic(friends[deck[i]],x+10,y+10+o,165)
            else text("?",x+92,y+119+o,76,white,110,true)
        }
    }
    private fun tidePanel()=with(ui){
        val m=tide.mode
        val i=tide.kind
        val live=m==TideMode.READY || m==TideMode.PLAY
        val top=edgeY
        roundKey(edgeX,top,"back"){app.go(Page.PLAY)}
        if(live || m==TideMode.REST){
            roundKey(1124-edgeX,top,if(live)"pause" else "resume"){primary()}
            val length=74+tide.goal*26
            val l=590-length/2
            pill(l,top,length)
            pic(friends[i],l+5,top+3,50)
            for(j in 0 until tide.goal){
                val x=l+63+j*26
                box(x,top+18,20,20,if(j<tide.score)gold else 0xe9e5f4,10)
                if(j<tide.score)box(x+4,top+21,8,6,0xfff6bd,3)
            }
        }
        when(m){
            TideMode.REST->{
                g.color=java.awt.Color(28,19,62,85);g.fillRect(edgeX-31,top-27,1242-edgeX*2,790-top*2)
                card(399,240,382,243)
                text("Paused",590,302,35,ink,340,true)
                button("Resume",436,331,308,gold){primary()}
                button("All games",436,406,308,lilac,47){app.go(Page.PLAY)}
            }
            TideMode.ARRIVE,TideMode.FRIEND->{
                val end=m==TideMode.FRIEND
                val title=if(end)names[i] else titles[i]
                pill(473,top,234)
                text(title,590,top+37,25,ink,188,true)
                val action=if(end && i==2)"Walk to Coral Keys" else if(end)"Take "+names[i]+" home" else Inlet.entries[i].order
                button(action,443,736-edgeY-60,294,gold,57){primary()}
            }
            TideMode.WON->hint(if(gain>0)"Well done!   +$gain XP" else "Well done!",246)
            TideMode.EGG->hint("Tap the egg   "+tide.cracks+"/3",230)
            else->{
                if(i==1) {
                    val s=if(tide.watching)"Listen…" else "Repeat with 1 – 4    ·    R to replay"
                    hint(s,if(tide.watching)153 else 350)
                }else if(tide.score==0){
                    hint(if(i==0)"Move to catch the pink shells" else "Hold to fly up, release to glide")
                }
            }
        }
    }
    private fun primary(){
        when(tide.mode){
            TideMode.EGG->tide.tapEgg()
            TideMode.FRIEND->{
                j.equip(tide.kind)
                if(tide.kind==2){app.go(Page.ISLANDS,2);app.crossReef()}else app.go(Page.HOME)
            }
            TideMode.ARRIVE->tide.start()
            TideMode.REST->tide.resume()
            else->tide.pause()
        }
        ui.revision++
    }
    private fun toggle(){
        if(finished)enter(page,0)
        if(!started)started=true else paused=!paused
        ui.revision++
    }
    fun aim(x:Int,y:Int,press:Boolean){
        if(page==Page.STARS && moving && x in 0..1180 && ui.hot<0)stars.steer(x/1180f,false)
        if(page!=Page.TIDE || ui.hot!=-1)return
        val t=tide
        if(press && t.mode==TideMode.EGG){primary();return}
        if(press)held=true
        if(t.kind==0 || held)t.finger(ui.px(x).toFloat()/width,ui.py(y).toFloat()/height,press)
    }
    fun release(){held=false;tide.release()}
    fun unfocus(){
        release()
        if(moving)paused=true
        if(page==Page.TIDE)tide.pause()
        ui.revision++
    }
    fun key(k:Int){
        if(page==Page.TIDE){
            when(k){
                in GLFW_KEY_1..GLFW_KEY_4->tide.key(k-GLFW_KEY_1)
                GLFW_KEY_LEFT,GLFW_KEY_UP,GLFW_KEY_W->tide.assist(false)
                GLFW_KEY_RIGHT,GLFW_KEY_DOWN->tide.assist(true)
                GLFW_KEY_ENTER,GLFW_KEY_SPACE->primary()
                GLFW_KEY_R->tide.repeatTune()
            }
        }else if(arcade){
            if(k==GLFW_KEY_ENTER || k==GLFW_KEY_P || !moving && k==GLFW_KEY_SPACE)toggle()
            else if(page==Page.RUSH && moving)when(k){
                GLFW_KEY_A,GLFW_KEY_LEFT->rush.handle(RushInput.LEFT)
                GLFW_KEY_D,GLFW_KEY_RIGHT->rush.handle(RushInput.RIGHT)
                GLFW_KEY_W,GLFW_KEY_UP,GLFW_KEY_SPACE->rush.handle(RushInput.JUMP)
                GLFW_KEY_S,GLFW_KEY_DOWN->rush.handle(RushInput.SLIDE)
            }
        }
    }
    fun tick(dt:Float,keys:Set<Int>){
        when(page){
            Page.REEF->if(second>=0 && app.clock>showUntil){
                if(deck[first]==deck[second]){
                    seen=seen or (1 shl first) or (1 shl second)
                    if(seen.countOneBits()==12){
                        val before=pet.xp;j.reef(turns);gain=pet.xp-before;finished=true
                    }
                }
                first=-1;second=-1;ui.revision++
            }
            Page.TIDE->{
                if(tide.kind==2 && tide.mode==TideMode.PLAY && !held){
                    if(GLFW_KEY_W in keys || GLFW_KEY_UP in keys)tide.finger(.24f,.34f,false)
                    else tide.release()
                }
                val previous=tide.mode
                val lit=tide.flash
                val listening=tide.watching
                tide.tick(dt)
                if(previous!=tide.mode || lit!=tide.flash || listening!=tide.watching)ui.revision++
                if(tide.wonReady){tide.finish(log.pending==tide.kind);ui.revision++}
            }
            Page.RUSH,Page.STARS->if(moving){
                if(page==Page.RUSH){
                    val coins=rush.coins;rush.advance(dt.toDouble())
                    if(coins!=rush.coins)app.audio.note(2)
                    finished=rush.done
                }else{
                    val dir=when{
                        GLFW_KEY_A in keys || GLFW_KEY_LEFT in keys->-1f
                        GLFW_KEY_D in keys || GLFW_KEY_RIGHT in keys->1f
                        else->0f
                    }
                    if(dir!=0f)stars.steer(stars.player+dir*dt,false)
                    if(stars.advance(dt.toDouble(),0f)>0)app.audio.note(stars.streak%4)
                    finished=stars.done
                }
                if(finished){
                    val before=pet.xp
                    if(page==Page.RUSH){
                        j.meters=max(j.meters,rush.distance.toInt())
                        if(rush.coins>=RushGoal)j.earn("play") else j.update()
                    }else {
                        j.update(pet.copy(high=max(pet.high,stars.score)))
                        if(stars.score>=StarGoal)j.earn("play")
                    }
                    gain=pet.xp-before
                }
                ui.revision++
            }
            else->Unit
        }
    }
    fun draw(){
        when(page){
            Page.TIDE->tidePanel()
            Page.REEF->reef()
            Page.RUSH,Page.STARS->arcadeView()
            else->Unit
        }
    }
    private fun arcadeView()=with(ui){
        val jetty=page==Page.RUSH
        val l=edgeX;val top=edgeY
        pic(if(jetty)"rush_bay" else "star_lagoon",l-30,top-26,1240-2*l,788-2*top)
        if(jetty)road() else {
            shadow((stars.player*1180).toInt(),669,96)
            for(drop in stars.flying){
                if(drop.caughtAt>=0 || drop.missed)continue
                pic("quest_toys",(drop.x*1180).toInt()-34,(drop.y*736).toInt()-34,68,tile=if(drop.bonus)7 else 6)
            }
        }
        roundKey(l,top,"back"){app.go(Page.PLAY)}
        if(moving){
            roundKey(1124-l,top,"pause"){toggle()}
            if(jetty){
                pill(441,top,298)
                pic("rush_props",451,top+10,36,tile=3)
                text(""+rush.coins,491,top+36,20,ink,46)
                text(""+rush.distance.toInt()+" m",580,top+36,19,ink,78,true)
                for(i in 0..2){
                    if(i<rush.lives)pic("quest_toys",628+i*33,top+13,30,tile=1)
                    else box(633+i*33,top+18,20,20,0xebe4ed,10)
                }
                if(rush.shield || rush.magnet>0){
                    pill(l,top+74,55)
                    pic("rush_props",l+7,top+81,40,tile=if(rush.shield)5 else 4)
                }
            }else{
                pill(475,top,230)
                pic("quest_toys",486,top+9,38,tile=6)
                text(""+stars.score,533,top+37,23,ink,41)
                pic("quest_toys",578,top+11,34,tile=5)
                text(""+stars.seconds+" s",660,top+36,21,ink,70,true)
            }
        }else{
            val title=when{finished->if(jetty)""+rush.coins+" coins" else ""+stars.score+" points";paused->"Paused";else->page.label}
            val copy=when {
                finished && gain>0->"+$gain XP"
                finished->if(jetty)"Best   "+j.meters+" m" else "Best   "+pet.high
                jetty->"A / D   Move      W   Jump      S   Slide"
                else->"Move the mouse to catch 3 stars"
            }
            card(380,123,420,223)
            text(title,590,183,36,ink,368,true)
            text(copy,590,230,19,muted,365,true)
            val label=when{finished->"Play again";paused->"Resume";jetty->"Collect 10 coins";else->"Start"}
            button(label,437,262,306,gold){toggle()}
        }
    }
    private fun road()=with(ui){
        fun depth(d:Float)=10f/(10f+d)
        fun width(q:Float)= (241*q).toInt()
        fun y(q:Float)=(190+467*q).roundToInt()
        fun cx(q:Float)=590-(rush.cameraX*34*q).toInt()
        fun strip(left:Float,right:Float,a:Float,b:Float,c:Int){
            g.color=Color(c)
            g.fillPolygon(intArrayOf(cx(a)+(left*width(a)).toInt(),cx(b)+(left*width(b)).toInt(),
                cx(b)+(right*width(b)).toInt(),cx(a)+(right*width(a)).toInt()),
                intArrayOf(y(a),y(b),y(b),y(a)),4)
        }
        for(n in 32 downTo -2){
            val z=n*2-rush.distance%2
            val a=depth(z);val b=depth(z+2f)
            strip(-1.63f,1.63f,a,b,0xb4603e)
            strip(-1.57f,1.57f,depth(z+.06f),b,if((n+(rush.distance/2).toInt())%2==0)0xffcc84 else 0xffb967)
            for(l in listOf(-.5f,.5f))strip(l-.009f,l+.009f,a,b,0xe59859)
        }
        shadow(cx(1f)+(rush.x*241).toInt(),657,77)
        for(item in rush.items.asReversed()){
            val d=item.z-rush.distance
            if(item.taken || d< -1.2f || d>56f)continue
            val q=depth(d)
            val s=(q*when(item.kind){JettyItem.COIN->73;JettyItem.GATE->192;JettyItem.PALM,JettyItem.PARASOL->294;else->124}).roundToInt()
            val pos=cx(q)+width(q)*item.lane
            val base=y(q)-if(item.kind==JettyItem.GATE)(42*q).toInt() else 0
            pic("rush_props",pos-s/2,base-s,s,tile=item.kind.ordinal)
        }
    }
    fun scene(w:Int,h:Int){
        width=w;height=h
        app.renderer.habitat(w,h,tide.pose())
    }
    fun overlay(h:Int)=with(ui){
        if(arcade){
            val jetty=page==Page.RUSH
            val x=if(jetty)590+(rush.x*241-rush.cameraX*34).toInt() else (stars.player*1180).toInt()
            val feet=if(jetty)657-(if(moving)(rush.jump*181).toInt() else 0) else 669
            val caught=stars.lastCatch?.let{(stars.elapsed-it.caughtAt)/.44f} ?: 1f
            val pose=LimePose(app.clock,Mood.SUN,if(!jetty && caught<1f)Move.WIN else Move.IDLE,
                caught.coerceIn(0f,1f),0f,if(jetty)180f else 0f,Growth.at(pet.xp).shape,
                running=jetty,cadence=rush.stepPhase,sliding=rush.duck,flight=rush.jump,landing=rush.landing)
            app.renderer.hero(pet,pose,px(x),h-py(feet),(scale*if(jetty)236 else 330).roundToInt())
        }
    }
}
