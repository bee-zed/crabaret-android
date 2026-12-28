package com.crabaret.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import org.json.JSONException
import org.json.JSONObject

// ---- a page shows what was kept of it, and then what the server says now

/** Once for each page, before the server is first asked. [fill] reads all of it before it changes the page, and only fills what is not there yet. */
suspend fun Page.restore(key: String, fill: (JSONObject) -> Unit) {
    if (looked) return
    val o = Kept.read(key)
    // Another part of the page may have done it meanwhile
    if (looked) return
    if (o != null) try { fill(o) } catch (_: JSONException) { Kept.forget(key) }
    looked = true
}
/** While a page has nothing to show. Nothing turns while what was kept is still being read. */
@Composable
fun Page.Waits() = if (looked) Center() else Box(Modifier.fillMaxSize())

/** What the server no longer has, or no longer allows, is not kept either. [hide] takes it off the page. */
suspend fun <T> still(key: String, hide: () -> Unit, work: suspend () -> T): T = try { work() } catch (e: ServerError) { if (e.code == 404 || e.code == 403) { Kept.forget(key); hide() }; throw e }

// ---- all libraries

fun LibrariesPage.fill(o: JSONObject) {
    val l = o.items("all"); val s = o.each("scenes") { it.getString("id") to (it.art("art") ?: throw JSONException("no picture")) }
    if (all == null) { scenes.putAll(s); all = l }
}
fun LibrariesPage.keep(t: Ticket?) { val l = all ?: return; val s = scenes.toList(); Kept.put(t, "libraries") { JSONObject().add("all", l).put("scenes", list(s) { JSONObject().put("id", it.first).add("art", it.second) }) } }

// ---- a library's first part

/** Ends [LibraryPage.asked] while the page shows what was kept: it has not been asked for */
const val KEPT = "kept"
val LibraryPage.held get() = asked.endsWith(KEPT)
/** Whether the list that is there ([asked]: what it was fetched with) is one of [ask], and not of another order or choice */
fun listed(total: Int, asked: String, ask: String) = total >= 0 && asked.startsWith(ask)
fun LibraryPage.fill(o: JSONObject, ask: String) { val l = o.items("items"); val n = o.getInt("total"); if (all.isEmpty()) { all = l; total = n; asked = ask + KEPT; problem = null } }
fun keepLibrary(t: Ticket?, key: String, first: List<Item>, total: Int) = Kept.put(t, key) { JSONObject().add("items", first).put("total", total) }

// ---- a film, a series, an episode

val DetailsPage.kept get() = "details|$id"
fun DetailsPage.fill(o: JSONObject) {
    val i = o.item("item") ?: return; val n = o.item("next"); val like = o.items("similar"); val s = o.items("seasons"); val e = if (o.has("episodes")) o.items("episodes") else null
    if (full) return
    item = withState(i, item); next = n; similar = like; seasons = s; if (episodes == null) episodes = e; old = true
}
/** Only when all of the page is as of now: what was asked before something changed is not kept */
fun DetailsPage.keep(t: Ticket?) {
    val i = item ?: return
    if (t == null || !full || seen != t.changes || (i.type == "Series" || i.seriesId.isNotEmpty()) && listed != t.changes) return
    val n = next; val like = similar; val s = seasons; val e = episodes
    Kept.put(t, kept) { JSONObject().add("item", i).add("next", n).add("similar", like).add("seasons", s).apply { if (e != null) add("episodes", e) } }
}

// ---- a season

val SeasonPage.kept get() = "season|$series|$id"
fun SeasonPage.fill(o: JSONObject) {
    val s = o.items("seasons"); val i = o.item("item") ?: return; val e = o.items("episodes"); val of = o.item("show"); val n = o.item("next")
    // A page that came from another season of the series has all of it already
    if (full || episodes != null) return
    seasons = s; item = withState(i, item); episodes = e; if (show == null) { show = of; old = true }; next = n
}
fun SeasonPage.keep(t: Ticket?) {
    val i = item ?: return; val e = episodes ?: return
    val s = seasons; val of = show; val n = next
    Kept.put(t, kept) { JSONObject().add("seasons", s).add("item", i).add("episodes", e).add("show", of).add("next", n) }
}
