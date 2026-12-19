package com.solagotchi

import androidx.compose.ui.text.AnnotatedString
import java.io.IOException
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

class ScoutSessionTest {
    private fun quote(mint: String) = Coin(mint, coinBook.getValue(mint).second, 1.0, null)

    @Test fun squareCameraCropStaysClearOfPortraitAndLandscapeControls() {
        val profiles = listOf(Triple(720, 1600, 320), Triple(1080, 2340, 480),
            Triple(1080, 2340, 450), Triple(1080, 2400, 440), Triple(1220, 2712, 474),
            Triple(1080, 2400, 420), Triple(1080, 2400, 480), Triple(1440, 3200, 533))
        for ((w, h, dpi) in profiles) {
            val density = dpi / 160f
            val portrait = captureSide(w, h, density)
            val landscape = captureSide(h, w, density)
            assertTrue((h - portrait) / (2 * density) >= 172)
            assertTrue((h - landscape) / (2 * density) >= 233)
            assertTrue(portrait / density >= 240 && landscape / density >= 240)
            assertTrue(landscape <= w && portrait <= w)
        }
    }

    @Test fun mintLineBreakIsOnlyVisualAndAllCursorOffsetsRoundTrip() {
        for (mint in listOf(SOL, SKR, JUP, "11111111111111111111111111111111")) {
            val display = DisplayMint.filter(AnnotatedString(mint))
            val lines = display.text.text.lines()
            assertEquals(2, lines.size)
            assertTrue(kotlin.math.abs(lines[0].length - lines[1].length) <= 1)
            assertEquals(mint, lines.joinToString(""))
            for (cursor in 0..mint.length) {
                val mapped = display.offsetMapping.originalToTransformed(cursor)
                assertEquals(cursor, display.offsetMapping.transformedToOriginal(mapped))
            }
            assertEquals(lines[0].length, display.offsetMapping.transformedToOriginal(lines[0].length + 1))
        }
        assertEquals("short", DisplayMint.filter(AnnotatedString("short")).text.text)
    }

    @Test fun decodingOrFailureAlwaysReplacesTheOldQuote() = runBlocking {
        val requests = mutableListOf<String>()
        var rewards = 0
        val scout = ScoutSession(this, { requests.add(it); quote(it) }, { rewards++ })
        scout.scan(SKR)
        yield()
        assertEquals(SKR, scout.seen?.mint)
        scout.photo { throw IOException() }
        assertSame(ScoutStep.Photo, scout.step)
        assertNull(scout.seen)
        yield()
        assertEquals(ScoutStep.Problem(ScoutProblem.PHOTO), scout.step)
        assertNull(scout.seen)
        scout.photo { "https://invalid.test/$JUP" }
        yield()
        assertEquals(ScoutStep.Problem(ScoutProblem.ADDRESS), scout.step)
        assertEquals(listOf(SKR), requests)
        assertEquals(1, rewards)
        scout.photo { "https://solscan.io/token/$JUP" }
        yield()
        assertEquals(JUP, scout.input)
        assertEquals(JUP, scout.seen?.mint)
        assertEquals(listOf(SKR, JUP), requests)
        assertEquals(2, rewards)
    }

    @Test fun onlyManualErrorsKeepTheirTextAndCodesExposeOnlyTheMint() = runBlocking {
        val requested = mutableListOf<String>()
        val scout = ScoutSession(this, { requested.add(it); quote(it) }, {})
        val other = "https://example.invalid/no-token"
        scout.scan("partial")
        yield()
        assertEquals("partial", scout.input)
        assertEquals(ScoutStep.Problem(ScoutProblem.ADDRESS), scout.step)
        scout.readCode(other)
        assertEquals("", scout.input)
        yield()
        assertEquals(ScoutStep.Problem(ScoutProblem.ADDRESS), scout.step)
        scout.photo { other }
        yield()
        assertEquals("", scout.input)
        assertEquals(ScoutStep.Problem(ScoutProblem.ADDRESS), scout.step)
        assertTrue(requested.isEmpty())
        scout.readCode("https://solscan.io/token/$SKR?source=qr")
        assertEquals(SKR, scout.input)
        yield()
        assertEquals(listOf(SKR), requested)
        assertEquals(SKR, scout.seen?.mint)
    }

    @Test fun slowPhotoAndLateNetworkResultCannotReplaceTheLastAction() = runBlocking {
        val requests = mutableListOf<String>()
        val photo = CompletableDeferred<String>()
        val query = CompletableDeferred<Coin>()
        var rewards = 0
        val scout = ScoutSession(this, { mint ->
            requests.add(mint)
            if (mint == SKR) withContext(NonCancellable) { withTimeout(5000) { query.await() } } else quote(mint)
        }, { rewards++ })
        scout.photo { withContext(NonCancellable) { withTimeout(5000) { photo.await() } } }
        yield()
        scout.edit("typing")
        photo.complete(SOL)
        yield()
        assertEquals("typing", scout.input)
        assertSame(ScoutStep.Idle, scout.step)
        assertTrue(requests.isEmpty())

        scout.scan(SKR)
        yield()
        assertSame(ScoutStep.Searching, scout.step)
        scout.scan(JUP)
        yield()
        query.complete(quote(SKR))
        yield()
        assertEquals(listOf(SKR, JUP), requests)
        assertEquals(JUP, scout.input)
        assertEquals(JUP, scout.seen?.mint)
        assertEquals(1, rewards)
    }

    @Test fun doubleTapSharesOneLookupAndOpeningAnotherPickerCancelsIt() = runBlocking {
        val response = CompletableDeferred<Coin>()
        var requests = 0
        var rewards = 0
        val scout = ScoutSession(this, {
            requests++
            withContext(NonCancellable) { withTimeout(5000) { response.await() } }
        }, { rewards++ })
        scout.scan(SKR)
        yield()
        scout.scan("https://solscan.io/token/$SKR")
        yield()
        assertEquals(1, requests)
        assertSame(ScoutStep.Searching, scout.step)
        // The activity keeps the text when the user opens a camera or image picker.
        scout.edit(scout.input)
        response.complete(quote(SKR))
        yield()
        assertEquals(SKR, scout.input)
        assertNull(scout.seen)
        assertSame(ScoutStep.Idle, scout.step)
        assertEquals(0, rewards)
        scout.scan(scout.input)
        yield()
        assertEquals(2, requests)
        assertEquals(SKR, scout.seen?.mint)
        assertEquals(1, rewards)
    }

    @Test fun invalidAndUnavailableResultsDoNotEarnAQuestAndCanRetry() = runBlocking {
        var count = 0
        var awards = 0
        val scout = ScoutSession(this, { mint ->
            when (count++) {
                0 -> null
                1 -> quote(JUP)
                2 -> quote(mint).copy(price = Double.NaN)
                3 -> throw IOException()
                else -> quote(mint)
            }
        }, { awards++ })
        for (failure in listOf(ScoutProblem.EMPTY, ScoutProblem.EMPTY, ScoutProblem.EMPTY, ScoutProblem.MARKET)) {
            scout.scan(SKR)
            yield()
            assertNull(scout.seen)
            assertEquals(ScoutStep.Problem(failure), scout.step)
            assertEquals(SKR, scout.input)
            assertEquals(0, awards)
        }
        scout.scan(scout.input)
        yield()
        assertEquals(SKR, scout.seen?.mint)
        assertEquals(1, awards)
        val previous = scout.listen()
        assertNull(scout.seen)
        assertSame(previous, scout.step)
        scout.edit(scout.input)
        scout.listen()
        assertNotSame(previous, scout.step)
        scout.fail(ScoutProblem.NFC_OFF)
        assertEquals(ScoutStep.Problem(ScoutProblem.NFC_OFF), scout.step)
        assertEquals(1, awards)
    }
}
