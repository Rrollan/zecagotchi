package com.solagotchi

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import kotlin.math.sin

// Recorded as a separate display list. Pip's eye, tail and hand animation never invalidates this layer.
@Composable
internal fun Isle(night: Boolean, modifier: Modifier) {
    Box(modifier.graphicsLayer().drawWithCache {
        val w = size.width
        val ground = size.height * MatY
        val unit = minOf(w / 410f, ground / 418f)
        fun tint(day: Long, dusk: Long) = Color(if (night) dusk else day)
        val sky = Brush.verticalGradient(listOf(tint(0xff7aceff,0xff201650),tint(0xffecfeff,0xff5442ad)),0f,ground*.88f)
        val light = tint(0xfff8feff,0xff8270dd)
        val sand = tint(0xffffebbb,0xff7970d9)
        val sea = Brush.verticalGradient(listOf(tint(0xff339be9,0xff383590),tint(0xff12d5d4,0xff3e5bad),tint(0xff91f6da,0xff7882d9)),ground*.71f,ground*.95f)
        val leaf = tint(0xff057e89,0xff3c388b)
        val bright = tint(0xff29c69d,0xff8a6ee1)
        val hill = Path().apply {
            moveTo(0f,34f); lineTo(0f,-57f)
            cubicTo(56f,-96f,55f,-10f,85f,-21f)
            cubicTo(132f,-57f,119f,14f,161f,34f); close()
        }
        val plant = Path().apply {
            moveTo(0f,0f);cubicTo(-25f,-43f,-31f,-89f,0f,-117f)
            cubicTo(24f,-79f,24f,-31f,0f,0f); close()
        }
        onDrawBehind {
            drawRect(sky)
            fun cloud(x:Float,y:Float,s:Float) = translate(x,y) {
                scale(unit*s,unit*s,Offset.Zero) {
                    drawRoundRect(light,Offset(-74f,0f),Size(148f,23f),CornerRadius(15f))
                    drawCircle(light,32f,Offset(-15f,1f))
                    drawCircle(light,20f,Offset(23f,6f))
                }
            }
            val sun=Offset(w*.84f,ground*.44f)
            drawCircle(light.copy(.16f),68*unit,sun)
            drawCircle(light.copy(.31f),52*unit,sun)
            drawCircle(tint(0xffffcf44,0xffffeba1),41*unit,sun)
            if(!night)drawCircle(Color(0xffffe36a),39*unit,sun-Offset(0f,3*unit))
            if(night) drawCircle(Color(0xff372a79),32*unit,Offset(w*.84f+12*unit,ground*.44f-10*unit))
            cloud(w*.01f,ground*.48f,1.06f)
            cloud(w*.23f,ground*.51f,.42f)
            cloud(w*.98f,ground*.505f,.93f)
            val horizon = ground*.722f
            for (dir in listOf(1f,-1f)) {
                translate(if(dir>0)0f else w,horizon) {
                    scale(unit*dir,unit*(if(dir>0)1f else .69f),Offset.Zero) {
                        drawPath(hill,tint(0xff85c4ee,0xff6455bd))
                        translate(-35f,22f){drawPath(hill,tint(0xff4b9cca,0xff403697))}
                    }
                }
            }
            drawRect(sea,Offset(0f,horizon))
            // Cypress silhouettes and a thin white surf line break the horizon.
            for(i in 0..6) {
                val x=unit*(3+11*i)
                val n=unit*(13+(i*23)%29)
                drawRoundRect(tint(0xff13959e,0xff352b93),Offset(x,horizon-n),Size(14*unit,n),CornerRadius(9*unit))
            }
            drawLine(light.copy(.77f),Offset(0f,horizon),Offset(w,horizon),2f*unit)
            for(i in 0..19) {
                val x = (i*37%97)/97f*w
                val y = horizon + (i*29%85)*unit
                drawLine(light.copy(.64f),Offset(x,y),Offset(x+(11+13*(i%3))*unit,y),3.5f*unit,StrokeCap.Round)
            }
            drawOval(light,Offset(-.12f*w,ground-46*unit), Size(w*1.24f,224*unit))
            drawOval(sand,Offset(-.16f*w,ground-41*unit), Size(w*1.32f,222*unit))
            for(i in 1..24){
                val x= w*(i*43%103)/103f
                val y=ground+(i*19%50-16)*unit
                drawOval(tint(0xffffcf82,0xff544cb3),Offset(x,y),Size((3+i%6)*unit,(2+i%3)*unit))
            }
            // Off-centre canopy on the left. The larger leaves frame the face.
            translate(0f,ground*.62f){
                scale(unit,unit,Offset.Zero) {
                    val frond=Path().apply {
                        moveTo(-12f,-6f);cubicTo(27f,-37f,58f,-19f,71f,4f)
                        cubicTo(44f,-6f,29f,10f,-12f,-6f)
                    }
                    for(i in 0..3)rotate(-45f+i*38,Offset.Zero) {
                        drawPath(frond,if(i%2==0)leaf else bright)
                    }
                }
            }
            for (dir in listOf(1f,-1f)) {
                translate(if(dir>0)0f else w,ground+43*unit) {
                    scale(unit*dir,unit*(if(dir>0).78f else .98f),Offset.Zero) {
                        for (i in 0..3) rotate(-6f+i*21,Offset.Zero){
                            scale(1f,1.17f-.1f*i,Offset.Zero) {
                                drawPath(plant, if(i%2==0)leaf else bright)
                            }
                        }
                        if(dir<0) for(i in 0..4)rotate(i*72f,Offset(30f,-59f)){
                            drawOval(tint(0xffff6882,0xfffa91bb),Offset(22f,-84f),Size(16f,25f))
                        }
                        if(dir<0) drawCircle(Color(0xffffdc54),7f,Offset(30f,-59f))
                    }
                }
            }
        }
    })
}

@Composable internal fun Tide(scene:SceneMotion,night:Boolean,modifier:Modifier) {
    Box(modifier.graphicsLayer().drawWithCache {
        val ground=size.height*MatY
        val u=minOf(size.width/410f,ground/418f)
        val hull=Path().apply {
            moveTo(-24f,-2f);lineTo(24f,-2f);quadraticTo(20f,9f,10f,9f);lineTo(-13f,9f)
            quadraticTo(-18f,8f,-24f,-2f)
        }
        val sail=Path().apply {moveTo(-4f,-37f);lineTo(-4f,-6f);lineTo(-22f,-6f);close()}
        onDrawBehind {
            val t=scene.time
            val x=size.width*.879f+u*(sin(t*.37f)*9f+scene.backdropOffset*11)
            val y=ground*.777f+u*sin(t*2.6f)*1.8f
            translate(x,y) {
                scale(u,u,Offset.Zero) {
                    drawOval(Color(0x55ffffff),Offset(-27f,9f),Size(54f,3.6f))
                    rotate(4.2f*sin(2.7f*t),Offset.Zero) {
                        drawPath(hull,if(night)Color(0xffd3abff) else Color(0xfff86c54))
                        drawLine(Color.White,Offset.Zero,Offset(0f,-40f),2.7f,StrokeCap.Round)
                        drawPath(sail,Color(0xfffffced))
                        scale(-.88f,.8f,Offset.Zero){drawPath(sail,Color(0xffffd360))}
                    }
                }
            }
            for(i in 0..5) {
                val px=(if(i%2==1).04f else .82f)*size.width + u*(i*31%52)
                val py=ground*(.774f+.018f*i)
                val r=u*(3f+2.5f*sin(2.4f*t+i*2.3f))
                drawLine(Color.White,Offset(px-r,py),Offset(px+r,py),2.4f*u,StrokeCap.Round)
            }
        }
    })
}
