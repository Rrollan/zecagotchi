package com.solagotchi

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.*

class AgeJourneyDeviceTest {
    @get:Rule val ui=createComposeRule()

    @Test fun previewDoesNotUnlockGuardianOrChangePet() {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        Stage.resources=context.resources
        val initial=context.pet()
        ui.setContent { GrowthEntry(Pet(xp=100),false){} }
        ui.onNodeWithTag("growth-entry").performClick()
        ui.onNodeWithText("Scout").assertIsDisplayed()
        ui.onNodeWithTag("stage-GUARDIAN").performClick()
        ui.onNodeWithText("Guardian").assertIsDisplayed()
        ui.onNodeWithText("Preview  ·  200 XP to go").assertIsDisplayed()
        ui.onNodeWithContentDescription("Close growth preview").performClick()
        ui.onNodeWithTag("growth-viewer").assertDoesNotExist()
        ui.onNodeWithTag("growth-entry").performClick()
        ui.onNodeWithText("Scout").assertIsDisplayed()
        Assert.assertEquals(initial,context.pet())
    }

    @Test fun tapTheRenderedEnamelAtEveryAge()=runBlocking {
        val side=480
        Stage.resources=InstrumentationRegistry.getInstrumentation().targetContext.resources
        val frame=Bitmap.createBitmap(side,side,Bitmap.Config.ARGB_8888)
        val pixels=IntArray(side*side)
        for(stage in Growth.entries) for(hat in 0..4) {
            Stage.frame(frame,Pet(hat=hat,xp=stage.xp),Mood.BREEZE,.15f)
            Assert.assertFalse(Stage.fallback)
            frame.getPixels(pixels,0,side,0,0,side,side)
            // Use the cyan stroke on the medallion instead of duplicating rig calculations.
            val hit=pixels.indices.filter {
                val p=pixels[it]
                it/side>side*.38 && Color.alpha(p)>210 && Color.red(p)<110 &&
                    Color.green(p)>160 && Color.blue(p)>223
            }
            Assert.assertTrue("Missing emblem $stage, hat $hat",hit.isNotEmpty())
            val u=hit.map{it%side}.average().toFloat()/side
            val v=hit.map{it/side}.average().toFloat()/side
            val room=302f
            val span=terraceSpan(360f,room,stage.shape,hat)*1.057f
            val w=360f*.94f
            val actual=pipContact(w/2+(u-.5f)*span,room+(v-Sole)*span,w,room,stage.shape,0f,hat,true)
            Assert.assertEquals("$stage, hat $hat at $u,$v",PipContact.BADGE,actual)
        }
    }
}
