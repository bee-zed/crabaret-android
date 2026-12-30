package com.crabaret.app

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException

/** The settings a Crabaret server keeps itself, for administrators. A Jellyfin server does not have them. */
object Hub {
    var data by mutableStateOf<JSONObject?>(null); private set
    var missing by mutableStateOf(false); private set
    var problem by mutableStateOf<String?>(null); private set
    /** Goes up when there may be work to follow */
    var turn by mutableIntStateOf(0); private set
    val values get() = data?.optJSONObject("values")
    private val scanning get() = data?.optJSONObject("scan")?.optBoolean("running") == true
    private val working get() = scanning || values?.optBoolean("prepare") == true || data?.optJSONObject("details")?.let { it.text("problem").isEmpty() && it.optInt("done") < it.optInt("total") } == true

    fun forget() { data = null; missing = false; problem = null }
    suspend fun load() {
        val who = Server.token
        try { val o = Server.get("/Crabaret/Settings"); if (who == Server.token) { data = o; missing = false; problem = null } } catch (e: IOException) { if (who != Server.token) return; if (e is ServerError && e.code == 404) { data = null; missing = true; problem = null } else problem = words(e) } catch (_: JSONException) { data = null; missing = true }
    }
    suspend fun save(o: JSONObject): JSONObject { val a = JSONObject(Server.post("/Crabaret/Settings", o)); load(); turn++; return a }
    /** Asks again while something is going on; otherwise it stays quiet, to leave the server asleep */
    suspend fun follow() { while (true) { load(); if (!working) return; delay(4000) } }
    /** Changes the list of folders. The server takes the whole list, so it is read again just before. */
    suspend fun folders(change: (MutableList<JSONObject>) -> Unit) {
        val now = Server.get("/Crabaret/Settings").getJSONObject("values").getJSONArray("libraries").objects().toMutableList(); change(now)
        save(JSONObject().put("libraries", JSONArray(now.map { JSONObject().put("name", it.getString("name")).put("kind", it.getString("kind")).put("path", it.getString("path")) }))); fresh()
    }
    suspend fun scan() { Server.post("/Library/Refresh", null); load(); turn++; fresh() }
    suspend fun clear() { Server.delete("/Crabaret/Prepared"); load() }
    /** Home and the libraries load again once the server has looked through its folders */
    private fun fresh() { always.launch(Dispatchers.Main) { val who = Server.token; delay(1500); for (n in 0..200) { load(); if (who != Server.token) return@launch; if (!scanning) break; delay(3000) }; Server.library++; Server.changes++ } }
}

/** Something that is being saved: it goes on when the page is left, and says how it ended */
/** Why a new password will not do, or null. [again]: what was typed the second time, where that is asked for. */
fun passwordProblem(new: String, again: String? = null) = if (new.length < 4) "Use a password of at least 4 characters." else if (again != null && again != new) "Password and password confirmation must match." else null
class Work { var busy by mutableStateOf(false); var said by mutableStateOf<String?>(null); var bad by mutableStateOf(false)
    fun say(s: String, wrong: Boolean = true) { said = s; bad = wrong }
    fun go(done: String = "Settings saved.", then: () -> Unit = {}, work: suspend () -> String?) { if (busy) return; busy = true; said = null; Secrets.hide()
        always.launch(Dispatchers.Main) { try { val s = work() ?: done; if (s.isNotEmpty()) say(s, false); then() } catch (e: IOException) { say(words(e)) } catch (e: JSONException) { say(words(e)) } finally { busy = false } } }
}

enum class Section(val title: String) { Profile("Profile"), Display("Display"), Home("Home screen"), Playback("Playback"), Buttons("Player buttons"), Subtitles("Subtitles"), General("General"), Users("Users"), Person("Add user"), Asking("New person"), Libraries("Libraries"), Folder("Library"), NewFolder("Choose a folder"), Converting("Converting films"), About("About and updates"), Parts("Parts by others"), Licence("Licence") }
/** [about]: the user or the folder it is about, if there is one already */
class SettingPage(val section: Section, val about: JSONObject? = null) : Page() { val work = Work(); /** For the names, which are saved apart from the password */ val names = Work(); val typed = mutableStateMapOf<String, String>()
    /** How far it is scrolled, and where on the screen it begins and ends */
    val scroll = ScrollState(0); var top = 0f; var bottom = 0f }

// ---- the parts of a page

@Composable
fun Group(title: String, help: String? = null, content: @Composable () -> Unit) {
    Text(title, Modifier.padding(top = 24.dp).semantics { heading() }, 17.sp, 700, leading = 1.25f); if (help != null) Text(help, size = 14.sp, color = Ui.faint)
    Spacer(Modifier.height(10.dp)); Rows(content = content)
}
@Composable
fun Entry(label: String, value: String = "", icon: ImageVector? = null, more: Boolean = true, here: Boolean = false, new: Boolean = false, does: () -> Unit) =
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).background(if (here) Ui.tonal else Color.Transparent).tap(does = does).semantics { if (here) selected = true }.padding(horizontal = 16.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) { Icon(icon, 20.dp, Ui.muted); Spacer(Modifier.width(14.dp)) }
        Column(Modifier.weight(1f)) { Text(label, size = 16.sp, weight = 500, leading = 1.3f); if (value.isNotEmpty()) Text(value, size = 14.sp, color = Ui.muted, leading = 1.35f) }
        if (new) { Spacer(Modifier.width(8.dp)); Mark() }
        if (more) { Spacer(Modifier.width(8.dp)); Icon(Icons.next, 17.dp, Ui.faint) }
    }
@Composable
fun Toggle(label: String, help: String = "", on: Boolean, may: Boolean = true, change: (Boolean) -> Unit) =
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).alpha(if (may) 1f else 0.5f).toggleable(on, enabled = may, role = Role.Switch, onValueChange = change).padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { Text(label, size = 16.sp, weight = 500, leading = 1.3f); if (help.isNotEmpty()) Text(help, size = 14.sp, color = Ui.muted, leading = 1.35f) }
        Spacer(Modifier.width(14.dp))
        Box(Modifier.size(46.dp, 28.dp).clip(Ui.pill).background(if (on) Ui.accent else Color.Transparent).border(2.dp, if (on) Ui.accent else Ui.control, Ui.pill).padding(horizontal = 6.dp), if (on) Alignment.CenterEnd else Alignment.CenterStart) { Box(Modifier.size(if (on) 18.dp else 14.dp).clip(Ui.pill).background(if (on) Ui.onAccent else Ui.control)) }
    }
@Composable
fun Popup(title: String, close: () -> Unit, content: @Composable ColumnScope.() -> Unit) = Dialog(close) {
    Column(Modifier.widthIn(max = 460.dp).fillMaxWidth().clip(Ui.panel).background(Ui.surface).padding(vertical = 18.dp)) { Text(title, Modifier.padding(horizontal = 20.dp).semantics { heading() }, 20.sp, 700, leading = 1.25f); Spacer(Modifier.height(8.dp)); content() }
}
/** One of several. [options]: what is kept, and what is shown */
@Composable
private fun Pick(label: String, options: List<Pair<String, String>>, chosen: String, help: String = "", change: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }; val now = options.firstOrNull { it.first == chosen }?.second ?: chosen
    Column { Entry(label, now) { open = true }
        if (help.isNotEmpty()) Text(help, Modifier.padding(start = 16.dp, end = 16.dp, bottom = 10.dp), 14.sp, color = Ui.faint, leading = 1.35f) }
    if (open) Popup(label, { open = false }) {
        LazyColumn(Modifier.selectableGroup(), rememberLazyListState(maxOf(options.indexOfFirst { it.first == chosen } - 2, 0))) { itemsIndexed(options) { _, (k, s) -> val on = k == chosen
            Row(Modifier.fillMaxWidth().heightIn(min = 50.dp).selectable(on, role = Role.RadioButton) { open = false; if (!on) change(k) }.padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) { Text(s, Modifier.weight(1f), 16.sp, if (on) 700 else 400, leading = 1.3f); if (on) Icon(Icons.check, 20.dp, Ui.accent) }
        } }
    }
}
@Composable
fun Sure(title: String, text: String, yes: String, no: () -> Unit, does: () -> Unit) = Popup(title, no) {
    Text(text, Modifier.weight(1f, false).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp), color = Ui.muted)
    FlowRow(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 18.dp), Arrangement.spacedBy(10.dp, Alignment.End), Arrangement.spacedBy(8.dp)) { Button("Cancel", main = false, does = no); Danger(yes, does = does) }
}
@Composable
private fun Danger(s: String, on: Boolean = true, does: () -> Unit) = Box(Modifier.heightIn(min = 48.dp).tap(on = on, shape = Ui.pill, does = does).clip(Ui.pill).border(1.5.dp, Ui.negative, Ui.pill).padding(horizontal = 22.dp, vertical = 10.dp), Alignment.Center) { Text(s, weight = 600, color = Ui.negative, leading = 1.3f) }
@Composable
fun Input(label: String, value: String, help: String = "", keys: KeyboardType = KeyboardType.Text, secret: Boolean = false, last: Boolean = true, on: Boolean = true, wrong: String? = null, change: (String) -> Unit) {
    Text(label, Modifier.padding(top = 18.dp, bottom = 6.dp).clearAndSetSemantics { }, 14.sp, 600)
    Field(value, label, keys = KeyboardOptions(if (keys == KeyboardType.Text) KeyboardCapitalization.Sentences else KeyboardCapitalization.None, false, keys, if (last) ImeAction.Done else ImeAction.Next), secret = secret, hint = "", on = on, change = change)
    if (wrong != null) Text(wrong, Modifier.padding(top = 6.dp).semantics { liveRegion = LiveRegionMode.Polite }, 14.sp, color = Ui.negative, leading = 1.35f)
    if (help.isNotEmpty()) Text(help, Modifier.padding(top = 6.dp), 14.sp, color = Ui.faint, leading = 1.35f)
}
@Composable
fun Note(s: String, color: Color = Ui.muted) = Text(s, Modifier.fillMaxWidth().padding(top = 14.dp).semantics { liveRegion = LiveRegionMode.Polite }, color = color, leading = 1.4f)
@Composable
fun Ended(w: Work) { w.said?.let { Note(it, if (w.bad) Ui.negative else Ui.positive) } }
@Composable
fun Save(w: Work, s: String = "Save", on: Boolean = true, busy: String = "Saving", does: () -> Unit) { val keys = LocalSoftwareKeyboardController.current; Spacer(Modifier.height(20.dp)); Button(if (w.busy) busy else s, Modifier.broad(), on = on && !w.busy) { keys?.hide(); does() } }

private fun size(b: Long) = if (b >= 1_000_000_000) "%.1f GB".format(b / 1e9) else "${(b + 500_000) / 1_000_000} MB"

// ---- the list

@Composable
fun Settings(p: SettingsPage, nav: Nav) {
    val c = LocalContext.current; var again by remember { mutableIntStateOf(0) }
    LaunchedEffect(again) { Match.look(); try { Server.look(); p.problem = null } catch (e: IOException) { p.problem = words(e) } catch (e: JSONException) { p.problem = words(e) }; if (Server.admin) Hub.load() }
    val beside = nav.pair
    @Composable
    fun To(s: Section, name: String = s.title, value: String = "", new: Boolean = false) = Entry(name, value, here = beside && nav.section == s, new = new) { nav.choose(s) }
    Column(Modifier.fillMaxSize()) { Bar("Settings", nav); LazyColumn(Modifier.fillMaxSize(), p.list, contentPadding = PaddingValues(start = Ui.side, end = Ui.side, bottom = 28.dp)) {
        fun line(content: @Composable ColumnScope.() -> Unit) = item { Column(Modifier.widthIn(max = FORM), content = content) }
        line { Text("${Server.shown} on ${Server.name}", color = Ui.muted); p.problem?.let { Note(it, Ui.negative); Text("Try again", Modifier.tap { again++ }.padding(vertical = 12.dp), weight = 600, color = Ui.accent) } }
        line { Group("My settings", "Only for you") {
            To(Section.Profile, value = if (Server.names) "Username, name, email, password" else "Username, password"); To(Section.Display, value = themes.first { it.first == Device.theme }.second)
            To(Section.Home); To(Section.Playback); To(Section.Subtitles, value = modes.firstOrNull { it.first == Server.setting("SubtitleMode") }?.second ?: "")
        } }
        if (Server.admin) line { Group("Server", "For everyone on this server") {
            if (Hub.data != null) To(Section.General, value = Server.name)
            To(Section.Users)
            if (Hub.data != null) { To(Section.Libraries); To(Section.Converting) }
        }
            val e = Hub.problem
            if (Hub.missing) Text("The other settings of this server are in its web app.", Modifier.padding(top = 12.dp), color = Ui.muted)
            else if (e != null) { Note(e, Ui.negative); Text("Try again", Modifier.tap { again++ }.padding(vertical = 12.dp), weight = 600, color = Ui.accent) } else if (Hub.data == null) Waiting(Modifier.padding(top = 14.dp), 26.dp)
        }
        line { Group("App") { To(Section.About, value = listOf(Updates.word.ifEmpty { "Version ${BuildConfig.VERSION_NAME}" }, mismatch().orEmpty()).filter { it.isNotEmpty() }.joinToString("\n"), new = Updates.word.isNotEmpty()) } }
        line {
            Spacer(Modifier.height(24.dp)); Button("Open the web app", Modifier.broad(), main = false) { browse(c, "${Server.address}/web/") }
            Text("Works with Crabaret Server and other servers that follow the Jellyfin API. A separate project, not made or endorsed by the Jellyfin team.", Modifier.padding(top = 24.dp), 13.sp, color = Ui.faint)
        }
    } }
}

private val themes = listOf("dark" to "Dark", "light" to "Light", "system" to "System")
private val modes = listOf("Default" to "Default", "Smart" to "Smart", "OnlyForced" to "Only Forced", "Always" to "Always Play", "None" to "None")
private val explained = mapOf(
    "Default" to "Subtitles are loaded based on the default and forced flags in the embedded metadata, or when they are in a file of their own.", "Smart" to "Subtitles matching the language preference will be loaded when the audio is in a foreign language.",
    "OnlyForced" to "Only subtitles marked as forced will be loaded.", "Always" to "Subtitles matching the language preference will be loaded regardless of the audio language.", "None" to "Subtitles will not be loaded by default. They can still be turned on manually during playback.",
)

// ---- one section

@Composable
fun Setting(p: SettingPage, nav: Nav) {
    val own = p.section in listOf(Section.General, Section.Libraries, Section.Converting, Section.Folder); val owner = LocalLifecycleOwner.current
    if (own) LaunchedEffect(Hub.turn) { owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { Hub.follow() } }
    Column(Modifier.fillMaxSize().imePadding()) {
        Bar(p.about?.let { it.text("name").ifEmpty { it.text("Name") } } ?: p.section.title, nav, !nav.top)
        Column(Modifier.fillMaxSize().onGloballyPositioned { p.top = it.positionInRoot().y; p.bottom = p.top + it.size.height }.verticalScroll(p.scroll).padding(start = Ui.side, end = Ui.side, bottom = 32.dp)) { Column(Modifier.widthIn(max = FORM)) {
            val v = Hub.values
            when (p.section) {
                Section.Profile -> Profile(p); Section.Display -> Display(p); Section.Home -> HomeSettings(p); Section.Playback -> Playback(p, nav); Section.Buttons -> Buttons(p); Section.Subtitles -> Subtitles(p)
                Section.Users -> Users(p, nav); Section.Person -> Person(p, nav); Section.Asking -> Asking(p, nav); Section.NewFolder -> NewFolder(p, nav)
                Section.About -> About(nav); Section.Parts -> Parts(nav); Section.Licence -> Licence(p.about!!.text("file"))
                else -> if (v == null) { val e = Hub.problem; if (e != null) { Note(e, Ui.negative); Spacer(Modifier.height(14.dp)); Button("Try again", main = false) { p.work.go("") { Hub.load(); null } } } else Waiting(Modifier.padding(top = 20.dp)) }
                    else { Hub.problem?.let { Note(it, Ui.negative) }; when (p.section) { Section.General -> General(p, v); Section.Libraries -> Folders(p, v, nav); Section.Folder -> Folder(p, nav); else -> Converting(p, v) } }
            } }
        }
    }
}
/** Shows a change at once, and takes it back when the server did not accept it */
@Composable
private fun kept(p: SettingPage, k: String, other: String = ""): Pair<String, (Any) -> Unit> = (p.typed[k] ?: Server.setting(k).ifEmpty { other }) to { v -> if (!p.work.busy) { p.typed[k] = "$v"; p.work.go(then = { if (k == "HidePlayedInLatest") Server.changes++ }) { try { Server.set(k, v) } finally { p.typed.remove(k) }; null } } }

/** Somebody's own page: their names, their password, and the way out, in this order as in the web app */
@Composable
private fun Profile(p: SettingPage) {
    Names(p)
    Head("Password")
    // A Crabaret server lets administrators set any password, so their old one would protect nothing
    val old = !(Server.admin && Hub.data != null); val t = p.typed
    LaunchedEffect(Unit) { if (Server.admin && Hub.data == null && !Hub.missing) Hub.load() }
    if (old) Input("Current password", t["old"] ?: "", keys = KeyboardType.Password, secret = true, last = false) { t["old"] = it }
    Input("New password", t["new"] ?: "", keys = KeyboardType.Password, secret = true, last = false) { t["new"] = it }
    Input("New password confirm", t["same"] ?: "", keys = KeyboardType.Password, secret = true) { t["same"] = it }
    Ended(p.work)
    Save(p.work, "Save password", !t["new"].isNullOrEmpty()) {
        val new = t["new"].orEmpty()
        val wrong = passwordProblem(new, t["same"].orEmpty())
        if (wrong != null) p.work.say(wrong)
        else p.work.go("Password saved. Other devices of yours must sign in again.", { listOf("old", "new", "same").forEach(t::remove) }) {
            // Jellyfin only checks an administrator's old password when it is told whose password it is
            try { Server.post("/Users/Password" + if (old) "?userId=${Server.userId}" else "", JSONObject().put("CurrentPw", t["old"].orEmpty()).put("NewPw", new)) } catch (e: ServerError) { if (e.code == 403 && "not allowed" !in e.said) throw ServerError(400, if (old) "The current password is not right." else "") else throw e }; null }
    }
    Spacer(Modifier.height(32.dp)); Button("Sign out", Modifier.broad(), Icons.leave, main = false) { Server.signOut() }
}
@Composable
private fun Head(s: String) = Text(s, Modifier.padding(top = 28.dp).semantics { heading() }, 17.sp, 700, leading = 1.25f)
/** What the person is called, with one button for all of it. Only administrators can change a username, their own too. */
@Composable
private fun Names(p: SettingPage) {
    val u = Server.me ?: return; val t = p.typed; val w = p.names; val two = Server.names; val jellyfin = Match.server?.name == "Jellyfin"
    // A server with one name for each person keeps it where the others keep the display name. Which of them let it be changed is known of Jellyfin only.
    val key = if (two) "Username" else "Name"; val may = Server.admin && (two || jellyfin)
    val login = t["login"] ?: u.text(key); val name = t["name"] ?: u.text("Name"); val mail = t["mail"] ?: u.text("Email"); val wrong = t["wrong"]
    val now = changed(u, key to login).also { if (two) changed(u, "Name" to name, "Email" to mail).let { o -> o.keys().forEach { k -> it.put(k, o.get(k)) } } }
    Head("About you")
    Input("Username", login, if (!may) if (two || jellyfin) "For signing in. Only an administrator can change it." else "For signing in. This server does not let the app change it." else (if (two) "For signing in. Letters, digits, dots, dashes and underscores." else "For signing in, and what others see.") + " After a change, use the new name the next time you sign in.",
        KeyboardType.Ascii, last = !two, on = may, wrong = wrong) { t["login"] = it.take(40); t.remove("wrong") }
    if (two) { Input("Display name", name, SHOWN, last = false) { t["name"] = it.take(60) }; Input("Email (optional)", mail, keys = KeyboardType.Email) { t["mail"] = it.trim() } }
    Ended(w)
    if (may || two) Save(w, on = now.length() > 0 && login.isNotBlank() && name.isNotBlank()) { t.remove("wrong"); w.go("", { if (t["wrong"] == null) { listOf("login", "name", "mail").forEach(t::remove); w.say("Settings saved.", false) } }) {
        try { if (two) Server.post("/Users/${Server.userId}", now) else Server.rename(login.trim()); Server.look() }
        // The server says in words what is wrong, and only about a username does it name the username
        catch (e: ServerError) { val said = if (!two && e.code == 400 && e.said.isEmpty()) "The server did not accept this name. Perhaps it is taken." else e.said; if (now.has(key) && (!two && said.isNotEmpty() || "username" in said.lowercase())) t["wrong"] = said else throw e }
        "" } }
}
private const val SHOWN = "What others see. It cannot be used to sign in."
/** Only what is different: the server leaves everything else as it is */
private fun changed(u: JSONObject, vararg to: Pair<String, String>) = JSONObject().apply { to.forEach { (k, v) -> if (v.trim() != u.text(k)) put(k, v.trim()) } }
@Composable
private fun Display(p: SettingPage) { Group("On this phone") { Pick("Theme", themes, Device.theme) { Device.theme(it) } }; OnPhone(p) }
/** What the app keeps so that screens open at once. All of it is this phone's own: nothing of it goes to the server. */
@Composable
private fun OnPhone(p: SettingPage) {
    var used by remember { mutableStateOf<Pair<Long, Long>?>(null) }
    // Counted again after clearing, and after another limit
    LaunchedEffect(p.work.busy, Device.pictures) { used = withContext(Dispatchers.IO) { Pictures.tidy(); Pictures.used() } to Kept.used() }
    Group("Kept on this phone", "Pictures and pages are kept, so that screens open at once. What is not used for 30 days is deleted.") {
        Pick("Space for pictures", listOf(50, 120, 250, 500).map { "$it" to "$it MB" }, "${Device.pictures}", "The most they may take. Those not looked at for longest go first.") { Device.pictures(it.toInt()) }
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) { Text("Space used now", size = 16.sp, weight = 500, leading = 1.3f); Text(used?.let { (pictures, pages) -> "Pictures ${small(pictures)}, pages ${small(pages)}" } ?: "Counting", size = 14.sp, color = Ui.muted, leading = 1.35f) }
    }
    Ended(p.work)
    Spacer(Modifier.height(16.dp)); Button("Clear", Modifier.broad(), main = false, on = !p.work.busy) { p.work.go("Cleared.") { Kept.clear(); withContext(Dispatchers.IO) { Pictures.clear() }; null } }
}
private fun small(b: Long) = if (b < 1_000_000) "${(b + 500) / 1000} KB" else size(b)
@Composable
private fun HomeSettings(p: SettingPage) { val (on, set) = kept(p, "HidePlayedInLatest", "true"); Group("New titles") { Toggle("Hide watched titles from “New in …”", "They are still in “More from …” below it.", on == "true") { set(it) } }; Ended(p.work) }

/** The languages the server knows; until they are here, the chosen one is shown by the phone's own name for it */
@Composable
private fun Language(p: SettingPage, label: String, k: String) {
    var all by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }; val (now, set) = kept(p, k)
    LaunchedEffect(Unit) { try { all = JSONArray(Server.text("/Localization/Cultures")).objects().map { it.text("ThreeLetterISOLanguageName") to it.text("DisplayName").ifEmpty { it.text("Name") } }.filter { it.first.isNotEmpty() }.distinctBy { it.first }.sortedBy { it.second } } catch (_: IOException) {} catch (_: JSONException) {} }
    val named = if (now.isEmpty() || all.any { it.first == now }) emptyList() else listOf(now to if (now == "OriginalLanguage") "Original language" else java.util.Locale.forLanguageTag(now).getDisplayLanguage(java.util.Locale.ENGLISH))
    Pick(label, listOf("" to "Any language") + named + all, now) { set(it) }
}
@Composable
private fun Playback(p: SettingPage, nav: Nav) {
    val (standard, setStandard) = kept(p, "PlayDefaultAudioTrack", "true"); val (next, setNext) = kept(p, "EnableNextEpisodeAutoPlay", "true"); val (keep, setKeep) = kept(p, "RememberAudioSelections", "true")
    Group("Audio Settings") { Language(p, "Preferred audio language", "AudioLanguagePreference"); Toggle("Play default audio track regardless of language", on = standard == "true") { setStandard(it) }
        Toggle("Remember audio", "A film or episode opens again with the audio you chose. The next episode takes it over, if it has the same language.", keep == "true") { setKeep(it) } }
    Group("Episodes") { Toggle("Play next episode automatically", on = next == "true") { setNext(it) } }
    Ended(p.work)
    Group("Video quality", "On this phone") { Pick("Quality", qualities.map { "${it.first}" to it.second }, "${Device.quality}", "Films start in this quality. It can be changed while one plays. Auto plays the original. A smaller size needs a server that can make it.") { Device.quality(it.toInt()) } }
    Group("Player", "On this phone") {
        Entry("Player buttons", "Which ones stand under the film, and their order") { nav.open(SettingPage(Section.Buttons)) }
        Pick("Player", listOf("" to "Built-in", "other" to "Another app"), if (Device.outside) "other" else "", "Another app, such as VLC or MX Player, gets a link to one film. The link works for twelve hours, without your sign-in. Your place in the film is kept only if that app reports it.") { Device.outside(it.isNotEmpty()) }
        Pick("Direction of the picture", listOf("film" to "By the film", "phone" to "Follow the phone", "up" to "Upright", "side" to "Sideways"), Device.direction, when (Device.direction) { "phone" -> "The picture turns when you turn the phone, if the phone's own rotation is on."; "up" -> "Films open upright."; "side" -> "Films open sideways."; else -> "A wide film opens sideways, a tall one upright." } + " The player has a button to turn the picture by hand.") { Device.direction(it) }
        Toggle("Swipe for brightness and volume", "In the built-in player: up or down on the left side for brightness, on the right side for volume.", Device.gestures) { Device.gestures(it) }
        Pick("When you leave a film", listOf("window" to "Small window", "sound" to "Sound goes on", "pause" to "Pause"), Device.leave, when (Device.leave) { "sound" -> "When you go to another app, the sound goes on. The controls are in the notifications. Back stops the film."; "pause" -> "When you go to another app, the film pauses."; else -> "When you go to another app, the film goes on in a small window. Closing the window stops the film." }) { Device.leave(it) }
        Toggle("Play on with the screen off", "The sound goes on, with controls on the lock screen. When this is off, the film pauses.", Device.dark) { Device.dark(it) }
    }
}
@Composable
private fun Subtitles(p: SettingPage) {
    val (mode, set) = kept(p, "SubtitleMode", "Default"); val (keep, setKeep) = kept(p, "RememberSubtitleSelections", "true")
    Group("Subtitles") { Language(p, "Preferred subtitle language", "SubtitleLanguagePreference"); Pick("Subtitle mode", modes, mode, explained[mode] ?: "") { set(it) }
        Toggle("Remember subtitles", "A film or episode opens again with the subtitles you chose, or without them if you turned them off. The next episode does the same.", keep == "true") { setKeep(it) } }
    Ended(p.work)
}

// ---- the server's

@Composable
private fun General(p: SettingPage, v: JSONObject) {
    val t = p.typed; val name = t["name"] ?: v.text("serverName"); val port = t["port"] ?: "${v.optInt("port")}"; val find = t["find"]?.toBoolean() ?: v.optBoolean("discovery"); val lock = t["lock"]?.toBoolean() ?: v.optBoolean("mediaSignIn")
    Input("Server name", name, "The name people see when they look for this server.", last = false) { t["name"] = it.take(60) }
    Input("Port", port, "The number at the end of the server's address. Change it if another app already uses it.", KeyboardType.Number) { t["port"] = it.filter(Char::isDigit).take(5) }
    Spacer(Modifier.height(18.dp))
    Rows {
        Toggle("Let apps find this server", "Apps on the same Wi-Fi find it without typing the address.", find) { t["find"] = "$it" }
        Toggle("Sign-in needed for video files", "Turn off only for a player that cannot sign in. Anyone on your network could then open files if they know their address.", lock) { t["lock"] = "$it" }
    }
    Ended(p.work)
    Save(p.work, on = t.isNotEmpty()) {
        val to = port.toIntOrNull() ?: 0; val from = v.optInt("port")
        if (name.isBlank()) p.work.say("The name cannot be empty.") else if (to !in 1024..65535) p.work.say("The port must be between 1024 and 65535.")
        else p.work.go {
            val a = JSONObject(Server.post("/Crabaret/Settings", JSONObject().put("serverName", name.trim()).put("port", to).put("discovery", find).put("mediaSignIn", lock)))
            val again = a.optBoolean("restarting"); Server.moved(name.trim(), from, if (again) a.optInt("port", from) else from)
            if (again) { p.work.say("Saved. The server is starting again, which takes a few seconds.", false); delay(2500); var up = false; for (n in 0..25) { if (Server.awake()) { up = true; break }; delay(1000) }
                if (!up) throw ServerError(400, "The settings are saved, but the server has not come back yet. Look at the phone or computer it runs on.") }
            Hub.load(); t.clear(); if (a.optBoolean("needsRestart")) "Saved. Start the server again to use the new settings." else if (again) "Saved. The server has started again." else null }
    }
}
@Composable
private fun Users(p: SettingPage, nav: Nav) {
    var all by remember { mutableStateOf<List<JSONObject>?>(null) }
    LaunchedEffect(Unit) { try { all = JSONArray(Server.text("/Users")).objects().sortedBy { it.text("Name").lowercase() } } catch (e: IOException) { p.work.say(words(e)) } catch (e: JSONException) { p.work.say(words(e)) } }
    Spacer(Modifier.height(8.dp)); Button("Add User", icon = Icons.add) { nav.open(SettingPage(Section.Person)) }
    val v = Hub.values; val waits = v?.has("signUpApproval") == true; var asking by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    LaunchedEffect(waits) { if (waits) try { asking = JSONArray(Server.text("/Crabaret/Waiting")).objects() } catch (e: IOException) { p.work.say(words(e)) } catch (e: JSONException) { p.work.say(words(e)) } }
    if (v?.has("openSignUp") == true) { Spacer(Modifier.height(16.dp)); Rows { Toggle("Let people sign up", if (waits) "Anyone who can open this server can make an account. New people are never administrators." else "Anyone who can open this server can make an account and see all folders. New people are never administrators.", v.optBoolean("openSignUp"), !p.work.busy) { on -> p.work.go("") { Hub.save(JSONObject().put("openSignUp", on)); null } }
        if (waits && v.optBoolean("openSignUp")) Toggle("New people wait for approval", "They can sign in after an administrator has let them in.", v.optBoolean("signUpApproval"), !p.work.busy) { on -> p.work.go("") { Hub.save(JSONObject().put("signUpApproval", on)); null } } }
        if (waits && v.optBoolean("openSignUp") && !v.optBoolean("signUpApproval")) Shared("Folders for new people", v.optBoolean("signUpAllFolders"), v.optJSONArray("signUpFolders").texts(), !p.work.busy) { every, some -> p.work.go("") { Hub.save(JSONObject().put("signUpAllFolders", every).put("signUpFolders", JSONArray(some))); null } } }
    if (asking.isNotEmpty()) Group("Waiting for approval") { asking.forEach { u -> Entry(u.text("Name"), listOf(u.text("Username"), u.text("Email")).filter { it.isNotEmpty() && it != u.text("Name") }.joinToString("  ·  ")) { nav.open(SettingPage(Section.Asking, u)) } } }
    Ended(p.work)
    val l = all; if (l == null) { if (p.work.said == null) Waiting(Modifier.padding(top = 20.dp)) } else { Spacer(Modifier.height(16.dp)); Rows { l.forEach { u -> Entry(u.text("Name"), listOf(u.text("Username"), if (u.optJSONObject("Policy")?.optBoolean("IsAdministrator") == true) "Administrator" else "Can watch").filter { it.isNotEmpty() }.joinToString("  ·  ")) { nav.open(SettingPage(Section.Person, u)) } } } }
}
@Composable
private fun Person(p: SettingPage, nav: Nav) {
    // The user may exist already although a later step failed
    var made by remember { mutableStateOf(p.about) }; val u = made; val t = p.typed; val me = u != null && u.text("Id") == Server.userId; var sure by remember { mutableStateOf(false) }
    val was = u?.optJSONObject("Policy")?.optBoolean("IsAdministrator") == true; val admin = t["admin"]?.toBoolean() ?: was; val password = t["password"].orEmpty()
    fun leave() { if (nav.page === p) nav.back() }
    val two = if (u != null) u.has("Username") else Server.names; val login = t["login"] ?: u?.text("Username").orEmpty(); val name = t["name"] ?: u?.text("Name").orEmpty(); val mail = t["mail"] ?: u?.text("Email").orEmpty()
    val called = u?.let { val (n, l) = it.text("Name") to it.text("Username"); if (l.isEmpty() || l == n) n else "$n ($l)" }.orEmpty(); val renamed = two && u != null && changed(u, "Username" to login, "Name" to name, "Email" to mail).length() > 0
    if (two) {
        Input("Username", login, "For signing in. Letters, digits, dots, dashes and underscores.", KeyboardType.Ascii, last = false) { t["login"] = it.trim().take(40) }
        Input("Display name", name, SHOWN + if (u == null) " Without one, the username is shown." else "", last = false) { t["name"] = it.take(60) }
        Input("Email (optional)", mail, keys = KeyboardType.Email, last = false) { t["mail"] = it.trim() }
    } else if (u == null) Input("Name", name, last = false) { t["name"] = it }
    if (me) Text("Your own password is changed under Profile.", Modifier.padding(top = 14.dp), color = Ui.muted)
    else Input(if (u == null) "Password" else "New password", password, if (u == null) "" else "Leave empty to keep the present one.", KeyboardType.Password, true) { t["password"] = it }
    Spacer(Modifier.height(18.dp))
    Rows { Toggle("Administrator", if (me) "You cannot take this from yourself." else "Can change the server's settings and users.", admin, !me) { t["admin"] = "$it" } }
    Ended(p.work)
    if (!me || two) Save(p.work, if (u == null) "Add" else "Save", if (u == null) (if (two) login else name).isNotBlank() && password.isNotEmpty() else (admin != was || password.isNotEmpty() || renamed) && !(two && (login.isBlank() || name.isBlank()))) {
        val wrong = if (password.isEmpty()) null else passwordProblem(password)
        if (wrong != null) p.work.say(wrong)
        else p.work.go("", ::leave) {
            val x = u ?: JSONObject(try { Server.post("/Users/New", JSONObject().put("Password", password).apply { if (two) put("Username", login).put("Email", mail); if (!two || name.isNotBlank()) put("Name", name.trim()) }) } catch (e: ServerError) { if (e.code == 400 && e.said.isEmpty()) throw ServerError(400, "The server did not accept this name. Perhaps it is taken.") else throw e }).also { made = it }; val id = x.getString("Id"); val policy = x.getJSONObject("Policy")
            if (u != null && renamed) { val c = changed(u, "Username" to login, "Name" to name, "Email" to mail); Server.post("/Users/$id", c); c.keys().forEach { u.put(it, c.get(it)) }; if (me) Server.look() }
            if (u != null && password.isNotEmpty()) { Server.post("/Users/Password?userId=$id", JSONObject().put("NewPw", password)); t.remove("password") }
            if (admin != policy.optBoolean("IsAdministrator")) { Server.post("/Users/$id/Policy", JSONObject(policy.toString()).put("IsAdministrator", admin)); policy.put("IsAdministrator", admin) }
            null }
    }
    if (u != null && !me) { Spacer(Modifier.height(28.dp)); Danger("Delete $called", on = !p.work.busy) { sure = true } }
    if (sure && u != null) Sure("Delete $called", "Are you sure you wish to delete this user? What they have watched and their favourites are deleted too.", "Delete", { sure = false }) { sure = false; p.work.go("", ::leave) { Server.delete("/Users/${u.getString("Id")}"); null } }
}
/** Which folders somebody sees: every one, also those added later, or the chosen ones */
@Composable
private fun Shared(title: String, every: Boolean, some: List<String>, may: Boolean = true, change: (Boolean, List<String>) -> Unit) = Group(title) {
    Toggle("All folders", "Also those added later.", every, may) { change(it, some) }
    if (!every) Hub.values?.optJSONArray("libraries").objects().forEach { f -> val id = f.text("id"); Toggle(f.text("name"), "", id in some, may) { on -> change(false, if (on) some + id else some - id) } }
}
/** Somebody who made an account and waits to be let in */
@Composable
private fun Asking(p: SettingPage, nav: Nav) {
    val u = p.about ?: return; val t = p.typed; val every = t["every"] == "true"; val some = t["some"].orEmpty().split(",").filter { it.isNotEmpty() }; var sure by remember { mutableStateOf(false) }
    fun leave() { if (nav.page === p) nav.back() }
    Text(listOf(u.text("Username"), u.text("Email")).filter { it.isNotEmpty() }.joinToString("  ·  "), Modifier.padding(top = 8.dp), color = Ui.muted)
    Text("This person made an account and waits for your approval.", Modifier.padding(top = 10.dp), color = Ui.muted)
    Shared("Folders this person can see", every, some, !p.work.busy) { e, s -> t["every"] = "$e"; t["some"] = s.joinToString(",") }
    if (!every && some.isEmpty()) Note("Without a folder this person can sign in, but sees nothing.")
    Ended(p.work); Spacer(Modifier.height(22.dp))
    FlowRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Arrangement.spacedBy(8.dp)) {
        Button("Approve", on = !p.work.busy) { p.work.go("", ::leave) { Server.post("/Crabaret/Waiting/${u.text("Id")}", JSONObject().put("EnableAllFolders", every).put("EnabledFolders", JSONArray(some))); null } }
        Danger("Refuse", on = !p.work.busy) { sure = true }
    }
    if (sure) Sure("Refuse ${u.text("Name")}", "The account is deleted. The person can ask again while people may sign up.", "Refuse", { sure = false }) { sure = false; p.work.go("", ::leave) { Server.delete("/Crabaret/Waiting/${u.text("Id")}"); null } }
}
private fun JSONArray?.texts(): List<String> = if (this == null) emptyList() else List(length()) { optString(it) }
@Composable
private fun kindWords(s: String) = kindName(s)?.let { stringResource(it) } ?: s
@Composable
private fun Folders(p: SettingPage, v: JSONObject, nav: Nav) {
    val c = LocalContext.current; val all = v.optJSONArray("libraries").objects(); val scan = Hub.data?.optJSONObject("scan"); val busy = scan?.optBoolean("running") == true
    FlowRow(Modifier.padding(top = 8.dp), Arrangement.spacedBy(10.dp), Arrangement.spacedBy(8.dp)) { Button("Add a folder", icon = Icons.add) { nav.open(SettingPage(Section.NewFolder)) }; Button(if (busy) "Looking for new files" else "Look for new files", main = false, on = !busy && !p.work.busy) { p.work.go("") { Hub.scan(); null } } }
    Spacer(Modifier.height(16.dp))
    if (all.isEmpty()) Text("No folders yet. Add the ones that hold your films and series.", color = Ui.muted)
    else Rows { all.forEach { f -> Entry(f.text("name"), "${kindWords(f.text("kind"))}, titles: ${f.optInt("items")}\n${f.text("path")}", Icons.folder) { nav.open(SettingPage(Section.Folder, f)) } } }
    val bad = scan?.optJSONArray("problems").let { a -> (0 until (a?.length() ?: 0)).map { a!!.getString(it) } }; if (bad.isNotEmpty()) Note("Some folders could not be read: ${bad.joinToString("; ")}", Ui.negative)
    Text("Posters and descriptions", Modifier.padding(top = 30.dp).semantics { heading() }, 17.sp, 700, leading = 1.25f)
    Text("With a free key from The Movie Database, missing posters and descriptions are looked up online. The titles and years of your films and series are sent there. Without a key, nothing is.", Modifier.padding(top = 6.dp), color = Ui.muted, leading = 1.4f)
    // The key itself never comes back from the server. Older servers still sent it.
    val has = v.optBoolean("hasTmdbKey") || v.text("tmdbKey").isNotEmpty(); val key = p.typed["key"].orEmpty(); var sure by remember { mutableStateOf(false) }
    Input(if (has) "New key" else "Your key", key, if (has) "A key is saved. For your safety it is not shown. Enter another one to replace it." else "", KeyboardType.Password, true) { p.typed["key"] = it.trim() }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(20.dp)) { Text("Get a free key", Modifier.tap { browse(c, "https://www.themoviedb.org/settings/api") }.padding(vertical = 12.dp), weight = 600, color = Ui.accent); if (has) Text("Remove the key", Modifier.tap { if (!p.work.busy) sure = true }.padding(vertical = 12.dp), weight = 600, color = Ui.negative) }
    if (sure) Sure("Remove the key", "Missing posters and descriptions are then no longer looked up online. Those already found stay.", "Remove", { sure = false }) { sure = false; p.work.go("Key removed.", { p.typed.remove("key") }) { Hub.save(JSONObject().put("tmdbKey", "")); null } }
    val d = Hub.data?.optJSONObject("details"); if (d != null) { val e = d.text("problem"); if (e.isNotEmpty()) Note(e, Ui.negative) else if (d.optInt("done") < d.optInt("total")) Note("Looking up ${d.optInt("done")} of ${d.optInt("total")}") }
    Ended(p.work); Save(p.work, on = key.isNotEmpty()) { p.work.go(then = { p.typed.remove("key") }) { Hub.save(JSONObject().put("tmdbKey", key)); null } }
    Text("This product uses the TMDB API but is not endorsed or certified by TMDB.", Modifier.padding(top = 16.dp), 13.sp, color = Ui.faint)
}
@Composable
private fun Folder(p: SettingPage, nav: Nav) {
    val f = p.about ?: return; val path = f.text("path"); val name = p.typed["name"] ?: f.text("name"); var sure by remember { mutableStateOf(false) }
    fun leave() { if (nav.page === p) nav.back() }
    fun change(work: (MutableList<JSONObject>) -> Unit) = p.work.go("", ::leave) { Hub.folders { l -> if (l.none { it.text("path") == path }) throw ServerError(404, ""); work(l) }; null }
    Text("${kindWords(f.text("kind"))}\n$path", Modifier.padding(top = 4.dp), color = Ui.muted)
    Input("Name", name) { p.typed["name"] = it.take(60) }
    Ended(p.work); Save(p.work, on = name.isNotBlank() && name.trim() != f.text("name")) { change { l -> l.first { it.text("path") == path }.put("name", name.trim()) } }
    Spacer(Modifier.height(28.dp)); Danger("Remove ${f.text("name")}", on = !p.work.busy) { sure = true }
    if (sure) Sure("Remove ${f.text("name")}", "It disappears from the server. The files stay where they are.", "Remove", { sure = false }) { sure = false; change { l -> l.removeAll { it.text("path") == path } } }
}
/** Walks through the folders of the device the server runs on, then asks what the chosen one holds */
@Composable
private fun NewFolder(p: SettingPage, nav: Nav) {
    val t = p.typed; var here by remember { mutableStateOf<JSONObject?>(null) }; var bad by remember { mutableStateOf<String?>(null) }; var again by remember { mutableIntStateOf(0) }; val at = t["at"] ?: ""; val chosen = t["chosen"]
    fun up() = here?.takeIf { !it.isNull("parent") }?.text("parent")
    BackHandler(chosen != null || here != null && up() != null) { p.work.said = null; if (chosen != null) t.remove("chosen") else t["at"] = up()!! }
    LaunchedEffect(at, again) { bad = null; try { here = Server.get("/Crabaret/Folders?path=${code(at)}") } catch (e: IOException) { bad = words(e) } catch (e: JSONException) { bad = words(e) } }
    if (chosen != null) {
        val name = t["name"].orEmpty(); val kind = t["kind"] ?: "movies"
        Text(chosen, color = Ui.muted); Input("Name", name) { t["name"] = it.take(60) }; Spacer(Modifier.height(18.dp))
        Rows { Pick("Content type", listOf("movies", "tvshows").map { it to kindWords(it) }, kind) { t["kind"] = it } }
        Ended(p.work); Save(p.work, "Add", name.isNotBlank()) { p.work.go("", { if (nav.page === p) nav.back() }) { Hub.folders { it += JSONObject().put("name", name.trim()).put("kind", kind).put("path", chosen) }; null } }
        return
    }
    val h = here; val e = bad
    if (e != null) { Note(e, Ui.negative); Spacer(Modifier.height(14.dp)); Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Button("Try again", main = false) { again++ }; if (at.isNotEmpty()) Button("Start over", main = false) { t.remove("at") } }; return }
    if (h == null) { Waiting(Modifier.padding(top = 20.dp)); return }
    val path = h.text("path"); if (path.isNotEmpty()) Text(path, color = Ui.muted)
    Spacer(Modifier.height(12.dp)); Button("Use this folder", Modifier.broad(), on = path.isNotEmpty() && path == at || at.isEmpty() && path.isNotEmpty()) { t["name"] = path.substringAfterLast('/'); t["kind"] = if (Regex("tv|show|serie", RegexOption.IGNORE_CASE).containsMatchIn(path)) "tvshows" else "movies"; t["chosen"] = path }
    val n = h.optInt("videos"); if (n > 0) Text("Videos directly in this folder: $n", Modifier.padding(top = 10.dp), 14.sp, color = Ui.muted)
    Spacer(Modifier.height(12.dp)); val inside = h.optJSONArray("folders").objects(); val above = up()
    Rows { if (above != null) Entry("Up", icon = Icons.up, more = false) { t["at"] = above }; inside.forEach { f -> Entry(f.text("name"), icon = Icons.folder) { t["at"] = f.text("path") } }; if (inside.isEmpty()) Text("There are no folders in here.", Modifier.padding(16.dp), color = Ui.faint) }
}
@Composable
private fun Converting(p: SettingPage, v: JSONObject) {
    val o = Hub.data ?: return; val can = o.optBoolean("canPrepare"); val on = v.optBoolean("prepare"); val ready = o.optJSONObject("prepared") ?: JSONObject(); var sure by remember { mutableStateOf(false) }
    fun set(k: String, x: Any, then: () -> Unit = {}) = p.work.go(then = then) { Hub.save(JSONObject().put(k, x)); null }
    if (!can) Note("Films can only be converted when the server runs on a phone.")
    Spacer(Modifier.height(16.dp))
    Rows {
        Toggle("Convert while watching", "For films that a player cannot play as they are. One viewer at a time, in 720p at most. The phone gets warmer and uses more battery meanwhile.", v.optBoolean("convertLive"), can && !p.work.busy) { set("convertLive", it) }
        Toggle("Prepare films while charging", "Makes a 720p version of films that some players or slow Wi-Fi cannot manage. Your own files stay as they are.", on, (can || on) && !p.work.busy) { set("prepare", it) }
    }
    val now = o.optJSONObject("converting")
    if (on && now != null) { val why = now.text("why"); val part = now.optDouble("percent", 0.0); Note(if (why.isNotEmpty()) "$why. It goes on from where it was." else "${now.text("name")}: ${part.toInt()}% done"); if (why.isEmpty()) Box(Modifier.padding(top = 8.dp).fillMaxWidth().height(4.dp).clip(Ui.pill).background(Ui.tonal)) { Box(Modifier.fillMaxWidth((part / 100).toFloat().coerceIn(0f, 1f)).fillMaxHeight().background(Ui.accent)) } }
    if (on && ready.optBoolean("full")) Note("There is no space for the next film. Allow more below, or free some space on the phone.", Ui.negative)
    Text("${ready.optInt("ready")} ready, using ${size(ready.optLong("bytes"))}." + if (on) " ${ready.optInt("waiting")} to do." else "", Modifier.padding(top = 14.dp))
    val was = "${v.optInt("prepareGb")}"; val space = p.typed["space"] ?: was
    Input("Space, in GB", space, "The most that prepared films may use. Two hours take about 2.4 GB.", KeyboardType.Number) { p.typed["space"] = it.filter(Char::isDigit).take(4) }
    Ended(p.work)
    Save(p.work, on = space != was) { val n = space.toIntOrNull() ?: 0; if (n !in 1..2000) p.work.say("The space must be between 1 and 2000 GB.") else set("prepareGb", n) { p.typed.remove("space") } }
    val no = ready.optJSONArray("refused").objects()
    if (no.isNotEmpty()) Group("Cannot be prepared") { no.forEach { x -> Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) { Text(x.text("name"), weight = 600); Text(x.text("reason"), size = 14.sp, color = Ui.muted) } } }
    if (ready.optLong("bytes") > 0) { Spacer(Modifier.height(24.dp)); Danger("Delete prepared films", on = !p.work.busy) { sure = true } }
    if (sure) Sure("Delete prepared films", "The space becomes free, and preparing is switched off. Your own files stay where they are.", "Delete", { sure = false }) { sure = false; p.work.go("Prepared films deleted.") { Hub.clear(); null } }
}
