package com.solagotchi

import kotlin.math.*

/** The planks, Pip's footsteps and the contact shadow sample one continuous path.
 * Leave the beach around the umbrella and pass to the left of the cave entrance. */
internal class IslandRoute {
    var span = 6f
    var scale = 1f
    fun center(i:Int)=if(i==1)1.87f else -1.87f
    fun shore(i:Int)=(1-i)*span
    private fun bend(u:Float,a:Float,b:Float,c:Float,d:Float):Float {
        val v=1f-u
        return v*v*v*a + 3f*u*v*v*b + 3f*u*u*v*c + u*u*u*d
    }
    fun x(i:Int,u:Float) = if(i==0) center(0)+bend(u,0f,3.82f,3.3f,center(1)-center(0))
        else center(1)+(center(2)-center(1))*u-.37f*sin(u*PI.toFloat())
    fun z(i:Int,u:Float) = if(i==0) bend(u,span+.4f*scale,span+.086f*scale,2.99f*scale,.4f*scale)
        else -span*u+.4f*scale
    fun y(u:Float) = scale*(.092f+.186f*sin(u*PI.toFloat()))
}
