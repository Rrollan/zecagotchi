package com.solagotchi

import kotlin.math.*

/** Local metres on a habitat. +z is towards the player. */
internal data class Spot(val x:Float,val z:Float) {
    fun distance(p:Spot)=hypot(x-p.x,z-p.z)
    fun plus(dx:Float,dz:Float)=Spot(x+dx,z+dz)
    fun mix(p:Spot,f:Float)=plus((p.x-x)*f,(p.z-z)*f)
}

internal object Isles {
    const val span=6.85f
    const val pitch=40f
    const val sinPitch=.6427876f
    const val cosPitch=.76604444f
    val route=IslandRoute().apply { this.span=Isles.span }
    fun at(i:Int,x:Float=0f,z:Float=0f)=Spot(route.center(i)+x,route.shore(i)+z)
    fun place(p:Spot)=(1-(p.z/span).roundToInt()).coerceIn(0,2)
    fun bridge(i:Int,u:Float)=Spot(route.x(i,u),route.z(i,u))
    fun friend(i:Int)=when(i) {
        0->at(0,1.36f,.44f)
        1->at(1,.81f,-.13f)
        else->at(2,-1.34f,.16f)
    }
    val palm=at(0,-1.24f,-.34f)
    val light=at(2,-.75f,-.43f)
    val rest=listOf(at(0,0f,.53f),at(1,0f,.71f),at(2,.35f,.56f))
    val fruit=listOf(at(0,-1.82f,.55f),at(0,-.32f,1.45f),at(0,.64f,-.12f))
    val echoes=listOf(at(1,-1.39f,.34f),at(1,1.26f,.78f),at(1,-.44f,1.43f),at(1,-.65f,-.25f))
    val sparks=listOf(at(2,1.63f,.09f),at(2,.34f,1.42f),at(2,-1.46f,.90f))
    fun items(i:Int)=when(i){0->fruit;1->echoes;else->sparks}
    fun gate(i:Int)=bridge(i,if(i==0).327f else .235f)
    fun prop(i:Int)=when(i){0->palm;1->friend(1);else->light}

    // Traced inside the visible shoreline, leaving room for Pip's feet. The back
    // edges pass in front of the trunk, parasol, cave arch, beacon and boulders.
    private val outlines=arrayOf(
        floatArrayOf(-2.41f,.03f,-1.62f,-.22f,-1.15f,-.57f,-.23f,-.58f,.13f,-.92f,.45f,-.44f,
            1.06f,-.22f,1.67f,-.18f,2.13f,-.46f,2.55f,-.15f,2.37f,.87f,1.61f,1.52f,.78f,1.83f,
            -.51f,1.79f,-1.48f,1.53f,-2.23f,.98f),
        floatArrayOf(-2.27f,.34f,-1.58f,-.23f,-1.3f,-.5f,-.53f,-.54f,-.02f,-.18f,1.05f,-.24f,
            1.59f,-.14f,1.99f,-.53f,1.95f,.44f,1.54f,1.13f,.36f,1.83f,-.64f,1.81f,-1.52f,1.49f,-2.17f,.89f),
        floatArrayOf(-2.11f,.07f,-1.64f,-.41f,-1.19f,-.35f,-.19f,-.73f,.38f,-1.04f,1.16f,-.54f,
            2.01f,-.46f,2.34f,.34f,2.12f,.99f,1.16f,1.54f,.49f,1.76f,-.64f,1.66f,-1.7f,1.24f,-2.11f,.71f))
    fun sand(i:Int,p:Spot):Boolean {
        val x=p.x-route.center(i);val z=p.z-route.shore(i)
        if(abs(x)>2.6f || abs(z)>2.1f)return false
        val v=outlines[i]
        var inside=false
        var last=v.size-2
        for(j in v.indices step 2){
            if((v[j+1]>z)!=(v[last+1]>z) &&
                x < (v[last]-v[j])*(z-v[j+1])/(v[last+1]-v[j+1])+v[j]) inside=!inside
            last=j
        }
        return inside
    }
    private val decks=Array(2){i-> Array(53){j->bridge(i,.085f+j*.016f)}}
    fun onDeck(i:Int,p:Spot):Float {
        if(p.z>route.shore(i)+.1f || p.z<route.shore(i+1)+.25f)return -1f
        val deck=decks[i]
        var best=.322f*.322f
        var t=-1f
        for(j in deck.indices){
            val dx=p.x-deck[j].x; val dz=p.z-deck[j].z
            val d=dx*dx+dz*dz
            if(d<best){best=d;t=.085f+j*.016f}
        }
        return t
    }
    fun valid(p:Spot,limit:Int):Boolean {
        val k=place(p)
        if(k>limit)return false
        if(sand(k,p))return true
        val b=if(p.z>0)0 else 1
        return b<limit && onDeck(b,p)>=0
    }
    fun height(p:Spot):Float {
        val u=onDeck(if(p.z>0)0 else 1,p)
        return if(u<0) .019f else route.y(u)*min(1f,min((u-.085f)*12f,(.921f-u)*12f))+.019f
    }
}

/** North from Puff's lighthouse to the clam. Both coasts see the same
 * boardwalk, expressed in their own local coordinates. */
internal object Passage {
    const val offset=3*Isles.span
    const val planks=13
    fun port(outer:Boolean)=if(outer)0 else 2
    fun point(outer:Boolean,u:Float):Spot {
        val bend=u*u*(3f-2f*u)
        val start=-Isles.span-.65f
        return Spot(Isles.route.center(2)+.31f-.24f*bend+.09f*sin(PI.toFloat()*u),
            start-(Isles.span-2.03f)*u+if(outer)offset else 0f)
    }
    fun mouth(outer:Boolean)=point(outer,if(outer)1f else 0f)
    fun height(u:Float)=.019f+.26f*sin(PI.toFloat()*u)
}

/** A small reusable walk grid. Taps select the nearest legal point, then
 * unnecessary intermediate cells are removed by continuous line checks. */
internal class IslandPaths(private val limit:Int) {
    private val w=101
    private val n=w*181
    private fun point(k:Int)=Spot((k%w-50)*.10f,(k/w-90)*.10f)
    private val land=BooleanArray(n){Isles.valid(point(it),limit)}
    private val queue=IntArray(n)
    private val from=IntArray(n)
    private val dirs=intArrayOf(-1,1,w,-w,w+1,w-1,-w+1,-w-1)
    private fun cell(p:Spot):Int {
        val x=(p.x*10).roundToInt()+50;val z=(p.z*10).roundToInt()+90
        if(x in 0 until w && z in 0..180 && land[z*w+x])return z*w+x
        var best=Float.MAX_VALUE
        var index=-1
        for(i in land.indices)if(land[i]){
            val dx=i%w-x;val dz=i/w-z
            val dist=(dx*dx+dz*dz).toFloat()
            if(dist<best){best=dist;index=i}
        }
        return index
    }
    fun clear(a:Spot,b:Spot):Boolean {
        val count=ceil(a.distance(b)*24f).toInt().coerceAtLeast(1)
        for(j in 1..count)if(!Isles.valid(a.mix(b,j.toFloat()/count),limit))return false
        return true
    }
    fun path(a:Spot,b:Spot):List<Spot>{
        if(clear(a,b))return listOf(b)
        val start=cell(a);val finish=cell(b)
        if(start<0 || finish<0)return emptyList()
        from.fill(-1);from[start]=start
        var read=0;var write=1
        queue[0]=start
        while(read<write && from[finish]<0){
            val k=queue[read++]
            for(d in dirs){
                val q=k+d
                if(!land[q] || from[q]!=-1)continue
                if(abs(d)>w-2 && abs(d)!=w && (!land[k+sign(d.toFloat()).toInt()*w] || !land[q-sign(d.toFloat()).toInt()*w]))continue
                if(!clear(point(k),point(q)))continue
                queue[write++]=q;from[q]=k
            }
        }
        if(from[finish]<0)return emptyList()
        val path=ArrayList<Spot>()
        var k=finish
        while(k!=start){path.add(point(k));k=from[k]}
        path.add(point(start))
        val steps=ArrayList<Spot>()
        var cursor=a
        while(path.isNotEmpty()){
            val index=path.indexOfFirst {clear(cursor,it)}
            if(index<0)return emptyList()
            cursor=path[index];steps.add(cursor)
            path.subList(index,path.size).clear()
        }
        return steps
    }
}
