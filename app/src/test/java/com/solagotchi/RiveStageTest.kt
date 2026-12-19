package com.solagotchi

import app.rive.RenderBackend
import org.junit.Assert.*
import org.junit.Test

class RiveStageTest {
    @Test fun onlyOlderRanchuDriversUseTheGlesWorkaround() {
        assertEquals(RenderBackend.OpenGL, pipBackend("ranchu", false))
        assertEquals(RenderBackend.Vulkan, pipBackend("ranchu", true))
        assertEquals(RenderBackend.Vulkan, pipBackend("bluejay", false))
        assertEquals(RenderBackend.Vulkan, pipBackend("bluejay", true))
    }

    @Test fun stillPortraitsAndAStoppedGameNeedNoLiveRenderer() {
        for (page in listOf(1, 2, 3)) {
            assertFalse(needsPipStage(page, "", false))
            assertFalse(needsPipStage(page, "qr", false))
            assertFalse(needsPipStage(page, "wallet", false))
            assertTrue(needsPipStage(page, "preview", false))
            assertTrue(needsPipStage(page, "rewind", false))
        }
        assertTrue(needsPipStage(0, "", false))
        assertTrue(needsPipStage(5, "", false))
        assertTrue(needsPipStage(4, "", true))
        assertFalse(needsPipStage(4, "", false))
    }
}
