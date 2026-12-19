package com.solagotchi

import org.junit.Assert.*
import org.junit.Test

class WearSwipeTest {
    @Test fun allThirtyPreviewsOnlyChangeTheTwoCosmeticFields() {
        val source = Pet(1, 2, 120, setOf("feed", "pat"), "Pip", 123L, 19, true)
        val styles = linkedSetOf<Int>()
        for (skin in 0..5) for (hat in 0..4) {
            val look = Look(skin, hat)
            assertTrue(styles.add(look.id))
            assertEquals(look, Look.restore(look.id))
            val preview = look.preview(source)
            assertEquals(look, Look.from(preview))
            assertEquals(source, preview.copy(skin = 1, hat = 2))
        }
        assertEquals(30, styles.size)
        assertEquals(Look(1, 2), Look.from(source))
        assertEquals(Look(0, 4), Look.from(Pet(-1, 30)))
    }

    @Test fun bothItemsMustBeAvailableAtEveryBoundary() {
        val skin = listOf(0, 0, 0, 25, 75, 100)
        val hat = listOf(0, 50, 15, 100, 0)
        for (xp in listOf(0, 14, 15, 24, 25, 49, 50, 74, 75, 99, 100, 300)) {
            for (skr in listOf(true, false)) for (dj in listOf(true, false)) {
                val access = WearAccess(xp, skr, dj)
                for (i in skin.indices) for (j in hat.indices) {
                    val allowedSkin = xp >= skin[i] || (skr && i == 4)
                    val allowedHat = if (j == 4) dj else xp >= hat[j]
                    assertEquals(allowedSkin && allowedHat, access.allows(Look(i, j)))
                }
            }
        }
    }

    @Test fun disconnectedPendingStaleAndOtherAccountsCannotReuseBenefits() {
        val wallet = WalletUiState(address = "owner")
        val pair = Look(4, 4)
        assertTrue(WearAccess.resolve(0, wallet, "owner", "owner", true, "owner").allows(pair))
        for (state in listOf(WalletUiState(), WalletUiState(""), wallet.copy(isLoading = true), WalletUiState("other"))) {
            val denied = WearAccess.resolve(0, state, "owner", "owner", true, "owner")
            assertFalse(denied.skr)
            assertFalse(denied.dj)
        }
        assertFalse(WearAccess.resolve(0, wallet, "other", "owner", true, "owner").skr)
        assertFalse(WearAccess.resolve(0, wallet, "owner", "other", true, "owner").skr)
        assertFalse(WearAccess.resolve(0, wallet, "owner", "owner", false, "owner").skr)
        assertFalse(WearAccess.resolve(100, wallet, "owner", "owner", true, "other").dj)
        assertTrue(WearAccess.resolve(75, WalletUiState(), null, null, false, null).allows(Look(4, 0)))
    }

    @Test fun distanceUsesThumbTravelAndCancellationNeverCommits() {
        assertEquals(.75f, wearProgress(0f, 180f, 304f, 64f), 0f)
        assertEquals(.90f, wearProgress(.15f, 180f, 304f, 64f), .0001f)
        assertEquals(0f, wearProgress(0f, -200f, 304f, 64f), 0f)
        assertEquals(1f, wearProgress(0f, 500f, 304f, 64f), 0f)
        assertEquals(0f, wearProgress(0f, 2f, 55f, 55f), 0f)
        assertEquals(0f, wearProgress(0f, Float.NaN, 304f, 64f), 0f)
        assertFalse(canConfirmPull(.74999f, WearThreshold, false))
        assertFalse(canConfirmPull(1f, WearThreshold, true))
        assertTrue(canConfirmPull(.75f, WearThreshold, false))
    }

    @Test fun evenSeveralFullRotationsHaveAShortWayBackToFront() {
        assertEquals(15f, wrapTurn(375f), 0f)
        assertEquals(-15f, wrapTurn(-375f), 0f)
        assertEquals(45f, wrapTurn(-315f), 0f)
        assertEquals(-179f, wrapTurn(181f), 0f)
        val turn = FittingTurn()
        repeat(30) { turn.drag(45f) }
        assertEquals(-90f, turn.degrees, .001f)
        assertTrue(turn.dragging)
        turn.stop()
        assertFalse(turn.dragging)
    }

    @Test fun facingDirectionSurvivesRotationWrapAndBadPointerSamples() {
        val turn = FittingTurn()
        repeat(16) { i ->
            assertEquals(i % 8, turnSector(turn.degrees))
            turn.drag(45f)
        }
        assertEquals(0, turnSector(turn.degrees))
        turn.drag(-179f)
        assertEquals(4, turnSector(turn.degrees))
        turn.drag(Float.NaN)
        turn.drag(Float.POSITIVE_INFINITY)
        assertEquals(-179f, turn.degrees, .001f)
        assertEquals(4, turnSector(181f))
        assertEquals(7, turnSector(-45f))
    }

    @Test fun theReleaseThresholdTracksRealThumbTravelAtBothTypeSizes() {
        for (screen in listOf(360f, 384f, 393f, 411f, 432f)) for (height in listOf(62f, 68f)) {
            val width = screen - 32f
            val distance = (width - height) * WearThreshold
            assertFalse(canConfirmPull(wearProgress(0f, distance - .1f, width, height), WearThreshold, false))
            assertTrue(canConfirmPull(wearProgress(0f, distance, width, height), WearThreshold, false))
            assertFalse(canConfirmPull(wearProgress(0f, distance + .1f, width, height), WearThreshold, true))
        }
    }
}
