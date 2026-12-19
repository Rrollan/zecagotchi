package com.solagotchi

internal class AdventuresDesk(private val app:AppScreen){
    private val j get()=app.journal
    private var id=0
    private var branch=-1
    private var ending=-1
    private var puzzle=Mystery(120000,"PIP-123")
    private var tickets=puzzle.tickets()
    private var picked=-1
    fun enter(p:Page,i:Int){
        if(p==Page.TALE){id=i;branch=-1;ending=-1}
        else{
            puzzle=Mystery(listOf(120000L,250000L,740000L).random(),"PIP-"+(100..999).random())
            tickets=puzzle.tickets();picked=-1
        }
    }
    fun draw()=with(app.ui){
        when(app.page){
            Page.STORIES->{
                text("Island stories",40,149,40)
                text(""+j.endings.countOneBits()+" / 12 endings",939,145,22,purple)
                book.forEachIndexed{i,story->
                    val x=41+i*377
                    card(x,194,341,491)
                    pic("pip_stories",x+11,205,319,r=22,tile=story.scene.tile)
                    text(story.title,x+22,566,28)
                    val count=(j.endings shr (i*4) and 15).countOneBits()
                    text("$count of 4 endings",x+23,596,18,muted)
                    button(if(count==0)"Read" else "Read again",x+19,614,303,if(count==0)purple else lilac){app.go(Page.TALE,i)}
                }
            }
            Page.TALE->{
                val story=book[id]
                val c=story.branches.getOrNull(branch) ?: story.beginning
                pic("pip_stories",42,138,527,r=37,tile=story.scene.tile)
                text(story.title,619,206,40,ink,499)
                text(if(ending<0)"Chapter "+(if(branch<0)1 else 2)+" of 2" else "Ending "+(ending+1)+" of 4",621,250,21,purple)
                paragraph(story.endings.getOrNull(ending) ?: c.line,621,315,489,25)
                if(ending>=0){
                    button("Read again",621,477,489,gold){app.go(Page.TALE,id)}
                    button("All stories",621,552,489,lilac){app.go(Page.STORIES)}
                    text("DJ headphones unlocked",627,664,20,purple)
                }else c.paths.forEachIndexed{i,s->
                    button(s,621,477+75*i,489,if(i==0)gold else lilac){
                        if(branch<0)branch=i else{
                            ending=branch*2+i;j.endings=j.endings or (1 shl (id*4+ending));j.update()
                            app.audio.note(3)
                        }
                    }
                }
            }
            else->{
                text("Daily case",44,151,40)
                pic("pip_stories",43,191,407,r=32,tile=7)
                val target=ZecRequest(PracticeReceiver,puzzle.price,puzzle.code)
                text("Which ticket matches both?",493,232,31)
                text(target.amount+" TAZ   ·   "+target.memo,493,280,27,purple)
                val issue=tickets.getOrNull(picked)?.let{puzzle.issue(it.uri)}
                val solved=picked>=0 && issue==null
                tickets.forEachIndexed{i,t->
                    button("Ticket "+(i+1)+"      "+t.amount+" TAZ      "+t.memo,494,330+82*i,620,
                        if(i==picked)if(solved)green else 0xffb7b8 else lilac,58){
                        if(!solved){
                            picked=i
                            if(puzzle.issue(t.uri)==null){j.detective=true;j.earn("scan");app.audio.note(3)}
                            else app.audio.note(4)
                        }
                    }
                }
                text("Practice only. No funds move.",49,643,20,muted)
                if(solved)button("Solved!  ·  Midnight unlocked",494,597,620,gold){app.go(Page.CLOSET)}
                else paragraph(issue ?: "Compare the amount and memo on each ticket.",494,617,615,21,muted)
            }
        }
    }
}
