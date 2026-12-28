package com.crabaret.app

import android.os.SystemClock
import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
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
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val FIELDS = "fields=Overview,Genres,PrimaryImageAspectRatio"
/** What went wrong, in words, or null */
private suspend fun attempt(work: suspend () -> Unit): String? = try { work(); null } catch (e: java.io.IOException) { words(e) } catch (e: org.json.JSONException) { "The server sent something this app does not understand." }
suspend fun Page.load(work: suspend () -> Unit) { problem = attempt(work) }
/** The episodes of the series. Why they did not come is kept apart, as other loads on the page come and go. */
suspend fun DetailsPage.episodes(fetch: suspend () -> List<Item>) { lost = null; val e = attempt { episodes = fetch() }; problem = e; lost = e.takeIf { episodes == null } }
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
            Picture(if (wide) i.wide else i.poster, Modifier.fillMaxSize()) { Text(i.name, Modifier.padding(10.dp), 14.sp, 600, Ui.muted, 4, TextAlign.Center) }
            OnArt { if (i.played) Box(Modifier.align(Alignment.TopEnd).padding(7.dp).size(24.dp).clip(Ui.pill).background(Color(0xCC0C0E10)).semantics { contentDescription = "Watched" }, Alignment.Center) { Icon(Icons.check, 15.dp) }
            else if (i.unplayed > 0) Box(Modifier.align(Alignment.TopEnd).padding(7.dp).heightIn(min = 24.dp).widthIn(min = 24.dp).clip(Ui.pill).background(Color(0xCC0C0E10)).padding(horizontal = 7.dp), Alignment.Center) { Text("${i.unplayed}", size = 12.sp, weight = 700, leading = 1.2f) }
            Progress(i, Modifier.align(Alignment.BottomCenter)) }
            if (picking) Pick(picked, Modifier.align(Alignment.TopStart).padding(7.dp))
        }
        Spacer(Modifier.height(8.dp))
        Text(if (i.isEpisode || i.type == "Season") i.seriesName else i.name, size = 14.sp, weight = 600, lines = 1, leading = 1.3f)
        Text(if (i.isEpisode) listOf(i.number, i.name).filter { it.isNotEmpty() }.joinToString("  ") else if (i.type == "Season") i.name else if (i.year > 0) "${i.year}" else " ", size = 13.sp, color = Ui.faint, lines = 1, leading = 1.35f)
    }
}
@Composable
private fun ShelfRow(s: Shelf, nav: Nav) {
    val more: (() -> Unit)? = s.view?.let { v -> { nav.open(v) } } ?: s.more?.let { q -> { nav.open(LibraryPage(s.name, q)) } }
    Row(Modifier.fillMaxWidth().then(if (more != null) Modifier.tap(does = more) else Modifier).padding(start = Ui.side, end = Ui.side, top = 26.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) { Text(s.name, Modifier.semantics { heading() }, 19.sp, 700, leading = 1.2f, tight = true); if (more != null) { Spacer(Modifier.width(4.dp)); Icon(Icons.next, 17.dp, Ui.faint) } }
    LazyRow(contentPadding = PaddingValues(horizontal = Ui.side), horizontalArrangement = Arrangement.spacedBy(12.dp)) { items(s.items, { it.id }) { i -> Card(i, s.wide, Modifier.width(if (s.wide) 214.dp else 124.dp)) { nav.open(i) } } }
}
private fun facts(i: Item) = listOfNotNull(i.year.takeIf { it > 0 }?.toString(), i.official.ifEmpty { null }, length(i.ticks).ifEmpty { null }, i.height.takeIf { it > 0 }?.let { if (it > 1440) "4K" else if (it > 1080) "1440p" else if (it > 720) "1080p" else if (it > 480) "720p" else "SD" })
@Composable
private fun Facts(i: Item) = Row(verticalAlignment = Alignment.CenterVertically) { val f = facts(i); if (f.isNotEmpty()) Text(f.joinToString("  ·  "), size = 14.sp, weight = 500, color = Color(0xD9FFFFFF), lines = 1); if (i.rating > 0) { Spacer(Modifier.width(12.dp)); Icon(Icons.star, 16.dp, Ui.star, "Rating"); Spacer(Modifier.width(4.dp)); Text("%.1f".format(i.rating), size = 14.sp, weight = 600) } }
@Composable
private fun Name(i: Item, big: Boolean = true, low: Boolean = false) { val s = if (i.isEpisode) i.seriesName else i.name
    if (i.logo != null) Picture(i.logo, Modifier.fillMaxWidth(0.72f).widthIn(max = if (low) 240.dp else 340.dp).height(if (low) 60.dp else 92.dp), ContentScale.Fit, Alignment.BottomStart, s) { Text(s, Modifier.fillMaxWidth(), 30.sp, 800, leading = 1.1f, tight = true, lines = 2) }
    else Text(s, Modifier.semantics { heading() }, if (big) 32.sp else 26.sp, 800, leading = 1.1f, tight = true, lines = if (low) 2 else 3) }
val shade = Brush.verticalGradient(0f to Color(0x73060709), 0.35f to Color(0x40060709), 0.7f to Color(0xD1060709), 1f to Color(0xFF0B0C0E))

/** The libraries this app can show */
fun libraries(all: List<Item>) = all.filter { it.collection in listOf("movies", "tvshows", "homevideos", "") }
private fun kinds(view: Item) = when (view.collection) { "movies" -> "Movie"; "tvshows" -> "Series"; else -> "Movie,Series,Video" }
/** Up to two rows for the titles watched last, the series for an episode. Rows with little in them are left out, and no title is in both. */
private suspend fun because(titles: List<Item>): List<Shelf> {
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
    LaunchedEffect(Server.changes, again) { if (p.seen == Server.changes && p.shelves != null && again == 0) return@LaunchedEffect; p.problem = null; p.load { coroutineScope {
        val views = async { Server.list("/UserViews?userId=${Server.userId}") }; val who = Server.token; val resume = async { Server.list("/UserItems/Resume?userId=${Server.userId}&limit=12&mediaTypes=Video&$FIELDS") }; val next = async { Server.list("/Shows/NextUp?userId=${Server.userId}&limit=12&enableResumable=false&$FIELDS") }
        val all = views.await(); if (who == Server.token) Server.shared = all.map { it.id }; val v = libraries(all)
        val latest = v.map { it to async { Server.list("/Items/Latest?userId=${Server.userId}&parentId=${it.id}&limit=16&$FIELDS") } }
        if (p.spotlight.isEmpty() || p.library != Server.library) p.spotlight = Server.list("/Items?userId=${Server.userId}&recursive=true&includeItemTypes=Movie,Series&imageTypes=Backdrop&sortBy=Random&limit=6&$FIELDS").filter { it.backdrop != null }
        // The same titles, with where the person is in them now
        else { val now = Server.list("/Items?userId=${Server.userId}&ids=${p.spotlight.joinToString(",") { it.id }}&$FIELDS"); p.spotlight = p.spotlight.mapNotNull { old -> now.firstOrNull { it.id == old.id } } }
        val liked = async { Server.list("/Items?userId=${Server.userId}&recursive=true&filters=IsFavorite&includeItemTypes=Movie,Series&sortBy=SortName&limit=20&$FIELDS") }
        if (p.drawn == 0L || SystemClock.elapsedRealtime() - p.drawn > 300_000 || again > 0 || p.library != Server.library) {
            val any = "/Items?userId=${Server.userId}&recursive=true&sortBy=Random&$FIELDS"
            val pool = v.map { w -> w.id to async { Server.list("$any&parentId=${w.id}&includeItemTypes=${kinds(w)}&limit=36") } }
            // A row with one or two titles says nothing about a genre
            val genres = Server.list("/Genres?userId=${Server.userId}&includeItemTypes=Movie,Series&limit=24").map { g -> g.name to async { Server.get("$any&genreIds=${g.id}&includeItemTypes=Movie,Series&limit=20") } }
                .map { (name, o) -> name to o.await() }.filter { (it.second.optJSONArray("Items")?.length() ?: 0) >= 3 }.sortedByDescending { it.second.optInt("TotalRecordCount") }.take(6)
            p.pool = pool.associate { (id, l) -> id to l.await() }; p.genres = genres.map { (name, o) -> name to items(o.optJSONArray("Items")) }; p.drawn = SystemClock.elapsedRealtime(); p.library = Server.library
        }
        p.views = v
        // The row of new titles leaves out what was watched, so the rest of each library follows it
        val byLibrary = latest.flatMap { (w, l) -> val new = l.await(); val ids = new.map { it.id }.toSet(); listOf(Shelf("New in ${w.name}", new, false, w), Shelf("More from ${w.name}", p.pool[w.id].orEmpty().filter { it.id !in ids }.take(20), false, w)) }
        p.shelves = (listOf(Shelf("Continue watching", resume.await(), true), Shelf("Next up", next.await(), true), Shelf("My favourites", liked.await(), false, of = LIKED)) + byLibrary + p.genres.map { (name, l) -> Shelf(name, l, false, of = GENRE) }).filter { it.items.isNotEmpty() }
        p.seen = Server.changes
    } } }
    // On its own, so that the other rows neither wait for it nor fail with it
    LaunchedEffect(Server.changes, again) { val now = Server.changes; if (p.becauseSeen == now && again == 0) return@LaunchedEffect
        try {
            // Many episodes of one series may come before the title watched before it
            val titles = Server.list("/Items?userId=${Server.userId}&recursive=true&filters=IsPlayed&includeItemTypes=Movie,Episode&sortBy=DatePlayed&sortOrder=Descending&limit=100&enableTotalRecordCount=false")
                .mapNotNull { if (!it.isEpisode) it else if (it.seriesId.isEmpty()) null else it.copy(id = it.seriesId, name = it.seriesName, type = "Series") }.distinctBy { it.id }.take(8)
            val ids = titles.map { it.id }
            if (ids != p.after || again > 0 || SystemClock.elapsedRealtime() - p.chosen > 300_000) { p.because = because(titles); p.after = ids; p.chosen = SystemClock.elapsedRealtime() }
            p.becauseSeen = now
        } catch (_: java.io.IOException) {} catch (_: org.json.JSONException) {}
    }
    // The rows the server proposes. On their own too, and without a word when they do not come. Who the server is may only be known after a moment.
    val asked = proposes(Match.server)
    LaunchedEffect(Server.changes, again, asked) { val now = Server.changes; if (!asked || p.proposedSeen == now && again == 0) return@LaunchedEffect
        try { p.proposed = rows(Server.text("/Crabaret/Home/Rows?userId=${Server.userId}&$FIELDS")); p.proposedSeen = now }
        // A server that does not have them yet is not asked again until something changes
        catch (e: ServerError) { if (e.code == 404) { p.proposed = emptyList(); p.proposedSeen = now } } catch (_: java.io.IOException) {}
        p.proposedKnown = true
    }
    // The episode each series above would start with. On its own as well.
    LaunchedEffect(p.spotlight, Server.changes) { p.spotlight.filter { it.type == "Series" }.forEach { s ->
        val e = try { startEpisode(s.id) } catch (_: java.io.IOException) { null } catch (_: org.json.JSONException) { null }
        p.starts = p.starts + (s.id to e) } }
    val main = p.shelves; val shelves = main?.let { home(it, p.because, p.proposed, known = !asked || p.proposedKnown) }
    if (shelves == null) { val e = p.problem; if (e != null) Problem(e) { again++ } else Center(); return }
    LazyColumn(Modifier.fillMaxSize(), p.list, contentPadding = PaddingValues(bottom = 28.dp)) {
        item { if (p.spotlight.isNotEmpty()) OnArt { Spotlight(p, nav) } else Column(Modifier.statusBarsPadding().padding(start = Ui.side, end = FACE)) { Title("Home") } }
        if (p.views.isNotEmpty()) item { LazyRow(Modifier.padding(top = 18.dp), contentPadding = PaddingValues(horizontal = Ui.side), horizontalArrangement = Arrangement.spacedBy(8.dp)) { items(p.views, { it.id }) { v -> Chip(v.name, false) { nav.open(v) } } } }
        items(shelves, { it.name + it.view?.id + it.of }) { s -> Column { ShelfRow(s, nav) } }
        if (shelves.isEmpty()) item { Text(if (Server.admin) "Nothing here yet. Add folders with films in the server's settings." else if (p.views.isEmpty()) "No folders are shared with you yet. Ask the administrator of this server." else "Nothing here yet.", Modifier.padding(Ui.side), color = Ui.muted) }
        p.problem?.let { item { Text(it, Modifier.padding(Ui.side).tap { again++ }, color = Ui.negative) } }
    }
    val moved by remember { derivedStateOf { p.list.firstVisibleItemIndex > 0 || p.list.firstVisibleItemScrollOffset > 80 } }; TopShade(moved); LaunchedEffect(moved, p.spotlight.isEmpty()) { p.art = !moved && p.spotlight.isNotEmpty() }
}
@Composable
private fun Spotlight(p: HomePage, nav: Nav) {
    val all = p.spotlight; val c = LocalContext.current; val pages = rememberPagerState { all.size }; val f = LocalFrame.current
    // Where the window is low, the first row below must still be in sight
    val high = if (f.low) (f.height * 0.66f).coerceIn(230f, 300f).dp else if (f.narrow) (LocalConfiguration.current.screenHeightDp * 0.68f).coerceIn(300f, 620f).dp else (f.height * 0.56f).coerceIn(300f, 560f).dp
    val slides = remember { Slides(pages.currentPage) }; val scope = rememberCoroutineScope(); val owner = LocalLifecycleOwner.current
    // Zero when "Remove animations" is on in the phone's settings. Then nothing grows, fills or moves on by itself, as in the web app.
    val moving = scope.coroutineContext[MotionDurationScale]?.scaleFactor != 0f
    // As in the web app, it waits while a keyboard or a remote control points into it
    var held by remember { mutableStateOf(false) }
    val dragged by pages.interactionSource.collectIsDraggedAsState(); LaunchedEffect(dragged) { if (dragged) slides.restart() }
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
                if (held) continue
                slides.pass(passed)
                // Apart, so that a finger that stops the movement does not stop the time with it
                slides.next(all.size)?.let { n -> scope.launch(start = CoroutineStart.UNDISPATCHED) { pages.animateScrollToPage(n) } }
            }
        }
    }
    Box(Modifier.fillMaxWidth().height(high).onFocusChanged { held = it.hasFocus }) {
        HorizontalPager(pages, Modifier.fillMaxSize()) { n -> val i = all[n]
            Box(Modifier.fillMaxSize().clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, null) { nav.open(i) }) {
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
        if (all.size > 1) Row(Modifier.align(Alignment.BottomStart).padding(start = Ui.side - 3.dp).selectableGroup()) { all.forEachIndexed { n, i -> val here = n == pages.currentPage; val words = "${i.name}, ${n + 1} of ${all.size}"
            Box(Modifier.width(if (here) 50.dp else 34.dp).height(48.dp).semantics { contentDescription = words; selected = here }
                .tap(role = Role.Tab) { slides.tap(n); scope.launch { pages.animateScrollToPage(n) } }
                .drawBehind { val gap = 3.dp.toPx(); val at = Offset(gap, size.height - 16.dp.toPx()); val line = Size(size.width - 2 * gap, 4.dp.toPx()); val round = CornerRadius(line.height / 2)
                    drawRoundRect(Color(0x57FFFFFF), at, line, round)
                    val part = fill(n, pages.currentPage, if (slides.page == pages.currentPage) slides.time else 0L, moving)
                    if (part > 0f) clipRect(right = at.x + line.width * part) { drawRoundRect(Color.White, at, line, round) } }) } }
    }
}

private val sorts = listOf("Name" to "sortBy=SortName&sortOrder=Ascending", "Newest first" to "sortBy=DateCreated,SortName&sortOrder=Descending", "Year" to "sortBy=PremiereDate,ProductionYear,SortName&sortOrder=Descending", "Rating" to "sortBy=CommunityRating,SortName&sortOrder=Descending")
@Composable
fun Bar(title: String, nav: Nav, back: Boolean = true, more: @Composable RowScope.() -> Unit = {}) = Row(Modifier.fillMaxWidth().statusBarsPadding().height(60.dp).padding(start = if (back) 4.dp else Ui.side, end = Ui.side), verticalAlignment = Alignment.CenterVertically) { if (back) IconButton(Icons.back, "Back") { nav.back() }; Text(title, Modifier.weight(1f).semantics { heading() }, 20.sp, 700, lines = 1, tight = true); more() }
@Composable
private fun Posters(all: List<Item>, state: LazyGridState, nav: Nav, s: Selection? = null, foot: @Composable () -> Unit = {}) = LazyVerticalGrid(GridCells.Adaptive(if (LocalFrame.current.narrow) 104.dp else 124.dp), Modifier.fillMaxSize(), state, PaddingValues(start = Ui.side, end = Ui.side, top = 6.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(18.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
    items(all, { it.id }) { i -> Card(i, false, s = s) { nav.open(i) } }; item(span = { GridItemSpan(maxLineSpan) }) { foot() }
}
@Composable
fun Library(p: LibraryPage, nav: Nav) {
    val run = rememberCoroutineScope(); val view = p.view
    // A row's query says itself what is in it and in which order, so there is nothing to choose
    val which = if (view == null) p.query else "parentId=${view.id}&recursive=true&includeItemTypes=${kinds(view)}&${sorts[p.sort].second}${if (p.unwatched) "&filters=IsUnplayed" else ""}"
    val ask = "/Items?userId=${Server.userId}&$which&fields=PrimaryImageAspectRatio"
    var busy by remember { mutableStateOf(false) }; var again by remember { mutableIntStateOf(0) }
    val key = "library|$which"
    suspend fun part(fresh: Boolean) { if (busy) return; busy = true; try { p.load {
        // As many as were there, so that one keeps the place after marking
        val many = if (fresh && p.asked.startsWith(ask)) maxOf(90, p.all.size) else 90; val t = Kept.ticket()
        val o = still(key, { if (p.held) { p.all = emptyList(); p.total = -1 } }) { Server.get("$ask&startIndex=${if (fresh) 0 else p.all.size}&limit=$many") }; val got = items(o.optJSONArray("Items")); p.all = if (fresh) got else (p.all + got).distinctBy { it.id }; p.total = if (got.isEmpty() && !fresh) p.all.size else o.optInt("TotalRecordCount") ; p.asked = ask + Server.changes
        if (fresh) keepLibrary(t, key, got.take(90), p.total) } } finally { busy = false } }
    LaunchedEffect(ask, Server.changes, again) { p.restore(key) { p.fill(it, ask) }; if (p.asked != ask + Server.changes) { val other = !p.asked.startsWith(ask); busy = false; part(true); if (other) p.grid.scrollToItem(0) } }
    val near by remember { derivedStateOf { (p.grid.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) > p.all.size - 30 } }
    // Not while the page shows what was kept: the next part would be added to what may have changed
    LaunchedEffect(near, p.all.size, p.held) { if (near && !p.held && p.all.isNotEmpty() && p.all.size < p.total) part(false) }
    Column(Modifier.fillMaxSize()) {
        BackHandler(p.selection.on) { p.selection.end() }
        // All of them, also those further down that are not loaded yet
        if (p.selection.on) SelectionBar(p.selection) { run.launch { p.load { p.selection.all(Server.list(ask)) } } }
        else Bar(p.name, nav) { if (p.total > 0) { Text("${p.total}", color = Ui.faint); More(p.name, listOf(Option("Select", Icons.selectAll) { p.selection.begin() }), false) } }
        if (!p.selection.on && view != null) LazyRow(Modifier.padding(bottom = 12.dp), contentPadding = PaddingValues(horizontal = Ui.side), horizontalArrangement = Arrangement.spacedBy(8.dp)) { itemsIndexed(sorts) { n, s -> Chip(s.first, p.sort == n) { p.sort = n } }; item { Chip("Not watched", p.unwatched) { p.unwatched = !p.unwatched } } }
        val e = p.problem
        when { p.all.isNotEmpty() -> Posters(p.all, p.grid, nav, p.selection) { if (p.all.size < p.total) Box(Modifier.fillMaxWidth().padding(16.dp), Alignment.Center) { if (e != null) Text(e, Modifier.tap { if (p.held) again++ else run.launch { part(false) } }, color = Ui.negative) else Waiting(size = 26.dp) } else if (e != null) Text(e, Modifier.tap { again++; p.asked = ask + KEPT }, color = Ui.negative) }; e != null -> Problem(e) { again++ }; p.total == 0 -> Box(Modifier.fillMaxSize(), Alignment.Center) { Text(if (p.unwatched) "You have watched everything here." else if (view == null) "There is nothing here." else "This library is empty.", color = Ui.muted) }; else -> p.Nothing() }
    }
}
@Composable
fun Favourites(p: FavouritesPage, nav: Nav) {
    var again by remember { mutableIntStateOf(0) }
    LaunchedEffect(Server.changes, again) { if (p.seen != Server.changes || p.all == null) p.load { p.all = Server.list("/Items?userId=${Server.userId}&recursive=true&filters=IsFavorite&includeItemTypes=Movie,Series,Season,Episode&sortBy=SortName&limit=300"); p.seen = Server.changes } }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Box(Modifier.padding(start = Ui.side, end = FACE)) { Title("Favourites") }; val a = p.all; val e = p.problem
        when { a == null -> if (e != null) Problem(e) { again++ } else Center(); a.isEmpty() -> Text("Tap the heart on a film or a series to keep it here.", Modifier.padding(horizontal = Ui.side), color = Ui.muted); else -> Posters(a, p.grid, nav) }
    }
}
@Composable
fun Search(p: SearchPage, nav: Nav) {
    var again by remember { mutableIntStateOf(0) }
    LaunchedEffect(p.text, again) { val t = p.text.trim(); if (t.isEmpty()) { p.found = null; p.problem = null; return@LaunchedEffect }; delay(280); p.load { p.found = Server.list("/Items?userId=${Server.userId}&recursive=true&searchTerm=${code(t)}&includeItemTypes=Movie,Series,Episode&limit=60&fields=PrimaryImageAspectRatio") } }
    Column(Modifier.fillMaxSize().statusBarsPadding().imePadding()) {
        Column(Modifier.padding(horizontal = Ui.side).widthIn(max = FORM)) { Box(Modifier.padding(end = FACE - Ui.side)) { Title("Search") }; Field(p.text, "Films, series and episodes", icon = Icons.search, keys = KeyboardOptions(imeAction = ImeAction.Search)) { p.text = it } }
        val f = p.found; val e = p.problem
        if (e != null) Problem(e) { p.problem = null; again++ } else if (f != null && f.isEmpty()) Text("Nothing found for “${p.text.trim()}”.", Modifier.padding(Ui.side), color = Ui.muted)
        else if (f != null) LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) { val (ep, rest) = f.partition { it.isEpisode }
            listOf("Films" to rest.filter { it.type != "Series" }, "Series" to rest.filter { it.type == "Series" }, "Episodes" to ep).filter { it.second.isNotEmpty() }.forEach { (n, l) -> item(n) { Column { ShelfRow(Shelf(n, l, n == "Episodes"), nav) } } } }
    }
}

@Composable
fun Details(p: DetailsPage, nav: Nav) {
    val c = LocalContext.current; val run = rememberCoroutineScope(); var again by remember { mutableIntStateOf(0) }; var retry by remember { mutableIntStateOf(0) }; val u = "userId=${Server.userId}"
    LaunchedEffect(Server.changes, again) { p.restore(p.kept, p::fill); if (p.full && p.seen == Server.changes) return@LaunchedEffect; val t = Kept.ticket(); p.load {
        val i = item(still(p.kept, { if (p.old) p.item = null }) { Server.get("/Items/${p.id}?$u") }); p.item = i; p.full = true; p.seen = Server.changes
        if (i.type == "Series") p.next = Server.list("/Shows/NextUp?$u&seriesId=${i.id}&limit=1&enableResumable=true").firstOrNull()
        if (p.similar.isEmpty() || p.old) { p.similar = Server.list("/Items/${p.id}/Similar?$u&limit=12"); p.old = false }
        p.keep(t)
    }; p.unloaded = p.problem }
    // The episodes of the series, for its list and for the arrows on the page of an episode
    val series0 = p.item?.let { if (it.type == "Series") it.id else it.seriesId.ifEmpty { null } }
    LaunchedEffect(series0, Server.changes, retry) { p.restore(p.kept, p::fill); val s = series0 ?: return@LaunchedEffect; val t = Kept.ticket(); p.episodes {
        // The seasons come first: without them a series of many would pass for a series of one
        if (p.item?.type == "Series") p.seasons = seasonsInOrder(Server.list("/Shows/$s/Seasons?$u&fields=Overview"))
        allEpisodes(s).also { p.listed = t?.changes ?: -1 } }; p.unloaded = p.problem; p.keep(t) }
    // All of it again: a page that came only in part counts as fetched until it is told otherwise
    fun reload() { p.problem = null; p.lost = null; p.full = false; again++; retry++ }
    val i = p.item
    if (i == null) { Column { Bar("", nav); val e = p.problem; if (e != null) Problem(e) { again++ } else p.Nothing() }; return }
    val asking = rememberAsking(p)
    val f = LocalFrame.current; val high = if (i.backdrop == null && i.wide == null) 210.dp else (LocalConfiguration.current.screenHeightDp * 0.5f).coerceIn(if (f.low) 180f else 260f, 460f).dp
    val series = i.type == "Series"; val all = p.episodes; val what = if (!series) i else if (all == null) p.next else startOf(all, p.next)
    val done = if (series && all != null) all.isNotEmpty() && all.all { it.played } else i.played
    fun whole(on: Boolean) = asking.all(i.id, i.name, on, all) { true }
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
    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), p.list, contentPadding = PaddingValues(bottom = 32.dp)) {
            if (f.narrow) item { OnArt { Box(Modifier.fillMaxWidth().height(high)) { Picture(i.backdrop ?: i.wide, Modifier.fillMaxSize()); Box(Modifier.fillMaxSize().background(shade)); Column(Modifier.align(Alignment.BottomStart).padding(start = Ui.side, end = Ui.side, bottom = 14.dp)) { Name(i); Spacer(Modifier.height(10.dp)); Facts(i) }
                // A little above the middle, clear of the title
                Step(false, Modifier.align(BiasAlignment(-1f, -0.2f)).padding(start = 6.dp)); Step(true, Modifier.align(BiasAlignment(1f, -0.2f)).padding(end = 6.dp)) } } }
            // The poster, the name and all buttons side by side, as high as they need
            else item { OnArt { Box(Modifier.fillMaxWidth()) { Picture(i.backdrop ?: i.wide, Modifier.matchParentSize()); Box(Modifier.matchParentSize().background(shade))
                Row(Modifier.statusBarsPadding().padding(start = if (f.low) 62.dp else 24.dp, end = Ui.side, top = if (f.low) 10.dp else maxOf(60f, f.height * 0.16f).coerceAtMost(180f).dp, bottom = 16.dp), verticalAlignment = Alignment.Bottom) {
                    if (steps) { Step(false, Modifier.align(Alignment.CenterVertically)); Spacer(Modifier.width(14.dp)) }
                    if (!i.isEpisode || i.poster != null) { Box(Modifier.width(if (f.low) 132.dp else if (f.pair) 210.dp else 170.dp).aspectRatio(2f / 3).clip(Ui.media).background(Ui.raised)) { Picture(i.poster, Modifier.fillMaxSize()) { Text(i.name, Modifier.padding(10.dp), 14.sp, 600, Ui.muted, 4, TextAlign.Center) } }; Spacer(Modifier.width(if (f.low) 18.dp else 24.dp)) }
                    Column(Modifier.weight(1f)) { Name(i, !f.low, f.low); Spacer(Modifier.height(if (f.low) 6.dp else 10.dp)); Facts(i); if (i.isEpisode) Numbered(8.dp); Ways(Modifier.padding(top = 4.dp)); Spacer(Modifier.height(if (f.low) 12.dp else 18.dp)); Buttons({ Start(Modifier) }) { Small(); Marks(); Rest() } }
                    if (steps) { Spacer(Modifier.width(14.dp)); Step(true, Modifier.align(Alignment.CenterVertically)) }
                } } } }
            item { Column(Modifier.padding(horizontal = Ui.side).widthIn(max = 720.dp)) {
                if (f.narrow) { if (i.isEpisode) Numbered(14.dp); Ways(Modifier.padding(top = 4.dp)); Spacer(Modifier.height(if (steps) 6.dp else 18.dp)); Buttons({ Start(Modifier) }) { Small(); Marks(); Rest() } }
                p.problem?.takeIf { !series || it != p.lost }?.let { Text(it, Modifier.padding(top = 12.dp), 14.sp, color = Ui.negative)
                    if (it == p.unloaded) Button("Try again", Modifier.padding(top = 8.dp), main = false) { reload() } }
                if (p.said.isNotEmpty()) Text(p.said, Modifier.padding(top = 12.dp).semantics { liveRegion = LiveRegionMode.Polite }, 14.sp, color = Ui.positive, leading = 1.35f)
                if (i.tagline.isNotEmpty()) Text(i.tagline, Modifier.padding(top = 18.dp), 16.sp, 600)
                if (i.overview.isNotEmpty()) { var all by remember { mutableStateOf(false) }; Text(i.overview, Modifier.padding(top = 12.dp).tap(if (all) "Show less" else "Show all") { all = !all }, color = Ui.muted, lines = if (all) 100 else 4) }
                if (i.genres.isNotEmpty()) Text(i.genres.joinToString(", "), Modifier.padding(top = 12.dp), 14.sp, color = Ui.faint)
            } }
            if (series) {
                if (all == null) item { val lost = p.lost; if (lost != null) Problem(lost) { reload() } else Box(Modifier.fillMaxWidth().padding(30.dp), Alignment.Center) { Waiting() } }
                // One season needs no list of seasons
                else if (p.seasons.size > 1) { item { Spacer(Modifier.height(18.dp)) }; items(p.seasons, { it.id }) { x -> SeasonRow(x, of(all, x)) { nav.open(SeasonPage(i.id, x.id, x).also { to -> to.seasons = p.seasons; to.episodes = all; to.show = i; to.next = p.next }) } } }
                else if (all.isNotEmpty()) { item { Text("${all.count { it.played }} of ${all.size} watched", Modifier.padding(start = Ui.side, end = Ui.side, top = 22.dp, bottom = 4.dp), 14.sp, color = Ui.muted) }
                    episodeRows(all, p.selection, { x -> p.watched(x.id, !x.played) { it.id == x.id } }, { x, from -> play(c, x, from) }) { x -> nav.open(x) } }
            }
            if (i.people.isNotEmpty()) item { Column { Text("Cast and crew", Modifier.padding(start = Ui.side, top = 28.dp, bottom = 10.dp).semantics { heading() }, 19.sp, 700, tight = true)
                LazyRow(contentPadding = PaddingValues(horizontal = Ui.side), horizontalArrangement = Arrangement.spacedBy(10.dp)) { items(i.people.take(24)) { x -> Column(Modifier.width(148.dp).clip(Ui.media).background(Ui.surface).padding(12.dp)) { Text(x.name, size = 14.sp, weight = 600, lines = 1); Text(x.role.ifEmpty { " " }, size = 13.sp, color = Ui.faint, lines = 1) } } } } }
            if (p.similar.isNotEmpty()) item { Column { ShelfRow(Shelf("More like this", p.similar, false), nav) } }
        }
        val moved by remember { derivedStateOf { p.list.firstVisibleItemIndex > 0 || p.list.firstVisibleItemScrollOffset > 80 } }; val selecting = p.selection.on
        TopShade(moved); LaunchedEffect(moved, selecting) { p.art = !moved && !selecting }
        BackHandler(selecting) { p.selection.end() }
        if (selecting) SelectionBar(p.selection) { p.selection.all(all.orEmpty()) } else OnArt { Box(Modifier.statusBarsPadding().padding(6.dp)) { IconButton(Icons.back, "Back", ground = if (moved) Ui.raised else Color(0x99101215), place = 44.dp) { nav.back() } } }
    }
}
