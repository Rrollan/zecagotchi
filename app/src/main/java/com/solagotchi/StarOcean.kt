package com.solagotchi

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.*
import androidx.compose.animation.core.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import kotlin.math.*

internal val MidnightSea = Color(0xff0c1041)
internal val MoonMilk = Color(0xfffef4c9)
internal val SeaMint = Color(0xff75f5de)

private fun DrawScope.glint(at:Offset, r:Float, ink:Color) {
    if(r<=.1f) return
    drawLine(ink, at-Offset(r*.75f,0f),at+Offset(r*.75f,0f),r*.39f,StrokeCap.Round)
    drawLine(ink, at-Offset(0f,r),at+Offset(0f,r),r*.36f,StrokeCap.Round)
    drawCircle(ink,r*.36f,at)
}

private fun StarWind.point(hour:Int,w:Float,h:Float) =
    Offset(w*(.076f+hour*.848f/StarHours),h*(.402f-.123f*heights[hour]))

/** A single framing transition keeps the board, the soles and the shadow in registration. */
internal class StarCamera(val game:StarSession, private val amount:State<Float>, val finale:Animatable<Float, AnimationVector1D>) {
    fun x():Float = game.frame.player.let { it+(.5f-it)*amount.value }
    fun size(w:Float,h:Float):Float {
        val far=min(w*.46f,h*.45f)
        return far+(min(w*.81f,h*.615f)-far)*amount.value
    }
    fun radius(w:Float,h:Float):Float = w*CatchWidth+(min(w*.305f,h*.242f)-w*CatchWidth)*amount.value
}

@Composable
internal fun rememberCamera(game:StarSession,motion:Boolean):StarCamera {
    val stage=game.state==RoundState.Ready || game.state==RoundState.Result
    val zoom=animateFloatAsState(if(stage)1f else 0f,
        if(motion) tween(if(stage)420 else 300,easing=FastOutSlowInEasing) else snap(),label="Arcade framing")
    val win=game.state==RoundState.Result && game.score>=StarGoal && motion
    val finale=remember(win) { Animatable(if(win)0f else 1f) }
    LaunchedEffect(finale) {
        if(win) finale.animateTo(1f,tween(1230,delayMillis=240,easing=LinearEasing))
    }
    return remember(game,zoom,finale) { StarCamera(game,zoom,finale) }
}

/** Retain the lagoon and actual price line. Only the moving light, board and objects tick. */
@Composable
internal fun StarOcean(camera:StarCamera, modifier:Modifier, motion:Boolean) {
    val session=camera.game
    val wind=session.run.wind
    val stage=session.state==RoundState.Ready || session.state==RoundState.Result
    Image(painterResource(R.drawable.star_lagoon),null,modifier,
        contentScale=ContentScale.Crop,alignment=Alignment.BottomCenter)
    Box(modifier.graphicsLayer().drawWithCache {
        val shade=Brush.verticalGradient(0f to MidnightSea,.085f to Color.Transparent,
            .73f to Color.Transparent,.93f to MidnightSea.copy(.24f),1f to MidnightSea)
        val trace=Path()
        if(wind!=null && !stage) for(i in wind.heights.indices) {
            val p=wind.point(i,size.width,size.height)
            if(i==0) trace.moveTo(p.x,p.y) else trace.lineTo(p.x,p.y)
        }
        val stroke=Stroke(1.55.dp.toPx(),cap=StrokeCap.Round,join=StrokeJoin.Round)
        val haze=Stroke(7.dp.toPx(),cap=StrokeCap.Round,join=StrokeJoin.Round)
        onDrawBehind {
            drawRect(shade)
            if(wind!=null && !stage) {
                drawPath(trace,SeaMint.copy(.08f),style=haze)
                drawPath(trace,SeaMint.copy(.49f),style=stroke)
                for(i in 0..StarHours step 4)
                    drawCircle(SeaMint.copy(.72f),2.dp.toPx(),wind.point(i,size.width,size.height))
            }
        }
    })
    Canvas(modifier.graphicsLayer()) {
        val run=session.frame
        val w=size.width
        val h=size.height
        val d=size.minDimension
        val t=if(motion) run.elapsed else 0f
        for(i in 1..22) {
            val x=(i*111%257)/257f
            val y=(i*139%317)/317f
            val v=.5f+.5f*sin(t*2f+i*1.73f)
            glint(Offset(w*x,h*(.025f+.623f*y)),d*(.0024f+v*.0054f),snow.copy(.16f+.57f*v))
        }
        if(wind!=null && !stage) {
            val i=run.launchedHour
            val a=wind.point(i,w,h)
            val b=wind.point(i+1,w,h)
            val color=if(wind.bonus(i)) SeaMint else MoonMilk
            drawLine(color,a,b,3.dp.toPx(),StrokeCap.Round)
            drawCircle(color.copy(.23f),7.dp.toPx(),b)
            drawCircle(color,3.4.dp.toPx(),b)
        }
        val mid=Offset(camera.x()*w,h*.91f)
        val armed=!stage && run.chain.armed
        val tint=if(armed) Color(0xffff74d1) else SeaMint
        val r=camera.radius(w,h)
        val height=min(h*.026f,r*.186f)
        if(armed) {
            val span=w*MagnetWidth
            for(i in 0..1) {
                val phase=(t*1.78f+.5f*i)%1f
                val ray=Offset(r+(span-r)*phase,height*(1f+.77f*phase))
                drawOval(tint.copy(.86f*(1f-phase)),mid-ray,Size(2*ray.x,2*ray.y),style=Stroke(2.dp.toPx()))
            }
        }
        val pad=Size(2*r,2*height)
        val at=mid-Offset(r,height)
        drawOval(Color(0x5511477b),at+Offset(0f,height*.94f),pad)
        drawOval(tint.copy(.45f),at-Offset(.1f*r,height*.4f),Size(2.2f*r,height*3.4f))
        drawOval(Color(0xff5426ac),at+Offset(0f,height*.43f),pad)
        drawOval(tint,at+Offset(0f,height*.24f),pad)
        drawOval(Color(0xff6661e7),at,pad)
        drawOval(snow.copy(.80f),at,pad,style=Stroke(1.6.dp.toPx()))
        drawOval(tint.copy(.39f),mid-Offset(.77f*r,.7f*height),Size(1.54f*r,1.4f*height))
    }
}

/** Draw the same atlas, locations and rotation in play and on pause. */
@Composable
internal fun Starfall(session:StarSession,modifier:Modifier,motion:Boolean) {
    if(session.state==RoundState.Ready || session.state==RoundState.Result) return
    val atlas=toySheet()
    Canvas(modifier.graphicsLayer()) {
        val run=session.frame
        val w=size.width
        val h=size.height
        val r=min(w*.058f,h*.063f)
        for(i in run.flying.indices) {
            val drop=run.flying[i]
            val at=Offset(w*drop.x,h*drop.y)
            val tint=if(drop.bonus) SeaMint else Color(0xffffcd55)
            val alpha=if(drop.missed) .30f else 1f
            if (motion && !drop.missed) {
                val trail=Offset((drop.start-drop.end)*w*.056f,-r*.66f)
                for(j in 1..5) {
                    val u=(6f-j)/6f
                    drawCircle(tint.copy(.33f*u),r*u*.85f,at+trail*j.toFloat())
                }
                glint(at+Offset(r*.78f,-r*1.35f),r*.16f,MoonMilk)
            }
            drawCircle(MidnightSea.copy(.37f*alpha),r*.93f,at+Offset(0f,r*.13f))
            drawCircle(tint.copy(.20f*alpha),r*1.16f,at)
            val angle=if(motion) sin(5.9f*run.elapsed+drop.hour)*17f else 0f
            rotate(angle,at) { toy(atlas,if(drop.bonus)Toy.GEM else Toy.STAR,at,r*2.14f) }
        }
        val hit=run.lastCatch
        if(motion && hit!=null) {
            val q=((run.elapsed-hit.caughtAt)/.45f).coerceIn(0f,1f)
            if(q<1f) {
                val from=Offset(w*hit.x,h*hit.y)
                val tint=if(hit.pulled) Color(0xffff80de) else if(hit.bonus) SeaMint else MoonMilk
                if(hit.pulled && q<.58f) {
                    val u=q/.58f
                    val to=Offset(w*run.player,h*run.crown)
                    val pos=from+(to-from)*u-Offset(0f,sin(u*3.14159f)*r)
                    drawLine(tint.copy(.87f*(1f-u)),from,pos,.32f*r,StrokeCap.Round)
                    toy(atlas,if(hit.bonus)Toy.GEM else Toy.STAR,pos,r*(2f-u*1.94f))
                }
                for(j in 0..8) {
                    val angle=j*.698132f
                    val spread=r*(.68f+3.8f*q)*(.74f+.12f*(j%3))
                    glint(from+Offset(spread*cos(angle),spread*sin(angle)-r*q),r*.34f*(1f-q),tint)
                }
            }
        }
    }
}
