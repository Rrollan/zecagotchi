package com.solagotchi

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class GlowDeviceTest {
    @get:Rule val ui=createComposeRule()

    @Test fun commitOnlyOnceAndOnlyOnRelease() {
        val drag=mutableFloatStateOf(0f)
        var calls=0
        var ticks=0
        ui.setContent {
            Box(Modifier.fillMaxSize(),contentAlignment=Alignment.BottomCenter) {
                LiftControl(false,drag,true,{ticks++}) {calls++}
            }
        }
        val button=ui.onNodeWithText("Swipe up to sign")
        button.performTouchInput { down(center);moveBy(Offset(0f,-height*.65f));up() }
        ui.waitForIdle()
        assertEquals(0,calls)
        button.performTouchInput {
            val rest=center
            down(rest)
            moveTo(rest-Offset(0f,height*1.85f))
            moveTo(rest-Offset(0f,height*.35f))
            up()
        }
        ui.waitForIdle()
        assertEquals(0,calls)
        button.performTouchInput {
            down(center)
            moveBy(Offset(0f,-height*1.85f))
            cancel()
        }
        ui.waitForIdle()
        assertEquals(0,calls)
        button.performTouchInput {
            down(0,center)
            down(1,center+Offset(40f,0f))
            moveBy(0,Offset(0f,-height*1.85f))
            up(1);up(0)
        }
        ui.waitForIdle()
        assertEquals(0,calls)
        button.performTouchInput {
            down(center)
            moveBy(Offset(0f,-height*1.85f))
        }
        ui.waitForIdle()
        assertEquals(0,calls)
        ui.onNodeWithText("Release to sign").performTouchInput { up() }
        ui.waitForIdle()
        assertTrue(ticks>0)
        assertEquals(1,calls)
    }

    @Test fun accessibleActionStillWorksWithMotionOff() {
        var calls=0
        val value=mutableFloatStateOf(0f)
        ui.setContent { LiftControl(true,value,false,{}) {calls++} }
        val button=ui.onNodeWithText("Swipe up to try")
        button.performTouchInput { click() }
        ui.waitForIdle()
        assertEquals(0,calls)
        ui.onNode(hasClickAction()).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        ui.waitForIdle()
        assertEquals(1,calls)
    }

    @Test fun completeAddressSurvivesAnAlreadyValidPrefix() {
        val recipient="J2xccRtuG43drESLYznHhLhQkLTdfepcKYbiQ9BsJVaf"
        val prefix=recipient.dropLast(1)
        assertEquals(prefix,PayWire.read(prefix).recipient)
        val typed=androidx.compose.runtime.mutableStateOf("")
        ui.setContent {
            Column(Modifier.fillMaxSize()) {
                RecipientField(typed.value,runCatching { PayWire.read(typed.value) }.getOrNull(),false,{ typed.value=it },{})
            }
        }
        val field=ui.onNodeWithContentDescription("Wallet address or Solana Pay link")
        field.performClick()
        field.performTextInput(prefix)
        ui.waitForIdle()
        field.assertIsFocused()
        field.performTextInput("f")
        field.performImeAction()
        ui.waitForIdle()
        assertEquals(recipient,typed.value)
        ui.onNodeWithText(recipient.short()).assertExists()
    }
}
