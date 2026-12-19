package com.solagotchi

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

internal sealed interface ScoutStep {
    data object Idle : ScoutStep
    data object Photo : ScoutStep
    data object Searching : ScoutStep
    class Listening : ScoutStep
    data class Result(val coin: Coin) : ScoutStep
    data class Problem(val reason: ScoutProblem) : ScoutStep
}

internal enum class ScoutProblem(private val en: String, private val ru: String) {
    ADDRESS("Enter a Solana token address or scan its QR code.",
        "Введи адрес токена Solana или отсканируй его QR-код."),
    EMPTY("No price found. Check the token address.", "Нет цены. Проверь адрес токена."),
    MARKET("Market unreachable. Try again shortly.", "Нет связи с рынком. Повтори чуть позже."),
    PHOTO("No QR code found. Try a clearer photo.", "QR не найден. Попробуй другой снимок."),
    CAMERA("Camera unavailable. Choose a photo or enter a mint.", "Камера недоступна. Выбери фото или введи адрес."),
    PERMISSION("Camera access is off. Choose a photo or enter an address.",
        "Доступ к камере закрыт. Выбери фото или введи адрес."),
    GALLERY("Couldn’t open photos. Try the camera.", "Не удалось открыть галерею. Попробуй камеру."),
    NFC_MISSING("This phone has no NFC. Use a QR code or paste an address.",
        "На устройстве нет NFC. Используй QR или вставь адрес."),
    NFC_OFF("Turn on NFC in Android settings, then try again.",
        "Включи NFC в настройках Android и повтори."),
    TAG("Use an NDEF tag with a Solana token address.", "Нужна метка NDEF с адресом токена Solana.");

    fun text(russian: Boolean) = if (russian) ru else en
}

/** One operation owns the result, including the time spent decoding a photo. */
internal class ScoutSession(
    private val scope: CoroutineScope,
    private val inspect: suspend (String) -> Coin?,
    private val onFound: () -> Unit
) {
    var input by mutableStateOf("")
        private set
    var step by mutableStateOf<ScoutStep>(ScoutStep.Idle)
        private set
    private var job: Job? = null

    var seen: Coin?
        get() = (step as? ScoutStep.Result)?.coin
        set(value) { step = value?.let { ScoutStep.Result(it) } ?: ScoutStep.Idle }

    fun edit(value: String) {
        job?.cancel()
        job = null
        input = value.take(160)
        step = ScoutStep.Idle
    }

    fun fail(reason: ScoutProblem) {
        edit(input)
        step = ScoutStep.Problem(reason)
    }

    // Each activation gets an identity. A delayed tag from a previous reader must be ignored.
    fun listen(): ScoutStep.Listening {
        edit(input)
        return ScoutStep.Listening().also { step = it }
    }

    fun photo(decode: suspend () -> String?) {
        edit("")
        step = ScoutStep.Photo
        job = scope.launch {
            val raw = decodePhoto(decode)
            currentCoroutineContext().ensureActive()
            if (raw == null) step = ScoutStep.Problem(ScoutProblem.PHOTO)
            else lookup(mintFrom(raw))
        }
    }

    // A camera or tag can contain arbitrary text. Never copy it to the field or saved state.
    fun readCode(raw: String) = submit(mintFrom(raw), invalidInput = "")

    fun scan(text: String) = submit(mintFrom(text), invalidInput = text)

    private fun submit(mint: String?, invalidInput: String) {
        if (step === ScoutStep.Searching && job?.isActive == true && mint == input) return
        edit(mint ?: invalidInput)
        job = scope.launch { lookup(mint) }
    }

    private suspend fun lookup(mint: String?) {
        if (mint == null) {
            step = ScoutStep.Problem(ScoutProblem.ADDRESS)
            return
        }
        input = mint
        step = ScoutStep.Searching
        val coin = try {
            inspect(mint)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            currentCoroutineContext().ensureActive()
            step = ScoutStep.Problem(ScoutProblem.MARKET)
            return
        }
        currentCoroutineContext().ensureActive()
        if (coin == null || coin.mint != mint || !coin.price.isFinite() || coin.price <= 0) {
            step = ScoutStep.Problem(ScoutProblem.EMPTY)
            return
        }
        seen = coin
        onFound()
    }

    private suspend fun decodePhoto(decode: suspend () -> String?): String? = try {
        decode()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }
}
