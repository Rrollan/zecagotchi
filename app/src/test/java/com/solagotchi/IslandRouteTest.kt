package com.solagotchi

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class IslandRouteTest {
    @Test fun onePathConnectsTheThreePadsAtAllScreenRatios() {
        for(half in listOf(4.5f,6.92f,7.2f,9.4f)){
            val path=IslandRoute().apply { span=half*.538f/sin(35f*PI.toFloat()/180);scale=min(1f,half/6.92f) }
            for(i in 0..1){
                for(u in 0..1){
                    assertEquals(path.center(i+u),path.x(i,u.toFloat()),.001f)
                    assertEquals(path.shore(i+u)+.4f*path.scale,path.z(i,u.toFloat()),.001f)
                    assertEquals(.092f*path.scale,path.y(u.toFloat()),.001f)
                }
                for(k in 0..99)assertTrue(path.z(i,k/100f)>path.z(i,(k+1)/100f))
            }
        }
    }

    @Test fun theBeachExitClearsTheParasolsPole(){
        val path=IslandRoute().apply{span=6.74f}
        for(k in 0..100) {
            val u=k/100f
            val dist=hypot(path.x(0,u)-path.center(0)-1.31f,path.z(0,u)-path.shore(0)+1.01f)
            assertTrue(dist>.56f)
        }
    }
}
