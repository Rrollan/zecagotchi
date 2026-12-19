package com.solagotchi

import kotlin.math.*

internal enum class TrailStep { START, FIND, DELIVER, DONE }
internal enum class TrailSound { OBJECT, PICK, JUMP, FRIEND, WIN, GATE, CROSS }
internal data class WalkHud(val isle:Int,val title:String,val detail:String,val button:String,
    val near:Boolean,val counter:String,val hinted:Boolean,val cleared:Boolean,
    val racing:Boolean=false,val timer:String="",val theirProgress:Int=0,
    val playing:Boolean=false,val invite:String="",val friends:Boolean=false,val crossing:Boolean=false)
internal data class WalkFrame(
    val pip:Spot,val camera:Spot,val width:Float,val yaw:Float,val speed:Float,val stride:Float,
    val air:Float,val landing:Float,val isle:Int,val step:TrailStep,val mask:Int,val target:Spot?,
    val destination:Spot?,val age:Float,val cheer:Float,val burst:Float,val particles:Spot,
    val npc:Spot,val next:Spot?,val lit:Boolean,val focus:Int,val race:RaceView?,val life:LifeFrame, val outer:Boolean=false, val built:Int=0,val wild:WildFrame?=null,val hatchling:Spot?=null,
    val passage:Boolean=false,val deck:Float=-1f,val oppositeDone:Boolean=false
)

/** Simulation time only. The Android host owns progress and sound. */
internal class IslandWalk(start:Int, unlocked:Int, var slow:Boolean=false,
    var sound:(TrailSound,Int)->Unit={_,_->}, var reward:(Int,Int)->Unit={_,_->}){
    var outer=false; private set
    fun offshore()=apply { outer=true }
    private var other:IslandWalk?=null
    private var arrival:IslandWalk?=null
    private var deck=-1f
    private var headingNorth=true
    val crossing get()=deck>=0f
    private val linked get()=other?.limit==2 && limit==2
    private val atPassage get()=linked && at==Passage.port(outer)
    fun connect(peer:IslandWalk){
        require(peer.outer!=outer)
        other=peer;peer.other=this
    }
    fun takeArrival()=arrival.also { arrival=null }
    private var aspect=1.6f
    private var heightFit=5.5f
    fun viewport(heightOverWidth:Float,minimumHeight:Float=5.5f) {
        aspect=heightOverWidth.coerceIn(.20f,4f)
        heightFit=minimumHeight
    }
    private val field get()=max(zoom,heightFit/aspect)
    private val lens:Spot get(){
        // Leave enough exposed planks above the desktop task bar on the return side.
        val coral=Isles.span-if(outer)0f else Passage.offset
        val centered=if(linked)(1f-abs(camera.z-coral)/4.4f).coerceAtLeast(0f) else 0f
        return camera.plus(0f,(-.83f+.9f*centered)*((1.50f-aspect)*1.7f).coerceIn(0f,1f))
    }
    private val jumpItem get()=at==if(outer)0 else 2
    fun finished(i:Int)=phases[i]==TrailStep.DONE
    private fun item(j:Int)=if(outer && at==1 && !slow)OuterIsles.firefly(j,time) else Isles.items(at)[j]
    private var hatchling:Spot?=null
    var eggReady:(Int)->Unit={}
    var waiting=0;private set
    fun restoreEggs(value:Int){waiting=value and completed.inv() and 7}
    var wild:WildGame?=null;private set
    val busy get()=outing!=null || wild!=null
    val buddyName get()=if(outer)WildGame.friends[at] else Inlet.entries[at].buddy
    fun chooseFlower(index:Int){wild?.select(index,sound)}
    var outing:IslandOuting?=null;private set
    var bond:(Int)->Int={0}
    var completed=0;private set
    fun restoreGardens(mask:Int){completed=mask and 7}
    private val repeats=IntArray(3)
    private var petAt=-10f
    private var joyAt=-10f
    private var waterAt=-10f
    private var waterSpot:Spot?=null
    private var lookAt=-10f
    private var followUntil=-10f
    private var pace=0f
    private var parkedSince=0f
    private var nextHop=-1f
    private fun clearMoments(){
        followUntil=-1f;petAt=-10f;joyAt=-10f;waterAt=-10f;lookAt=-10f;nextHop=-1f;pace=0f
        parkedSince=time;waterSpot=null
    }
    fun playTogether(){
        if(race!=null || busy)return
        if(onRoad || guided){say("Finish crossing the bridge");return}
        stop();clearMoments()
        if(outer){
            wild=WildGame(at,repeats[at]++%3,slow,completed and (1 shl at)!=0)
            if(waiting and (1 shl at)!=0)wild!!.resumeEgg()
            pip=wild!!.player;camera=Isles.at(at);yaw=0f;hop=-10f
            npc=wild!!.buddy
        }else outing=IslandOuting(at,slow,repeats[at]++%3)
        help=false;reportUntil=-1f;expiry=-1f;greet=-10f
        focus=at;focusAt=time;joyAt=time
        sound(TrailSound.FRIEND,at)
    }
    fun endOuting(){
        if(!busy)return
        if(wild!=null){npc=Isles.friend(at);pip=Isles.rest[at];wild=null}
        outing=null;stop();parkedSince=time
    }
    private val playHit:(Spot,Int)->Unit={p,j->
        sparkle(p);joyAt=time;sound(TrailSound.PICK,j)
        if(at==0 && time-hop>.55f)hop=time
    }
    private fun finishOuting(){
        val bit=1 shl at
        if(outer && completed and bit==0)hatchling=Isles.at(at,-.92f,.35f)
        endOuting()
        completed=completed or bit
        waiting=waiting and bit.inv()
        val earned=bond(at)
        say((if(outer)"$buddyName’s family!" else when(at){0->"Perfect rally!";1->"Lumi loves your tune!";else->"Garden in bloom!"})+
            if(earned>0)"  +$earned XP" else "")
        sparkle(pip);greet=time;petAt=time;joyAt=time;followUntil=time+4f
        sound(TrailSound.WIN,3)
    }
    private fun splash(p:Spot){
        if(time-waterAt<.19f)return
        waterSpot=p;waterAt=time
        if(stage!=TrailStep.FIND && stage!=TrailStep.DELIVER)lookAt=time
        sound(TrailSound.OBJECT,2)
    }
    fun cuddle(){
        if(race!=null || busy || onRoad || time-petAt<.6f)return
        greet=time;petAt=time;joyAt=time;followUntil=time+9f
        help=false;expiry=-1f;reportUntil=-1f
        sound(TrailSound.FRIEND,at)
        if(stage==TrailStep.DONE || stage==TrailStep.START && at!=1)say(buddyName+" will follow you")
    }
    private fun companion(dt:Float) {
        if(time>=nextHop && nextHop>0f){joyAt=time;nextHop=-1f}
        val old=npc
        val base=Isles.friend(at)
        val follow=!onRoad && (stage==TrailStep.DONE && (time<followUntil || time-greet<3.8f || pip.distance(base)<.8f)
            || stage==TrailStep.START && at!=1 && (time<followUntil || pip.distance(base)<.75f))
        val partner=outing
        val perch=IslandLife.lookout[at]
        val target=when{
            partner!=null->partner.buddy
            follow->pip.plus(if(pip.x>Isles.route.center(at))-.9f else .9f,.04f)
            at==1 && stage==TrailStep.FIND->item(count).plus(.46f,-.32f)
            stage==TrailStep.DELIVER || request==2 || stage==TrailStep.START && at==1->base
            time-lookAt<2.4f->perch
            stage==TrailStep.DONE && !slow && (time-parkedSince)%13f in 4f..8f->perch
            slow->base
            else->base.plus(.148f*sin(time*1.64f+at),.085f*sin(time*1.29f))
        }
        val dest=if(at==1 || Isles.sand(at,target))target else base
        val step=if(follow || partner!=null || at==1)4.9f else 2.25f
        npc=npc.mix(dest,min(1-exp(-dt*step),dt*(if(follow)3.35f else 2.4f)/max(.001f,old.distance(dest))))
        pace+=(min(1f,old.distance(npc)/(dt*1.34f))-pace)*(1-exp(-dt*12))
    }
    var podium:(Int,Int)->Unit={_,_->}
    var race:TrailRace?=null; private set
    private val dashReady get()=race!=null && time-hop>=1.7f
    private var reverse=false
    private var raceReport=""
    private var reportUntil=-1f
    private val paceBest=IntArray(3)
    fun setBest(i:Int,centis:Int){paceBest[i]=centis}
    private fun seconds(cs:Int)=""+cs/100+"."+((cs%100)/10)+cs%10+"s"
    fun raceFriend(){
        if(stage!=TrailStep.DONE || race!=null || busy || onRoad)return
        stop()
        clearMoments()
        val r=TrailRace(at,reverse,slow)
        reverse=!reverse
        race=r;pip=r.start;npc=r.rival;camera=Isles.at(at)
        yaw=0f;hop=-10f;greet=-10f;lastBurst=-10f;expiry=-1f;reportUntil=-1f
        sound(TrailSound.OBJECT,0)
    }
    fun leaveRace(){
        race=null;stop();npc=Isles.friend(at);reportUntil=-1f
    }
    private fun raceStep(r:TrailRace,dt:Float){
        val old=r.passed
        val goal=r.goal
        val before=r.countdown
        r.tick(dt,pip)
        npc=r.rival
        if(before!=r.countdown)sound(TrailSound.OBJECT,3-r.countdown)
        if(!r.finished){
            if(old!=r.passed){
                sparkle(goal);sound(TrailSound.PICK,(r.passed-1)%4)
            }
            return
        }
        leaveRace()
        if(r.won){
            val pb=paceBest[at]==0 || r.time<paceBest[at]
            if(pb)paceBest[at]=r.time
            raceReport=if(pb)"New best!  "+seconds(r.time) else "You win!  "+seconds(r.time)
            podium(at,r.time)
            sparkle(pip);greet=time;sound(TrailSound.WIN,3)
        }else{
            raceReport=buddyName+" wins  •  "+r.passed+"/"+r.total
            sparkle(npc);sound(TrailSound.FRIEND,1)
        }
        reportUntil=time+4.5f
    }
    var limit=unlocked.coerceIn(0,2); private set
    private var nav=IslandPaths(limit)
    var at=start.coerceIn(0,limit); private set
    var pip=Isles.rest[at]; private set
    var time=0f; private set
    private val phases=Array(3){TrailStep.START}
    private val masks=IntArray(3)
    private val elapsed=FloatArray(3)
    private val starts=FloatArray(3){-5f}
    val stage get()=phases[at]
    val mask get()=masks[at]
    private var axis=Spot(0f,0f)
    private var walk=emptyList<Spot>()
    private var index=0
    private var vx=0f
    private var vz=0f
    private var yaw=0f
    private var stride=0f
    private var speed=0f
    private var hop=-10f
    private var lastBurst=-10f
    private var burstAt=pip
    private var greet=-10f
    private var lastStop=-10f
    private var request=-1
    private var autoJump=false
    private var guided=false
    private var camera=Isles.at(at)
    private var zoom=5.94f
    private var npc=Isles.friend(at)
    private var help=true
    private var notice=""
    private var expiry=-1f
    private var focus=-1
    private var focusAt=-10f
    private val air get()=wild?.height ?: if(time-hop<.51f) max(0f,sin((time-hop)*PI.toFloat()/.51f)) else 0f
    private val onRoad get()=crossing || !Isles.sand(at,pip)
    val moving get()=index<walk.size
    private val age get()=time-starts[at]
    val count get()=mask.countOneBits()
    private val quota get()=Isles.items(at).size
    val currentGoal:Spot? get()=when(stage){
        TrailStep.START->Isles.prop(at)
        TrailStep.FIND->if(at==1)item(count) else Isles.items(at).filterIndexed{j,_->mask and (1 shl j)==0}.minByOrNull{it.distance(pip)}
        TrailStep.DELIVER->if(at==2)Isles.light else Isles.friend(at)
        TrailStep.DONE->null
    }

    fun attach(unlocked:Int,pending:Int?,cleared:Int){
        val cap=unlocked.coerceIn(0,2)
        if(limit!=cap){limit=cap;nav=IslandPaths(limit)}
        for(i in 0..2)if((cleared and (1 shl i)!=0 || pending==i) && phases[i]==TrailStep.START)phases[i]=TrailStep.DONE
    }
    fun reenter(i:Int){
        if(i !in 0..limit)return
        deck=-1f;arrival=null;focus=-1;focusAt=-10f
        leaveRace()
        clearMoments();endOuting()
        at=i;hatchling=null;pip=Isles.rest[i];camera=Isles.at(i);npc=Isles.friend(i)
        yaw=0f;greet=-10f;hop=-10f;lastBurst=-10f;expiry=-1f
    }
    fun stop(){
        axis=Spot(0f,0f);vx=0f;vz=0f;speed=0f
        cancelPath()
    }
    private fun cancelPath(){
        walk=emptyList();index=0;request=-1;autoJump=false;guided=false
    }
    private fun say(s:String){notice=s;expiry=time+2.15f}
    private fun sparkle(p:Spot){burstAt=p;lastBurst=time}
    fun jump(){
        wild?.let{it.action();sound(TrailSound.JUMP,at);return}
        if(time-hop<.55f || race!=null && (!dashReady || race!!.countdown>0))return
        help=false;hop=time;sound(TrailSound.JUMP,1)
        if(race==null && outing==null && pip.distance(npc)<1.9f)nextHop=time+.16f
    }
    fun drag(dx:Float,dz:Float){
        if(crossing){
            if(abs(dz)>.45f)headingNorth=dz<0f
            return
        }
        if(request==3 && (if(outer)dz else -dz)>.38f)return
        wild?.let{it.steer(dx);return}
        val v=hypot(dx,dz).coerceAtLeast(1f)
        axis=Spot(dx/v,dz/v)
        cancelPath();help=false
    }
    fun release(){axis=Spot(0f,0f);wild?.steer(0f)}
    fun go(p:Spot,intent:Int=-1,leap:Boolean=false){
        if(wild!=null || crossing)return
        stop();help=false
        if((race!=null || outing!=null) && !Isles.sand(at,p))return
        walk=nav.path(pip,p);request=intent;autoJump=leap
        if(walk.isEmpty())say("Try the open shore")
    }
    private fun depart(){
        if(!atPassage || busy || race!=null || crossing)return
        expiry=-1f;reportUntil=-1f
        go(Passage.mouth(outer),intent=3)
        guided=moving
    }
    private fun board(){
        cancelPath();release();clearMoments()
        deck=if(outer)1f else 0f
        headingNorth=!outer
        pip=Passage.mouth(outer)
        greet=-10f;expiry=-1f;reportUntil=-1f
    }
    private fun land(){
        val across=headingNorth!=outer
        val dest=if(across)checkNotNull(other) else this
        deck=-1f
        if(across){
            val shift=if(outer)-Passage.offset else Passage.offset
            // Keep the same camera, step phase, lighting and animation clock.
            val delta=time-dest.time
            for(i in dest.starts.indices)dest.starts[i]+=delta
            dest.time=time
            dest.reenter(Passage.port(dest.outer))
            dest.viewport(aspect,heightFit)
            dest.pip=pip.plus(0f,shift)
            dest.camera=camera.plus(0f,shift)
            dest.zoom=zoom;dest.yaw=yaw;dest.stride=stride
            dest.hop=hop;dest.lastStop=time
            sound(TrailSound.CROSS,dest.at)
            arrival=dest
            pip=Isles.rest[at];camera=Isles.at(at)
        }
        val pace=speed
        dest.go(Isles.rest[dest.at])
        dest.speed=pace;dest.guided=dest.moving
    }
    fun cross(i:Int){
        if(crossing)return
        if(atPassage && i==if(outer)-1 else 3){depart();return}
        endOuting()
        if(race!=null)leaveRace()
        if(i !in 0..limit){
            say("Hatch "+Inlet.entries[limit].buddy+" first");sound(TrailSound.GATE,4);return
        }
        reportUntil=-1f
        go(Isles.rest[i]);guided=true
        say("To "+islandName(i,outer))
    }
    fun guide(){
        if(wild!=null){jump();return}
        outing?.let{a->
            a.assistTarget()?.let {go(it)}
            return
        }
        if(race!=null)return
        if(atPassage && !outer && stage==TrailStep.DONE){depart();return}
        val target=currentGoal ?: return
        go(target,if(stage==TrailStep.START || stage==TrailStep.DELIVER)1 else 0,
            jumpItem && stage==TrailStep.FIND)
    }
    private fun hello(){
        if(stage==TrailStep.DONE){cuddle();return}
        greet=time;joyAt=time;petAt=time;sparkle(npc);sound(TrailSound.FRIEND,at)
        if(outer){
            say(when(stage){
                TrailStep.START->OuterIsles.interactive[at]
                TrailStep.FIND->OuterIsles.cheer[at]
                else->OuterIsles.deliver[at]
            })
            return
        }
        say(when(stage){
            TrailStep.DONE->listOf("Mango does a little dance!","Lumi sings back!","Puff flaps along!")[at]
            TrailStep.START->listOf("Shake my palm tree!","Follow the lights!","Find the lighthouse!")[at]
            TrailStep.FIND->listOf("Three oranges, please!","Chase the glowing crystal!","Jump for the sparks!")[at]
            TrailStep.DELIVER->if(at==2)"Light the beacon!" else "You found them!"
        })
    }
    fun replay(){
        if(crossing)return
        endOuting();clearMoments();leaveRace()
        phases[at]=TrailStep.START;masks[at]=0;elapsed[at]=0f
        npc=Isles.friend(at);greet=-10f;expiry=-1f;starts[at]=-5f
        guide()
    }
    private fun begin(){
        phases[at]=TrailStep.FIND;starts[at]=time;elapsed[at]=0f
        focus=at;focusAt=time;expiry=-1f
        sound(TrailSound.OBJECT,at);sparkle(Isles.prop(at))
        if(at==1)greet=time
    }
    private fun finish(){
        phases[at]=TrailStep.DONE;greet=time;starts[at]=time
        sound(TrailSound.WIN,3);sparkle(pip)
        reward(at,(elapsed[at]*100f).roundToInt().coerceAtLeast(1))
    }
    fun result(isBest:Boolean,xp:Int){
        say((if(outer)OuterIsles.success else listOf("Mango’s picnic","Cave in harmony","Beacon lit"))[at]+
            (if(xp>0)"  +$xp XP" else if(isBest)"  •  Best time!" else "  ✓"))
    }
    // Landmarks have projected hit areas above the ground. A canopy tap
    // selects the reachable foot of the palm, even on a narrow screen.
    fun petAt(x:Float,y:Float,aspect:Float):Boolean{
        if(race!=null || busy || onRoad)return false
        val dx=(x-.5f)*field+lens.x-npc.x
        val dy=(.5f-y)*field*aspect+(npc.z-lens.z)*Isles.sinPitch-(if(at==0).39f else .59f)*Isles.cosPitch
        if(hypot(dx,dy)>.65f)return false
        cuddle();return true
    }
    fun tap(x:Float,y:Float,aspect:Float){
        help=false
        val camera=lens
        val wx=camera.x+(x-.5f)*field
        val wy=(.5f-y)*field*aspect
        fun hit(p:Spot,up:Float,r:Float):Boolean =
            hypot(wx-p.x,wy+(p.z-camera.z)*Isles.sinPitch-up*Isles.cosPitch)<r
        if(crossing){
            val z=camera.z-(wy-Passage.height(deck)*Isles.cosPitch)/Isles.sinPitch
            if(abs(z-pip.z)>.32f)headingNorth=z<pip.z
            return
        }
        race?.let{r->
            val p=Spot(wx,camera.z-wy/Isles.sinPitch)
            if(hit(r.goal,.10f,.55f))go(r.goal)
            else if(hit(pip,.48f,.32f))jump()
            else if(Isles.sand(at,p))go(p)
            return
        }
        wild?.let{a->
            val dx=wx-Isles.at(at).x
            if(a.won || at==0)jump()
            else if(at==1)chooseFlower((dx/1.12f).roundToInt()+1)
            else a.steer(dx*.58f)
            return
        }
        val ground=Spot(wx,camera.z-wy/Isles.sinPitch)
        outing?.let{a->
            val v=a.frame()
            if(at==1){
                for(p in IslandLife.chimes)if(hit(p,.34f,.58f)){go(p);return}
            }
            if(v.goal!=null && (hit(v.goal,.09f,.55f) || v.piece!=null && hit(v.piece,v.height,.47f)))go(v.goal)
            else if(hit(pip,.51f,.39f))jump()
            else if(Isles.sand(at,ground))go(ground)
            return
        }
        if(stage==TrailStep.FIND){
            val items=Isles.items(at)
            for(j in items.indices){
                if(mask and (1 shl j)!=0 || at==1 && j!=count)continue
                if(hit(item(j),if(jumpItem).76f else if(outer && at==1).42f else .23f,.42f)){
                    go(item(j),0,jumpItem);return
                }
            }
        }
        if(atPassage){
            for(j in 1 until Passage.planks){
                val u=j.toFloat()/Passage.planks
                if(hit(Passage.point(outer,u),Passage.height(u),.50f)){depart();return}
            }
        }
        if(!outer && !onRoad && !guided && hit(IslandLife.toy(at),IslandLife.toyHeight[at],if(at==0).76f else .67f)){
            playTogether();return
        }
        if(hit(npc,if(at==0).40f else .59f,.54f)){
            if(stage==TrailStep.DONE){cuddle();return}
            go(if(stage==TrailStep.DELIVER && at!=2)Isles.friend(at) else npc,2);return
        }
        val prop=Isles.prop(at)
        val landmark=when(at){
            0 -> hit(Isles.at(0,-1.28f,-1.03f),1.83f,1.04f)
            1 -> hit(Isles.at(1,.85f,-1.11f),1.16f,1.06f)
            else -> hit(Isles.at(2,-1.03f,-1.15f),1.47f,1.13f)
        }
        if(landmark || hit(prop,.06f,.28f)){ go(prop,1);return }
        if(hit(pip,.49f,.4f)){jump();return}
        for(i in 0..1){
            if((hit(Isles.bridge(i,.5f),.2f,1.27f) || hit(Isles.gate(i),.22f,.38f)) && at in i..i+1){
                cross(if(at==i)i+1 else i);return
            }
        }
        val target=ground
        if(!onRoad && IslandLife.water(at,target)){splash(target);return}
        if(Isles.place(target)>limit){cross(limit+1);return}
        go(target)
    }
    private fun arrive(){
        val intent=request
        val auto=autoJump
        cancelPath()
        if(intent==3 && atPassage){board();return}
        if(auto)jump()
        if(intent==2 && time-greet>.65f && stage!=TrailStep.DELIVER && !(at==1 && stage==TrailStep.START))hello()
        if(intent==1 && time-greet>.65f && stage!=TrailStep.START && stage!=TrailStep.DELIVER && time-focusAt>.75f){
            focus=at;focusAt=time;sound(TrailSound.OBJECT,at);sparkle(Isles.prop(at))
        }
    }
    private fun activity(){
        if(guided || onRoad)return
        if(stage==TrailStep.START && pip.distance(Isles.prop(at))<.35f){begin();return}
        if(stage==TrailStep.DELIVER && pip.distance(if(at==2)Isles.light else Isles.friend(at))<.44f){
            if(outer && at==2 && count<quota){
                phases[at]=TrailStep.FIND;focus=at;focusAt=time
                sparkle(pip);sound(TrailSound.OBJECT,count);return
            }
            finish();return
        }
        if(stage!=TrailStep.FIND || age<.42f)return
        for(j in Isles.items(at).indices){
            val p=item(j)
            if(mask and (1 shl j)!=0 || at==1 && j!=count || pip.distance(p)>.323f) continue
            if(jumpItem && air<.39f)continue
            masks[at]=mask or (1 shl j);sparkle(p)
            sound(TrailSound.PICK,if(at==1)j else count-1)
            if(count==quota || outer && at==2){phases[at]=TrailStep.DELIVER;expiry=-1f}
            return
        }
    }
    fun tick(seconds:Float){
        var remain=seconds.coerceIn(0f,.12f)
        while(remain>0f){
            val dt=min(remain,.0125f);remain-=dt;time+=dt
            val w=wild
            if(w!=null){
                w.tick(dt,sound)
                if(w.egg && waiting and (1 shl at)==0){
                    waiting=waiting or (1 shl at)
                    eggReady(at)
                    sound(TrailSound.WIN,3)
                }
                val path=w.player
                speed=if(w.i==2)1f else 0f
                stride+=dt*12f
                pip=path
                if(w.done)finishOuting()
                continue
            }
            if(outing==null && (stage==TrailStep.FIND || stage==TrailStep.DELIVER))elapsed[at]+=dt
            val old=pip
            val r=race
            if(r!=null && r.countdown>0){
                raceStep(r,dt);continue
            }
            val boost=if(r!=null && time-hop<.50f)1f+.95f*air else 1f
            if(crossing){
                deck=(deck+dt*(if(headingNorth).56f else -.56f)).coerceIn(0f,1f)
                pip=Passage.point(outer,deck)
            }else if(moving){
                val goal=walk[index]
                val distance=goal.distance(pip)
                val step=dt*boost*(if(guided)3.6f else 2.52f)
                pip=if(distance<=step)goal else pip.mix(goal,step/distance)
                if(distance<=step)index++
            } else {
                val a=1f-exp(-22f*dt)
                vx+=(axis.x*2.68f*boost-vx)*a;vz+=(axis.z*2.68f*boost-vz)*a
                if(abs(vx)<.012f)vx=0f
                if(abs(vz)<.012f)vz=0f
                val x=pip.plus(vx*dt,0f)
                if(if(r==null && outing==null)Isles.valid(x,limit) else Isles.sand(at,x))pip=x
                val z=pip.plus(0f,vz*dt)
                if(if(r==null && outing==null)Isles.valid(z,limit) else Isles.sand(at,z))pip=z
            }
            val i=Isles.place(pip)
            if(i!=at){
                clearMoments();at=i;hatchling=null;greet=-10f;npc=Isles.friend(i);expiry=-1f
                sound(TrailSound.CROSS,i)
            }
            val amount=old.distance(pip)
            val run=min(1f,amount/(dt*2.44f))
            speed+=(run-speed)*(1f-exp(-22f*dt))
            val facing=if(run>.08f){
                lastStop=time
                atan2(pip.x-old.x,pip.z-old.z)*57.29578f
            }else if(time-lastStop>.43f)0f else yaw
            val delta=((facing-yaw+540f)%360f)-180f
            yaw=(yaw+delta*(1f-exp(-dt*if(run>.08f)16f else 7f))+360f)%360f
            stride+=amount*7.47f
            if(crossing){
                camera=camera.mix(pip,1-exp(-dt*8.6f))
                zoom+=(6.54f-zoom)*(1-exp(-dt*5f))
                if(deck==0f || deck==1f){land();return}
                continue
            }
            if(!moving && walk.isNotEmpty())arrive()
            if(crossing)continue
            if(atPassage && !moving && !busy && r==null && (if(outer)axis.z else -axis.z)>.38f){
                val mouth=Passage.mouth(outer)
                if(abs(pip.x-mouth.x)<.46f && (if(outer)pip.z-mouth.z else mouth.z-pip.z)>=-.08f){
                    depart()
                    continue
                }
            }
            if(r!=null){
                raceStep(r,dt)
                continue
            }
            val diversion=outing
            if(diversion==null)activity() else {
                diversion.tick(dt,pip,playHit)
                if(diversion.done)finishOuting()
            }
            companion(dt)
            if(outer && completed and (1 shl at)!=0 && !onRoad){
                val base=Isles.at(at)
                val target=pip.plus(if(pip.x>base.x)-.65f else .65f,if(pip.z>base.z+.93f)-.26f else .28f)
                val prev=hatchling ?: Isles.rest[at]
                val follow=if(Isles.sand(at,target))target else base.plus(0f,.57f)
                hatchling=prev.mix(follow,1f-exp(-dt*5f))
            }
            val center=Isles.at(at)
            val weight=if(aspect<1.24f && !onRoad).09f else (abs(pip.z-center.z)/2.44f).coerceIn(.28f,1f)
            val target=center.mix(pip,weight)
            camera=camera.mix(target,1-exp(-dt*8.6f))
            zoom+=((if(onRoad)6.54f else 5.94f)-zoom)*(1-exp(-dt*5f))
        }
    }
    fun frame()=WalkFrame(pip,lens,field,yaw,speed,stride,air,(1-abs(time-hop-.51f)*7).coerceIn(0f,1f),
            at,stage,mask,if(!busy && !crossing)currentGoal else outing?.goal,walk.lastOrNull(),age,if(slow)0f else (1f-(time-greet)*.94f).coerceIn(0f,1f),
            (1f-(time-lastBurst)*1.48f).coerceIn(0f,1f),burstAt,npc,
            when{
                stage!=TrailStep.DONE || busy || crossing->null
                at<limit->Isles.gate(at)
                atPassage && !outer->Passage.mouth(false)
                else->null
            },
            phases[2]==TrailStep.DONE,if(time-focusAt<.9f)focus else -1,race?.view(),
            LifeFrame(outing?.frame(),completed,(1f-(time-petAt)*.70f).coerceIn(0f,1f),
                if(slow)0f else (1f-(time-joyAt)*1.30f).coerceIn(0f,1f),pace,
                waterSpot,time-waterAt,followUntil>time),outer,
            when(phases[2]){
                TrailStep.DONE->3
                TrailStep.DELIVER->masks[2].countOneBits()-1
                else->masks[2].countOneBits()
            },wild?.frame(),if(onRoad || race!=null || busy)null else hatchling,
            linked,deck,other?.finished(Passage.port(!outer))==true)

    fun hud(pending:Int?,best:Int):WalkHud {
        if(crossing)return WalkHud(at,"","","",false,"",false,false,crossing=true)
        wild?.let { return WalkHud(at,it.title,it.detail,it.button,false,"",false,false,playing=true) }
        val who=buddyName
        race?.let{r->
            val waiting=r.countdown>0
            val cooldown=ceil((1.7f-time+hop)*10).toInt().coerceAtLeast(1)
            return WalkHud(at,if(waiting)"Ready… "+r.countdown else "Race $who  "+r.passed+"/"+r.total,
                if(waiting)"Two laps • Beat $who" else "Run through the gold rings",
                if(dashReady || waiting)"Dash" else ""+cooldown/10+"."+cooldown%10+"s",
                false,"",false,false,true,""+r.time/100+"."+r.time/10%10+"s",r.theirs)
        }
        outing?.let{a->
            return WalkHud(at,a.title,a.tip,"Jump",false,"",false,false,playing=true)
        }
        val near=!onRoad && pip.distance(npc)<.98f
        val done=stage==TrailStep.DONE
        val hatch=!outer && pending==at && done
        val task=when{
            hatch->"Hatch your egg"
            done && atPassage && !outer->"Walk to "+islandName(0,true)
            done->if(at<2)"Walk to "+islandName(at+1,outer) else islandName(at,outer)
            outer && stage==TrailStep.START->OuterIsles.intro[at]
            outer && stage==TrailStep.DELIVER->OuterIsles.deliver[at]
            outer->OuterIsles.hunt[at]
            stage==TrailStep.START->listOf("Shake the palm","Wake up Lumi","Visit the lighthouse")[at]
            stage==TrailStep.DELIVER->listOf("Bring fruit to Mango","Sing with Lumi","Light the beacon")[at]
            else->listOf("Gather oranges","Follow Lumi’s lights","Jump for sparks")[at]
        }
        val title=if(reportUntil>time)raceReport else if(expiry>time)notice else task
        val detail=when {
            reportUntil>time->if(paceBest[at]>0)"Race record  "+seconds(paceBest[at]) else "Tap Race to try again"
            expiry>time->task
            hatch->"A new friend is waiting"
            done->if(best>0)"Best "+best/100+"."+best/10%10+"s" else "Visit $who or play again"
            outer && stage==TrailStep.START->OuterIsles.hint[at]
            outer && stage==TrailStep.DELIVER->if(at==2)"Take it to the scarf" else "Run over to $who"
            outer->OuterIsles.how[at]
            stage==TrailStep.START->listOf("Mango needs a snack","Tap the bat by the cave","Puff needs a light")[at]
            stage==TrailStep.DELIVER->if(at==2)"Take the sparks to the tower" else "Run over to $who"
            else->listOf("Run through the fruit","Touch the glowing crystals","Jump under each light")[at]
        }
        val button=when {
            hatch->"Hatch"
            done && (at<limit || atPassage && !outer)->"Cross"
            done->"Race"
            stage==TrailStep.FIND && (!outer || jumpItem)->"Jump"
            else->"Go"
        }
        return WalkHud(at,title,detail,button,near,if(stage==TrailStep.FIND && expiry<=time)"$count/$quota" else "",help && time<5f,done,
            invite=if(!outer && !onRoad && !moving && !hatch && (stage==TrailStep.START || done) &&
                expiry<=time && reportUntil<=time && time-parkedSince>4f &&
                completed and (1 shl at)==0 && time-lastStop>1.8f)IslandLife.hints[at] else "",
            friends=completed and (1 shl at)!=0)
    }
}
