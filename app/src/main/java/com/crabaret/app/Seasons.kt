package com.crabaret.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// ---- a season, and the rows of seasons and episodes

/** "1 episode", "8 episodes · 3 watched" */
fun tally(episodes: List<Item>): String { val n = episodes.size; val w = episodes.count { it.played }
    return "$n " + (if (n == 1) "episode" else "episodes") + if (w > 0 && w < n) "  ·  $w watched" else "" }
suspend fun allEpisodes(series: String) = inOrder(Server.list("/Shows/$series/Episodes?userId=${Server.userId}&isMissing=false&fields=Overview"))
/** The episodes of one season, in order */
fun of(all: List<Item>, season: Item) = all.filter { it.seasonId == season.id }

/** One season in the list on the page of a series */
@Composable
fun SeasonRow(s: Item, episodes: List<Item>?, does: () -> Unit) = Row(Modifier.widthIn(max = 860.dp).fillMaxWidth().tap(does = does).semantics(true) { }.padding(horizontal = Ui.side, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
    Box(Modifier.width(64.dp).aspectRatio(2f / 3).clip(Ui.media).background(Ui.raised)) { Picture(s.primary ?: s.seriesPoster, Modifier.fillMaxSize()) { Icon(Icons.screen, 24.dp, Ui.faint) } }
    Spacer(Modifier.width(14.dp))
    Column(Modifier.weight(1f)) {
        Text(s.name, weight = 600, lines = 2, leading = 1.3f)
        if (episodes != null) { val w = episodes.count { it.played }
            Text(tally(episodes), size = 13.sp, color = Ui.muted, leading = 1.35f)
            if (w > 0 && w < episodes.size) Box(Modifier.padding(top = 8.dp).widthIn(max = 200.dp).fillMaxWidth().height(4.dp).clip(Ui.pill).background(Ui.tonal)) { Box(Modifier.fillMaxWidth(w.toFloat() / episodes.size).fillMaxHeight().background(Ui.accent)) } }
    }
    if (episodes != null && episodes.isNotEmpty() && episodes.all { it.played }) { Spacer(Modifier.width(8.dp)); Icon(Icons.check, 20.dp, Ui.accent, "All watched") }
    Spacer(Modifier.width(8.dp)); Icon(Icons.next, 17.dp, Ui.faint)
}

/** A press opens the episode's page; the sign on the picture plays it at once */
fun LazyListScope.episodeRows(all: List<Item>, s: Selection, mark: (Item) -> Unit, play: (Item, Long) -> Unit, open: (Item) -> Unit) = items(all, { it.id }) { x -> Episode(x, s, { mark(x) }, { play(x, x.position) }) { open(x) } }

@Composable
private fun Episode(i: Item, s: Selection, mark: () -> Unit, play: () -> Unit, does: () -> Unit) = Row(Modifier.widthIn(max = 860.dp).fillMaxWidth()
    .then(if (s.on) Modifier.background(if (i.id in s.picked) Ui.tonal else Color.Transparent).toggleable(i.id in s.picked, role = Role.Checkbox) { s.toggle(i) } else Modifier.tap(held = { s.begin(i) }, does = does)).padding(horizontal = Ui.side, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
    Box(Modifier.width(if (LocalFrame.current.width < 400) 112.dp else 136.dp).aspectRatio(16f / 9).clip(Ui.media).background(Ui.raised)) { Picture(i.wide, Modifier.fillMaxSize()); OnArt {
        val words = if (i.position > 0) "Resume" else "Play"
        if (!s.on) Box(Modifier.align(Alignment.Center).hint(words).size(48.dp).tap(shape = Ui.pill, does = play).semantics { contentDescription = words }, Alignment.Center) { Box(Modifier.size(34.dp).clip(Ui.pill).background(Color(0x99101215)), Alignment.Center) { Icon(Icons.play, 17.dp) } }
        // The button beside it says it otherwise
        if (i.played && s.on) Box(Modifier.align(Alignment.TopEnd).padding(4.dp).size(18.dp).clip(Ui.pill).background(Color(0xCC0C0E10)), Alignment.Center) { Icon(Icons.check, 12.dp) }; Progress(i, Modifier.align(Alignment.BottomCenter)) } }
    Spacer(Modifier.width(14.dp)); Column(Modifier.weight(1f)) { Text((if (i.index >= 0) "${i.index}. " else "") + i.name, weight = 600, lines = 2, leading = 1.3f); val l = length(i.ticks); if (l.isNotEmpty()) Text(l, size = 13.sp, color = Ui.faint); if (i.overview.isNotEmpty()) Text(i.overview, size = 13.sp, color = Ui.muted, lines = 2, leading = 1.35f) }
    Spacer(Modifier.width(8.dp)); if (s.on) Box(Modifier.size(48.dp), Alignment.Center) { Pick(i.id in s.picked) } else Watched(i.played, row = true, does = mark)
}

/** The page of one season. It is shown at once with what the page before it knew. */
@Composable
fun SeasonScreen(p: SeasonPage, nav: Nav) {
    val c = LocalContext.current; var again by remember { mutableIntStateOf(0) }; val f = LocalFrame.current
    LaunchedEffect(Server.changes, again) { p.restore(p.kept, p::fill); if (p.full && p.seen == Server.changes) return@LaunchedEffect; val now = Server.changes; val t = Kept.ticket(); p.refresh({ p.item != null && p.episodes != null }) { still(p.kept, { if (p.old) { p.item = null; p.episodes = null } }) {
        val u = "userId=${Server.userId}"; val seasons = p.unmarked { seasonsInOrder(Server.list("/Shows/${p.series}/Seasons?$u&fields=Overview")) }
        p.seasons = seasons; p.item = seasons.firstOrNull { it.id == p.id } ?: throw ServerError(404, "")
        p.episodes = p.unmarked { allEpisodes(p.series) }
        if (p.show == null || p.old) p.show = item(Server.get("/Items/${p.series}?$u"))
        p.next = Server.list("/Shows/NextUp?$u&seriesId=${p.series}&limit=1&enableResumable=true").firstOrNull()
        p.full = true; p.seen = now; p.old = false
        p.keep(t)
    } } }
    val s = p.item; val all = p.episodes
    if (s == null || all == null) { Column { Bar("", nav); val e = p.problem; if (e != null) Problem(e) { again++ } else p.Waits() }; return }
    val mine = of(all, s); val what = startOf(mine, p.next); val show = p.show
    val asking = rememberAsking(p)
    val n = p.seasons.indexOfFirst { it.id == p.id }; val before = p.seasons.getOrNull(n - 1); val after = if (n < 0) null else p.seasons.getOrNull(n + 1)
    /** Another season takes the place of this one, so Back goes to where the person came from */
    fun go(to: Item) { if (to.id != p.id) nav.swap(SeasonPage(p.series, to.id, to).also { it.seasons = p.seasons; it.episodes = p.episodes; it.show = p.show; it.next = p.next }) }
    // The seasons beside this one stand at both sides of the cover, always at the same height
    val steps = p.seasons.size > 1; val wide = if (f.low || f.width < 400) 88.dp else if (f.narrow) 100.dp else 150.dp; val high = wide * 1.5f
    @Composable
    fun Step(next: Boolean) { val to = if (next) after else before; if (steps) Box(Modifier.height(high), Alignment.Center) { Beside(next, "season", go = to?.let { { go(it) } }) } }
    val line = notice(p.stale, true)
    UnderNotice(line, { p.full = false; again++ }) {
    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), p.list, contentPadding = PaddingValues(bottom = 32.dp)) {
            item { OnArt { Box(Modifier.fillMaxWidth().background(Ui.raised)) { Picture(show?.backdrop ?: s.backdrop ?: show?.wide, Modifier.matchParentSize()); Box(Modifier.matchParentSize().background(shade))
                Row(Modifier.statusBarsPadding().padding(start = if (steps) 4.dp else Ui.side, end = if (steps) 4.dp else Ui.side, top = if (f.low) 56.dp else 84.dp, bottom = 14.dp).widthIn(max = 760.dp)) {
                    Step(false); if (steps) Spacer(Modifier.width(4.dp))
                    Box(Modifier.width(wide).height(high).clip(Ui.media).background(Ui.raised)) { Picture(s.primary ?: s.seriesPoster, Modifier.fillMaxSize()) { Icon(Icons.screen, 30.dp, Ui.faint) } }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f).heightIn(min = high), Arrangement.Center) {
                        Box(Modifier.heightIn(min = 48.dp).tap("Go to the series") { nav.open(DetailsPage(p.series, show)) }, Alignment.CenterStart) { Text(s.seriesName.ifEmpty { show?.name.orEmpty() }, weight = 700, color = Ui.accent, lines = 2, leading = 1.3f) }
                        Text(s.name, Modifier.semantics { heading() }, 26.sp, 800, leading = 1.15f, tight = true)
                        val year = s.year.takeIf { it > 0 } ?: mine.firstOrNull { it.year > 0 }?.year
                        Text(listOfNotNull(year?.toString(), "${mine.size} " + if (mine.size == 1) "episode" else "episodes", length(mine.sumOf { it.ticks }).ifEmpty { null }).joinToString("  ·  "), Modifier.padding(top = 6.dp), 14.sp, color = Ui.muted, leading = 1.4f)
                        Text("${mine.count { it.played }} of ${mine.size} watched", size = 14.sp, color = Ui.muted, leading = 1.4f)
                    }
                    Step(true)
                } } } }
            item { Column(Modifier.padding(horizontal = Ui.side).widthIn(max = 720.dp)) {
                val done = mine.isNotEmpty() && mine.all { it.played }
                @Composable
                fun Rest() {
                    IconButton(if (s.favorite) Icons.heartOn else Icons.heart, if (s.favorite) "Remove from favourites" else "Add to favourites", ground = Ui.tonal, color = if (s.favorite) Ui.negative else Ui.text) { p.favourite(!s.favorite) }
                    Watched(done, "season") { asking.all(s.id, s.name, !done, mine) { it.seasonId == s.id } }
                    More(s.name, listOfNotNull(
                        if (mine.isNotEmpty()) Option("Select", Icons.selectAll) { p.selection.begin() } else null,
                        if (!done && mine.any { it.played || it.position > 0 }) Option("Mark season as not watched", Icons.uncheck) { asking.all(s.id, s.name, false, mine) { it.seasonId == s.id } } else null,
                        what?.let { w -> Option("Open in another app", Icons.outside) { Outside.open(c, w, w.position) } }))
                }
                Spacer(Modifier.height(14.dp)); Buttons({ if (what != null) PlayButton(what, number = true) { play(c, what, it) } }) { Rest() }
                p.problem?.let { Text(it, Modifier.padding(top = 12.dp), 14.sp, color = Ui.negative) }
                if (s.overview.isNotEmpty() && s.overview != show?.overview) { var open by remember { mutableStateOf(false) }; Text(s.overview, Modifier.padding(top = 16.dp).tap(if (open) "Show less" else "Show all") { open = !open }, color = Ui.muted, lines = if (open) 100 else 4) }
                Spacer(Modifier.height(12.dp))
            } }
            episodeRows(mine, p.selection, { x -> p.watched(x.id, !x.played) { it.id == x.id } }, { x, from -> play(c, x, from) }) { x -> nav.open(x) }
        }
        val moved by remember { derivedStateOf { p.list.firstVisibleItemIndex > 0 || p.list.firstVisibleItemScrollOffset > 80 } }; val selecting = p.selection.on
        if (line == null) TopShade(moved); LaunchedEffect(moved, selecting, line == null) { p.art = line == null && !moved && !selecting }
        BackHandler(selecting) { p.selection.end() }
        if (selecting) SelectionBar(p.selection) { p.selection.all(mine) } else OnArt { Box(Modifier.statusBarsPadding().padding(6.dp)) { IconButton(Icons.back, "Back", ground = if (moved) Ui.raised else Color(0x99101215), place = 44.dp) { nav.back() } } }
    }
    }
}
