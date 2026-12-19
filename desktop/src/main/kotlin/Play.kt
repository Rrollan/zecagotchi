package com.solagotchi

import java.util.prefs.Preferences
import org.lwjgl.glfw.GLFW.*
import org.lwjgl.glfw.Callbacks.glfwFreeCallbacks
import kotlin.math.*

internal class Play(val window:Long,val renderer:Renderer,private val check:Boolean) {
    private val prefs=if(check)null else Preferences.userRoot().node("com.zecagotchi.islands")
    private val audio=Chimes(!check).also{it.muted=prefs?.getBoolean("mute",false) ?: false}
    private val journal=Journal(prefs)
    private var medals=prefs?.getInt("friends",0) ?: 0
    private val bays=Array(2){region->
        val first=region*3
        IslandWalk(0,2).apply{
            if(region==1)offshore()
            sound={_,k->audio.note(k)}
            restoreGardens(medals shr first)
            if(region==1){
                restoreEggs(prefs?.getInt("eggs",0) ?: 0)
                eggReady={prefs?.putInt("eggs",waiting)}
            }
            attach(2,if(region==0)journal.islands.pending else null,(prefs?.getInt("trails",0) ?: 0) shr first)
            bond={i->
                medals=medals or (1 shl (i+first))
                prefs?.putInt("friends",medals)
                journal.award(i+first,false)
            }
            reward={i,score->
                val key="record"+(i+first)
                val pb=score<(prefs?.getInt(key,Int.MAX_VALUE) ?: Int.MAX_VALUE)
                if(pb)prefs?.putInt(key,score)
                prefs?.putInt("trails",(prefs.getInt("trails",0) or (1 shl (i+first))))
                result(pb,journal.award(i+first,true))
            }
            for(i in 0..2)setBest(i,prefs?.getInt("race"+(i+first),0) ?: 0)
            podium={i,score->
                val key="race"+(first+i)
                if(score<(prefs?.getInt(key,Int.MAX_VALUE) ?: Int.MAX_VALUE))prefs?.putInt(key,score)
            }
        }
    }
    init { bays[0].connect(bays[1]) }
    private var game=bays[1]
    private val app=AppScreen(window,renderer,journal,audio,::visit,::active,{medals},{game.cross(3)})
    private val panel=Console(app.ui,::activate)
    private val exploring get()=app.page==Page.ISLANDS
    private var w=0
    private var h=0
    private var lastAxis=false
    private var mx=0.0
    private var my=0.0
    private var ratio=1.0
    private val keys=mutableSetOf<Int>()
    private val hand=glfwCreateStandardCursor(GLFW_HAND_CURSOR)
    private fun active()=game.at+if(game.outer)3 else 0
    private fun hud()=game.hud(if(game.outer)null else journal.islands.pending,prefs?.getInt("record"+active(),0) ?: 0)
    private fun leave(){
        if(game.busy)game.endOuting()
        else if(game.race!=null)game.leaveRace()
        game.stop()
    }
    private fun visit(n:Int){
        leave();panel.reset();keys.clear()
        game=bays[n/3]
        game.reenter(n%3)
        prefs?.putInt("port",n)
    }
    private fun home(){leave();keys.clear();app.go(Page.HOME)}
    private fun activate(id:Int){
        when(id){
            in 0..5->visit(id)
            10->when{
                game.wild!=null || game.race!=null->game.jump()
                game.outing!=null->game.guide()
                hud().button=="Hatch"->app.go(Page.TIDE,game.at)
                hud().button=="Cross"->game.cross(game.at+1)
                hud().button=="Race"->game.raceFriend()
                hud().button=="Jump"->game.jump()
                else->game.guide()
            }
            11->if(game.busy || game.race!=null)leave() else if(hud().cleared)game.replay() else game.jump()
            12->game.playTogether()
            13->game.raceFriend()
            14->home()
        }
    }
    private fun key(key:Int,action:Int,mods:Int=0){
        if(action==GLFW_RELEASE){keys.remove(key);return}
        if(action!=GLFW_PRESS)return
        if(!exploring){
            keys.add(key)
            app.key(key,mods)
            if(key==GLFW_KEY_M)prefs?.putBoolean("mute",audio.muted)
            return
        }
        if(panel.open){
            if(key==GLFW_KEY_ESCAPE)panel.reset()
            return
        }
        keys.add(key)
        when(key){
            GLFW_KEY_M->{audio.muted=!audio.muted;prefs?.putBoolean("mute",audio.muted)}
            GLFW_KEY_SPACE->game.jump()
            GLFW_KEY_ESCAPE->if(game.busy || game.race!=null)leave() else home()
            GLFW_KEY_ENTER->activate(10)
            GLFW_KEY_E->if(game.busy || game.race!=null)activate(10) else game.guide()
            GLFW_KEY_P->game.playTogether()
            GLFW_KEY_R->game.raceFriend()
            in GLFW_KEY_1..GLFW_KEY_6->{
                val j=key-GLFW_KEY_1
                if(game.wild?.i==1)game.chooseFlower(j) else if(!game.busy && game.race==null)visit(j)
            }
        }
    }
    private fun advance(dt:Float){
        game.tick(dt)
        game.takeArrival()?.let{
            game=it
            panel.reset()
            keys.clear()
            lastAxis=false
            prefs?.putInt("port",active())
        }
    }
    private fun steer(){
        fun held(a:Int,b:Int)=if(a in keys || b in keys)1f else 0f
        val x=held(GLFW_KEY_RIGHT,GLFW_KEY_D)-held(GLFW_KEY_LEFT,GLFW_KEY_A)
        val z=held(GLFW_KEY_DOWN,GLFW_KEY_S)-held(GLFW_KEY_UP,GLFW_KEY_W)
        val driving=x!=0f || z!=0f
        if(driving)game.drag(x,z) else if(lastAxis)game.release()
        lastAxis=driving
    }
    private fun motion(x:Double,y:Double){
        mx=x*ratio;my=y*ratio
        if(!exploring) {
            glfwSetCursor(window,if(app.point(mx,my))hand else 0L);return
        }
        glfwSetCursor(window,if(panel.point(mx,my))hand else 0L)
    }
    private fun mouse(action:Int){
        if(w<=0 || h<=0)return
        if(!exploring){
            app.point(mx,my);app.mouse(action==GLFW_PRESS)
            return
        }
        panel.point(mx,my)
        if(panel.input(action==GLFW_PRESS))game.tap((mx/w).toFloat(),(my/h).toFloat(),h.toFloat()/w)
    }
    private fun size(width:Int,height:Int){
        w=width;h=height
    }
    private fun draw(){
        renderer.pet=journal.pet
        if(!exploring){app.draw(w,h);return}
        renderer.draw(game,w,h)
        panel.render(w,h,game,hud(),medals)
    }
    fun smoke(){
        size(1180,736)
        fun snap(s:String){draw();shot("/tmp/Zeca"+s,w,h)}
        fun click(x:Int,y:Int){motion(x.toDouble(),y.toDouble());mouse(GLFW_PRESS);mouse(GLFW_RELEASE);draw()}
        snap("Home")
        click(307,651);check(journal.pet.xp==15)
        click(562,351);check(journal.pet.xp==25)
        for(p in listOf(Page.CLOSET,Page.QUESTS,Page.STORIES,Page.TALE,Page.ZCASH,Page.CASE,Page.ALBUM,Page.PLAY,Page.RUSH,Page.STARS,Page.TIDE,Page.REEF)){
            app.go(p,0)
            if(p==Page.TIDE || p==Page.STARS || p==Page.RUSH)app.key(GLFW_KEY_ENTER,0)
            repeat(50){app.tick(.035f,emptySet())}
            snap(p.name)
        }
        // Exercise real buttons and input callbacks, without any network or wallet launch.
        app.go(Page.HOME);draw()
        click(1121,60);click(1020,137);check(app.page==Page.STORIES)
        click(125,634);click(768,507);click(751,581)
        check(journal.endings==2)
        app.go(Page.HOME);draw();click(733,667);check(app.page==Page.CLOSET)
        click(934,238);click(936,469);click(891,596)
        check(app.page==Page.HOME && journal.pet.hat==4 && journal.pet.skin==1)
        app.go(Page.ZCASH);draw();click(189,464);snap("Practice")
        val request=ZecRequest(PracticeReceiver,120000,"PIP-123")
        val file=java.io.File.createTempFile("zecagotchi",".png")
        try{
            javax.imageio.ImageIO.write(Qr.make(request.uri),"png",file)
            check(ZecRequest.parse(Qr.read(file))==request)
            app.wallet.importFile(file)
            check(app.wallet.key(GLFW_KEY_ESCAPE,0))
        }finally{file.delete()}
        app.go(Page.CASE);draw()
        for(i in 0..2)if(!journal.detective)click(592,355+82*i)
        check(journal.detective && journal.pet.xp==55)
        app.go(Page.HOME);draw();click(867,651);check(app.page==Page.QUESTS)
        click(869,565);check(app.page==Page.ALBUM && journal.album.collected==1)
        snap("Card")
        journal.draw();check(journal.album.collected==1)
        app.go(Page.PROFILE);snap("Profile")
        app.go(Page.MINI);size(360,420);snap("Mini");click(229,378);check(app.page==Page.HOME)
        size(1180,736);draw();click(442,647);check(app.page==Page.PLAY)
        click(111,220);check(app.page==Page.STARS);click(516,284)
        repeat(250){app.tick(.08f,emptySet())}
        snap("Result")
        app.go(Page.TIDE,0);snap("Shore");click(522,670)
        motion(750.0,401.0);repeat(18){app.tick(.08f,emptySet())};snap("Scoop")
        click(1120,54);snap("Pause");click(551,351)
        for(i in 0..2){
            if(i==0){
                for(n in 0..2){
                    renderer.habitat(390,710,TidePose(n,.8f,TideMode.PLAY,zoom=1f,x=if(n==2).24f else .52f,
                        y=if(n==0).668f else .46f,target=.67f,travel=.55f,hazards=true))
                    shot("/tmp/PhoneTide$n",390,710)
                }
            }
            journal.win(i,3)
            app.go(Page.TIDE,i);draw()
            repeat(3){
                repeat(5){app.tick(.05f,emptySet())}
                if(it==0)snap("Egg$i")
                click(590,361)
            }
            check(journal.islands.has(i))
            click(594,673)
            if(i==2){
                check(exploring)
                repeat(45){advance(.08f)}
                check(active()==3)
                home()
            }
            check(app.page==Page.HOME);snap("Buddy$i")
            app.go(Page.TIDE,i);draw();click(580,665)
            repeat(19){app.tick(.055f,emptySet())};snap("Game$i")
        }
        app.go(Page.ISLANDS,0)
        for(i in 0..5){
            visit(i)
            if(i==1)size(840,580) else size(1180,736)
            repeat(15){game.tick(.089f)}
            draw();shot("/tmp/IslandMac"+i,w,h)
            activate(12);repeat(8){game.tick(.09f)}
            draw();shot("/tmp/IslandPlay"+i,w,h)
            activate(11)
        }
        visit(2)
        draw()
        key(GLFW_KEY_W,GLFW_PRESS)
        repeat(20){steer();advance(.05f)}
        check(game.crossing)
        key(GLFW_KEY_W,GLFW_RELEASE);steer()
        snap("Bridge")
        repeat(45){advance(.05f)}
        check(active()==3)
        draw()
        val f=game.frame()
        val p=Passage.point(true,.72f)
        click((w*(.5f+(p.x-f.camera.x)/f.width)).toInt(),
            (h*.5f-w*((f.camera.z-p.z)*Isles.sinPitch+Passage.height(.72f)*Isles.cosPitch)/f.width).toInt())
        repeat(27){advance(.05f)}
        check(game.crossing)
        snap("BridgeBack")
        repeat(45){advance(.05f)}
        check(active()==2)
        println("Puff to Coral Keys and back on foot OK")
        visit(3)
        val old=game.pip
        key(GLFW_KEY_D,GLFW_PRESS);steer();game.tick(.10f);check(game.pip.x>old.x)
        key(GLFW_KEY_D,GLFW_RELEASE);steer()
        key(GLFW_KEY_SPACE,GLFW_PRESS);game.tick(.10f);check(game.frame().air>0)
        draw();click(140,56);snap("Map");click(322,275);check(active()==0)
        activate(14);draw();check(app.page==Page.HOME)
        println("Navigation, care, daily card, three hatches, story, outfit and offline testnet QR OK")
        println("Six worlds and activities, resize, keyboard and mouse OK")
    }
    fun run(){
        visit((prefs?.getInt("port",3) ?: 3).coerceIn(0,5))
        glfwSetWindowSizeLimits(window,824,556,GLFW_DONT_CARE,GLFW_DONT_CARE)
        var savedWidth=1180;var savedHeight=736
        var savedX=0;var savedY=0;var maximized=false
        app.miniChange={mini->
            if(mini){
                maximized=glfwGetWindowAttrib(window,GLFW_MAXIMIZED)==GLFW_TRUE
                if(maximized)glfwRestoreWindow(window)
                val a=IntArray(1);val b=IntArray(1)
                glfwGetWindowSize(window,a,b);savedWidth=a[0];savedHeight=b[0]
                glfwGetWindowPos(window,a,b);savedX=a[0];savedY=b[0]
                glfwSetWindowSizeLimits(window,240,280,540,630)
                glfwSetWindowAspectRatio(window,6,7)
                glfwSetWindowSize(window,300,350)
                glfwSetWindowAttrib(window,GLFW_FLOATING,GLFW_TRUE)
            }else{
                glfwSetWindowAttrib(window,GLFW_FLOATING,GLFW_FALSE)
                glfwSetWindowAspectRatio(window,GLFW_DONT_CARE,GLFW_DONT_CARE)
                glfwSetWindowSizeLimits(window,824,556,GLFW_DONT_CARE,GLFW_DONT_CARE)
                glfwSetWindowSize(window,savedWidth,savedHeight)
                glfwSetWindowPos(window,savedX,savedY)
                if(maximized)glfwMaximizeWindow(window)
            }
        }
        glfwSetKeyCallback(window){_,k,_,a,m->key(k,a,m)}
        glfwSetCharCallback(window){_,cp->if(!exploring)app.type(String(Character.toChars(cp)))}
        glfwSetDropCallback(window){_,count,paths->
            if(count==1 && app.page==Page.ZCASH){
                app.wallet.importFile(java.io.File(org.lwjgl.glfw.GLFWDropCallback.getName(paths,0)))
                app.ui.revision++
            }
        }
        glfwSetCursorPosCallback(window){_,x,y->motion(x,y)}
        glfwSetMouseButtonCallback(window){_,b,a,_->if(b==GLFW_MOUSE_BUTTON_LEFT)mouse(a)}
        glfwSetWindowFocusCallback(window){_,focused->
            if(!focused){keys.clear();game.stop();app.ui.down=-1;app.unfocus()}
        }
        val width=IntArray(1);val height=IntArray(1);val ww=IntArray(1);val wh=IntArray(1)
        var previous=glfwGetTime()
        try{
            glfwShowWindow(window)
            while(!glfwWindowShouldClose(window)){
                glfwPollEvents()
                glfwGetFramebufferSize(window,width,height)
                glfwGetWindowSize(window,ww,wh)
                if(width[0]<1 || height[0]<1 || ww[0]<1 || glfwGetWindowAttrib(window,GLFW_ICONIFIED)==GLFW_TRUE){
                    glfwWaitEventsTimeout(.15);previous=glfwGetTime();continue
                }
                size(width[0],height[0])
                ratio=w.toDouble()/ww[0]
                val now=glfwGetTime()
                if(glfwGetWindowAttrib(window,GLFW_FOCUSED)==GLFW_TRUE || app.page==Page.MINI){
                    val dt=(now-previous).toFloat().coerceIn(0f,.1f)
                    if(exploring){if(!panel.open){steer();advance(dt)}}
                    else app.tick(dt,keys)
                }
                previous=now
                draw();glfwSwapBuffers(window)
                if(glfwGetWindowAttrib(window,GLFW_FOCUSED)==GLFW_FALSE)glfwWaitEventsTimeout(.18)
            }
        }finally{
            prefs?.putInt("port",active())
            prefs?.putBoolean("mute",audio.muted)
            prefs?.flush()
            audio.close()
            glfwFreeCallbacks(window);glfwDestroyCursor(hand)
        }
    }
}
