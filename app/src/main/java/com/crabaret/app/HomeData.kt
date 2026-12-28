package com.crabaret.app

import android.os.SystemClock
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException

// ---- what Home is made of: how it is fetched, kept and shown again. The four parts are fetched on their own.

private fun me() = "userId=${Server.userId}"
/** A new chance order after this long */
private const val AGAIN = 300_000L

/** The same titles, with where the person is in them now */
private suspend fun same(titles: List<Item>): List<Item> { val now = Server.list("/Items?${me()}&ids=${titles.joinToString(",") { it.id }}&$FIELDS"); return titles.mapNotNull { old -> now.firstOrNull { it.id == old.id } } }
private suspend fun suggestions() = Server.list("/Items?${me()}&recursive=true&includeItemTypes=Movie,Series&imageTypes=Backdrop&sortBy=Random&limit=6&$FIELDS").filter { it.backdrop != null }

/** Titles in a chance order, by library and by genre */
private suspend fun draw(views: List<Item>): Pair<Map<String, List<Item>>, List<Pair<String, List<Item>>>> = coroutineScope {
    val any = "/Items?${me()}&recursive=true&sortBy=Random&$FIELDS"
    val pool = views.map { w -> w.id to async { Server.list("$any&parentId=${w.id}&includeItemTypes=${kinds(w)}&limit=36") } }
    // A row with one or two titles says nothing about a genre
    val genres = Server.list("/Genres?${me()}&includeItemTypes=Movie,Series&limit=24").map { g -> g.name to async { Server.get("$any&genreIds=${g.id}&includeItemTypes=Movie,Series&limit=20") } }
        .map { (name, o) -> name to o.await() }.filter { (it.second.optJSONArray("Items")?.length() ?: 0) >= 3 }.sortedByDescending { it.second.optInt("TotalRecordCount") }.take(6)
    pool.associate { (id, l) -> id to l.await() } to genres.map { (name, o) -> name to items(o.optJSONArray("Items")) }
}

/** What the next opening of the app shows in a chance order, drawn while this one shows what was kept */
class Ahead(val spotlight: List<Item>, val pool: Map<String, List<Item>>, val genres: List<Pair<String, List<Item>>>, val starts: Map<String, Item?>, val changes: Int)

private suspend fun starts(titles: List<Item>): Map<String, Item?> = titles.filter { it.type == "Series" }.associate { it.id to startEpisode(it.id) }

/** The app's own rows and the suggestions at the top. [again]: the person asked for it once more. */
suspend fun HomePage.rowsAndTop(t: Ticket?, again: Boolean) = coroutineScope {
    val views = async { Server.list("/UserViews?${me()}") }; val who = Server.token
    val resume = async { Server.list("/UserItems/Resume?${me()}&limit=12&mediaTypes=Video&$FIELDS") }; val next = async { Server.list("/Shows/NextUp?${me()}&limit=12&enableResumable=false&$FIELDS") }
    val all = views.await(); if (who == Server.token) Server.shared = all.map { it.id }; Kept.folders(t, all.map { it.id }); val v = libraries(all)
    val latest = v.map { it to async { Server.list("/Items/Latest?${me()}&parentId=${it.id}&limit=16&$FIELDS") } }
    spotlight = if (spotlight.isEmpty() || library != Server.library) suggestions() else same(spotlight)
    val liked = async { Server.list("/Items?${me()}&recursive=true&filters=IsFavorite&includeItemTypes=Movie,Series&sortBy=SortName&limit=20&$FIELDS") }
    val new = drawn == 0L || SystemClock.elapsedRealtime() - drawn > AGAIN || again || library != Server.library || pool.keys != v.map { it.id }.toSet()
    if (new) { val (a, b) = draw(v); pool = a; genres = b; drawn = SystemClock.elapsedRealtime(); library = Server.library; ahead = null; poolAt = t?.changes ?: -1 }
    this@rowsAndTop.views = v
    val p = HomeParts(v, resume.await(), next.await(), liked.await(), latest.associate { (w, l) -> w.id to l.await() }, pool, genres)
    parts = p; shelves = mainShelves(p); seen = Server.changes
    keep(t)
    // The rows on the screen stay where they are. So that the next opening does not show the same, another order is kept for it.
    if (!new) try { val (a, b) = draw(v); val s = suggestions(); ahead = Ahead(s, a, b, starts(s), t?.changes ?: -1); keep(t) } catch (_: IOException) {} catch (_: JSONException) {}
}

/** "Because you watched". Without a word when it does not come. */
suspend fun HomePage.likeWatched(t: Ticket?, again: Boolean) {
    val now = Server.changes
    try {
        // Many episodes of one series may come before the title watched before it
        val titles = Server.list("/Items?${me()}&recursive=true&filters=IsPlayed&includeItemTypes=Movie,Episode&sortBy=DatePlayed&sortOrder=Descending&limit=100&enableTotalRecordCount=false")
            .mapNotNull { if (!it.isEpisode) it else if (it.seriesId.isEmpty()) null else it.copy(id = it.seriesId, name = it.seriesName, type = "Series") }.distinctBy { it.id }.take(8)
        val ids = titles.map { it.id }
        if (ids != after || again || SystemClock.elapsedRealtime() - chosen > AGAIN) { because = because(titles); after = ids; chosen = SystemClock.elapsedRealtime() }
        becauseSeen = now; keep(t)
    } catch (_: IOException) {} catch (_: JSONException) {}
}

/** The rows the server proposes. Without a word when they do not come. */
suspend fun HomePage.proposals(t: Ticket?) {
    val now = Server.changes
    try { proposed = rows(Server.text("/Crabaret/Home/Rows?${me()}&$FIELDS")); proposedSeen = now }
    // A server that does not have them yet is not asked again until something changes
    catch (e: ServerError) { if (e.code == 404) { proposed = emptyList(); proposedSeen = now } } catch (_: IOException) {}
    proposedKnown = true; keep(t)
}

/** The episode each series at the top would start with */
suspend fun HomePage.episodesToStart(t: Ticket?) {
    spotlight.filter { it.type == "Series" }.forEach { s ->
        try { starts = starts + (s.id to startEpisode(s.id)) }
        // What was known stays. Else the button leads to the series.
        catch (_: IOException) { if (s.id !in starts) starts = starts + (s.id to null) } catch (_: JSONException) { if (s.id !in starts) starts = starts + (s.id to null) } }
    startsAt = t?.changes ?: -1; keep(t)
}

/** Which chance order may be kept at [now]: the one drawn for the next opening, else the one on the screen. Null: both are from before something
 *  was watched or marked, and would be shown with what was so then. */
fun <T> toKeep(shown: T, shownAt: Int, ahead: T?, aheadAt: Int, now: Int): T? = when { ahead != null && aheadAt == now -> ahead; shownAt == now -> shown; else -> null }

/** Only when the whole page is as of now: a row asked for before something changed is not kept */
fun HomePage.keep(t: Ticket?) {
    val p = parts ?: return
    if (t == null || seen != t.changes || becauseSeen != t.changes || proposes(Match.server) && proposedSeen != t.changes) return
    val a = toKeep(Ahead(spotlight, pool, genres, if (startsAt == t.changes) starts.toMap() else emptyMap(), poolAt), poolAt, ahead, ahead?.changes ?: -1, t.changes) ?: return
    val top = a.spotlight; val from = a.starts; val like = because; val more = proposed; val known = proposedKnown
    Kept.put(t, "home") {
        JSONObject().put("parts", write(p.copy(pool = a.pool, genres = a.genres))).add("spotlight", top).putShelves("because", like).putShelves("proposed", more).put("known", known)
            .put("starts", list(from.toList()) { JSONObject().put("id", it.first).add("episode", it.second) })
    }
}
fun HomePage.fill(o: JSONObject) {
    val p = parts(o.getJSONObject("parts")); val top = o.items("spotlight"); val like = o.shelves("because"); val more = o.shelves("proposed"); val known = o.getBoolean("known")
    val from = o.each("starts") { it.getString("id") to it.item("episode") }.toMap()
    if (shelves != null) return
    parts = p; views = p.views; pool = p.pool; genres = p.genres; shelves = mainShelves(p); spotlight = top; because = like; proposed = more; proposedKnown = known; starts = from
    // What is kept is dropped with each change, so it is as of now
    poolAt = Server.changes; startsAt = Server.changes
    // As if drawn just now: the answer of the server does not change the order under the finger
    drawn = SystemClock.elapsedRealtime(); library = Server.library
}

/** After something changed while Home was not in sight: all of it is fetched once more, so that it opens at once the next time */
suspend fun renewHome() {
    val t = Kept.ticket() ?: return; val p = HomePage()
    try {
        p.likeWatched(t, false); if (proposes(Match.server)) p.proposals(t)
        p.load { p.rowsAndTop(t, false) }; p.episodesToStart(t)
    } catch (_: IOException) {} catch (_: JSONException) {}
}
