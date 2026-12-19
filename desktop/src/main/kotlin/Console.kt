package com.solagotchi

/** A single task stays visible. Open the island name for the map or the task for details. */
internal class Console(private val ui:Desk,private val activate:(Int)->Unit){
    private var token=""
    private var sheet=0
    val open get()=sheet!=0
    private var downStage=false
    fun reset(){sheet=0;downStage=false;ui.invalidate()}
    fun point(x:Double,y:Double):Boolean{
        ui.hot=ui.hit(ui.x(x),ui.y(y));return ui.hot>=0
    }
    fun input(press:Boolean):Boolean{
        if(press){
            ui.down=ui.hot
            downStage=ui.hot<0 && !open
            return downStage
        }
        ui.release()
        return false
    }
    private fun run(id:Int) {reset();activate(id)}
    fun render(w:Int,h:Int,game:IslandWalk,hud:WalkHud,medals:Int){
        val id=game.at+if(game.outer)3 else 0
        val next="$id/$hud/$medals/$sheet/"+game.waiting
        if(token!=next){token=next;ui.revision++}
        ui.paint(w,h,false,true){
            if(hud.crossing)return@paint
            with(ui){
                val x=edgeX;val y=edgeY
                val playing=hud.playing || hud.racing
                val label=islandName(game.at,game.outer)
                val action=if(game.outer && game.waiting and (1 shl game.at)!=0)"Hatch egg"
                    else if(game.outer)WildGame.games[game.at] else IslandLife.names[game.at]
                roundKey(x,y,if(playing)"close" else "back"){run(if(playing)11 else 14)}
                if(!playing){
                    val o=zone(x+70,y,219,56){sheet=1}
                    pill(x+70,y+o,219)
                    text(label,x+91,y+36+o,21,ink,149)
                    g.color=java.awt.Color(ink)
                    g.stroke=java.awt.BasicStroke(3.5f,1,1)
                    g.drawPolyline(intArrayOf(x+251,x+258,x+265),intArrayOf(y+26+o,y+33+o,y+26+o),3)
                    val v=zone(969-x,y,211,56){run(12)}
                    pill(969-x,y+v,211)
                    pic("quest_toys",983-x,y+v+6,43,tile=2)
                    text(action,1091-x,y+36+v,20,ink,130,true)
                }else{
                    val title=hud.title+if(hud.racing)"   "+hud.timer else ""
                    pill(435,y,310)
                    text(title,590,y+36,21,ink,278,true)
                }
                val b=736-y-67
                if(!playing){
                    val delta=zone(359,b,320,67){sheet=2}
                    pill(359,b+delta,462,67)
                    pic(if(hud.button=="Hatch")"shell_$id" else friends[id],369,b+delta+5,56)
                    val counter=if(hud.counter.isBlank())"" else "   "+hud.counter
                    text(hud.title+counter,438,b+delta+41,20,ink,235)
                    button(hud.button,691,b+8+delta,118,gold,46){run(10)}
                }else{
                    if(hud.detail.isNotBlank())hint(hud.detail,410)
                    if(hud.button.isNotBlank())button(hud.button,1045-x,b+6,135,gold){run(10)}
                }
                if(open){
                    g.color=java.awt.Color(34,19,68,99)
                    g.fillRect(x-31,y-28,1242-2*x,792-2*y)
                    zone(x-31,y-28,1242-2*x,792-2*y){reset()}
                    if(sheet==1){
                        card(248,115,684,505)
                        text("Islands",286,175,33)
                        roundKey(846,137,"close"){reset()}
                        for(n in 0..5){
                            val a=279+n%3*211;val c=207+n/3*192
                            val dy=zone(a,c,199,172){run(n)}
                            box(a,c+dy,199,172,if(id==n)lilac else cream,22)
                            pic("sail_$n",a+5,c+5+dy,189,122,18)
                            text(islandName(n%3,n>2),a+100,c+155+dy,18,if(id==n)purple else ink,183,true)
                            if(medals and (1 shl n)!=0){
                                box(a+144,c+10+dy,40,40,white,20)
                                pic(friends[n],a+144,c+10+dy,40)
                            }
                        }
                    }else{
                        card(359,144,462,447)
                        pic(friends[id],533,155,114)
                        roundKey(744,166,"close"){reset()}
                        text(hud.title,590,310,29,ink,421,true)
                        text(hud.detail,590,348,20,muted,413,true)
                        text("WASD to move   ·   Space to jump",590,386,18,muted,410,true)
                        button(hud.button,390,419,399,gold){run(10)}
                        if(hud.cleared){
                            button("Replay",390,494,189,lilac){run(11)}
                            button("Race",599,494,190,lilac){run(13)}
                        }else button("Jump",390,494,399,lilac){run(11)}
                    }
                }
            }
        }
    }
}
