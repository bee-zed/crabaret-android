package com.crabaret.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// ---- a page that could not be fetched again says so, where it is seen

/** What to say on a page: [failed] is why it could not be fetched again, [content] whether it has something to show all the same.
 *  Null: nothing. With nothing to show, the page's own message takes the whole screen. */
fun notice(failed: String?, content: Boolean) = if (failed != null && content) "$failed Showing what this phone kept." else null

/** Fetches what the page shows. When that fails and there is [content], the reason goes to [Page.stale] for the line at the top.
 *  What the server no longer has or allows is not that: it stays the page's own message. */
suspend fun Page.refresh(content: () -> Boolean, work: suspend () -> Unit) {
    var refused = false
    load { try { work() } catch (e: ServerError) { refused = e.code == 403 || e.code == 404; throw e } }
    val why = problem
    if (why != null && !refused && content()) { stale = why; problem = null } else stale = null
}

/** The line itself; nothing at all while there is nothing to say. It does not scroll with the page. */
@Composable
fun NoticeLine(words: String?, again: () -> Unit, modifier: Modifier = Modifier) { if (words == null) return
    // As high as the round account picture and its margin, and clear of it
    FlowRow(modifier.fillMaxWidth().background(Ui.surface).heightIn(min = 64.dp).padding(start = Ui.side, end = FACE, top = 4.dp, bottom = 4.dp), Arrangement.spacedBy(16.dp), Arrangement.Center, itemVerticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        Text(words, Modifier.padding(vertical = 4.dp).semantics { liveRegion = LiveRegionMode.Polite }, 14.sp, color = Ui.negative, leading = 1.35f)
        Text("Try again", Modifier.tap(does = again).padding(vertical = 12.dp), weight = 600, color = Ui.accent)
    }
}

/** For a page whose picture reaches up behind the clock: the line takes that place, and the page begins below it */
@Composable
fun UnderNotice(words: String?, again: () -> Unit, content: @Composable () -> Unit) = Column(Modifier.fillMaxSize()) {
    if (words != null) NoticeLine(words, again, Modifier.background(Ui.surface).statusBarsPadding())
    Box(Modifier.weight(1f).then(if (words != null) Modifier.consumeWindowInsets(WindowInsets.statusBars) else Modifier)) { content() }
}
