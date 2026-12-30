package com.crabaret.app

import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.ui.graphics.toArgb
import androidx.core.view.WindowCompat
import androidx.lifecycle.repeatOnLifecycle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(saved: Bundle?) {
        super.onCreate(saved); Outside.begin(this)
        enableEdgeToEdge(SystemBarStyle.dark(0), SystemBarStyle.dark(0))
        window.setBackgroundDrawable(ColorDrawable((if (Device.theme == "light") Light else Dark).ground.toArgb()))
        setContent { CompositionLocalProvider(LocalColors provides if (dark()) Dark else Light) { Box(Modifier.fillMaxSize().background(Ui.ground)) { Framed { when { Server.address.isEmpty() -> Connect(); Match.waiting -> Box(Modifier.fillMaxSize(), Alignment.Center) { Bars(); Waiting() }; Match.fit.bad && Match.web && Web.able() -> { Bars(); WebVersion() }; Match.fit.bad -> Unfit(); Server.token.isEmpty() -> SignIn(); else -> key(Server.token) { Main() } } } } } }
    }
    /** Each time the app comes to the front */
    override fun onStart() { super.onStart(); Match.look(); Updates.start(); Pictures.trim() }
}
@Composable
fun dark() = when (Device.theme) { "light" -> false; "system" -> isSystemInDarkTheme(); else -> true }
/** The clock and the battery: dark on a light screen, white over pictures */
@Composable
fun Bars(art: Boolean = false) { val dark = dark(); val w = LocalActivity.current?.window ?: return
    SideEffect { WindowCompat.getInsetsController(w, w.decorView).apply { isAppearanceLightStatusBars = !dark && !art; isAppearanceLightNavigationBars = !dark } } }

/** A screen keeps its own content, so going back shows it as it was */
sealed class Page { val list = LazyListState(); val grid = LazyGridState(); var problem by mutableStateOf<String?>(null); var seen = -1
    /** Under this name the places of its rows are kept while it is not in sight */
    val key = java.util.UUID.randomUUID().toString()
    /** A picture reaches up behind the clock */
    var art by mutableStateOf(false)
    /** What was kept of the page has been read, or there is nothing */
    var looked by mutableStateOf(false)
    /** Why what it shows could not be fetched again */
    var stale by mutableStateOf<String?>(null) }
class HomePage : Page() { var library = 0;
    /** What the app's own rows are made of, and the chance order that is kept for the next opening */
    var parts: HomeParts? = null; var ahead: Ahead? = null
    /** As of which change the titles in a chance order and the episodes to start with are */
    var poolAt = -1; var startsAt = -1
    /** The episode each series in the large pictures at the top would start with */
    var starts by mutableStateOf<Map<String, Item?>>(emptyMap()); var shelves by mutableStateOf<List<Shelf>?>(null); var spotlight by mutableStateOf<List<Item>>(emptyList()); var views by mutableStateOf<List<Item>>(emptyList())
    /** Titles in a chance order by library and by genre. Kept for a while, so that the rows do not jump about when one comes back to them. */
    var pool: Map<String, List<Item>> = emptyMap(); var genres: List<Pair<String, List<Item>>> = emptyList(); var drawn = 0L
    /** Titles like the ones watched last. They come after the rest of the page; [after] holds what was watched when they were chosen. */
    var because by mutableStateOf<List<Shelf>>(emptyList()); var after: List<String>? = null; var chosen = 0L; var becauseSeen = -1
    /** The rows the server proposes. They stand below everything else. */
    var proposed by mutableStateOf<List<Shelf>>(emptyList()); var proposedSeen = -1
    /** The server was asked and the try is over, well or badly: only then is it known whether the app's own rows by genre are needed */
    var proposedKnown by mutableStateOf(false) }
class SearchPage : Page() { var text by mutableStateOf(""); var found by mutableStateOf<List<Item>?>(null) }
class FavouritesPage : Page() { var all by mutableStateOf<List<Item>?>(null) }
class SettingsPage : Page() { /** What stands beside the list when nothing was chosen yet */
    val first = SettingPage(Section.Profile) }
/** All of a library ([view]), or all of one of the server's rows ([query], as in its "More") */
class LibraryPage private constructor(val name: String, val view: Item?, val query: String?) : Page() {
    constructor(view: Item) : this(view.name, view, null)
    constructor(name: String, query: String) : this(name, null, query)
    var all by mutableStateOf<List<Item>>(emptyList()); var total by mutableIntStateOf(-1); var sort by mutableIntStateOf(0); var unwatched by mutableStateOf(false); /** All videos of the library, without its folders */ var flat by mutableStateOf(false); var asked by mutableStateOf(""); val selection = Selection() }
/** A page about one film, series, season or episode */
sealed class Watching(start: Item?) : Page() { var item by mutableStateOf(start); var full by mutableStateOf(false); var seasons by mutableStateOf<List<Item>>(emptyList()); var next by mutableStateOf<Item?>(null)
    /** All episodes of the series, in the order they are watched; null until they are there */
    var episodes by mutableStateOf<List<Item>?>(null)
    /** Good news, such as new details; and what is being marked as watched right now */
    var said by mutableStateOf(""); val marking = mutableStateListOf<String>(); val selection = Selection()
    /** Some of the page is from what was kept, and is asked for again even though it is there */
    var old = false
    /** Goes up with each mark made on the page, and how many of them the server has not answered yet */
    var touched = 0; var pending by mutableIntStateOf(0)
    /** As of which change the episodes are */
    var listed = -1 }
class DetailsPage(val id: String, start: Item?) : Watching(start) { var similar by mutableStateOf<List<Item>>(emptyList())
    /** Why the episodes did not come */
    var lost by mutableStateOf<String?>(null)
    /** Why the episodes that are shown could not be fetched again */
    var staleList by mutableStateOf<String?>(null)
    /** What went wrong while the page was fetched: that can be asked for again, unlike a mark the server refused */
    var unloaded by mutableStateOf<String?>(null) }
class SeasonPage(val series: String, val id: String, start: Item?) : Watching(start) { var show by mutableStateOf<Item?>(null) }
/** A row of pictures with its name. The name leads to all of it where there is a library ([view]), or a query for a list ([more]). */
data class Shelf(val name: String, val items: List<Item>, val wide: Boolean, val view: Item? = null, val of: String? = null, val more: String? = null)

class Nav {
    val tabs = listOf(HomePage(), LibrariesPage(), SearchPage(), FavouritesPage())
    private val stacks = List(4) { mutableStateListOf<Page>() }
    /** The list of the settings, below every page of them */
    val menu get() = stacks[tab].lastOrNull { it is SettingsPage } as SettingsPage?
    /** The list stands beside its pages. The window is wide enough for that, and this is not the player. */
    var pair by mutableStateOf(false)
    var tab by mutableIntStateOf(0)
    val page get() = stacks[tab].lastOrNull() ?: tabs[tab]
    val deep get() = stacks[tab].isNotEmpty()
    /** The settings pages on top of everything else, the first one first */
    private val open get() = stacks[tab].takeLastWhile { it is SettingPage }
    /** The settings are open, a screen of their own; [section]: the page that was chosen in the list */
    val setting get() = page.let { it is SettingsPage || it is SettingPage }
    /** A screen of its own, without the ways through the app: the settings, and finding a title by hand */
    val whole get() = setting || page is IdentifyPage
    val section get() = ((open.firstOrNull() ?: menu?.first) as SettingPage?)?.section
    /** Beside the list a page that was chosen there needs no way back */
    val top get() = pair && open.size < 2
    operator fun contains(p: Page) = p in tabs || stacks.any { p in it }
    fun open(p: Page) { stacks[tab].add(p) }
    /** Set when something was tapped that the app has no page for, until that was said */
    var unshown by mutableStateOf(false)
    fun open(i: Item) { when (target(i.type)) { Target.LIBRARY -> open(LibraryPage(i)); Target.SEASON -> open(SeasonPage(i.seriesId, i.id, i)); Target.DETAILS -> open(DetailsPage(i.id, i)); Target.NOTHING -> unshown = true } }
    /** Another page takes the place of the present one */
    fun swap(p: Page) { val s = stacks[tab]; if (s.isEmpty()) s.add(p) else s[s.lastIndex] = p }
    /** Opens the settings, or one page of them with the list below it, and leaves those that are open. They begin anew: what was typed and never saved is gone. */
    fun settings(s: Section? = null) { close { it is SettingPage || it is SettingsPage }; val p = SettingsPage(); open(p); if (s != null) open(if (s == Section.Profile) p.first else SettingPage(s)) }
    /** A page was chosen in the list */
    fun choose(s: Section) { if (pair) close { it is SettingPage }; if (!pair || page !== menu || s != Section.Profile) open(menu?.first?.takeIf { s == Section.Profile } ?: SettingPage(s)) }
    fun back() { if (pair && setting && open.size < 2) { close { it is SettingPage }; if (page === menu) stacks[tab].removeAt(stacks[tab].lastIndex) } else if (deep) stacks[tab].removeAt(stacks[tab].lastIndex) else tab = 0 }
    /** Goes back over all pages of one kind */
    fun close(which: (Page) -> Boolean) { while (deep && which(page)) stacks[tab].removeAt(stacks[tab].lastIndex) }
    fun choose(n: Int) { if (n == tab) stacks[n].clear() else tab = n }
}

@Composable
fun Main() {
    val nav = remember { Nav() }; val f = LocalFrame.current; SideEffect { nav.pair = f.pair }
    // What was typed beside the list is still in sight when the window becomes narrow
    LaunchedEffect(f.pair) { val m = nav.menu; if (!f.pair && m != null && nav.page === m && m.first.typed.isNotEmpty()) nav.open(m.first) }
    Bars(nav.page.art)
    // Each time the app comes back into sight: the name or picture may have been changed elsewhere, and an administrator may have shared other folders meanwhile
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current; LaunchedEffect(owner) { owner.lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) { try { Server.look() } catch (_: java.io.IOException) {} catch (_: org.json.JSONException) {}; try { Server.compare() } catch (_: java.io.IOException) {} catch (_: org.json.JSONException) {} } }
    BackHandler(nav.deep || nav.tab != 0) { nav.back() }
    val places = rememberSaveableStateHolder()
    Shell(nav) { val menu = nav.menu.takeIf { f.pair && nav.setting }
        Row(Modifier.fillMaxSize()) {
            if (menu != null) { Box(Modifier.width(if (f.room == Room.WIDE) 340.dp else 300.dp)) { Settings(menu, nav) }; Box(Modifier.width(1.dp).fillMaxHeight().background(Ui.line)) }
            val at = if (nav.page === menu) menu.first else nav.page
            Box(Modifier.weight(1f)) { key(at) { DisposableEffect(Unit) { onDispose { if (at !in nav) places.removeState(at.key) } }
                places.SaveableStateProvider(at.key) { when (at) { is HomePage -> Home(at, nav); is LibrariesPage -> Libraries(at, nav); is SearchPage -> Search(at, nav); is FavouritesPage -> Favourites(at, nav); is SettingsPage -> Settings(at, nav); is SettingPage -> Setting(at, nav); is LibraryPage -> Library(at, nav); is DetailsPage -> Details(at, nav); is SeasonPage -> SeasonScreen(at, nav); is IdentifyPage -> Identify(at, nav) } } } }
        }
    }
}

// ---- before signing in

/** [title], and [below] it a few words. Where the window is low and not narrow, they stand beside the form, so that all of it can be seen. */
@Composable
fun Front(title: String, below: String, content: @Composable ColumnScope.() -> Unit) { val f = LocalFrame.current; val side = f.low && !f.narrow; val now by rememberUpdatedState(content)
    // One and the same form in both places: what is typed and where the cursor is stay
    val form = remember { movableContentOf { Column(Modifier.fillMaxWidth()) { now() } } }
    @Composable
    fun Head() { androidx.compose.foundation.Image(painterResource(R.drawable.logo), null, Modifier.size(84.dp)); Spacer(Modifier.height(20.dp)); Text(title, Modifier.semantics { heading() }, 28.sp, 700, leading = 1.15f, tight = true); Spacer(Modifier.height(4.dp)); Text(below, color = Ui.muted, lines = 3, leading = 1.4f) }
    Box(Modifier.fillMaxSize().safeDrawingPadding().imePadding(), Alignment.Center) { Bars()
        if (side) Row(Modifier.widthIn(max = 860.dp).padding(horizontal = 24.dp), Arrangement.spacedBy(40.dp), Alignment.CenterVertically) { Column(Modifier.weight(0.8f).verticalScroll(rememberScrollState()).padding(vertical = 16.dp)) { Head() }; Box(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(vertical = 16.dp)) { form() } }
        else Column(Modifier.widthIn(max = 440.dp).verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 32.dp)) { Head(); Spacer(Modifier.height(18.dp)); form() } }
}
@Composable
fun SignIn() {
    var may by remember { mutableStateOf<Welcome?>(null) }; var asked by remember { mutableIntStateOf(0) }; var joining by remember { mutableStateOf(false) }; var told by remember { mutableStateOf<String?>(null) }; var fine by remember { mutableStateOf(false) }; var looking by remember { mutableStateOf(false) }
    LaunchedEffect(asked) { looking = true; may = Server.welcome(); looking = false }
    val m = may; fun back(s: String?, good: Boolean) { told = s; fine = good; joining = false; asked++ }
    if (m != null && !m.ready && m.setUp) return Join(true, ::back)
    if (m != null && m.ready && m.signUp && joining) return Join(false, ::back)
    if (m != null && !m.ready) return Front("No users yet", Server.name) { BackHandler { Server.leave() }
        Text("This server has no users yet. Create the first user in the Crabaret Server app, on the phone that runs the server.", color = Ui.muted)
        Spacer(Modifier.height(22.dp)); Button(if (looking) "Checking" else "Check again", Modifier.fillMaxWidth(), on = !looking) { asked++ }; Another()
    }
    var user by remember { mutableStateOf(Server.userName) }; var password by remember { mutableStateOf("") }; var problem by remember { mutableStateOf<String?>(null) }; var busy by remember { mutableStateOf(false) }
    val run = rememberCoroutineScope(); val keys = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    BackHandler { Server.leave() }
    fun go() { if (busy || user.isBlank()) return; busy = true; problem = null; told = null; keys?.hide(); Secrets.hide(); run.launch { try { Server.signIn(user.trim(), password) } catch (e: Exception) { problem = if (e is ServerError && e.code == 401) "The username or the password is not right." else words(e) }; busy = false } }
    Front("Sign in", Server.name) {
        Field(user, "Username", keys = KeyboardOptions(KeyboardCapitalization.None, false, KeyboardType.Text, ImeAction.Next)) { user = it }; Spacer(Modifier.height(12.dp))
        Field(password, "Password", keys = KeyboardOptions(KeyboardCapitalization.None, false, KeyboardType.Password, ImeAction.Go), secret = true, done = ::go) { password = it }
        (problem ?: told)?.let { Text(it, Modifier.padding(top = 10.dp).semantics { liveRegion = androidx.compose.ui.semantics.LiveRegionMode.Polite }, 14.sp, color = if (problem == null && fine) Ui.positive else Ui.negative, leading = 1.35f) }
        Spacer(Modifier.height(18.dp)); Button(if (busy) "Signing in" else "Sign in", Modifier.fillMaxWidth(), on = !busy && user.isNotBlank(), does = ::go)
        if (m?.signUp == true) { Spacer(Modifier.height(10.dp)); Button("Create an account", Modifier.fillMaxWidth(), main = false) { told = null; joining = true } }
        Another()
    }
}
@Composable
fun ColumnScope.Another() = Text("Use another server", Modifier.align(Alignment.CenterHorizontally).padding(top = 8.dp).tap { Server.leave() }.padding(12.dp), weight = 600, color = Ui.muted)

/** An account for somebody who has none. [first]: nobody has one yet, and this one will look after the server. [back]: to signing in, with what there is to say, and whether that is good news. */
@Composable
private fun Join(first: Boolean, back: (String?, Boolean) -> Unit) {
    var user by remember { mutableStateOf("") }; var name by remember { mutableStateOf("") }; var mail by remember { mutableStateOf("") }; var password by remember { mutableStateOf("") }; var again by remember { mutableStateOf("") }; var problem by remember { mutableStateOf<String?>(null) }; var busy by remember { mutableStateOf(false) }
    val run = rememberCoroutineScope(); val keys = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    BackHandler { if (first) Server.leave() else back(null, false) }
    fun go() { if (busy || user.isBlank()) return
        problem = passwordProblem(password, again)
        if (problem != null) return; busy = true; keys?.hide(); Secrets.hide()
        run.launch { var made = false
            try { val waits = Server.join(first, user.trim(), password, name.trim(), mail.trim()); made = true; if (waits) back("Your account was made. You can sign in once an administrator has approved it.", true) else Server.signIn(user.trim(), password) } catch (e: Exception) { if (made) back("The account was made. Sign in with it.", true) else if (e is ServerError && e.code == 403) back(words(e), false) else problem = words(e) }
            busy = false } }
    @Composable
    fun Line(value: String, label: String, kind: KeyboardType = KeyboardType.Text, last: Boolean = false, change: (String) -> Unit) {
        Field(value, label, keys = KeyboardOptions(KeyboardCapitalization.None, false, kind, if (last) ImeAction.Go else ImeAction.Next), secret = kind == KeyboardType.Password, done = { if (last) go() }, change = change); Spacer(Modifier.height(12.dp)) }
    Front(if (first) "Set up this server" else "Create an account", Server.name) {
        if (first) Text("You are the first user, and can change the server's settings.", Modifier.padding(bottom = 18.dp), color = Ui.muted, leading = 1.35f)
        Line(user, "Username", KeyboardType.Ascii) { user = it.take(40) }
        Line(name, "Display name (optional)") { name = it.take(60) }
        Line(mail, "Email (optional)", KeyboardType.Email) { mail = it }
        Line(password, "Password", KeyboardType.Password) { password = it }
        Line(again, "Repeat password", KeyboardType.Password, true) { again = it }
        problem?.let { Text(it, Modifier.semantics { liveRegion = androidx.compose.ui.semantics.LiveRegionMode.Polite }, 14.sp, color = Ui.negative) }
        Spacer(Modifier.height(10.dp)); Button(if (busy) "One moment" else if (first) "Create first user" else "Create account", Modifier.fillMaxWidth(), on = !busy && user.isNotBlank() && password.isNotEmpty(), does = ::go)
        if (first) Another() else Text("I have an account", Modifier.align(Alignment.CenterHorizontally).padding(top = 8.dp).tap { back(null, false) }.padding(12.dp), weight = 600, color = Ui.muted)
    }
}
