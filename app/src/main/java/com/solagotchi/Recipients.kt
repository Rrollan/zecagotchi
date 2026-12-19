package com.solagotchi

import android.content.SharedPreferences
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

// Only explicit saves after a confirmed outgoing payment. A transfer appearing
// in the history, a QR label or a pasted name never adds a wallet to this list.
internal fun addressTwin(address:String,book:List<String>):String? {
    if(address.length !in 32..44 || address in book)return null
    return book.firstOrNull { saved->
        saved.length in 32..44 && (
            (saved.take(4).equals(address.take(4),true) && saved.takeLast(4).equals(address.takeLast(4),true)) ||
            saved.take(8)==address.take(8) || saved.takeLast(8)==address.takeLast(8) ||
            (address.length==saved.length && address.indices.count {address[it]!=saved[it]}<=2))
    }
}
internal fun SharedPreferences.book(owner:String):List<String> =
    getString("recipient:"+owner,null)?.split('|').orEmpty().filter { it.length in 32..44 }.distinct().take(10)
private fun SharedPreferences.storeBook(owner:String,items:List<String>){
    edit().putString("recipient:"+owner,items.distinct().take(10).joinToString("|")).apply()
}
@Composable internal fun SaveRecipient(g:Garden,q:PayQuote){
    var rows by remember(q.sender){mutableStateOf(g.prefs.book(q.sender))}
    val recipient=q.to.recipient
    val saved=recipient in rows
    if(!saved && rows.size>=10) return
    Label(if(saved)"Saved · Remove" else "Save recipient",16,900,GlowLime,Modifier.terraceClick(true){
        if(g.owner==q.sender) {
            rows=if(saved)rows-recipient else listOf(recipient)+rows
            g.prefs.storeBook(q.sender,rows)
            g.tickFeedback()
        }
    }.padding(vertical=15.dp,horizontal=18.dp))
}
@Composable internal fun SavedRecipients(g:Garden,choose:(String)->Unit) {
    val owner=g.owner ?: return
    var rows by remember(owner){mutableStateOf(g.prefs.book(owner))}
    var expanded by remember(owner){mutableStateOf(false)}
    if(rows.isEmpty() || g.hidden)return
    Column(Modifier.fillMaxWidth().padding(top=5.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min=48.dp).terraceClick(true){expanded=!expanded},
            verticalAlignment=Alignment.CenterVertically) {
            Label("Saved recipients",15,850,GlowLime,Modifier.weight(1f))
            Symbol(TerraceIcon.NEXT,17,GlowIce,if(expanded)180f else 0f)
        }
        if(expanded)rows.forEach { item->
            Row(Modifier.fillMaxWidth().padding(vertical=3.dp).background(Color(0x241c134a),RoundedCornerShape(18.dp)),
                verticalAlignment=Alignment.CenterVertically) {
                Label(item,15,800,snow,Modifier.weight(1f).terraceClick(true){choose(item)}.padding(10.dp))
                Label("Remove",14,900,GlowIce,Modifier.terraceClick(true){
                    rows=rows-item
                    g.prefs.storeBook(owner,rows)
                }.padding(vertical=16.dp,horizontal=9.dp))
            }
        }
    }
}
