package com.solagotchi

import android.graphics.Color
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.core.graphics.createBitmap
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class TerraceNativeTest {
    @get:Rule val ui = createComposeRule()

    @Test fun liveSurfaceCanAlternateWithWidgetPortraitsAndReturnAfterDisposal() {
        Stage.resources = InstrumentationRegistry.getInstrumentation().targetContext.resources
        val live = LiveTerrace()
        var visible by mutableStateOf(true)
        ui.setContent { if (visible) LiveLayer(live, Modifier.size(240.dp)) }
        repeat(2) {
            ui.waitUntil(6_000) { live.window != null }
            val surface = checkNotNull(live.window)
            live.floor = surface.height * .9f
            live.room = surface.height * .74f
            val scene = SceneMotion()
            val portrait = createBitmap(256,256)
            runBlocking {
                assertTrue(live.draw(surface, Pet(), scene, true))
                Stage.frame(portrait,Pet(),Mood.BREEZE,.45f)
                assertTrue(Color.alpha(portrait.getPixel(128,128))>0)
                assertFalse(Stage.fallback)
                scene.step(.08f,.1f,0f)
                assertTrue(live.draw(surface, Pet(), scene, true))
            }
            ui.runOnIdle { visible = false }
            ui.waitUntil(6_000) { surface.closed }
            ui.runOnIdle { visible = true }
        }
    }

    @Test fun aRenderedPassContainsOnlyTheChosenMint() {
        Stage.resources = InstrumentationRegistry.getInstrumentation().targetContext.resources
        var mint by mutableStateOf(SKR)
        ui.setContent {
            Column {
                MintPass(mint, coinBook.getValue(mint).second, Pet(), true) {}
            }
        }
        for (token in listOf(SKR,JUP,SOL)) {
            ui.runOnIdle { mint = token }
            // Let the old pass leave composition, then wait for the new QR worker.
            ui.waitForIdle()
            val description = "QR с адресом токена"
            ui.waitUntil(6_000) {
                ui.onAllNodesWithContentDescription(description).fetchSemanticsNodes().size == 1
            }
            val bitmap = ui.onNodeWithContentDescription(description)
                .assertIsDisplayed().captureToImage().asAndroidBitmap()
            assertEquals(token,readMintCode(bitmap))
        }
    }
}
