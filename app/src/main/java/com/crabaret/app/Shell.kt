package com.crabaret.app

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.coroutineScope
import java.io.IOException
import kotlin.math.roundToInt

// ---- how wide the window is

/** NARROW: a bar below. MIDDLE: a slim rail on the left. WIDE: a sidebar with the names beside the icons. */
enum class Room { NARROW, MIDDLE, WIDE }
/** The window of the app in dp. All that depends on its size is decided here, and by the width: a phone on its side, a tablet and half a screen are the same thing when they are equally wide. */
data class Frame(val width: Float, val height: Float) {
    val room get() = when { width < 600 -> Room.NARROW; width < 1200 -> Room.MIDDLE; else -> Room.WIDE }
    val narrow get() = room == Room.NARROW
    /** There is room for a list beside its page, as in the settings */
    val pair get() = width >= 840
    /** So low, as a phone on its side is, that a large picture would push everything else out of sight */
    val low get() = height < 480
}
val LocalFrame = compositionLocalOf { Frame(400f, 800f) }
/** Around everything in a window: says how large it is, and shows the names of buttons that are held */
@Composable
fun Framed(content: @Composable () -> Unit) = BoxWithConstraints(Modifier.fillMaxSize()) { CompositionLocalProvider(LocalFrame provides Frame(maxWidth.value, maxHeight.value)) { content(); Hints(maxWidth) } }
/** A main button: all of the width in a narrow window, else as wide as its words */
@Composable
fun Modifier.broad() = if (LocalFrame.current.narrow) fillMaxWidth() else widthIn(min = 200.dp)
/** Lines longer than this are hard to read, and a switch far away from its words is hard to follow */
val FORM = 640.dp

// ---- the frame around the pages

private class Way(val name: String, val off: ImageVector, val on: ImageVector)
private val ways by lazy { listOf(Way("Home", Icons.home, Icons.homeOn), Way("Libraries", Icons.library, Icons.libraryOn), Way("Search", Icons.search, Icons.search), Way("Favourites", Icons.heart, Icons.heartOn)) }

/** What the avatar opens; it outlives a change of the window's size */
class Account { var open by mutableStateOf(false); var ask by mutableStateOf("") }

@Composable
fun Shell(nav: Nav, page: @Composable () -> Unit) { val f = LocalFrame.current; val a = remember { Account() }
    // On a screen of its own the ways through the app are not there
    val whole = nav.whole; val bar = f.narrow && !whole; val rail = !f.narrow && !whole
    Row(Modifier.fillMaxSize()) {
        if (rail) Rail(nav, a, f.room == Room.WIDE, darkStrip(nav.page.art, dark()))
        Column(Modifier.weight(1f).windowInsetsPadding(WindowInsets.safeDrawing.only(if (rail) WindowInsetsSides.End else WindowInsetsSides.Horizontal))) {
            Box(Modifier.weight(1f).consumeWindowInsets(WindowInsets.navigationBars).then(if (bar) Modifier.consumeWindowInsets(PaddingValues(bottom = 60.dp)) else Modifier)) {
                // Before the page, so that it is reached first; it stays where it is when the page moves
                if (bar && !nav.deep) Box(Modifier.zIndex(1f).align(Alignment.TopEnd).statusBarsPadding().padding(top = 8.dp, end = 8.dp)) { Avatar(nav, a, true) }
                page()
            }
            if (!whole) { MarkedNote(); Unshown(nav); Notes(nav) }
            if (bar) Below(nav) else Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
        }
    }
    when (a.ask) {
        "out" -> Sure("Sign out", "To come back you need your username and password.", "Sign out", { a.ask = "" }) { Server.signOut() }
        "switch" -> Sure("Switch server", "This signs you out of ${Server.name}. Then you can choose another server.", "Switch server", { a.ask = "" }) { Server.leave() }
    }
}
@Composable
private fun Unshown(nav: Nav) { if (!nav.unshown) return
    LaunchedEffect(Unit) { delay(5000); nav.unshown = false }
    Strip(stringResource(R.string.cannot_show), "", {}) { nav.unshown = false }
}
/** Names under icons grow with the letters of the phone, but only as far as there is room */
@Composable
private fun small(most: Dp) = with(LocalDensity.current) { minOf(11.sp.toDp(), most).toSp() }
@Composable
private fun Below(nav: Nav) = Row(Modifier.fillMaxWidth().background(Ui.surface).navigationBarsPadding().heightIn(min = 60.dp), verticalAlignment = Alignment.CenterVertically) {
    ways.forEachIndexed { n, w -> val here = n == nav.tab
        Column(Modifier.weight(1f).heightIn(min = 60.dp).tap { nav.choose(n) }.semantics { selected = here }, Arrangement.Center, Alignment.CenterHorizontally) {
            Icon(if (here) w.on else w.off, 23.dp, if (here) Ui.text else Ui.faint); Spacer(Modifier.height(3.dp)); Text(w.name, size = small(18.dp), weight = 600, lines = 1, color = if (here) Ui.text else Ui.faint, leading = 1.2f)
        } } }
/** The clock and the icons have one colour across the whole window, white while a dark picture reaches up behind them ([art]).
 *  Beside such a picture the rail of a light theme would be white under them, so its top is made dark as well. */
fun darkStrip(art: Boolean, dark: Boolean) = art && !dark
@Composable
private fun Rail(nav: Nav, a: Account, wide: Boolean, strip: Boolean) = Column(Modifier.fillMaxHeight().background(Ui.surface).topStrip(strip, WindowInsets.statusBars, Dark.ground).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Start + WindowInsetsSides.Vertical)).width(if (wide) 232.dp else 84.dp).verticalScroll(rememberScrollState()).padding(horizontal = if (wide) 12.dp else 6.dp, vertical = 8.dp), horizontalAlignment = if (wide) Alignment.Start else Alignment.CenterHorizontally) {
    Avatar(nav, a, false, wide); Spacer(Modifier.height(if (wide) 14.dp else 6.dp))
    ways.forEachIndexed { n, w -> val here = n == nav.tab; val c = if (here) Ui.text else Ui.faint; val does = { nav.choose(n) }
        if (wide) Row(Modifier.padding(vertical = 2.dp).fillMaxWidth().heightIn(min = 48.dp).tap(does = does).clip(Ui.media).background(if (here) Ui.tonal else Color.Transparent).padding(horizontal = 14.dp).semantics { selected = here }, verticalAlignment = Alignment.CenterVertically) { Icon(if (here) w.on else w.off, 23.dp, c); Spacer(Modifier.width(16.dp)); Text(w.name, weight = 600, lines = 1, color = if (here) Ui.text else Ui.muted) }
        else Column(Modifier.fillMaxWidth().height(62.dp).hint(w.name).tap(does = does).semantics { selected = here }, Arrangement.Center, Alignment.CenterHorizontally) {
            Box(Modifier.size(52.dp, 30.dp).clip(Ui.pill).background(if (here) Ui.tonal else Color.Transparent), Alignment.Center) { Icon(if (here) w.on else w.off, 23.dp, c) }; Spacer(Modifier.height(3.dp)); Text(w.name, size = small(13.dp), weight = 600, lines = 1, color = c, leading = 1.2f) }
    }
}

/** A strip behind the status bar */
private fun Modifier.topStrip(on: Boolean, bars: WindowInsets, color: Color) = if (!on) this else drawBehind { drawRect(color, size = Size(size.width, bars.getTop(this).toFloat())) }

// ---- the person

/** Their picture, or the first letter of their name */
@Composable
fun Face(size: Dp) = Box(Modifier.size(size).clip(Ui.pill).background(Ui.raised).background(Ui.tonal).clearAndSetSemantics { }, Alignment.Center) { val tag = Server.me?.text("PrimaryImageTag").orEmpty()
    Picture(if (tag.isEmpty()) null else "/UserImage?userId=${Server.userId}&tag=${code(tag)}", Modifier.fillMaxSize()) { Text(initial(Server.shown), size = with(LocalDensity.current) { (size * 0.44f).toSp() }, weight = 700, leading = 1.1f) } }
fun initial(name: String) = name.trim().let { if (it.isEmpty()) "?" else it.substring(0, it.offsetByCodePoints(0, 1)).uppercase() }
/** A newer version of the app is there */
@Composable
fun Mark(modifier: Modifier = Modifier, edge: Color = Ui.surface) = Box(modifier.size(13.dp).clip(Ui.pill).background(edge).padding(2.dp).clip(Ui.pill).background(Ui.accent))

/** [art]: it stands over pictures, on a dark round of its own */
@Composable
private fun Avatar(nav: Nav, a: Account, art: Boolean, wide: Boolean = false) { val new = Updates.word.isNotEmpty(); val words = "Account menu" + if (new) ", ${Updates.word}" else ""
    @Composable
    fun Round() = Box(Modifier.size(48.dp), Alignment.Center) { if (art) Box(Modifier.size(44.dp).clip(Ui.pill).background(Color(0x80060709))); if (art) OnArt { Face(36.dp) } else Face(38.dp); if (new) Mark(Modifier.align(Alignment.TopEnd).padding(top = 2.dp, end = 2.dp)) }
    Box { if (wide) Row(Modifier.fillMaxWidth().tap { a.open = true }.semantics(true) { contentDescription = "$words. ${Server.shown}, ${Server.name}" }, verticalAlignment = Alignment.CenterVertically) { Round(); Spacer(Modifier.width(10.dp)); Column(Modifier.clearAndSetSemantics { }) { Text(Server.shown, weight = 700, lines = 1, leading = 1.3f); Text(Server.name, size = 13.sp, color = Ui.muted, lines = 1, leading = 1.35f) } }
        else Box(Modifier.hint("Account menu").tap(shape = Ui.pill) { a.open = true }.semantics(true) { contentDescription = words }) { Round() }
        if (a.open) Menu(nav, a, !art && !wide) }
}
/** Below the avatar, or [beside] it. It never leaves the window. */
private class Near(val beside: Boolean, val gap: Int) : PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset { val b = anchorBounds; val s = popupContentSize
        val x = if (beside) b.right + gap else if (b.center.x > windowSize.width / 2) b.right - s.width else b.left; val y = if (beside) b.top else b.bottom + gap
        return IntOffset(x.coerceIn(gap, maxOf(gap, windowSize.width - s.width - gap)), y.coerceIn(gap, maxOf(gap, windowSize.height - s.height - gap))) } }
@Composable
private fun Menu(nav: Nav, a: Account, beside: Boolean) { val gap = with(LocalDensity.current) { 6.dp.roundToPx() }
    androidx.compose.ui.window.Popup(remember(beside, gap) { Near(beside, gap) }, { a.open = false }, PopupProperties(focusable = true)) {
        Column(Modifier.widthIn(min = 250.dp, max = 320.dp).width(IntrinsicSize.Max).clip(Ui.panel).background(Ui.raised).verticalScroll(rememberScrollState()).padding(vertical = 8.dp)) {
            Row(Modifier.padding(start = 16.dp, end = 20.dp, top = 8.dp, bottom = 12.dp).semantics(true) { }, verticalAlignment = Alignment.CenterVertically) { Face(44.dp); Spacer(Modifier.width(12.dp)); Column { Text(Server.shown, Modifier.semantics { heading() }, 16.sp, 700, lines = 1, leading = 1.3f); Text(Server.name + if (Server.admin) "  ·  Administrator" else "", size = 13.sp, color = Ui.muted, lines = 2, leading = 1.35f) } }
            Break(); Spacer(Modifier.height(6.dp))
            Act("My account", Icons.person) { a.open = false; nav.settings(Section.Profile) }
            Act("Settings", Icons.gear, Updates.word) { a.open = false; nav.settings() }
            Spacer(Modifier.height(6.dp)); Break(); Spacer(Modifier.height(6.dp))
            Act("Switch server", Icons.server) { a.open = false; a.ask = "switch" }
            Act("Sign out", Icons.leave) { a.open = false; a.ask = "out" }
        } } }
@Composable
private fun Break() = Box(Modifier.fillMaxWidth().height(1.dp).background(Ui.line))
@Composable
private fun Act(s: String, icon: ImageVector, new: String = "", does: () -> Unit) = Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).tap(does = does).padding(start = 18.dp, end = 20.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
    Icon(icon, 21.dp, Ui.muted); Spacer(Modifier.width(16.dp)); Column(Modifier.weight(1f)) { Text(s, weight = 500, lines = 1, leading = 1.3f); if (new.isNotEmpty()) Text(new, size = 13.sp, color = Ui.accent, leading = 1.35f) }; if (new.isNotEmpty()) { Spacer(Modifier.width(10.dp)); Mark(edge = Ui.raised) } }

// ---- the names of buttons

/** The one button that is held. Its name is drawn over everything else; nobody hears it twice, since a screen reader says the name of the button itself. */
object Hint { var name by mutableStateOf<String?>(null); internal set; internal var at by mutableStateOf(Rect.Zero) }
/** Holding shows the name of a button that has only an icon. Letting go then does not press it. */
@Composable
fun Modifier.hint(words: String): Modifier { val name by rememberUpdatedState(words); val feel = LocalHapticFeedback.current; val place = remember { arrayOfNulls<LayoutCoordinates>(1) }
    return onGloballyPositioned { place[0] = it }.pointerInput(Unit) { awaitEachGesture {
        val from = awaitFirstDown(false, PointerEventPass.Initial).position
        val gone = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) { while (true) { val e = awaitPointerEvent(PointerEventPass.Initial); if (e.changes.none { it.pressed } || e.changes.any { (it.position - from).getDistance() > viewConfiguration.touchSlop }) break } }
        if (gone != null) return@awaitEachGesture
        val at = place[0]?.takeIf { it.isAttached }?.boundsInRoot() ?: return@awaitEachGesture
        try { Hint.at = at; Hint.name = name; feel.performHapticFeedback(HapticFeedbackType.LongPress)
            // Whatever the finger does now belongs to the name, so the button below never hears that it was let go
            do { val e = awaitPointerEvent(PointerEventPass.Initial); e.changes.forEach { it.consume() } } while (e.changes.any { it.pressed })
        } finally { Hint.name = null }
    } } }
@Composable
private fun Hints(wide: Dp) { val s = Hint.name ?: return; val at = Hint.at
    Layout({ Box(Modifier.widthIn(max = minOf(wide - 32.dp, 320.dp)).clip(Ui.small).background(Color(0xF2F4F5F7)).padding(horizontal = 12.dp, vertical = 8.dp).clearAndSetSemantics { }) { Text(s, size = 14.sp, weight = 600, color = Color(0xFF0B0C0E), leading = 1.3f) } }, Modifier.fillMaxSize()) { m, c ->
        val b = m[0].measure(c.copy(minWidth = 0, minHeight = 0)); val rim = 8.dp.roundToPx()
        layout(c.maxWidth, c.maxHeight) { val above = (at.top - b.height - rim).roundToInt()
            b.place((at.center.x - b.width / 2).roundToInt().coerceIn(rim, maxOf(rim, c.maxWidth - b.width - rim)), if (above >= rim) above else (at.bottom + rim * 2).roundToInt()) } } }

// ---- rows with lines between them

/** One below the other on a panel, with a thin line between two that can be seen. Rows that are not there, or are empty, get none. */
@Composable
fun Rows(modifier: Modifier = Modifier, content: @Composable () -> Unit) { val line = Ui.line; var lines by remember { mutableStateOf(emptyList<Int>()) }
    Layout(content, modifier.fillMaxWidth().clip(Ui.panel).background(Ui.surface).drawWithContent { drawContent(); lines.forEach { drawRect(line, Offset(0f, it.toFloat()), Size(size.width, 1.dp.toPx())) } }) { all, c ->
        val rows = all.map { it.measure(c.copy(minHeight = 0, maxHeight = androidx.compose.ui.unit.Constraints.Infinity)) }.filter { it.height > 0 }
        val tops = rows.runningFold(0) { y, r -> y + r.height }; lines = tops.drop(1).dropLast(1)
        layout(c.maxWidth, c.constrainHeight(tops.last())) { rows.forEachIndexed { n, r -> r.place(0, tops[n]) } } } }

// ---- all libraries

/** For each kind of library */
private fun icon(collection: String) = when (collection) { "movies" -> Icons.film; "tvshows" -> Icons.screen; "homevideos" -> Icons.home; "musicvideos" -> Icons.music; "" -> Icons.library; else -> Icons.folder }

class LibrariesPage : Page() { var all by mutableStateOf<List<Item>?>(null); var asked = 0L; var library = -1
    /** For a library without a picture: the scenery of one of its titles */
    val scenes = mutableStateMapOf<String, Art>() }
@Composable
fun Libraries(p: LibrariesPage, nav: Nav) { var again by remember { mutableIntStateOf(0) }
    LaunchedEffect(Server.changes, again) { p.restore("libraries", p::fill); if (p.seen == Server.changes && p.all != null && again == 0) return@LaunchedEffect
        val t = Kept.ticket()
        p.refresh({ p.all != null }) { val views = Server.list("/UserViews?userId=${Server.userId}"); Kept.folders(t, views.map { it.id }); val all = libraries(views); p.all = all; p.seen = Server.changes
            if (p.library != Server.library || SystemClock.elapsedRealtime() - p.asked > 300_000) coroutineScope { all.filter { it.primary == null && it.wide == null }.map { v -> async {
                try { Server.list("/Items?userId=${Server.userId}&${scene(v)}").firstOrNull()?.let { if (v.ofVideos) it.wide else it.backdrop }?.let { p.scenes[v.id] = it } } catch (_: IOException) {} } }.awaitAll(); p.library = Server.library; p.asked = SystemClock.elapsedRealtime() }
            p.keep(t) } }
    Column(Modifier.fillMaxSize().statusBarsPadding()) { val a = p.all; val e = p.problem
        Box(Modifier.padding(start = Ui.side, end = FACE)) { Title("Libraries") }
        NoticeLine(notice(p.stale ?: e, a != null), { p.seen = -1; again++ })
        when { a == null -> if (e != null) Problem(e) { again++ } else p.Waits()
            a.isEmpty() -> Text(if (Server.admin) "No libraries yet. Add folders with films in the server's settings." else "No folders are shared with you yet. Ask the administrator of this server.", Modifier.padding(horizontal = Ui.side), color = Ui.muted)
            else -> LazyVerticalGrid(GridCells.Adaptive(if (LocalFrame.current.narrow) 160.dp else 220.dp), Modifier.fillMaxSize(), p.grid, PaddingValues(start = Ui.side, end = Ui.side, top = 6.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(18.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(a, { it.id }) { v -> Column(Modifier.tap { nav.open(v) }) {
                    Box(Modifier.fillMaxWidth().aspectRatio(16f / 9).clip(Ui.media).background(Ui.raised)) { Picture(v.primary ?: v.wide ?: p.scenes[v.id], Modifier.fillMaxSize()) { Icon(icon(v.collection), 38.dp, Ui.faint) } }
                    Spacer(Modifier.height(8.dp)); Text(v.name, size = 16.sp, weight = 600, lines = 2, leading = 1.3f) } } } }
    } }
