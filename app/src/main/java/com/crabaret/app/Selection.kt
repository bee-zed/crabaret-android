package com.crabaret.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException

// ---- selecting several, marking them, and taking that back

/** What is selected on a page: the ids, and the type of each */
class Selection {
    var on by mutableStateOf(false); private set
    var picked by mutableStateOf<Map<String, String>>(emptyMap()); private set
    var busy by mutableStateOf(false); private set
    /** Goes up when a selection begins or ends: an answer that comes late leaves a newer one alone */
    private var turn = 0
    fun begin(i: Item? = null) { turn++; on = true; picked = if (i == null) emptyMap() else mapOf(i.id to i.type) }
    fun end() { turn++; on = false; picked = emptyMap() }
    fun toggle(i: Item) { picked = if (i.id in picked) picked - i.id else picked + (i.id to i.type) }
    fun all(l: List<Item>) { picked = l.associate { it.id to it.type } }
    /** Marks what is selected. Those that could not be marked stay selected; when there is none, selecting ends. */
    fun mark(on: Boolean, keeper: Keeper = Live, done: (Outcome) -> Unit) {
        if (busy || picked.isEmpty()) return; busy = true; val targets = picked; val then = turn
        always.launch(Dispatchers.Main) { try { val r = markAll(keeper, targets, on)
            if (turn == then) { picked = targets.filterKeys { it in r.failed }; if (r.failed.isEmpty()) end() }
            done(r) } finally { busy = false } }
    }
}

/** How a title stood before it was marked */
data class Was(val id: String, val played: Boolean, val position: Long, val count: Int, val last: String)
fun was(o: JSONObject): Was { val u = o.optJSONObject("UserData") ?: JSONObject(); return Was(o.getString("Id"), u.optBoolean("Played"), u.optLong("PlaybackPositionTicks"), u.optInt("PlayCount"), u.text("LastPlayedDate")) }
/** What the server is told to put it back; null: it had never been played, and all is forgotten again */
fun putBack(w: Was): JSONObject? = if (!w.played && w.position == 0L && w.count == 0) null
    else JSONObject().put("Played", w.played).put("PlaybackPositionTicks", w.position).put("PlayCount", w.count).apply { if (w.last.isNotEmpty()) put("LastPlayedDate", w.last) }

/** What the server is asked to do for marking */
interface Keeper {
    /** The title itself, or all that marking it changes: the episodes of a series, the videos of a folder */
    suspend fun state(id: String, type: String): List<Was>
    suspend fun mark(id: String, on: Boolean)
    suspend fun restore(w: Was)
}
object Live : Keeper {
    override suspend fun state(id: String, type: String): List<Was> { val all = below(id, type, Server.userId); return if (all != null) Server.get(all).optJSONArray("Items").objects().map(::was) else listOf(was(Server.get("/Items/$id?userId=${Server.userId}"))) }
    override suspend fun mark(id: String, on: Boolean) { val path = "/UserPlayedItems/$id?userId=${Server.userId}"; if (on) Server.post(path, null) else Server.delete(path) }
    override suspend fun restore(w: Was) { val body = putBack(w); if (body == null) Server.delete("/UserPlayedItems/${w.id}?userId=${Server.userId}") else Server.post("/UserItems/${w.id}/UserData?userId=${Server.userId}", body) }
}
/** Where the titles are listed that marking this one changes; null: only itself */
fun below(id: String, type: String, user: String) = when (type) {
    "Series", "Season" -> "/Shows/$id/Episodes?userId=$user&isMissing=false"
    "Folder" -> "/Items?userId=$user&parentId=$id&recursive=true&includeItemTypes=Video,MusicVideo"
    else -> null
}
/** [failed]: what could not be marked; [changed]: how the titles stood that were changed */
data class Outcome(val on: Boolean, val asked: Int, val failed: Set<String>, val changed: List<Was>)
private suspend fun works(work: suspend () -> Unit) = try { work(); true } catch (_: IOException) { false } catch (_: JSONException) { false }
/** A few at a time, so that a small server is not flooded */
suspend fun markAll(k: Keeper, targets: Map<String, String>, on: Boolean): Outcome = coroutineScope {
    val failed = mutableSetOf<String>(); val changed = mutableListOf<Was>()
    targets.entries.chunked(4).forEach { some -> some.map { (id, type) -> async {
        var before = emptyList<Was>()
        // What is that way already is left alone, so its count and date stay
        if (works {
            val all = k.state(id, type); val other = all.filter { it.played != on || it.position > 0 }
            // Marking a series writes to every episode of it, so all of them are kept
            if (other.isNotEmpty()) { k.mark(id, on); before = if (below(id, type, "") != null) all else other } }) changed += before else failed += id
    } }.awaitAll() }
    Outcome(on, targets.size, failed, changed)
}
/** Returns what could not be put back */
suspend fun putAllBack(k: Keeper, all: List<Was>): List<Was> = coroutineScope { all.chunked(4).flatMap { some -> some.map { w -> async { w.takeUnless { works { k.restore(w) } } } }.awaitAll().filterNotNull() } }

fun told(r: Outcome): String { val n = r.asked - r.failed.size; val how = if (r.on) "watched" else "not watched"
    return listOfNotNull(if (n > 0) "$n marked as $how." else null, if (r.failed.isNotEmpty()) "${r.failed.size} could not be marked." else null).joinToString(" ") }

/** The note after marking, with "Undo". It stays through changes of page, and goes after half a minute. */
object Marked {
    var words by mutableStateOf(""); private set
    var undo by mutableStateOf<List<Was>>(emptyList()); private set
    var turn by mutableIntStateOf(0); private set
    /** Whose titles these are */
    private var who = ""
    fun show(s: String, back: List<Was>) { words = s; undo = back; who = Server.token; turn++ }
    fun close() = show("", emptyList())
    fun back(keeper: Keeper = Live) { val all = undo; if (all.isEmpty() || who != Server.token) return close()
        show("Putting back …", emptyList())
        always.launch(Dispatchers.Main) { val left = putAllBack(keeper, all); Server.changes++
            if (who == Server.token) { if (left.isEmpty()) close() else show("Not everything could be put back.", left) } } }
}
@Composable
fun MarkedNote() {
    // Longer for people who have told Android that they need more time
    val time = LocalAccessibilityManager.current?.calculateRecommendedTimeoutMillis(7000, containsIcons = true, containsText = true, containsControls = true) ?: 7000
    LaunchedEffect(Marked.turn) { if (Marked.words.isNotEmpty()) { delay(time); Marked.close() } }
    if (Marked.words.isNotEmpty()) Strip(Marked.words, if (Marked.undo.isEmpty()) "" else "Undo", { Marked.back() }, Marked::close)
}

/** In place of the bar of a page while selecting */
@Composable
fun SelectionBar(s: Selection, modifier: Modifier = Modifier, all: () -> Unit) {
    val n = s.picked.size; val may = n > 0 && !s.busy
    fun mark(on: Boolean) = s.mark(on) { r -> Server.changes++; Marked.show(told(r), r.changed) }
    Row(modifier.fillMaxWidth().background(Ui.surface).statusBarsPadding().heightIn(min = 60.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(Icons.close, "Stop selecting") { s.end() }
        Text("$n selected", Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite }, 17.sp, 700, lines = 2, leading = 1.2f)
        if (s.busy) Waiting(Modifier.padding(end = 8.dp), 22.dp)
        IconButton(Icons.selectAll, "Select all", on = !s.busy, does = all)
        IconButton(Icons.check, "Mark as watched", on = may) { mark(true) }
        IconButton(Icons.uncheck, "Mark as not watched", on = may) { mark(false) }
    }
}
/** On a row or a poster while selecting: whether it is selected */
@Composable
fun Pick(on: Boolean, modifier: Modifier = Modifier) = Box(modifier.size(28.dp).clip(Ui.pill).background(if (on) Ui.accent else Color(0xCC0C0E10)).padding(if (on) 0.dp else 2.dp).clip(Ui.pill).background(if (on) Ui.accent else Color(0x99808890)), Alignment.Center) { if (on) Icon(Icons.check, 17.dp, Ui.onAccent) }
