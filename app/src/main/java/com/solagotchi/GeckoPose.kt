package com.solagotchi

import kotlin.math.*

internal object GeckoPose {
    fun ease(lo:Float, hi:Float, u:Float):Float {
        val v=((u-lo)/(hi-lo)).coerceIn(0f,1f)
        return v*v*(3f-2f*v)
    }
    fun pulse(u:Float,a:Float,b:Float,c:Float,d:Float)=ease(a,b,u)*(1f-ease(c,d,u))
    fun blink(t:Float,side:Float):Float {
        val f=(t+side*.008f)%12f
        return pulse(f,2.03f,2.095f,2.116f,2.193f)+pulse(f,6.02f,6.083f,6.11f,6.18f)+
            pulse(f,6.32f,6.37f,6.396f,6.47f)+pulse(f,10.19f,10.243f,10.28f,10.369f)
    }
    fun reach(u:Float)=pulse(u,.238f,.35f,.366f,.47f)
    fun spin(u:Float)=360f*ease(.048f,.94f,u)-12f*sin(u*6.283185f)*pulse(u,0f,.13f,.76f,1f)
}
