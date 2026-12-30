package com.crabaret.app

import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

const val FIELDS = "fields=Overview,Genres,PrimaryImageAspectRatio"
/** What went wrong, in words, or null */
private suspend fun attempt(work: suspend () -> Unit): String? = try { work(); null } catch (e: java.io.IOException) { words(e) } catch (e: org.json.JSONException) { "The server sent something this app does not understand." }
suspend fun Page.load(work: suspend () -> Unit) { problem = attempt(work) }
/** The episodes of the series. Why they did not come is kept apart, as other loads on the page come and go. */
suspend fun DetailsPage.episodes(fetch: suspend () -> List<Item>) { lost = null; val e = attempt { episodes = fetch() }; problem = e; lost = e.takeIf { episodes == null } }
/** As [episodes], for the page: when some are shown already, the trouble is told at the top, with the rest of the page's */
suspend fun DetailsPage.episodesAgain(fetch: suspend () -> List<Item>) { episodes(fetch); staleList = problem.takeIf { episodes != null }; if (staleList != null) problem = null }
/** The episode a series would start with: what comes next, or else from the first again */
suspend fun startEpisode(series: String): Item? = Server.list("/Shows/NextUp?userId=${Server.userId}&seriesId=$series&limit=1&enableResumable=true").firstOrNull()
    ?: startOf(inOrder(Server.list("/Shows/$series/Episodes?userId=${Server.userId}&isMissing=false")))
fun play(c: Context, i: Item, from: Long = i.position) = if (Device.outside) Outside.open(c, i, from) else c.startActivity(Intent(c, PlayerActivity::class.java).putExtra("id", i.id).putExtra("from", from).putExtra("shape", i.shape))

@Composable
fun Title(s: String) = Text(s, Modifier.padding(top = 18.dp, bottom = 14.dp).semantics { heading() }, 28.sp, 700, leading = 1.15f, tight = true)
/** Room at the end of a title for the avatar, where that floats */
val FACE @Composable get() = if (LocalFrame.current.narrow) 64.dp else Ui.side
@Composable
fun Problem(s: String, again: () -> Unit) = Column(Modifier.fillMaxSize().padding(32.dp), Arrangement.Center, Alignment.CenterHorizontally) { Text(s, color = Ui.muted, align = TextAlign.Center); Spacer(Modifier.height(16.dp)); Button("Try again", main = false, does = again) }
@Composable
fun Center() = Box(Modifier.fillMaxSize(), Alignment.Center) { Waiting() }

@Composable
fun Progress(i: Item, modifier: Modifier = Modifier) { if (i.position > 0) Box(modifier.fillMaxWidth().padding(8.dp).height(4.dp).clip(Ui.pill).background(Color(0x66FFFFFF))) { Box(Modifier.fillMaxWidth((i.percent / 100).coerceIn(0.02f, 1f)).fillMaxHeight().background(Ui.accent)) } }
/** A poster, or a wide picture with the name below */
@Composable
fun Card(i: Item, wide: Boolean, modifier: Modifier = Modifier, s: Selection? = null, does: () -> Unit) {
    val picking = s?.on == true; val picked = picking && i.id in s!!.picked
    Column(modifier.then(if (picking) Modifier.toggleable(picked, role = Role.Checkbox) { s!!.toggle(i) } else Modifier.tap(held = s?.let { { it.begin(i) } }, does = does))) {
        Box(Modifier.fillMaxWidth().aspectRatio(if (wide) 16f / 9 else 2f / 3).clip(Ui.media).background(Ui.raised)) {
            val folder = i.type == "Folder"
            Picture(if (folder) i.primary ?: i.wide else if (wide) i.wide else i.poster, Modifier.fillMaxSize()) { if (folder) Icon(Icons.folder, 38.dp, Ui.faint) else Text(i.name, Modifier.padding(10.dp), 14.sp, 600, Ui.muted, 4, TextAlign.Center) }
            OnArt { if (i.played) Box(Modifier.align(Alignment.TopEnd).padding(7.dp).size(24.dp).clip(Ui.pill).background(Color(0xCC0C0E10)).semantics { contentDescription = "Watched" }, Alignment.Center) { Icon(Icons.check, 15.dp) }
            else if (i.unplayed > 0) Box(Modifier.align(Alignment.TopEnd).padding(7.dp).heightIn(min = 24.dp).widthIn(min = 24.dp).clip(Ui.pill).background(Color(0xCC0C0E10)).padding(horizontal = 7.dp), Alignment.Center) { Text("${i.unplayed}", size = 12.sp, weight = 700, leading = 1.2f) }
            Progress(i, Modifier.align(Alignment.BottomCenter)) }
            if (picking) Pick(picked, Modifier.align(Alignment.TopStart).padding(7.dp))
        }
        Spacer(Modifier.height(8.dp))
        Text(if (i.isEpisode || i.type == "Season") i.seriesName else i.name, size = 14.sp, weight = 600, lines = 1, leading = 1.3f)
        Text(if (i.isEpisode) listOf(i.number, i.name).filter { it.isNotEmpty() }.joinToString("  ") else if (i.type == "Season") i.name else if (i.type == "Folder" && i.videos >= 0) pluralStringResource(R.plurals.videos, i.videos, i.videos) else if (i.type == "MusicVideo" && i.artists.isNotEmpty()) i.artists else if (i.year > 0) "${i.year}" else " ", size = 13.sp, color = Ui.faint, lines = 1, leading = 1.35f)
    }
}
/** Whether a row must go back to its start: another title is first in it now. A row keeps the title it stands at, so a new one before it would be out of sight. */
fun fromStart(was: String?, now: String?) = was != now
@Composable
private fun ShelfRow(s: Shelf, nav: Nav, side: Dp = Ui.side) {
    // Kept with the place in the row: after Back both are as they were
    val row = rememberLazyListState(); val head = s.items.firstOrNull()?.id; var seen by rememberSaveable { mutableStateOf(head) }
    SideEffect { if (fromStart(seen, head)) { seen = head; row.requestScrollToItem(0) } }
    val more: (() -> Unit)? = s.view?.let { v -> { nav.open(v) } } ?: s.more?.let { q -> { nav.open(LibraryPage(s.name, q)) } }
    Row(Modifier.fillMaxWidth().then(if (more != null) Modifier.tap(does = more) else Modifier).padding(start = side, end = side, top = 26.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) { Text(s.name, Modifier.semantics { heading() }, 19.sp, 700, leading = 1.2f, tight = true); if (more != null) { Spacer(Modifier.width(4.dp)); Icon(Icons.next, 17.dp, Ui.faint) } }
    LazyRow(state = row, contentPadding = PaddingValues(horizontal = side), horizontalArrangement = Arrangement.spacedBy(12.dp)) { items(s.items, { it.id }) { i -> Card(i, s.wide, Modifier.width(if (s.wide) 214.dp else 124.dp)) { nav.open(i) } } }
}
private fun facts(i: Item) = listOfNotNull(i.year.takeIf { it > 0 }?.toString(), i.official.ifEmpty { null }, length(i.ticks).ifEmpty { null }, i.height.takeIf { it > 0 }?.let { if (it > 1440) "4K" else if (it > 1080) "1440p" else if (it > 720) "1080p" else if (it > 480) "720p" else "SD" })
@Composable
private fun Facts(i: Item) = Row(verticalAlignment = Alignment.CenterVertically) { val f = facts(i); if (f.isNotEmpty()) Text(f.joinToString("  ·  "), size = 14.sp, weight = 500, color = Color(0xD9FFFFFF), lines = 1); if (i.rating > 0) { Spacer(Modifier.width(12.dp)); Icon(Icons.star, 16.dp, Ui.star, "Rating"); Spacer(Modifier.width(4.dp)); Text("%.1f".format(i.rating), size = 14.sp, weight = 600) } }
@Composable
private fun Name(i: Item, big: Boolean = true, low: Boolean = false) { val s = if (i.isEpisode) i.seriesName else i.name
    if (i.logo != null) Picture(i.logo, Modifier.fillMaxWidth(0.72f).widthIn(max = if (low) 240.dp else 340.dp).height(if (low) 60.dp else 92.dp), ContentScale.Fit, Alignment.BottomStart, s) { Text(s, Modifier.fillMaxWidth(), 30.sp, 800, leading = 1.1f, tight = true, lines = 2) }
    else Text(s, Modifier.semantics { heading() }, if (big) 32.sp else 26.sp, 800, leading = 1.1f, tight = true, lines = if (low) 2 else 3) }
val shade = Brush.verticalGradient(0f to Color(0x73060709), 0.35f to Color(0x40060709), 0.7f to Color(0xD1060709), 1f to Color(0xFF0B0C0E))

/** Up to two rows for the titles watched last, the series for an episode. Rows with little in them are left out, and no title is in both. */
suspend fun because(titles: List<Item>): List<Shelf> {
    val out = titles.map { it.id }.toSet(); var first: Pair<Item, List<Item>>? = null; var bad: java.io.IOException? = null
    fun row(of: Item, l: List<Item>) = Shelf("Because you watched ${of.name}", l.take(20), false, of = of.id)
    for (t in titles) {
        val like = try {
            // For a series without genres and tags Jellyfin answers with any series at all
            if (t.type == "Series" && Server.get("/Items/${t.id}?userId=${Server.userId}").let { (it.optJSONArray("Genres")?.length() ?: 0) + (it.optJSONArray("Tags")?.length() ?: 0) } == 0) continue
            Server.list("/Items/${t.id}/Similar?userId=${Server.userId}&limit=50&$FIELDS").filter { !it.played && it.id !in out && (it.type == "Movie" || it.type == "Series") }.distinctBy { it.id }
        } catch (e: java.io.IOException) { bad = e; continue }
        if (like.size < 3) continue
        val one = first; if (one == null) { first = t to like; continue }
        // The two take turns, so that the first does not use up what both could show
        val used = mutableSetOf<String>(); val rows = listOf(one.second to mutableListOf<Item>(), like to mutableListOf())
        repeat(20) { rows.forEach { (from, to) -> from.firstOrNull { it.id !in used }?.let { used += it.id; to += it } } }
        if (rows.all { it.second.size >= 3 }) return listOf(row(one.first, rows[0].second), row(t, rows[1].second))
    }
    first?.let { return listOf(row(it.first, it.second)) }
    bad?.let { throw it }; return emptyList()
}
@Composable
fun Home(p: HomePage, nav: Nav) {
    var again by remember { mutableIntStateOf(0) }; val c = LocalContext.current
    // Each part first shows what was kept of the page, then asks on its own, so that one neither waits for another nor fails with it
    // [retry] fetches again what could not be fetched, without drawing another chance order
    var retry by remember { mutableIntStateOf(0) }
    LaunchedEffect(Server.changes, again, retry) { p.restore("home", p::fill); if (p.seen == Server.changes && p.shelves != null && again == 0) return@LaunchedEffect; p.problem = null; val t = Kept.ticket(); p.refresh({ p.shelves != null }) { p.rowsAndTop(t, again > 0) } }
    LaunchedEffect(Server.changes, again, retry) { p.restore("home", p::fill); if (p.becauseSeen != Server.changes || again != 0) p.likeWatched(Kept.ticket(), again > 0) }
    // Who the server is may only be known after a moment
    val asked = proposes(Match.server)
    LaunchedEffect(Server.changes, again, retry, asked) { p.restore("home", p::fill); if (asked && (p.proposedSeen != Server.changes || again != 0)) p.proposals(Kept.ticket()) }
    LaunchedEffect(p.spotlight, Server.changes, retry) { p.restore("home", p::fill); p.episodesToStart(Kept.ticket()) }
    val main = p.shelves; val shelves = main?.let { home(it, p.because, p.proposed, known = !asked || p.proposedKnown) }
    if (shelves == null) { val e = p.problem; if (e != null) Problem(e) { again++ } else p.Waits(); return }
    // Also what the server refused: Home and the libraries have no other place for it
    val line = notice(p.stale ?: p.problem, true)
    // Above the suggestions: under them it would be low on a tall screen, and on a phone on its side close to the edge
    UnderNotice(line, { p.seen = -1; retry++ }) {
    LazyColumn(Modifier.fillMaxSize(), p.list, contentPadding = PaddingValues(bottom = 28.dp)) {
        item { if (p.spotlight.isNotEmpty()) OnArt { Spotlight(p, nav) } else Column(Modifier.statusBarsPadding().padding(start = Ui.side, end = FACE)) { Title("Home") } }
        if (p.views.isNotEmpty()) item { LazyRow(Modifier.padding(top = 18.dp), contentPadding = PaddingValues(horizontal = Ui.side), horizontalArrangement = Arrangement.spacedBy(8.dp)) { items(p.views, { it.id }) { v -> Chip(v.name, false) { nav.open(v) } } } }
        items(shelves, { it.name + it.view?.id + it.of }) { s -> Column { ShelfRow(s, nav) } }
        if (shelves.isEmpty()) item { Text(if (Server.admin) "Nothing here yet. Add folders with films in the server's settings." else if (p.views.isEmpty()) "No folders are shared with you yet. Ask the administrator of this server." else "Nothing here yet.", Modifier.padding(Ui.side), color = Ui.muted) }
    }
    val moved by remember { derivedStateOf { p.list.firstVisibleItemIndex > 0 || p.list.firstVisibleItemScrollOffset > 80 } }; if (line == null) TopShade(moved); LaunchedEffect(moved, p.spotlight.isEmpty(), line == null) { p.art = line == null && !moved && p.spotlight.isNotEmpty() }
    }
}
@Composable
private fun Spotlight(p: HomePage, nav: Nav) {
    val all = p.spotlight; val c = LocalContext.current; val f = LocalFrame.current
    // The same suggestions over and over, so that after the last the first comes in from the right like any other. With only as many pages as suggestions, the pager ran back over all of them.
    val round = if (all.size > 1) all.size * ROUNDS else 1; val pages = rememberPagerState(if (all.size > 1) round / 2 else 0) { round }; val shown = pages.currentPage % all.size.coerceAtLeast(1)
    // Where the window is low, the first row below must still be in sight
    val high = if (f.low) (f.height * 0.66f).coerceIn(230f, 300f).dp else if (f.narrow) (LocalConfiguration.current.screenHeightDp * 0.68f).coerceIn(300f, 620f).dp else (f.height * 0.56f).coerceIn(300f, 560f).dp
    val slides = remember { Slides(pages.currentPage) }; val scope = rememberCoroutineScope(); val owner = LocalLifecycleOwner.current
    // Zero when "Remove animations" is on in the phone's settings. Then nothing grows, fills or moves on by itself, as in the web app.
    val moving = scope.coroutineContext[MotionDurationScale]?.scaleFactor != 0f
    // As in the web app, it waits while a keyboard or a remote control points into it
    var held by remember { mutableStateOf(false) }
    val dragged by pages.interactionSource.collectIsDraggedAsState(); LaunchedEffect(dragged) { if (dragged) slides.restart() }
    // When the number of suggestions changes, the shown page may stand at an end of the pages: back to the middle, on the same suggestion
    LaunchedEffect(round) { if (all.size > 1 && (pages.currentPage < all.size || pages.currentPage >= round - all.size)) pages.scrollToPage(round / 2 + shown) }
    // Only while Home is in front: elsewhere this is gone, and behind the player or another app it stops
    LaunchedEffect(all.size, moving, owner) { if (!moving) return@LaunchedEffect
        owner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            // A movement that was cut off, say by leaving Home, is not left half way
            if (!pages.isScrollInProgress && pages.currentPageOffsetFraction != 0f) pages.scrollToPage(pages.currentPage)
            var last = withFrameMillis { it }
            while (all.size > 1 || !slides.full) {
                val now = withFrameMillis { it }; val passed = now - last; last = now
                slides.show(pages.currentPage)
                if (pages.isScrollInProgress) continue
                slides.settled()
                if (!held) { slides.pass(passed)
                    // Apart, so that a finger that stops the movement does not stop the time with it
                    slides.next(all.size)?.let { n -> scope.launch(start = CoroutineStart.UNDISPATCHED) { if (n < round) pages.animateScrollToPage(n) else pages.scrollToPage(round / 2 + n % all.size) } } }
                // While nothing moves sideways, the picture and the line change too slowly for the eye to need every frame. Drawing each one cost an old phone most of a processor core.
                delay(TICK_MS)
            }
        }
    }
    Box(Modifier.fillMaxWidth().height(high).onFocusChanged { held = it.hasFocus }) {
        HorizontalPager(pages, Modifier.fillMaxSize()) { n -> val i = all[n % all.size]
            // A tap anywhere on the picture opens it, but it is no stop for a keyboard: that stop had no outline, and the suggestions waited with nothing to show why. "More info" does the same and has one.
            Box(Modifier.fillMaxSize().pointerInput(i, nav) { detectTapGestures { nav.open(i) } }) {
                Box(Modifier.fillMaxSize().clipToBounds()) { Picture(i.backdrop, Modifier.fillMaxSize().graphicsLayer { val z = if (moving) slides.scale(n) else 1f; scaleX = z; scaleY = z; transformOrigin = TransformOrigin(0.62f, 0.4f) }) }
                Box(Modifier.fillMaxSize().background(shade))
                Column(Modifier.align(Alignment.BottomStart).padding(start = Ui.side, end = Ui.side, bottom = 48.dp).widthIn(max = 560.dp)) {
                    Name(i, !f.low, f.low); Spacer(Modifier.height(if (f.low) 6.dp else 10.dp)); Facts(i); if (i.overview.isNotEmpty()) { Spacer(Modifier.height(if (f.low) 4.dp else 8.dp)); Text(i.overview, lines = if (f.low) 1 else 2, color = Color(0xD9FFFFFF)) }
                    Spacer(Modifier.height(if (f.low) 10.dp else 16.dp)); FlowRow(Modifier, Arrangement.spacedBy(12.dp), Arrangement.spacedBy(8.dp)) {
                        val start = if (i.isFolder) p.starts[i.id] else i
                        if (start != null) PlayButton(start, number = i.isFolder) { play(c, start, it) } else Button("Play", icon = Icons.play, on = i.id in p.starts) { nav.open(i) }
                        Button("More info", main = false) { nav.open(i) } }
                }
            }
        }
        // Each line can be tapped on a place 48 dp high, and the places touch, so that a near miss opens nothing
        if (all.size > 1) Row(Modifier.align(Alignment.BottomStart).padding(start = Ui.side - 3.dp).selectableGroup()) { all.forEachIndexed { n, i -> val here = n == shown; val words = "${i.name}, ${n + 1} of ${all.size}"
            Box(Modifier.width(if (here) 50.dp else 34.dp).height(48.dp).semantics { contentDescription = words; selected = here }
                .tap(role = Role.Tab) { val to = pages.currentPage + near(n - shown, all.size); slides.tap(to); scope.launch { pages.animateScrollToPage(to) } }
                .drawBehind { val gap = 3.dp.toPx(); val at = Offset(gap, size.height - 16.dp.toPx()); val line = Size(size.width - 2 * gap, 4.dp.toPx()); val round = CornerRadius(line.height / 2)
                    drawRoundRect(Color(0x57FFFFFF), at, line, round)
                    val part = fill(n, shown, if (slides.page == pages.currentPage) slides.time else 0L, moving)
                    if (part > 0f) clipRect(right = at.x + line.width * part) { drawRoundRect(Color.White, at, line, round) } }) } }
    }
}

@Composable
fun Bar(title: String, nav: Nav, back: Boolean = true, more: @Composable RowScope.() -> Unit = {}) = Row(Modifier.fillMaxWidth().statusBarsPadding().height(60.dp).padding(start = if (back) 4.dp else Ui.side, end = Ui.side), verticalAlignment = Alignment.CenterVertically) { if (back) IconButton(Icons.back, "Back") { nav.back() }; Text(title, Modifier.weight(1f).semantics { heading() }, 20.sp, 700, lines = 1, tight = true); more() }
@Composable
private fun Posters(all: List<Item>, state: LazyGridState, nav: Nav, s: Selection? = null, wide: Boolean = false, foot: @Composable () -> Unit = {}) = LazyVerticalGrid(GridCells.Adaptive(if (wide) { if (LocalFrame.current.narrow) 160.dp else 220.dp } else if (LocalFrame.current.narrow) 104.dp else 124.dp), Modifier.fillMaxSize(), state, PaddingValues(start = Ui.side, end = Ui.side, top = 6.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(18.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
    items(all, { it.id }) { i -> Card(i, wide, s = s) { nav.open(i) } }; item(span = { GridItemSpan(maxLineSpan) }) { foot() }
}
@Composable
fun Library(p: LibraryPage, nav: Nav) {
    val run = rememberCoroutineScope(); val view = p.view
    // A row's query says itself what is in it and in which order, so there is nothing to choose
    val wide = view?.levels == true; val level = wide && !p.flat
    val which = if (view == null) p.query else listing(view, p.sort, p.unwatched, p.flat)
    val ask = "/Items?userId=${Server.userId}&$which&fields=PrimaryImageAspectRatio" + if (level) ",RecursiveItemCount" else ""
    var busy by remember { mutableStateOf(false) }; var again by remember { mutableIntStateOf(0) }
    val key = "library|$which"
    suspend fun part(fresh: Boolean) { if (busy) return; busy = true; try {
        val fetch: suspend () -> Unit = {
        // As many as were there, so that one keeps the place after marking
        val many = if (fresh && p.asked.startsWith(ask)) maxOf(90, p.all.size) else 90; val t = Kept.ticket()
        val o = still(key, { if (p.held) { p.all = emptyList(); p.total = -1 } }) { Server.get("$ask&startIndex=${if (fresh) 0 else p.all.size}&limit=$many") }; val got = items(o.optJSONArray("Items")); p.all = if (fresh) got else (p.all + got).distinctBy { it.id }; p.total = if (got.isEmpty() && !fresh) p.all.size else o.optInt("TotalRecordCount") ; p.asked = ask + Server.changes
        if (fresh) keepLibrary(t, key, got.take(90), p.total) }
        // A further part that does not come is told below the last poster
        if (fresh) p.refresh({ listed(p.total, p.asked, ask) }, fetch) else p.load(fetch)
        // The list of another order or choice must not stay as if it were this one. Its own kept list may be read again.
        if (fresh && p.problem != null && !listed(p.total, p.asked, ask)) { p.all = emptyList(); p.total = -1; p.asked = ""; p.looked = false } } finally { busy = false } }
    LaunchedEffect(ask, Server.changes, again) { p.restore(key) { p.fill(it, ask) }; if (p.asked != ask + Server.changes) { val other = !p.asked.startsWith(ask); busy = false; part(true); if (other) p.grid.scrollToItem(0) } }
    val near by remember { derivedStateOf { (p.grid.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) > p.all.size - 30 } }
    // Not while the page shows what was kept: the next part would be added to what may have changed
    LaunchedEffect(near, p.all.size, p.held) { if (near && !p.held && p.all.isNotEmpty() && p.all.size < p.total) part(false) }
    Column(Modifier.fillMaxSize()) {
        BackHandler(p.selection.on) { p.selection.end() }
        // All of them, also those further down that are not loaded yet
        if (p.selection.on) SelectionBar(p.selection) { run.launch { p.load { p.selection.all(Server.list(ask)) } } }
        else Bar(p.name, nav) { if (p.total > 0) { Text("${p.total}", color = Ui.faint); More(p.name, listOf(Option("Select", Icons.selectAll) { p.selection.begin() }), false) } }
        if (!p.selection.on && view != null) LazyRow(Modifier.padding(bottom = 12.dp), contentPadding = PaddingValues(horizontal = Ui.side), horizontalArrangement = Arrangement.spacedBy(8.dp)) { if (view.ofVideos) item { Chip(stringResource(R.string.all_videos), p.flat) { p.selection.end(); p.flat = !p.flat } }; itemsIndexed(sorts) { n, s -> Chip(s.name, p.sort == n) { p.sort = n } }; item { Chip("Not watched", p.unwatched) { p.unwatched = !p.unwatched } } }
        NoticeLine(notice(p.stale, p.total >= 0), { again++ })
        val e = p.problem
        when { p.all.isNotEmpty() -> Posters(p.all, p.grid, nav, p.selection, wide) { if (p.all.size < p.total && p.stale == null) Box(Modifier.fillMaxWidth().padding(16.dp), Alignment.Center) { if (e != null) Text(e, Modifier.tap { run.launch { part(false) } }, color = Ui.negative) else Waiting(size = 26.dp) } }; e != null -> Problem(e) { again++ }; p.total == 0 -> Box(Modifier.fillMaxSize(), Alignment.Center) { Text(if (p.unwatched) "You have watched everything here." else if (view == null) "There is nothing here." else if (view.type == "Folder") stringResource(R.string.folder_empty) else "This library is empty.", color = Ui.muted) }; else -> p.Waits() }
    }
}
@Composable
fun Favourites(p: FavouritesPage, nav: Nav) {
    var again by remember { mutableIntStateOf(0) }
    LaunchedEffect(Server.changes, again) { if (p.seen != Server.changes || p.all == null) p.load { p.all = Server.list("/Items?userId=${Server.userId}&recursive=true&filters=IsFavorite&includeItemTypes=Movie,Series,Season,Episode,Video,MusicVideo&sortBy=SortName&limit=300"); p.seen = Server.changes } }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Box(Modifier.padding(start = Ui.side, end = FACE)) { Title("Favourites") }; val a = p.all; val e = p.problem
        when { a == null -> if (e != null) Problem(e) { again++ } else Center(); a.isEmpty() -> Text("Tap the heart on a film or a series to keep it here.", Modifier.padding(horizontal = Ui.side), color = Ui.muted)
            // Videos have wide pictures, so they stand in rows of their own below the posters
            else -> { val (videos, rest) = a.partition { it.isVideo }; val names = mapOf(SearchGroup.VIDEOS to stringResource(R.string.videos_group), SearchGroup.MUSIC_VIDEOS to stringResource(R.string.music_videos_group))
                Posters(rest, p.grid, nav) { Column { grouped(videos).forEach { (g, l) -> ShelfRow(Shelf(names.getValue(g), l, true), nav, 0.dp) } } } } }
    }
}
@Composable
fun Search(p: SearchPage, nav: Nav) {
    var again by remember { mutableIntStateOf(0) }
    LaunchedEffect(p.text, again) { val t = p.text.trim(); if (t.isEmpty()) { p.found = null; p.problem = null; return@LaunchedEffect }; delay(280); p.load { p.found = Server.list("/Items?userId=${Server.userId}&recursive=true&searchTerm=${code(t)}&includeItemTypes=$SEARCHED&limit=60&fields=PrimaryImageAspectRatio") } }
    val f = p.found; val e = p.problem; val scroll = rememberScrollState()
    // With the keyboard up on a phone held sideways there is no room below the field, so what went wrong scrolls with the page to be
    // reached. Between the two ends it stays in the middle of the room there is. Results scroll by themselves.
    Column(Modifier.fillMaxSize().statusBarsPadding().imePadding().then(if (e != null) Modifier.verticalScroll(scroll) else Modifier), if (e != null) Arrangement.SpaceBetween else Arrangement.Top) {
        Column(Modifier.padding(horizontal = Ui.side).widthIn(max = FORM)) { Box(Modifier.padding(end = FACE - Ui.side)) { Title("Search") }; Field(p.text, stringResource(R.string.search_hint), icon = Icons.search, keys = KeyboardOptions(imeAction = ImeAction.Search)) { p.text = it } }
        if (e != null) { Problem(e) { p.problem = null; again++ }; Spacer(Modifier) } else if (f != null && f.isEmpty()) Text("Nothing found for “${p.text.trim()}”.", Modifier.padding(Ui.side), color = Ui.muted)
        else if (f != null) { val videos = stringResource(R.string.videos_group); val music = stringResource(R.string.music_videos_group)
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
                grouped(f).forEach { (g, l) -> val n = when (g) { SearchGroup.FILMS -> "Films"; SearchGroup.SERIES -> "Series"; SearchGroup.EPISODES -> "Episodes"; SearchGroup.VIDEOS -> videos; SearchGroup.MUSIC_VIDEOS -> music }
                    item(n) { Column { ShelfRow(Shelf(n, l, g.wide), nav) } } } } }
    }
}

/** How wide the box with a video's picture is on the sideways page of its title. Never so wide that the buttons beside it have no room. */
fun shotWidth(width: Float, low: Boolean, pair: Boolean) = minOf(if (low) 256f else if (pair) 360f else 300f, (width - 180f) * 0.4f)
/** How far below the top of an upright header the arrows to the episodes beside stand: a little above the middle, and always
 *  below the Back button, which is 44 high and 6 below the status bar ([bar] high). */
fun arrowTop(high: Float, bar: Float) = maxOf((high - 48f) * 0.4f, bar + 6f + 44f + 8f)
@Composable
fun Details(p: DetailsPage, nav: Nav) {
    val c = LocalContext.current; val run = rememberCoroutineScope(); var again by remember { mutableIntStateOf(0) }; var retry by remember { mutableIntStateOf(0) }; val u = "userId=${Server.userId}"
    LaunchedEffect(Server.changes, again) { p.restore(p.kept, p::fill); if (p.full && p.seen == Server.changes) return@LaunchedEffect; val t = Kept.ticket(); p.refresh({ p.item != null }) {
        val i = p.unmarked { item(still(p.kept, { if (p.old) p.item = null }) { Server.get("/Items/${p.id}?$u") }) }; p.item = i; p.full = true; p.seen = Server.changes
        if (i.type == "Series") p.next = Server.list("/Shows/NextUp?$u&seriesId=${i.id}&limit=1&enableResumable=true").firstOrNull()
        if (p.similar.isEmpty() || p.old) { p.similar = Server.list("/Items/${p.id}/Similar?$u&limit=12"); p.old = false }
        p.keep(t)
    }; p.unloaded = p.problem }
    // The episodes of the series, for its list and for the arrows on the page of an episode
    val series0 = p.item?.let { if (it.type == "Series") it.id else it.seriesId.ifEmpty { null } }
    LaunchedEffect(series0, Server.changes, retry) { p.restore(p.kept, p::fill); val s = series0 ?: return@LaunchedEffect; val t = Kept.ticket(); p.episodesAgain {
        // The seasons come first: without them a series of many would pass for a series of one
        if (p.item?.type == "Series") p.seasons = seasonsInOrder(Server.list("/Shows/$s/Seasons?$u&fields=Overview"))
        p.unmarked { allEpisodes(s) }.also { p.listed = t?.changes ?: -1 } }; p.unloaded = p.problem; p.keep(t) }
    // All of it again: a page that came only in part counts as fetched until it is told otherwise
    fun reload() { p.problem = null; p.lost = null; p.full = false; again++; retry++ }
    val i = p.item
    if (i == null) { Column { Bar("", nav); val e = p.problem; if (e != null) Problem(e) { again++ } else p.Waits() }; return }
    val asking = rememberAsking(p)
    val series = i.type == "Series"; val all = p.episodes; val what = if (!series) i else if (all == null) p.next else startOf(all, p.next)
    val done = if (series && all != null) all.isNotEmpty() && all.all { it.played } else i.played
    fun whole(on: Boolean) = asking.all(i.id, i.name, on, all) { true }
    /** A music video: who made it, and on what */
    @Composable
    fun By() { val by = listOf(i.artists, i.album).filter { it.isNotEmpty() }.joinToString("  ·  "); if (by.isNotEmpty()) Text(by, Modifier.padding(top = 8.dp), 16.sp, 600, leading = 1.3f) }
    @Composable
    fun Numbered(top: Dp) = Text(listOf(i.number, i.name).filter { it.isNotEmpty() }.joinToString("  "), Modifier.padding(top = top), 18.sp, 600, leading = 1.3f)
    @Composable
    fun Start(modifier: Modifier) { if (what != null) PlayButton(what, modifier, series) { play(c, what, it) } }
    @Composable
    fun Marks() {
        Watched(done, if (series) "series" else "") { if (series) whole(!done) else p.watched(i.id, !done) { it.id == i.id } }
    }
    @Composable
    fun Small() {
        IconButton(if (i.favorite) Icons.heartOn else Icons.heart, if (i.favorite) "Remove from favourites" else "Add to favourites", ground = Ui.tonal, color = if (i.favorite) Ui.negative else Ui.text) { p.favourite(!i.favorite) }
    }
    @Composable
    fun Rest() {
        val part = !done && if (series) all.orEmpty().any { it.played || it.position > 0 } || (p.next?.position ?: 0) > 0 else i.position > 0
        More(i.name, listOfNotNull(
            if (Server.admin && (series || i.type == "Movie")) Option("Identify", Icons.search) { p.said = ""; nav.open(IdentifyPage(Finding(i, p))) } else null,
            if (part) Option(if (series) "Mark series as not watched" else "Mark as not watched", Icons.uncheck) { if (series) whole(false) else p.watched(i.id, false) { it.id == i.id } } else null,
            if (series && p.seasons.size <= 1 && !all.isNullOrEmpty()) Option("Select", Icons.selectAll) { p.selection.begin() } else null,
            what?.let { w -> Option("Open in another app", Icons.outside) { Outside.open(c, w, w.position) } }))
    }
    // The episodes beside this one, across seasons. Another one takes the place of this one, so Back goes to where the person came from.
    val steps = i.isEpisode && i.seriesId.isNotEmpty(); val (before, after) = all?.takeIf { steps }?.let { around(it, i.id) } ?: (null to null)
    @Composable
    fun Step(next: Boolean, modifier: Modifier) { val to = if (next) after else before; if (steps) Beside(next, "episode", modifier, to?.let { { nav.swap(DetailsPage(it.id, it).also { x -> x.episodes = all }) } }) }
    /** The way to its series and season */
    @Composable
    fun Ways(modifier: Modifier) { if (!steps) return
        @Composable
        fun Way(words: String, label: String, does: () -> Unit) = Box(Modifier.heightIn(min = 48.dp).tap(words, does = does), Alignment.CenterStart) { Text(label, weight = 700, color = Ui.accent, lines = 2, leading = 1.3f) }
        FlowRow(modifier, Arrangement.spacedBy(20.dp)) {
            Way("Go to the series", i.seriesName) { nav.open(DetailsPage(i.seriesId, null)) }
            if (i.seasonId.isNotEmpty()) Way("Go to the season", i.seasonName.ifEmpty { if (i.season == 0) "Specials" else "Season ${i.season}" }) { nav.open(SeasonPage(i.seriesId, i.seasonId, null)) }
        }
    }
    val line = notice(p.stale ?: p.staleList, true)
    UnderNotice(line, ::reload) {
    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), p.list, contentPadding = PaddingValues(bottom = 32.dp)) {
            // Each of the two asks for the window's size itself. After a turn a list can draw a row once more as it was written before the
            // turn, and a size handed to it from outside is then the old one: two rows of buttons on a page come back to from another tab.
            // Dark also without a picture: the name and facts on it are white in every theme
            item { val f = LocalFrame.current; if (f.narrow) OnArt {
                // With the arrows to other episodes the header is never so low that they meet the Back button above or the name below
                val high = (if (i.backdrop == null && i.wide == null) (if (i.isVideo) 270f else 210f) else (LocalConfiguration.current.screenHeightDp * 0.5f).coerceIn(if (f.low) 180f else 260f, 460f)).coerceAtLeast(if (!steps) 0f else if (f.low) 220f else 300f).dp
                val arrows = arrowTop(high.value, WindowInsets.statusBars.asPaddingValues().calculateTopPadding().value).dp
                Box(Modifier.fillMaxWidth().height(high).background(Ui.ground)) { Picture(i.backdrop ?: i.wide, Modifier.fillMaxSize()); Box(Modifier.fillMaxSize().background(shade)); Column(Modifier.align(Alignment.BottomStart).padding(start = Ui.side, end = Ui.side, bottom = 14.dp)) { Name(i); By(); Spacer(Modifier.height(10.dp)); Facts(i) }
                // A little above the middle, clear of the title
                Step(false, Modifier.align(Alignment.TopStart).padding(start = 6.dp, top = arrows)); Step(true, Modifier.align(Alignment.TopEnd).padding(end = 6.dp, top = arrows)) } }
            // The poster, the name and all buttons side by side, as high as they need
            else OnArt {
                // A video has a wide picture and no poster. This header is too low to show it behind the name, so it stands in the poster's place.
                val shot = if (i.isVideo) i.wide else null
                Box(Modifier.fillMaxWidth().background(Ui.ground)) { Picture(if (shot == null) i.backdrop ?: i.wide else i.backdrop?.takeIf { it != shot }, Modifier.matchParentSize()); Box(Modifier.matchParentSize().background(shade))
                Row(Modifier.statusBarsPadding().padding(start = if (f.low) 62.dp else 24.dp, end = Ui.side, top = if (!f.low) maxOf(60f, f.height * 0.16f).coerceAtMost(180f).dp else if (shot != null) 24.dp else 10.dp, bottom = 16.dp), verticalAlignment = Alignment.Bottom) {
                    if (steps) { Step(false, Modifier.align(Alignment.CenterVertically)); Spacer(Modifier.width(14.dp)) }
                    if (shot != null) { Box(Modifier.width(shotWidth(f.width, f.low, f.pair).dp).aspectRatio(16f / 9).clip(Ui.media).background(Ui.raised)) { Picture(shot, Modifier.fillMaxSize(), ContentScale.Fit) }; Spacer(Modifier.width(if (f.low) 18.dp else 24.dp)) }
                    if (!i.isVideo && (!i.isEpisode || i.poster != null)) { Box(Modifier.width(if (f.low) 132.dp else if (f.pair) 210.dp else 170.dp).aspectRatio(2f / 3).clip(Ui.media).background(Ui.raised)) { Picture(i.poster, Modifier.fillMaxSize()) { Text(i.name, Modifier.padding(10.dp), 14.sp, 600, Ui.muted, 4, TextAlign.Center) } }; Spacer(Modifier.width(if (f.low) 18.dp else 24.dp)) }
                    Column(Modifier.weight(1f)) { Name(i, !f.low, f.low); By(); Spacer(Modifier.height(if (f.low) 6.dp else 10.dp)); Facts(i); if (i.isEpisode) Numbered(8.dp); Ways(Modifier.padding(top = 4.dp)); Spacer(Modifier.height(if (f.low) 12.dp else 18.dp)); Buttons({ Start(Modifier) }) { Small(); Marks(); Rest() } }
                    if (steps) { Spacer(Modifier.width(14.dp)); Step(true, Modifier.align(Alignment.CenterVertically)) }
                } } } }
            item { val narrow = LocalFrame.current.narrow; Column(Modifier.padding(horizontal = Ui.side).widthIn(max = 720.dp)) {
                if (narrow) { if (i.isEpisode) Numbered(14.dp); Ways(Modifier.padding(top = 4.dp)); Spacer(Modifier.height(if (steps) 6.dp else 18.dp)); Buttons({ Start(Modifier) }) { Small(); Marks(); Rest() } }
                p.problem?.takeIf { it != p.lost || !series && line == null }?.let { Text(it, Modifier.padding(top = 12.dp), 14.sp, color = Ui.negative)
                    if (it == p.unloaded) Button("Try again", Modifier.padding(top = 8.dp), main = false) { reload() } }
                if (p.said.isNotEmpty()) Text(p.said, Modifier.padding(top = 12.dp).semantics { liveRegion = LiveRegionMode.Polite }, 14.sp, color = Ui.positive, leading = 1.35f)
                if (i.tagline.isNotEmpty()) Text(i.tagline, Modifier.padding(top = 18.dp), 16.sp, 600)
                if (i.overview.isNotEmpty()) { var all by remember { mutableStateOf(false) }; Text(i.overview, Modifier.padding(top = 12.dp).tap(if (all) "Show less" else "Show all") { all = !all }, color = Ui.muted, lines = if (all) 100 else 4) }
                if (i.genres.isNotEmpty()) Text(i.genres.joinToString(", "), Modifier.padding(top = 12.dp), 14.sp, color = Ui.faint)
            } }
            if (series) {
                if (all == null) item { val lost = p.lost; if (lost != null) { if (line == null) Problem(lost) { reload() } } else Box(Modifier.fillMaxWidth().padding(30.dp), Alignment.Center) { Waiting() } }
                // One season needs no list of seasons
                else if (p.seasons.size > 1) { item { Spacer(Modifier.height(18.dp)) }; items(p.seasons, { it.id }) { x -> SeasonRow(x, of(all, x)) { nav.open(SeasonPage(i.id, x.id, x).also { to -> to.seasons = p.seasons; to.episodes = all; to.show = i; to.next = p.next }) } } }
                else if (all.isNotEmpty()) { item { Text("${all.count { it.played }} of ${all.size} watched", Modifier.padding(start = Ui.side, end = Ui.side, top = 22.dp, bottom = 4.dp), 14.sp, color = Ui.muted) }
                    episodeRows(all, p.selection, { x -> p.watched(x.id, !x.played) { it.id == x.id } }, { x, from -> play(c, x, from) }) { x -> nav.open(x) } }
            }
            if (i.people.isNotEmpty()) item { Column { Text("Cast and crew", Modifier.padding(start = Ui.side, top = 28.dp, bottom = 10.dp).semantics { heading() }, 19.sp, 700, tight = true)
                LazyRow(contentPadding = PaddingValues(horizontal = Ui.side), horizontalArrangement = Arrangement.spacedBy(10.dp)) { items(i.people.take(24)) { x -> Column(Modifier.width(148.dp).clip(Ui.media).background(Ui.surface).padding(12.dp)) { Text(x.name, size = 14.sp, weight = 600, lines = 1); Text(x.role.ifEmpty { " " }, size = 13.sp, color = Ui.faint, lines = 1) } } } } }
            if (p.similar.isNotEmpty()) item { Column { ShelfRow(Shelf("More like this", p.similar, i.isVideo), nav) } }
        }
        val moved by remember { derivedStateOf { p.list.firstVisibleItemIndex > 0 || p.list.firstVisibleItemScrollOffset > 80 } }; val selecting = p.selection.on
        if (line == null) TopShade(moved); LaunchedEffect(moved, selecting, line == null) { p.art = line == null && !moved && !selecting }
        BackHandler(selecting) { p.selection.end() }
        if (selecting) SelectionBar(p.selection) { p.selection.all(all.orEmpty()) } else OnArt { Box(Modifier.statusBarsPadding().padding(6.dp)) { IconButton(Icons.back, "Back", ground = if (moved) Ui.raised else Color(0x99101215), place = 44.dp) { nav.back() } } }
    }
    }
}
