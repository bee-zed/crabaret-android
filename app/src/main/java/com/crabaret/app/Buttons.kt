package com.crabaret.app

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import kotlin.math.abs
import kotlin.math.roundToInt

// ---- which buttons stand under the film

/** [key]: what is kept on the phone. A key never changes, or the place somebody chose for the button is lost. */
class Knob(val key: String, val name: String, val icon: ImageVector, val front: Boolean = false)
/** Every button that can be moved, in the order they have at first. [Knob.front]: under the film; the others under "More". */
val knobs by lazy { listOf(Knob("words", "Subtitles", Icons.words, true), Knob("sound", "Audio track", Icons.music, true), Knob("quality", "Quality", Icons.quality, true), Knob("turn", "Turn the picture", Icons.turn, true), Knob("lock", "Lock", Icons.lock, true),
    Knob("speed", "Speed", Icons.speed), Knob("chapters", "Chapters", Icons.chapters), Knob("sleep", "Sleep timer", Icons.moon), Knob("heart", "Favourite", Icons.heart), Knob("window", "Small window", Icons.window), Knob("full", "Full screen", Icons.full), Knob("zoom", "Zoom to fill", Icons.zoom), Knob("settings", "Settings", Icons.gear)) }

/** The buttons under the film, and those under "More", each in order */
data class Places(val shown: List<String>, val more: List<String>) {
    override fun toString() = shown.joinToString(",") + "|" + more.joinToString(",")
    private val all get() = shown + LINE + more
    /** One place further down ([by] 1) or up (-1). Over the line between the two lists it goes from one to the other. */
    fun move(key: String, by: Int): Places { val l = all.toMutableList(); val i = l.indexOf(key); if (i < 0) return this; val to = (i + by).coerceIn(0, l.size - 1); l.removeAt(i); l.add(to, key); val n = l.indexOf(LINE); return Places(l.take(n), l.drop(n + 1)) }
    /** To the other list: at its near end */
    fun swap(key: String) = if (key in shown) Places(shown - key, listOf(key) + more) else Places(shown + key, more - key)
    companion object {
        const val LINE = "|"
        /** What was kept, brought up to date: names nobody knows are left out, and a button that is new comes after the one it stands behind at first */
        fun of(kept: String, first: Places): Places {
            if (LINE !in kept) return first
            val known = first.shown + first.more; val seen = mutableSetOf<String>()
            fun read(s: String) = s.split(",").filter { it in known && seen.add(it) }.toMutableList()
            val a = read(kept.substringBefore(LINE)); val b = read(kept.substringAfter(LINE))
            for ((l, own) in listOf(a to first.shown, b to first.more)) own.forEachIndexed { n, k -> if (seen.add(k)) l.add(own.take(n).lastOrNull { it in l }?.let { l.indexOf(it) + 1 } ?: 0, k) }
            return Places(a, b)
        }
    }
}
val firstPlaces by lazy { knobs.partition { it.front }.let { (a, b) -> Places(a.map { it.key }, b.map { it.key }) } }
/** How many buttons of this width fit beside "More". The rest goes under it, the last ones first. */
fun fits(room: Float, each: Float) = maxOf(0, (room / each).toInt() - 1)

// ---- jumps of ten seconds

/** Quick jumps to one side, added up to one. [from]: where the film was before the first; [to]: where it goes; [stuck]: there is nothing further that way. */
data class Hop(val on: Boolean, val from: Long, val to: Long, val stuck: Boolean, val turn: Int) {
    /** The way really gone, which is shorter near the beginning and the end */
    val words get() = if (stuck) (if (on) "End" else "Start") else (if (on) "+" else "−") + "$seconds s"
    val spoken get() = if (stuck) (if (on) "End" else "Start") else "$seconds seconds " + if (on) "forward" else "back"
    private val seconds get() = (abs(to - from) / 1000f).roundToInt()
}
/** [before]: the jump that can still be seen; [at]: where the film is now; [last]: as far as a jump may go */
fun hop(before: Hop?, on: Boolean, at: Long, last: Long, by: Long = 10_000): Hop { val b = before?.takeIf { it.on == on }; val here = b?.to ?: at; val to = (here + if (on) by else -by).coerceIn(0, maxOf(last, 0)).let { if (on) maxOf(it, here) else minOf(it, here) }
    return Hop(on, b?.from ?: at, to, abs(to - here) < 500, (before?.turn ?: 0) + 1) }

// ---- the page where they are moved

@Composable
fun Buttons(p: SettingPage) {
    val now = Device.places; var held by remember { mutableStateOf<String?>(null) }; var off by remember { mutableFloatStateOf(0f) }; var menu by remember { mutableStateOf<String?>(null) }; var told by remember { mutableStateOf("") }
    val tall = remember { mutableMapOf<String, Int>() }; val tops = remember { mutableMapOf<String, Float>() }; val named = knobs.associateBy { it.key }
    fun place(k: String) = Device.places.let { l -> if (k in l.shown) "Shown, ${l.shown.indexOf(k) + 1} of ${l.shown.size}" else "In More, ${l.more.indexOf(k) + 1} of ${l.more.size}" }
    fun put(k: String, to: Places) { Device.places(to); told = "${named[k]!!.name}: ${place(k)}" }
    /** The finger has passed the middle of a neighbour: the two change places */
    fun settle(k: String) { while (true) { val l = Device.places.let { it.shown + Places.LINE + it.more }; val i = l.indexOf(k)
        val after = l.getOrNull(i + 1)?.let { tall[it] }; val before = l.getOrNull(i - 1)?.let { tall[it] }
        if (after != null && off > after / 2f) { Device.places(Device.places.move(k, 1)); off -= after } else if (before != null && off < -before / 2f) { Device.places(Device.places.move(k, -1)); off += before } else return } }
    // Near the edge of the page the list goes on under the finger
    LaunchedEffect(held) { val k = held ?: return@LaunchedEffect; while (true) { withFrameMillis { }; val top = (tops[k] ?: continue) + off; val h = tall[k] ?: continue; val step = if (top < p.top + h / 2) -h / 7f else if (top + h > p.bottom - h / 2) h / 7f else 0f
        if (step != 0f) { val gone = p.scroll.dispatchRawDelta(step); if (gone != 0f) { off += gone; settle(k) } } } }
    Text("Drag a button to move it, or use its menu. When the picture is too narrow for all of them, the last ones go into More. A button with nothing to do, such as Chapters in a film without any, stays hidden.", Modifier.padding(top = 4.dp), color = Ui.muted, leading = 1.4f)
    Text("Shown", Modifier.padding(top = 24.dp, bottom = 10.dp).semantics { heading() }, 17.sp, 700, leading = 1.25f)
    Column(Modifier.zIndex(1f).fillMaxWidth()) {
        if (now.shown.isEmpty()) Text("Only More stands under the film.", Modifier.padding(bottom = 8.dp), color = Ui.faint)
        (now.shown + Places.LINE + now.more).forEach { k -> key(k) {
            val b = named[k]
            if (b == null) Box(Modifier.onSizeChanged { tall[k] = it.height }.fillMaxWidth().padding(top = 24.dp, bottom = 10.dp)) { Text("In More", Modifier.semantics { heading() }, 17.sp, 700, leading = 1.25f) }
            else { val up = held == k; val inside = k in now.shown; val list = if (inside) now.shown else now.more; val n = list.indexOf(k)
                val acts = listOfNotNull(("Move up" to { put(k, Device.places.move(k, -1)) }).takeIf { n > 0 }, ("Move down" to { put(k, Device.places.move(k, 1)) }).takeIf { n < list.size - 1 }, (if (inside) "Put in More" else "Show under the film") to { put(k, Device.places.swap(k)) })
                Row(Modifier.zIndex(if (up) 1f else 0f).onGloballyPositioned { tops[k] = it.positionInRoot().y }.onSizeChanged { tall[k] = it.height }.graphicsLayer { translationY = if (held == k) off else 0f }.padding(vertical = 2.dp).then(if (up) Modifier.shadow(8.dp, Ui.media) else Modifier).fillMaxWidth().clip(Ui.media).background(if (up) Ui.raised else Ui.surface).heightIn(min = 52.dp).semantics(true) { stateDescription = place(k); customActions = acts.map { (s, does) -> CustomAccessibilityAction(s) { does(); true } } }, verticalAlignment = Alignment.CenterVertically) {
                    Spacer(Modifier.width(16.dp)); Icon(b.icon, 22.dp); Spacer(Modifier.width(16.dp)); Text(b.name, Modifier.weight(1f), 16.sp, 500, leading = 1.3f)
                    IconButton(Icons.more, "Move ${b.name}", color = Ui.muted) { menu = k }
                    Box(Modifier.size(52.dp).pointerInput(k) { detectDragGestures({ off = 0f; held = k; told = "" }, { held = null; off = 0f }, { held = null; off = 0f }) { c, d -> c.consume(); off += d.y; settle(k) } }.clearAndSetSemantics { }, Alignment.Center) { Icon(Icons.grip, 22.dp, Ui.faint) }
                }
                if (menu == k) Popup(b.name, { menu = null }) { Column(Modifier.padding(horizontal = 4.dp)) { acts.forEach { (s, does) -> Entry(s, more = false) { menu = null; does() } } } }
            }
        } }
        if (now.more.isEmpty()) Text("Every button stands under the film. Those that do not fit are still under More.", color = Ui.faint)
    }
    Box(Modifier.size(1.dp).semantics { liveRegion = LiveRegionMode.Polite; contentDescription = told })
    Spacer(Modifier.height(20.dp)); Button("Reset", main = false, on = now != firstPlaces) { Device.places(firstPlaces); told = "The buttons are as they were at first" }
}
