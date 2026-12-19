package com.solagotchi

import kotlin.math.*

private fun ease(a:Float,b:Float,t:Float)=GeckoPose.ease(a,b,t)
private fun hold(t:Float,a:Float,b:Float,c:Float,d:Float)=GeckoPose.pulse(t,a,b,c,d)
private fun rainyFactor(m:Mood)=if(m==Mood.RAIN || m==Mood.STORM) 1f else 0f
private fun mix(a:Float,b:Float,w:Float)=a+(b-a)*w

/** Coordinates in the rib cage frame. The last two channels turn the palm and curl the digits. */
internal class Hand {
    var x=0f; var y=0f; var z=0f
    var elbowX=0f; var elbowY=0f; var roll=0f; var fold=0f; var fan=0f
    fun to(q:Float,wx:Float,wy:Float,wz:Float,ex:Float,ey:Float,angle:Float,fist:Float,spread:Float=0f) {
        if(q<=0f) return
        x=mix(x,wx,q); y=mix(y,wy,q); z=mix(z,wz,q)
        elbowX=mix(elbowX,ex,q); elbowY=mix(elbowY,ey,q)
        roll=mix(roll,angle,q); fold=mix(fold,fist,q); fan=mix(fan,spread,q)
    }
    fun blend(h:Hand,w:Float)=to(w,h.x,h.y,h.z,h.elbowX,h.elbowY,h.roll,h.fold,h.fan)
}

/** One set of independent acting controls. Distances in model units, rotations in degrees.
 * The same choreography drives the real-time rig, game, saved portraits and Android widget. */
internal class Acting {
    val left=Hand()
    val right=Hand()
    var sway=0f; var squat=0f; var twist=0f; var spin=0f
    var chin=0f; var tilt=0f; var face=0f
    var gazeX=0f; var gazeY=0f; var lidL=0f; var lidR=0f
    var grin=0f; var round=0f; var smile=0f; var flush=0f
    var curl=0f; var flick=0f; var ribbon=0f; var shine=0f
    var toeL=0f; var toeR=0f; var asleep=0f
    var palms=0f
    fun blend(old:Acting,w:Float) {
        if(w<=0f) return
        left.blend(old.left,w); right.blend(old.right,w)
        sway=mix(sway,old.sway,w); squat=mix(squat,old.squat,w); twist=mix(twist,old.twist,w)
        spin+=((old.spin-spin+540f)%360f-180f)*w
        chin=mix(chin,old.chin,w); tilt=mix(tilt,old.tilt,w); face=mix(face,old.face,w)
        gazeX=mix(gazeX,old.gazeX,w); gazeY=mix(gazeY,old.gazeY,w)
        lidL=mix(lidL,old.lidL,w); lidR=mix(lidR,old.lidR,w)
        grin=mix(grin,old.grin,w); round=mix(round,old.round,w); smile=mix(smile,old.smile,w)
        flush=mix(flush,old.flush,w); curl=mix(curl,old.curl,w); flick=mix(flick,old.flick,w)
        ribbon=mix(ribbon,old.ribbon,w); shine=mix(shine,old.shine,w)
        toeL=mix(toeL,old.toeL,w); toeR=mix(toeR,old.toeR,w); asleep=mix(asleep,old.asleep,w)
        palms=mix(palms,old.palms,w)
    }

    fun pose(s:LimePose) {
        val t=if(s.still) 0f else s.time
        val u=s.phase.coerceIn(0f,1f)
        val input=s.look.coerceIn(-1f,1f)
        val active=if(s.action==Move.IDLE) 0f else hold(u,0f,.12f,.76f,1f)
        val calm=(1f-active)*(1f-s.focus)*(1f-abs(input))
        val breath=sin(t*2.47f)
        val step=sin(t*1.86f-.55f)
        val idle=if(s.still || s.mood==Mood.NAP || s.catching || s.running) 0f else calm*(1f-abs(s.stride).coerceAtMost(1f))
        // The long cycle contains holds, a greeting, a badge check, a stretch, a
        // suspicious glance at the tail and a sleepy double take. Eyes arrive first.
        val a=t%38f
        val shelter=idle*rainyFactor(s.mood)*hold(a,18.46f,19.02f,20.25f,21f)
        val hello=idle*hold(a,.24f,.91f,2.62f,3.36f)
        val pin=idle*hold(a,6.2f,6.72f,7.65f,8.22f)
        val stretch=idle*hold(a,12.12f,12.76f,13.57f,14.34f)
        val peek=idle*hold(a,18.7f,19.16f,20.31f,20.84f)
        val shrug=idle*hold(a,25.22f,25.71f,26.46f,27.09f)
        val yawn=idle*hold(a,31.48f,32.19f,33.23f,33.71f)
        val scan=idle*(hold(a,3.72f,3.88f,4.85f,5.15f)-hold(a,9.41f,9.55f,10.18f,10.51f)
            +hold(a,22.4f,22.54f,23.25f,23.59f)-hold(a,35.02f,35.2f,35.81f,36.26f))
        val beat=sin((a-1.03f)*13.6f)
        val mood=s.moodPower*(1f-active)
        val rainy=(1f-hello)*when(s.mood){ Mood.STORM -> mood; Mood.RAIN -> .75f*mood; else -> 0f }
        val curious=if(s.mood==Mood.CURIOUS) mood else 0f
        val bright=if(s.mood==Mood.SUN) mood else 0f
        val trust=if(s.mood==Mood.NAP) mood else 0f
        val read=s.focus*(1f-active)
        val watch=s.watch*read
        val shiver=if(s.mood==Mood.STORM) .83f*rainy*sin(22f*t)*hold(a%7f,1f,1.28f,1.95f,2.4f) else 0f
        val sleep=if(s.action==Move.SLEEP) hold(u,.01f,.2f,.81f,.98f) else 0f
        asleep=max(trust,sleep)
        spin=0f
        squat=.034f*breath+.072f*stretch-.115f*rainy-.175f*asleep-.085f*pin+.045f*hello
        sway=1.6f*step+.86f*hello-3.3f*peek-3f*shrug-2.8f*input+shiver
        twist=2.6f*step+12f*peek-4f*hello+6f*input
        chin=1.7f*sin(t*2.47f-.58f)+10f*pin+10f*peek-9f*stretch-9f*yawn+
            12f*asleep+6f*rainy-11f*read-4f*watch
        tilt=-3f+2f*sin(t*1.86f-.9f)+5f*hello-9f*pin+6f*peek+11f*shrug-11f*asleep+7f*curious+3f*input
        face=15f+3.4f*step+21f*input+5f*scan-15f*pin+23f*peek+1f*hello-15f*read-10f*stretch
        gazeX=(.051f*hello+.24f*input+.159f*scan+.098f*peek-.12f*pin+.05f*sin(t*1.9f))*calm +.23f*input
        gazeY=.025f*breath-.17f*pin-.15f*peek+.13f*stretch+.17f*read+.09f*curious
        val blink=if(s.still) 0f else GeckoPose.blink(t+.32f,-1f)*(1f-active)
        val narrow=.038f+.045f*rainy+.17f*peek+.09f*pin-.054f*bright-.065f*curious+.052f*hello
        lidL=max(max(blink,asleep),max(stretch,max(yawn,narrow*.51f)))
        lidR=max(max(blink,asleep),max(stretch,max(yawn,narrow+.1f*shrug)))
        lidL=max(lidL,hello*hold(a,1.17f,1.36f,1.95f,2.14f))
        grin=.57f*(1f-asleep)*max(0f,1f-1.5f*rainy)+.32f*bright+.84f*hello+.42f*stretch+.65f*yawn+.18f*shrug+.5f*max(0f,watch)
        smile=1f-2.07f*rainy-.55f*asleep-.9f*peek-.6f*shrug+.58f*min(0f,watch)
        round=max(max(.73f*peek,yawn),curious*.5f)
        flush=.072f+.22f*hello+.22f*bright+.22f*asleep
        curl=5.7f*sin(2.31f*t-.6f)+2.7f*sin(3.2f*t)+10f*peek-6f*asleep+5f*stretch
        flick=8f*sin(2.31f*t-1.54f)+14f*peek*sin(t*12f)-5f*rainy
        ribbon=7f*sin(t*3f-.91f)+6f*hello-5f*pin+3f*shiver
        shine=max(pin,read)
        toeL=stretch*.088f; toeR=.04f*hello+.045f*shrug
        palms=0f
        // Relaxed asymmetrical silhouette. Left hand is free, right hand rests on hip.
        left.to(1f,-1.05f+.042f*step,.225f+.04f*breath,.413f,-1.11f,.68f,156f+4.5f*step,.44f)
        right.to(1f,.756f,.54f,.677f,1.302f,.812f,-217f,.36f)
        left.to(hello,-1.70f+.077f*beat,1.30f+.044f*beat,.59f,-1.61f,.01f,15f+beat*14f,.05f,1f)
        left.to(pin,-.36f,.82f,.81f,-1.14f,.38f,12f,.73f)
        left.to(peek,-.66f,.51f,.51f,-1.17f,.62f,147f,.61f)
        val lift=max(stretch,shrug)
        left.to(lift,-1.62f,1.04f+.64f*stretch,.38f,-1.31f,.36f+.8f*stretch,57f-25f*stretch,.15f,.9f)
        right.to(lift,1.47f,.95f+.71f*stretch,.46f,1.1f,.34f+.85f*stretch,-61f+31f*stretch,.18f,.9f)
        val tuck=max(asleep,max(yawn,shiver.coerceAtLeast(0f)))
        left.to(tuck,-.59f,.42f+.27f*yawn,.77f,-1.12f,.14f,4f,.67f)
        right.to(tuck,.37f,.466f,.754f,1.01f,.19f,-14f,.71f)
        // Checking the rain: test the air with the palm, follow the first drop, pull back.
        if (shelter>0f) {
            val recoil=hold(a,19.65f,19.82f,19.96f,20.45f)*shelter
            left.to(shelter,-1.56f,1.04f-.24f*recoil,.52f,-1.12f,.19f,54f+18f*recoil,.1f,1f)
            face-=40f*shelter
            gazeX-=.18f*shelter
            gazeY+=.21f*shelter-.37f*recoil
            chin-=10f*shelter-16f*recoil
            tilt+=9f*shelter; lidL=max(lidL,recoil)
            round=max(round,.73f*shelter)
            curl+=11f*shelter
        }
        if (!s.catching && !s.running) character(s, t, active, rainy, calm)
        if (s.action!=Move.IDLE) action(s,u,active)
        if (s.bloom in 0f..1f && !s.still) reveal(s.bloom)
        if(abs(s.stride)>.001f){
            val stepWeight=abs(s.stride)*(1f-active)
            val run=sin(t*15f*PipAge.stride(s.growth))
            toeL+=.27f*max(0f,run)*stepWeight
            toeR+=.27f*max(0f,-run)*stepWeight
            left.to(stepWeight,-1.19f,.74f+.38f*run,.49f,-1.13f,.39f,63f+17f*run,.2f)
            right.to(stepWeight,1.05f,.78f-.38f*run,.48f,.97f,.41f,-65f+17f*run,.35f)
            squat-=.09f*stepWeight*abs(run); twist+=11f*run*stepWeight
            ribbon-=24f*s.stride; flick+=29f*s.stride; face+=29f*s.stride
        }
        if(s.running) {
            val air=s.flight
            val low=s.sliding
            val gait=if(s.still) 0f else s.cadence
            val planted=(1f-air)*(1f-low)
            val baby=PipAge.baby(s.growth)
            val adult=PipAge.adult(s.growth)
            val run=sin(gait)*planted
            val pump=sin(gait-.45f)*planted
            val rise=sin(gait-.2f)
            val hit=s.landing
            toeL=(.36f-.08f*baby)*max(0f,run)+.32f*air+.055f*low
            toeR=(.36f-.08f*baby)*max(0f,-run)+.13f*air
            twist=run*(9f+3.5f*adult)+input*9f-14f*low
            chin=7f-19f*low-13f*air+6f*hit
            face=-2f+3f*pump+11f*input
            squat=-.083f*(1f-rise*rise)*planted-.49f*low+.086f*air-.21f*hit
            tilt=-6f+2.2f*pump-input*5f
            sway=run*(3.2f+5f*baby-1.1f*adult)+input*6f+low*7f
            // The arms counter the feet. Wrists trail the elbow and fingers open in flight.
            left.to(1f,-.98f-.45f*air-.22f*low,.58f+.32f*pump+.64f*air-.55f*low,
                .21f+.68f*pump-.59f*low,-1.23f,.16f+.16f*run,78f+23f*pump+52f*low,.76f-.64f*air,air)
            right.to(1f,.97f+.54f*air+.13f*low,.57f-.32f*pump+.36f*air-.63f*low,
                .23f-.68f*pump-.38f*low,1.17f,.15f-.16f*run,-78f+23f*pump-47f*low,.76f-.64f*air,air)
            curl=8f*sin(gait*.5f-.35f)-22f*air+13f*low+12f*hit
            flick=20f*sin(gait*.5f-1.18f)+input*31f-9f*hit
            ribbon=-21f+10f*sin(gait-.92f)-15f*air+8f*hit
        }
        if(s.catching) {
            // Keep the feet and eyes active between pickups. The alternating hand stroke
            // finishes before the next launch, even during the faster final seconds.
            val reach=abs(s.reaching)
            val a=if(s.reaching<0f) reach else .39f*reach
            val b=if(s.reaching>0f) reach else .39f*reach
            val ready=1f-.4f*abs(s.stride)
            left.to(ready,-1.35f,.68f,.64f,-1.01f,.10f,64f,.22f,.72f)
            right.to(ready,1.24f,.71f,.64f,.97f,.13f,-61f,.23f,.68f)
            left.to(a,-1.51f,1.89f,.56f,-1.21f,.91f,27f,.03f,1f)
            right.to(b,1.46f,1.88f,.58f,1.21f,.92f,-26f,.04f,1f)
            face=face*.48f+16f*s.target
            gazeX=.18f*s.target
            gazeY=.14f-.12f*reach
            chin-=8f+6f*reach
            squat+=.1f*reach
            tilt+=s.reaching*8f
            smile=1f
            grin=.48f+.52f*reach
            shine=reach
            flick+=24f*s.reaching
            curl+=12f*reach
            ribbon-=22f*reach
        }
        lidL=lidL.coerceIn(0f,1f); lidR=lidR.coerceIn(0f,1f)
        grin=grin.coerceIn(0f,1f); smile=smile.coerceIn(-1f,1.2f)
        squat=squat.coerceIn(-.31f,.12f)
        gazeX=gazeX.coerceIn(-.20f,.31f); gazeY=gazeY.coerceIn(-.22f,.19f)
    }

    // Stage identity remains visible in still portraits. Gesture and sleep tracks have priority.
    private fun character(s:LimePose,t:Float,active:Float,rain:Float,calm:Float) {
        val awake=(1f-asleep)*(1f-active)*(1f-s.focus)
        val baby=PipAge.baby(s.growth)
        val youth=PipAge.young(s.growth)
        val teen=(youth-baby)*awake
        val elder=PipAge.adult(s.growth)*awake
        val joy=1f-rain
        val idle=if(s.still) 0f else calm*(1f-asleep)
        val rhythm=if(s.still) 0f else sin(5.7f*t)
        if(baby>0f){
            // Short weight transfers, cupped palms, then a delayed counterbalance from the tail.
            val child=baby*awake
            val wobble=sin(3.97f*t)*idle
            val step=hold(t%8.4f,2.9f,3.42f,4.86f,5.46f)*idle
            val paddle=sin(9.32f*t)*step
            val snuggle=child*max(rain,hold(t%10f,5.45f,5.94f,7.11f,7.7f)*idle)
            chin-=child*(6f+3.5f*rhythm)
            tilt+=child*(4f+5f*wobble)
            sway+=child*(4.9f*wobble+4f*paddle)
            squat+=child*(.038f*rhythm-.072f*abs(paddle))
            toeL+=.134f*child*max(paddle,0f)
            toeR+=.134f*child*max(-paddle,0f)
            grin+=child*joy*.24f
            round=max(round,child*(.23f+.35f*step+.58f*rain))
            flush+=child*.65f
            curl+=baby*(9f*sin(4.3f*t-.87f)*idle-8f*rain)
            flick+=baby*(17f*sin(4.3f*t-1.53f)*idle+9f*step)
            val hold=child*(1f-.71f*GeckoPose.pulse(t%38f,.25f,.95f,2.51f,3.25f))
            left.to(hold,-.71f,.26f+.13f*rhythm,.71f,-.96f,.36f,104f+15f*rhythm,.32f,.38f)
            right.to(child,.61f,.26f-.12f*rhythm,.71f,.926f,.38f,-106f+12f*rhythm,.34f,.3f)
            left.to(snuggle,-.44f,.54f,.83f,-.96f,.13f,33f,.62f)
            right.to(snuggle,.39f,.54f,.83f,.9f,.13f,-34f,.62f)
        }
        if (teen>0f){
            // Seeker catches something in the corner of the eye. The head follows the pupils.
            val u=t%9.5f
            val eye=hold(u,3.38f,3.54f,4.64f,4.94f)*idle
            val peek=hold(u,3.52f,3.97f,4.8f,5.5f)*idle
            val hop=hold(u,3.68f,4.14f,4.67f,5.25f)*idle
            gazeX+=.2f*eye*teen
            gazeY+=.11f*eye*teen
            tilt-=teen*(7f+10f*peek)
            face+=teen*(8f+17f*peek)
            chin-=teen*(2f+8f*hop)
            squat+=teen*(.035f*rhythm+.043f*hop)
            grin+=teen*.18f*joy
            toeR+=.16f*teen*hop
            val shelter=rain*teen
            curl+=shelter*14f
            chin+=shelter*5f
            left.to(shelter,-.36f,.93f,.83f,-1.04f,.42f,19f,.6f)
            right.to(teen,.92f,.21f+.59f*peek,.51f,1.11f,.47f,-132f+72f*peek,.3f,.63f)
            left.to(teen*hop,-1.35f,1.35f,.71f,-1.3f,.34f,10f,.09f,1f)
            flick+=teen*(14f*sin(t*4.6f-.9f)*idle+12f*peek)
            ribbon+=teen*11f*rhythm
        }
        if (elder>0f){
            // Guardian sets a palm over the medallion and gives a measured nod.
            val u=t%12.4f
            val vow=max(hold(u,3.48f,4.12f,5.32f,5.94f)*idle,rain*.83f)
            val nod=hold(u,4.08f,4.48f,4.61f,5.10f)*idle
            chin+=elder*(-3f+12f*nod)
            face-=elder*6f
            tilt-=elder*3f
            lidR=max(lidR,.21f*elder)
            lidL=max(lidL,.1f*elder)
            grin*=1f-.49f*elder
            smile+=.13f*elder*joy
            curl+=elder*(4f+6f*vow)
            shine=max(shine,vow*elder)
            left.to(elder*vow,-.22f,1.01f,.981f,-1.12f,.26f,24f,.39f)
            right.to(elder,.86f,.52f,.593f,1.45f,.89f,-213f,.53f)
            ribbon+=elder*(4f+11f*sin(2.8f*t)*idle)
        }
    }

    private fun reveal(u:Float) {
        val gather=hold(u,.03f,.154f,.2f,.365f)
        val stretch=hold(u,.205f,.38f,.42f,.6f)
        val settle=hold(u,.43f,.54f,.57f,.72f)
        val taDa=hold(u,.24f,.47f,.715f,.97f)
        val wink=hold(u,.59f,.672f,.744f,.837f)
        squat+=-.245f*gather+.053f*stretch-.118f*settle
        lidL=max(lidL,max(gather,wink))
        lidR=max(lidR,gather)
        grin+=taDa
        chin+=10f*gather-11f*stretch
        tilt+=9f*taDa
        ribbon+=20f*stretch-15f*settle
        flick+=34f*taDa*sin(13f*u-1.1f)
        curl+=10f*stretch-6f*settle
        shine=max(shine,taDa)
        left.to(taDa,-1.59f,1.62f,.53f,-1.46f,.64f,23f+12f*sin(19f*u),.05f,1f)
        right.to(taDa,1.3f,.91f,.51f,1.14f,.34f,-61f,.12f,.85f)
    }

    private fun action(s:LimePose,u:Float,power:Float) {
        val prep=hold(u,0f,.08f,.087f,.22f)
        val hit=hold(u,.08f,.28f,.57f,.9f)
        val follow=hold(u,.27f,.51f,.68f,.96f)
        val recoil=hold(u,.67f,.78f,.82f,.986f)
        val laugh=sin(u*23f)
        val pop=hit-.31f*recoil
        val blink=hold(u,.06f,.14f,.18f,.26f)
        when(s.action) {
            Move.HEART -> {
                squat+=-.137f*prep+.089f*hit-.08f*recoil
                smile+=.15f*power; flush+=.79f*hit; ribbon+=17f*pop
                when(s.variant) {
                    3 -> { // Nose boop: inhale, suspend for a beat, sneeze, recover.
                        val inhale=hold(u,.014f,.232f,.309f,.39f)
                        val achoo=hold(u,.319f,.412f,.48f,.67f)
                        val surprised=hold(u,.53f,.659f,.78f,.962f)
                        face+=2f*inhale+8f*achoo
                        chin+=-17f*inhale+20f*achoo-5f*surprised
                        tilt+=6f*inhale-10f*achoo
                        squat+=.043f*inhale-.252f*achoo
                        gazeY+=.22f*inhale; round=max(inhale,achoo)
                        grin+=.84f*achoo+.49f*surprised
                        lidL=max(lidL,achoo); lidR=max(lidR,achoo)
                        left.to(hit,-1.38f,1.04f-.41f*achoo,.63f,-1.21f,.25f,57f+29f*achoo,.17f,.93f)
                        right.to(hit,1f,1.09f-.48f*achoo,.59f,1.22f,.29f,-51f-32f*achoo,.13f,.77f)
                        ribbon+=24f*achoo; flick-=33f*follow
                    }
                    4 -> { // Tap the Zcash pin. Look down, let it flash, strike a pose.
                        val glance=hold(u,.012f,.112f,.26f,.43f)
                        val show=hold(u,.24f,.45f,.71f,.95f)
                        gazeY-=.28f*glance; chin+=15f*glance-6f*show
                        face-=14f*glance+5f*show; tilt+=10f*show
                        twist-=9f*hit; lidR=max(lidR,hold(u,.41f,.49f,.61f,.72f))
                        shine=hold(u,.09f,.37f,.61f,.93f)
                        left.to(glance,-.38f,.88f,.74f,-1.13f,.18f,8f,.57f)
                        left.to(show,-1.31f,1.27f,.41f,-1.22f,.29f,22f,.75f)
                        right.to(show,1.17f,.74f,.38f,.91f,.42f,-67f,.04f,1f)
                        grin+=.81f*show; toeL+=.145f*show
                    }
                    0 -> { // Reach towards the viewer, splay fingers, wink after contact.
                        val reach=hold(u,.03f,.265f,.46f,.85f)
                        left.to(reach,-1.56f,1.35f+.06f*laugh,1.07f,-1.56f,.39f,19f+15f*laugh,0f,1.24f)
                        palms=reach
                        sway+=5.5f*pop; face-=19f*hit; tilt+=12f*follow
                        lidL=max(lidL,hold(u,.27f,.35f,.57f,.68f))
                        grin+=.98f*hit; toeR+=.26f*pop.coerceAtLeast(0f)
                    }
                    1 -> { // Nuzzle the hand, then release with a double blink.
                        val cuddle=hold(u,.08f,.29f,.64f,.89f)
                        left.to(cuddle,-1.14f,1.46f,.68f,-1.51f,.48f,18f,.48f)
                        right.to(cuddle,.47f,.72f,.71f,1.02f,.14f,-16f,.78f)
                        tilt+=17f*cuddle; sway+=4f*pop; chin+=5f*hit
                        face-=13f*hit; grin+=.36f*cuddle
                        lidL=max(lidL,cuddle); lidR=max(lidR,max(cuddle,hold(u,.8f,.84f,.86f,.94f)))
                    }
                    else -> {
                        left.to(hit,-1.47f,.92f+.17f*laugh,.5f,-1.21f,.39f,58f,.12f,1f)
                        right.to(hit,1.18f,1.16f-.12f*laugh,.51f,1.12f,.49f,-46f,.07f,.93f)
                        sway-=7.5f*pop; tilt+=hit*8f*laugh; chin-=8f*hit
                        toeL+=.27f*hit; lidR=max(lidR,hit); grin+=hit
                        flick+=31f*follow*laugh
                    }
                }
            }
            Move.EAT -> {
                val catch=hold(u,.16f,.31f,.38f,.51f)
                val chew=hold(u,.43f,.49f,.687f,.82f)
                val swallow=hold(u,.67f,.78f,.82f,.97f)
                chin+=7f*power-11f*swallow; face-=11f*catch
                gazeY-=.21f*catch; tilt+=6f*chew; grin+=catch+.27f*chew*(1f+cos(u*47f))
                round=.65f*catch; squat+=.05f*catch-.087f*swallow+.024f*chew*laugh
                lidR=max(lidR,swallow); lidL=max(lidL,swallow)
                left.to(hit,-.84f,.94f,.86f,-1.28f,.27f,-2f,.33f)
                right.to(follow,.29f,.36f+.09f*laugh,.63f,.96f,.62f,-228f,.62f)
                flush+=.7f*follow; shine=swallow
            }
            Move.TAIL -> {
                val peek=hold(u,.032f,.22f,.45f,.79f)
                gazeX+=.4f*power; gazeY-=.34f*power
                face+=25f*peek; tilt-=13f*pop; chin+=13f*peek
                sway-=4f*hit; twist+=8f*hit; round=hold(u,.04f,.15f,.31f,.46f)
                curl+=hit*(10f+21f*sin(u*16f-1f)); flick+=power*36f*sin(u*17f-2.3f)
                right.to(hit,.87f,1.12f,.38f,.94f,.34f,-42f,.07f,1f)
                left.to(hit,-1.42f,.58f,.15f,-1.09f,.79f,107f,.36f)
                val giggle=hold(u,.44f,.58f,.74f,.93f)
                lidL=max(lidL,giggle); lidR=max(lidR,giggle)
                grin+=giggle; squat+=.075f*laugh*giggle
                if(s.variant==1){
                    right.to(follow,1.05f,.72f,.78f,1.1f,.25f,-65f,.88f)
                    sway+=13f*follow; twist-=18f*follow; toeR+=.32f*follow
                    tilt-=12f*follow; curl+=16f*hit; flick-=23f*follow
                    lidL*=1f-follow
                }
            }
            Move.SLEEP -> {
                tilt-=3f*asleep; chin+=3.2f*asleep*sin(u*15f)
                round=asleep*.54f; grin+=asleep*.21f; gazeY-=.17f*asleep
                curl-=7f*asleep; flick+=5f*asleep; face-=18f*asleep
            }
            Move.WIN, Move.SPIN -> {
                val win=s.action==Move.WIN
                if(!win) spin=GeckoPose.spin(u)
                squat+=-.18f*prep+.076f*pop-.17f*recoil; tilt+=if(win) -12f*hit else 11f*hit
                sway+=if(win) -6.3f*hit else 2.8f*pop
                left.to(hit,-1.72f,if(win)1.72f else 1.06f,.28f,-1.08f,.85f,47f,.09f,.97f)
                right.to(hit,1.54f,if(win)1.58f else 1.00f,.47f,.94f,.82f,-41f,.1f,.96f)
                grin+=hit; flush+=.71f*hit; shine=hit; toeL+=.26f*hit; toeR+=.07f*hit
                lidL=max(lidL,if(win) hit else blink); lidR=max(lidR,blink)
                ribbon-=25f*follow; curl+=7f*hit; flick+=29f*sin(u*9f)*hit
            }
            Move.SCRATCH -> {
                tilt+=8f*pop; chin-=4f*hit; grin+=.51f*hit
                left.to(hit,-1.24f,.79f,.48f,-1.31f,.26f,69f,.18f)
                lidL=max(lidL,blink); lidR=max(lidR,blink)
                ribbon+=17f*hit; flick+=17f*follow
            }
            Move.IDLE -> Unit
        }
    }
}

/** Keep crossfades private to each live surface, never between a portrait and the player. */
internal class Performance {
    private val from=Acting()
    private val now=Acting()
    private var previous:LimePose?=null
    private var since=-1f
    fun at(s:LimePose):Acting {
        val old=previous
        if(old!=null && !s.still && s.time>=old.time && s.time-old.time<.25f &&
            ((old.action!=s.action && old.action!=Move.IDLE && old.phase<.87f) ||
            s.phase<old.phase && s.action==old.action || old.mood!=s.mood)) {
            from.blend(now,1f)
            since=s.time
        }
        previous=s
        now.pose(s)
        val dt=s.time-since
        if(!s.still && dt>=0f && dt<.18f) now.blend(from,1f-ease(0f,.18f,dt))
        return now
    }
}
