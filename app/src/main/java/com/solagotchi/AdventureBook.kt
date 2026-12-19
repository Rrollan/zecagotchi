package com.solagotchi

import org.json.JSONObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

internal data class Chapter(val line:String,val paths:List<String>)
internal data class Adventure(val title:String,val scene:Postcard,val beginning:Chapter,
    val branches:List<Chapter>,val endings:List<String>)

internal val book=listOf(
    Adventure("The lost island",Postcard.TREASURE,
        Chapter("A bottle rolls up the beach. Inside, a map has two tiny paw prints. Where would you look?",listOf("Follow the tide","Climb the palms")),
        listOf(Chapter("The tide retreats. A trail of glowing shells leads to a sleeping crab.",listOf("Whisper hello","Copy its dance")),
               Chapter("From the tallest palm, Pip spots a little flag on a raft drifting out to sea.",listOf("Swing across","Call the gulls"))),
        listOf("The crab lends Pip a key. It opens a tiny library of maps under the sand.",
            "The whole beach joins the dance. The treasure is a pearl that keeps the beat.",
            "Pip lands on the raft. Its sail unfolds into a map of a second island!",
            "The gulls bring the flag home. It belongs to a tiny snail with a very big boat.")),
    Adventure("Midnight signal",Postcard.DROWSY,
        Chapter("Three flashes wake Pip. Someone is blinking from the moon. How do you answer?",listOf("Flash a mirror","Hum a tune")),
        listOf(Chapter("A tiny moonbeam slides down the mirror and curls around Pip’s tail.",listOf("Ride the beam","Tie it in a bow")),
            Chapter("The stars hum back, but the smallest one has lost its voice.",listOf("Lend it a bell","Whistle together"))),
        listOf("Pip makes it to the moon just in time for the midnight pancake race.",
            "The bow becomes a nightlight for the smallest turtle on the beach.",
            "A silver note rings out. The star lights up, then winks at Pip.",
            "Their duet wakes a comet, which writes a thank-you note across the sky.")),
    Adventure("Rain patrol",Postcard.SHOWER,
        Chapter("Someone has stolen every drop of rain except the one on Pip’s nose.",listOf("Ask the clouds","Look in the well")),
        listOf(Chapter("A cloud is holding its breath. There’s a tickle in its nose.",listOf("Wave a feather","Tell a silly joke")),
            Chapter("At the bottom sits a sponge as big as a boat. It looks rather lonely.",listOf("Give it a hug","Invite it surfing"))),
        listOf("A giant sneeze waters the whole jungle. Pip finds a rainbow on his toes.",
            "The cloud laughs so hard it rains for an hour. Pip’s flowers bloom again.",
            "The sponge squeezes back. The first shower in a month fills the pond.",
            "The sponge catches a giant wave and sprays every thirsty tree on the island.")))

internal data class Ticket(val id:String,val state:String,val source:String,val request:ZecRequest,val tale:Adventure?,val content:String?)

/** No credentials, personal names or wallet data leave Android for story generation.
 * The opaque receipt is a capability. Keep it out of URLs, backups and analytics. */
internal suspend fun ticket(id:String?,theme:Int,game:List<Int>):Ticket=withContext(Dispatchers.IO) {
    require(BuildConfig.QUEST_API.isNotBlank())
    val path=if(id==null) "/order" else "/check"
    val conn=URL(BuildConfig.QUEST_API+path).openConnection() as HttpURLConnection
    try {
        conn.instanceFollowRedirects=false
        conn.connectTimeout=7000
        conn.readTimeout=45000
        conn.requestMethod="POST"
        conn.doOutput=true
        conn.setRequestProperty("Content-Type","application/json")
        val data=if(id==null)JSONObject().put("theme",theme).put("game",org.json.JSONArray(game)) else JSONObject().put("id",id)
        conn.outputStream.use { it.write(data.toString().toByteArray()) }
        check(conn.responseCode==200)
        val doc=JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
        val receipt=doc.getString("id")
        check(receipt.matches(Regex("[0-9a-f]{48}")) && (id==null || receipt==id))
        check(doc.getInt("theme")==theme)
        val request=ZecRequest.parse(doc.getString("uri"))
        check(request.zats==100000L && request.memo=="PIP-"+receipt.take(12))
        val state=doc.getString("state")
        require(state in listOf("waiting","confirming","paid","ready"))
        val content=if(state=="ready") doc.getJSONObject("tale").toString() else null
        val tale=content?.let { readStory(it,theme) }
        val source=doc.getString("source")
        check(source=="local" || source=="overpay")
        Ticket(receipt,state,source,request,tale,content)
    } finally { conn.disconnect() }
}

internal fun readStory(raw:String,theme:Int):Adventure=JSONObject(raw).let { story ->
    fun chapter(index:Int):Chapter {
        val c=story.getJSONArray("chapters").getJSONObject(index)
        return Chapter(c.getString("line"),List(2){c.getJSONArray("paths").getString(it)})
    }
    Adventure(story.getString("title"),book[theme].scene,chapter(0),listOf(chapter(1),chapter(2)),
        List(4){ story.getJSONArray("endings").getString(it) })
}
