package com.solagotchi

import android.content.SharedPreferences
import androidx.compose.ui.graphics.Color
import androidx.core.content.edit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.LocalDate
import kotlin.random.Random

internal const val DropGoal = 3
internal const val AlbumKey = "pip_drop_album_v1"

internal fun dailyCount(done: Set<String>) = quests.keys.count { it in done }

internal enum class Foil(val weight: Int, private val en: String, private val ru: String) {
    CLASSIC(6, "Classic", "Обычная"),
    RARE(3, "Rare", "Редкая"),
    PRISM(1, "Prism", "Призма");

    fun title(russian: Boolean) = if (russian) ru else en
}

/** A card is a collectible illustration. Its pose does not grant or equip an outfit. */
internal enum class Edition(
    val skin: Int, val hat: Int, val foil: Foil, private val en: String, private val ru: String,
    val deep: Color, val light: Color, val accent: Color
) {
    MINT(0, 0, Foil.CLASSIC, "Mint", "Мята", Color(0xff00575d), Color(0xff00a3a0), Color(0xff88ffcc)),
    MANGO(1, 2, Foil.CLASSIC, "Mango", "Манго", Color(0xff9e3025), Color(0xffeb652a), Color(0xffffdf75)),
    LILAC(2, 3, Foil.CLASSIC, "Lilac", "Сирень", Color(0xff442989), Color(0xff7853d0), Color(0xffe9bcff)),
    TIDE(3, 4, Foil.RARE, "Tide", "Волна", Color(0xff002769), Color(0xff116cda), Color(0xff79f4ff)),
    MIDNIGHT(4, 0, Foil.RARE, "Midnight", "Полночь", Color(0xff110d40), Color(0xff4537a4), Color(0xffffd885)),
    SAKURA(5, 1, Foil.PRISM, "Sakura", "Сакура", Color(0xff842053), Color(0xffd8447f), Color(0xffffe4ba));

    fun title(russian: Boolean) = if (russian) ru else en
    val serial get() = "0${ordinal + 1}"
}

internal data class DropReceipt(val day: Long, val edition: Edition, val repeat: Boolean) {
    // Retain the repeat flag even if the user travels back across the date line.
    fun encode() = "$day/${edition.name}/${if (repeat) 1 else 0}"

    companion object {
        fun decode(raw: String): DropReceipt? {
            val fields = raw.split('/')
            if (fields.size != 3) return null
            val day = fields[0].toLongOrNull() ?: return null
            if (day !in LocalDate.MIN.toEpochDay()..LocalDate.MAX.toEpochDay()) return null
            val edition = Edition.entries.firstOrNull { it.name == fields[1] } ?: return null
            val repeat = when (fields[2]) { "1" -> true; "0" -> false; else -> return null }
            return DropReceipt(day, edition, repeat)
        }
    }
}

internal class DropAlbum(entries: Set<String> = emptySet(), val readable: Boolean = true) {
    private val days = entries.mapNotNull(DropReceipt::decode).associateBy { it.day }
    private val copies = days.values.groupingBy { it.edition }.eachCount()
    val collected get() = copies.size
    operator fun get(day: Long) = days[day]
    fun count(edition: Edition) = copies[edition] ?: 0

    fun draw(day: Long, pick: (Int) -> Int): DropReceipt {
        days[day]?.let { return it }
        val missing = Edition.entries.filterNot(copies::containsKey)
        val pool = missing.ifEmpty { Edition.entries }
        var ticket = pick(pool.sumOf { it.foil.weight })
        val card = pool.first { ticket -= it.foil.weight; ticket < 0 }
        return DropReceipt(day, card, missing.isEmpty())
    }
}

internal sealed interface DropResult {
    data class Ready(val receipt: DropReceipt, val album: DropAlbum, val fresh: Boolean) : DropResult
    data object NotReady : DropResult
    data object NewDay : DropResult
    data object Failed : DropResult
}

internal fun localDropDay(): Long = LocalDate.now().toEpochDay()

/** A single on-device ledger. Serialize between the old and new Activity during rotation. */
internal class DropStore(
    private val prefs: SharedPreferences,
    private val completed: () -> Set<String>,
    private val today: () -> Long = ::localDropDay,
    private val pick: (Int) -> Int = { limit -> Random.nextInt(limit) }
) {
    private companion object { val lock = Mutex() }

    // A key of an unexpected type is not an empty ledger. Never roll over inaccessible data.
    private fun records(): Set<String>? = try {
        prefs.getStringSet(AlbumKey, null).orEmpty().toSet()
    } catch (_: ClassCastException) {
        null
    }

    suspend fun load() = withContext(Dispatchers.IO) {
        lock.withLock { records()?.let { DropAlbum(it) } ?: DropAlbum(readable = false) }
    }

    suspend fun claim(day: Long, example: Boolean = false): DropResult = withContext(Dispatchers.IO) {
        lock.withLock {
            val old = records() ?: return@withLock DropResult.Failed
            val book = DropAlbum(old)
            if (example) {
                return@withLock DropResult.Ready(DropReceipt(day, Edition.TIDE, false), book, false)
            }
            if (today() != day) return@withLock DropResult.NewDay
            book[day]?.let { return@withLock DropResult.Ready(it, book, false) }
            if (dailyCount(completed()) < DropGoal) return@withLock DropResult.NotReady

            val receipt = book.draw(day, pick)
            val next = old + receipt.encode()
            if (today() != day) return@withLock DropResult.NewDay
            val editor = prefs.edit().putStringSet(AlbumKey, next)
            if (editor.commit()) {
                DropResult.Ready(receipt, DropAlbum(next), true)
            } else {
                // Android updates its in-memory map before a disk write can fail.
                prefs.edit(commit = true) {
                    if (old.isEmpty()) remove(AlbumKey) else putStringSet(AlbumKey, old)
                }
                DropResult.Failed
            }
        }
    }
}
