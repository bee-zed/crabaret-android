package com.crabaret.app

import android.content.Context
import android.content.SharedPreferences
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** A server that was used before. No sign-in is kept here. [used]: when it was chosen last. */
data class Past(val id: String, val name: String, val address: String, val kind: Kind?, val used: Long)

/** The servers this phone has used, the last one first */
object Known {
    private lateinit var prefs: SharedPreferences
    var all: List<Past> = emptyList(); private set
    fun begin(c: Context) { prefs = c.getSharedPreferences("servers", Context.MODE_PRIVATE)
        all = try { JSONArray(prefs.getString("all", "[]")).objects().map { Past(it.optString("id"), it.optString("name"), it.getString("address"), it.optJSONObject("kind")?.let(Kind::of), it.optLong("used")) } } catch (_: JSONException) { emptyList() }
        // From a version of the app that did not keep a list
        val s = c.getSharedPreferences("server", Context.MODE_PRIVATE); val now = s.getString("address", "")!!
        if (all.isEmpty() && now.isNotEmpty()) keep(listOf(Past("", s.getString("name", "")!!, now, null, System.currentTimeMillis()))) }
    private fun keep(l: List<Past>) { all = l.sortedByDescending { it.used }.take(100)
        prefs.edit().putString("all", JSONArray(all.map { JSONObject().put("id", it.id).put("name", it.name).put("address", it.address).put("kind", it.kind?.json()).put("used", it.used) }).toString()).apply() }
    private fun Past.same(id: String, address: String) = if (this.id.isEmpty() || id.isEmpty()) this.address == address else this.id == id
    fun use(f: Found) { val was = all.firstOrNull { it.same(f.id, f.address) }; keep(all.filter { !it.same(f.id, f.address) } + Past(f.id, f.name, f.address, was?.kind, System.currentTimeMillis())) }
    /** What a server says about itself now. Does nothing for one that is not in the list. */
    fun meet(f: Found) { if (all.any { it.same(f.id, f.address) && (it.id != f.id || it.name != f.name || it.address != f.address) }) keep(all.map { if (it.same(f.id, f.address)) it.copy(id = f.id, name = f.name, address = f.address) else it }) }
    fun kind(address: String, k: Kind) { if (all.any { it.address == address && it.kind != k }) keep(all.map { if (it.address == address) it.copy(kind = k) else it }) }
    /** The server in use has another address or name; it is the one that was chosen last */
    fun now(address: String, name: String) { val f = all.firstOrNull() ?: return; keep(all.map { if (it === f) it.copy(address = address, name = name) else it }) }
    fun drop(address: String) { all.filter { it.address == address }.forEach { Kept.dropServer(it.id) }; keep(all.filter { it.address != address }) }
}

/** One line of the list. [here]: whether it answers now; null: not known yet. */
private class Line(id: String, name: String, address: String, kind: Kind?, val past: Boolean) {
    var id by mutableStateOf(id); var name by mutableStateOf(name); var address by mutableStateOf(address)
    var kind by mutableStateOf(kind); var here by mutableStateOf<Boolean?>(if (past) null else true)
    /** The kind was asked, and there was no clear answer */
    var unclear by mutableStateOf(false); var asking: Job? = null
    val place get() = if ("//127.0.0.1" in address) "On this phone" else address.substringAfter("://")
    val what get() = kind?.label ?: if (unclear) "Unknown server" else ""
    val misfit get() = kind?.fit.let { it == Fit.BEHIND || it == Fit.OLD_APP || it == Fit.OLD_SERVER }
    val said get() = listOf(name, what, if (misfit) "May not work fully" else "", if (!past) "" else if (here == true) "Reachable now" else if (here == false) "Not reachable now" else "", place).filter { it.isNotEmpty() }.joinToString(", ")
}
/** Both groups. New finds go to the end, so that nothing moves under a finger. */
private class Lines {
    val past = mutableStateListOf<Line>().apply { addAll(Known.all.map { Line(it.id, it.name, it.address, it.kind, true) }) }
    val found = mutableStateListOf<Line>(); var looking by mutableStateOf(false)
    private val few = Semaphore(10)
    private suspend fun ask(l: Line) { val at = l.address; val k = withContext(Dispatchers.IO) { few.withPermit { Match.ask(at) } }; if (at != l.address) return
        if (k != null) { l.kind = k; if (l.past) Known.kind(at, k) } else l.unclear = true }
    suspend fun look() { looking = true; try { coroutineScope {
        // Questions run in this scope and not in the one that hands over a find: that would wait for each answer before the next find
        val side = this
        val again = mutableSetOf<String>()
        past.forEach { l -> l.here = null; l.asking = launch { val f = few.withPermit { Server.meet(l.address) }
            // Another server may have this address by now
            if (f != null && (l.id.isEmpty() || l.id == f.id)) { l.id = f.id; l.name = f.name; l.here = true; Known.meet(f); found.removeAll { it.id == f.id }; side.launch { ask(l) } } else l.here = false } }
        Server.search { f -> withContext(Dispatchers.Main) {
            if (!again.add(f.id)) return@withContext
            val p = past.firstOrNull { it.id == f.id || it.id.isEmpty() && it.address == f.address }
            if (p != null) side.launch { p.asking?.join()
                // It answers here and no longer where it was
                if (p.here == false) { p.address = f.address; p.name = f.name; p.here = true; Known.meet(f); ask(p) } }
            else { val l = found.firstOrNull { it.id == f.id }; if (l != null) { l.address = f.address; l.name = f.name; side.launch { ask(l) } } else if (found.size < 200) Line(f.id, f.name, f.address, null, false).let { found += it; side.launch { ask(it) } } }
        } }
        past.mapNotNull { it.asking }.joinAll()
        found.removeAll { it.id !in again }
    } } finally { looking = false } }
}
/** Three, and a button for the rest. Four are shown, since the button would take the same place. */
private fun shown(n: Int) = if (n <= 4) n else 3

/** Every line has the same height from the start, whatever becomes known later */
@Composable
private fun height() = with(LocalDensity.current) { (17.sp * 1.3f).toDp() + (14.sp * 1.35f).toDp() * 2 } + 24.dp

@Composable
private fun ServerLine(l: Line, open: () -> Unit, drop: () -> Unit) = Row(Modifier.fillMaxWidth().padding(bottom = 10.dp).height(height()).clip(Ui.panel).background(Ui.surface), verticalAlignment = Alignment.CenterVertically) {
    Row(Modifier.weight(1f).fillMaxHeight().tap(does = open)) { Row(Modifier.fillMaxSize().clearAndSetSemantics { contentDescription = l.said }.padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(34.dp), Alignment.Center) { if (l.kind?.ours == true) Image(painterResource(R.drawable.logo), null, Modifier.fillMaxSize()) else Icon(Icons.server, 26.dp, if (l.kind == null) Ui.faint else Ui.muted) }
        Spacer(Modifier.width(11.dp))
        Column(Modifier.weight(1f)) {
            Text(l.name, size = 17.sp, weight = 600, lines = 1, leading = 1.3f)
            Text(l.what + if (l.misfit) " · May not work fully" else "", size = 14.sp, color = Ui.muted, lines = 1, leading = 1.35f)
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (l.past && l.here == true) { Box(Modifier.size(8.dp).clip(Ui.pill).background(Ui.positive)); Spacer(Modifier.width(7.dp)) }
                Text((if (!l.past || l.here == null) "" else if (l.here == true) "Reachable  ·  " else "Not reachable  ·  ") + l.place, size = 14.sp, color = Ui.faint, lines = 1, leading = 1.35f)
            }
        }
    } }
    if (l.past) IconButton(Icons.close, "Remove ${l.name} from the list", color = Ui.faint, size = 18.dp) { drop() } else { Icon(Icons.next, 18.dp, Ui.faint); Spacer(Modifier.width(15.dp)) }
}

@Composable
fun Connect() {
    val lines = remember { Lines() }; var round by remember { mutableIntStateOf(0) }; var typed by remember { mutableStateOf("") }; var problem by remember { mutableStateOf<String?>(null) }; var busy by remember { mutableStateOf(false) }
    /** The group of which everything is shown: true is the servers used before */
    var every by remember { mutableStateOf<Boolean?>(null) }; var text by remember { mutableStateOf("") }; var away by remember { mutableStateOf<Line?>(null) }
    val run = rememberCoroutineScope(); val keys = LocalSoftwareKeyboardController.current; val scroll = rememberScrollState()
    LaunchedEffect(round) { lines.look() }
    fun go() { if (busy || typed.isBlank()) return; busy = true; problem = null; keys?.hide(); run.launch { val f = Server.find(typed); busy = false; if (f == null) problem = "No server answered at this address. Check it, and that this phone is on the same Wi-Fi." else Server.choose(f) } }
    fun open(l: Line) { if (busy) return; busy = true; problem = null; keys?.hide(); run.launch { val f = Server.meet(l.address); busy = false
        if (f != null && (l.id.isEmpty() || f.id == l.id)) { Server.choose(f); l.kind?.let { Known.kind(f.address, it) } } else { every = null; problem = "${l.name} does not answer at ${l.place}. Is it on, and is this phone on the same Wi-Fi?" } } }
    away?.let { l -> Sure("Remove ${l.name}", "The server is only taken off this list. Nothing on it is changed, and you can add it again.", "Remove", { away = null }) { away = null; lines.past.remove(l); Known.drop(l.address); if (lines.past.isEmpty() && every == true) every = null } }
    Bars()
    val e = every
    if (e != null) { val all = if (e) lines.past else lines.found
        BackHandler { every = null }
        val words = text.trim().lowercase().split(' ').filter { it.isNotEmpty() }; val some = all.filter { l -> val s = "${l.name} ${l.place} ${l.what}".lowercase(); words.all { it in s } }
        Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding(), horizontalAlignment = Alignment.CenterHorizontally) { Column(Modifier.widthIn(max = 640.dp).fillMaxSize()) {
            Row(Modifier.heightIn(min = 60.dp).padding(start = 4.dp, end = Ui.side), verticalAlignment = Alignment.CenterVertically) { IconButton(Icons.back, "Back") { every = null }; Text(if (e) "Your servers" else "Found on this network", Modifier.padding(start = 6.dp).semantics { heading() }, 20.sp, 700, leading = 1.25f) }
            Box(Modifier.padding(horizontal = Ui.side)) { Field(text, "Name, address or kind", icon = Icons.search, keys = KeyboardOptions(KeyboardCapitalization.None, false, imeAction = ImeAction.Search), done = { keys?.hide() }) { text = it } }
            if (some.isEmpty()) Text(if (all.isEmpty()) "No servers here." else "No server matches “${text.trim()}”.", Modifier.padding(horizontal = Ui.side, vertical = 24.dp).semantics { liveRegion = LiveRegionMode.Polite }, color = Ui.muted)
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = Ui.side, end = Ui.side, top = 14.dp, bottom = 24.dp)) { items(some) { l -> ServerLine(l, { open(l) }) { away = l } } }
        } }
        return
    }
    @Composable
    fun Group(title: String, all: List<Line>, past: Boolean) {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) { Text(title, Modifier.weight(1f).semantics { heading() }, 17.sp, 700, leading = 1.25f)
            if (!past) { if (lines.looking) Waiting(size = 20.dp) else Box(Modifier.heightIn(min = 48.dp).tap { round++ }, Alignment.Center) { Text("Look again", weight = 600, color = Ui.accent) } } }
        all.take(shown(all.size)).forEach { l -> key(l) { ServerLine(l, { open(l) }) { away = l } } }
        if (all.size > shown(all.size)) Box(Modifier.fillMaxWidth().padding(bottom = 10.dp).height(height()).clip(Ui.panel).background(Ui.surface).tap { text = ""; every = past }, Alignment.Center) { Text("Show all (${all.size})", weight = 600, color = Ui.accent) }
    }
    Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding(), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(Modifier.widthIn(max = 480.dp).weight(1f).verticalScroll(scroll).padding(horizontal = 20.dp)) {
            val low = LocalFrame.current.low; Spacer(Modifier.height(if (low) 12.dp else 24.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(14.dp), itemVerticalAlignment = Alignment.CenterVertically, maxItemsInEachRow = if (low) 2 else 1) { Image(painterResource(R.drawable.logo), null, Modifier.size(if (low) 40.dp else 56.dp)); Text("Choose your server", Modifier.semantics { heading() }, 28.sp, 700, leading = 1.15f, tight = true) }; Spacer(Modifier.height(12.dp))
            if (lines.past.isNotEmpty()) { Group("Your servers", lines.past, true); Spacer(Modifier.height(8.dp)) }
            Group("Found on this network", lines.found, false)
            if (lines.found.isEmpty()) Text(if (lines.looking) "Looking for servers" else if (lines.past.any { it.here == true }) "No other server was found." else "No server was found. Is it on, and is this phone on the same Wi-Fi?", Modifier.padding(bottom = 16.dp).semantics { liveRegion = LiveRegionMode.Polite }, color = Ui.muted)
        }
        // Always in the same place, however many servers there are
        Column(Modifier.fillMaxWidth().background(Ui.surface).padding(horizontal = 20.dp, vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) { Column(Modifier.widthIn(max = 440.dp)) {
            problem?.let { Text(it, Modifier.padding(bottom = 10.dp).semantics { liveRegion = LiveRegionMode.Polite }, 14.sp, color = Ui.negative, leading = 1.35f) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Field(typed, "Address, for example 192.168.1.20", Modifier.weight(1f), keys = KeyboardOptions(KeyboardCapitalization.None, false, KeyboardType.Uri, ImeAction.Go), done = ::go) { typed = it }
                Spacer(Modifier.width(10.dp)); Button(if (busy) "Wait" else "Connect", on = !busy && typed.isNotBlank(), does = ::go)
            }
        } }
    }
}
