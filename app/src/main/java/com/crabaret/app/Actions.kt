package com.crabaret.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp

// ---- what can be done with a film, a series, a season or an episode: the same everywhere

private val first = RoundedCornerShape(topStartPercent = 50, bottomStartPercent = 50, topEndPercent = 8, bottomEndPercent = 8)
private val last = RoundedCornerShape(topStartPercent = 8, bottomStartPercent = 8, topEndPercent = 50, bottomEndPercent = 50)
/** For what was begun: "Resume", and beside it "Start from the beginning". "Play" only for what was not begun or was watched to the end.
 *  [number]: the button names the episode. [does] is told where to start. */
@Composable
fun PlayButton(i: Item, modifier: Modifier = Modifier, number: Boolean = false, does: (Long) -> Unit) {
    val begun = i.position > 0; val words = listOf(if (begun) "Resume" else "Play", if (number) i.number else "").filter { it.isNotEmpty() }.joinToString(" ")
    if (!begun) Button(words, modifier, Icons.play) { does(0) }
    else Row(modifier.width(IntrinsicSize.Max).height(IntrinsicSize.Min), Arrangement.spacedBy(2.dp)) {
        Button(words, Modifier.weight(1f).fillMaxHeight(), Icons.play, shape = first) { does(i.position) }
        val again = "Start from the beginning"
        Box(Modifier.hint(again).width(48.dp).fillMaxHeight().heightIn(min = 48.dp).tap(shape = last) { does(0) }.clip(last).background(Ui.primary).semantics { contentDescription = again }, Alignment.Center) { Icon(Icons.restart, 22.dp, Ui.onPrimary) }
    }
}

/** Whether it was watched, and a tap changes that. An icon; its name says what it does. [what]: "series" or "season" where it is about all of one. */
@Composable
fun Watched(on: Boolean, what: String = "", modifier: Modifier = Modifier, row: Boolean = false, does: () -> Unit) {
    val name = listOf("Mark", what, if (on) "as not watched" else "as watched").filter { it.isNotEmpty() }.joinToString(" ")
    IconButton(Icons.check, name, modifier.semantics { stateDescription = if (on) "Watched" else "Not watched" }, if (row) (if (on) Ui.accent else Ui.faint) else if (on) Ui.onAccent else Ui.text, ground = if (row) Color.Transparent else if (on) Ui.accent else Ui.tonal, does = does)
}

/** The main button, and the smaller ones kept together: at the far right of it on narrow screens, beside it on others. All of them go below it when there is no room. */
@Composable
fun Buttons(play: @Composable () -> Unit, rest: @Composable RowScope.() -> Unit) { val far = LocalFrame.current.narrow
    Layout({ Box { play() }; Row(horizontalArrangement = Arrangement.spacedBy(6.dp), content = rest) }) { (a, b), room ->
        val loose = room.copy(minWidth = 0, minHeight = 0); val main = a.measure(loose); val group = b.measure(loose); val gap = 8.dp.roundToPx()
        val one = main.width == 0 || main.width + gap + group.width <= room.maxWidth; val below = 10.dp.roundToPx()
        layout(room.maxWidth, if (one) maxOf(main.height, group.height) else main.height + below + group.height) {
            main.placeRelative(0, if (one) maxOf(0, (group.height - main.height) / 2) else 0)
            if (!one) group.placeRelative(0, main.height + below)
            else group.placeRelative(if (main.width == 0) 0 else if (far) room.maxWidth - group.width else main.width + gap, maxOf(0, (main.height - group.height) / 2)) }
    }
}
/** The way to the season or episode beside this one, at one side of the page. Off at the ends, but still there, so that nothing moves. [what]: "season" or "episode" */
@Composable
fun Beside(next: Boolean, what: String, modifier: Modifier = Modifier, go: (() -> Unit)?) =
    IconButton(if (next) Icons.next else Icons.back, (if (next) "Next " else "Previous ") + what, modifier, ground = Color(0x66101215), on = go != null) { go?.invoke() }

class Option(val name: String, val icon: ImageVector, val does: () -> Unit)
/** Three dots: what is rarely wanted, and should not be pressed by chance. [title]: what it is about. */
@Composable
fun More(title: String, all: List<Option>, ground: Boolean = true) {
    if (all.isEmpty()) return
    var open by remember { mutableStateOf(false) }
    IconButton(Icons.more, "More", ground = if (ground) Ui.tonal else Color.Transparent) { open = true }
    if (open) Popup(title, { open = false }) { Column(Modifier.verticalScroll(rememberScrollState())) { all.forEach { o -> Entry(o.name, icon = o.icon, more = false) { open = false; o.does() } } } }
}
