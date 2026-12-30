package com.crabaret.app

import org.json.JSONArray
import org.json.JSONObject

// ---- how what a page shows is written down, and read again. Only what is named here is written, so nothing secret can slip in.

/** A kept title with where the person is in it as a list has just said, if one has: the list is newer than what was kept */
fun withState(kept: Item, listed: Item?) = if (listed == null || listed.id != kept.id) kept else
    kept.copy(position = listed.position, percent = listed.percent, played = listed.played, favorite = listed.favorite, unplayed = listed.unplayed)

/** The rows of Home are made of these, kept apart so that the titles in a chance order can be drawn anew for the next time.
 *  [latest] and [pool] go by the id of the library. */
data class HomeParts(
    val views: List<Item>, val resume: List<Item>, val next: List<Item>, val liked: List<Item>,
    val latest: Map<String, List<Item>>, val pool: Map<String, List<Item>>, val genres: List<Pair<String, List<Item>>>,
)
/** The app's own rows, from top to bottom; empty ones are left out */
fun mainShelves(p: HomeParts): List<Shelf> {
    // The row of new titles leaves out what was watched, so the rest of each library follows it
    val byLibrary = p.views.flatMap { w -> val new = p.latest[w.id].orEmpty(); val ids = new.map { it.id }.toSet()
        listOf(Shelf("New in ${w.name}", new, w.ofVideos, w), Shelf("More from ${w.name}", p.pool[w.id].orEmpty().filter { it.id !in ids }.take(20), w.ofVideos, w)) }
    return (listOf(Shelf("Continue watching", p.resume, true), Shelf("Next up", p.next, true), Shelf("My favourites", p.liked, false, of = LIKED)) + byLibrary +
        p.genres.map { (name, l) -> Shelf(name, l, false, of = GENRE) }).filter { it.items.isNotEmpty() }
}

fun <T> list(all: List<T>, one: (T) -> Any) = JSONArray().also { a -> all.forEach { a.put(one(it)) } }
fun <T> JSONObject.each(k: String, one: (JSONObject) -> T): List<T> = getJSONArray(k).let { a -> (0 until a.length()).map { one(a.getJSONObject(it)) } }

/** Not named "put": the object's own put would be taken, and write them as text */
private fun art(a: Art) = JSONObject().put("path", a.path).put("shape", a.shape.toDouble()).apply { a.blur?.let { put("blur", it) } }
fun JSONObject.art(k: String): Art? = optJSONObject(k)?.let { Art(it.getString("path"), it.text("blur").ifEmpty { null }, it.getDouble("shape").toFloat()) }
fun JSONObject.add(k: String, a: Art?): JSONObject = apply { if (a != null) put(k, art(a)) }

fun write(i: Item): JSONObject = JSONObject()
    .put("id", i.id).put("name", i.name).put("type", i.type).put("year", i.year).put("rating", i.rating).put("official", i.official).put("ticks", i.ticks)
    .put("overview", i.overview).put("tagline", i.tagline).put("genres", JSONArray(i.genres)).put("seriesId", i.seriesId).put("seriesName", i.seriesName)
    .put("seasonId", i.seasonId).put("index", i.index).put("season", i.season).put("collection", i.collection)
    .put("people", list(i.people) { JSONObject().put("name", it.name).put("role", it.role) })
    .add("primary", i.primary).add("backdrop", i.backdrop).add("logo", i.logo).add("thumb", i.thumb).add("seriesPoster", i.seriesPoster)
    .put("position", i.position).put("percent", i.percent.toDouble()).put("played", i.played).put("favorite", i.favorite).put("unplayed", i.unplayed)
    .put("height", i.height).put("shape", i.shape.toDouble()).put("seasonName", i.seasonName)
    .put("videos", i.videos).put("artists", i.artists).put("album", i.album)

fun read(o: JSONObject): Item = Item(
    o.getString("id"), o.getString("name"), o.getString("type"), o.getInt("year"), o.getDouble("rating"), o.getString("official"), o.getLong("ticks"),
    o.getString("overview"), o.getString("tagline"), o.getJSONArray("genres").let { g -> (0 until g.length()).map { g.getString(it) } }, o.getString("seriesId"), o.getString("seriesName"),
    o.getString("seasonId"), o.getInt("index"), o.getInt("season"), o.getString("collection"),
    o.each("people") { Person(it.getString("name"), it.getString("role")) },
    o.art("primary"), o.art("backdrop"), o.art("logo"), o.art("thumb"), o.art("seriesPoster"),
    o.getLong("position"), o.getDouble("percent").toFloat(), o.getBoolean("played"), o.getBoolean("favorite"), o.getInt("unplayed"),
    o.getInt("height"), o.getDouble("shape").toFloat(), o.getString("seasonName"),
    // Pages kept by an older version of the app do not have these
    o.optInt("videos", -1), o.optString("artists"), o.optString("album"),
)

fun JSONObject.items(k: String) = each(k, ::read)
fun JSONObject.add(k: String, all: List<Item>): JSONObject = put(k, list(all, ::write))
fun JSONObject.item(k: String): Item? = optJSONObject(k)?.let(::read)
fun JSONObject.add(k: String, i: Item?): JSONObject = apply { if (i != null) put(k, write(i)) }

private fun write(s: Shelf) = JSONObject().put("name", s.name).add("items", s.items).put("wide", s.wide).add("view", s.view).apply { s.of?.let { put("of", it) }; s.more?.let { put("more", it) } }
private fun shelf(o: JSONObject) = Shelf(o.getString("name"), o.items("items"), o.getBoolean("wide"), o.item("view"), o.text("of").ifEmpty { null }, o.text("more").ifEmpty { null })
fun JSONObject.shelves(k: String) = each(k, ::shelf)
fun JSONObject.putShelves(k: String, all: List<Shelf>): JSONObject = put(k, list(all, ::write))

private fun named(k: String, l: List<Item>) = JSONObject().put("k", k).add("items", l)
private fun JSONObject.named(k: String) = each(k) { it.getString("k") to it.items("items") }
fun write(p: HomeParts): JSONObject = JSONObject().add("views", p.views).add("resume", p.resume).add("next", p.next).add("liked", p.liked)
    .put("latest", list(p.latest.toList()) { named(it.first, it.second) }).put("pool", list(p.pool.toList()) { named(it.first, it.second) })
    .put("genres", list(p.genres) { named(it.first, it.second) })
fun parts(o: JSONObject) = HomeParts(o.items("views"), o.items("resume"), o.items("next"), o.items("liked"), o.named("latest").toMap(), o.named("pool").toMap(), o.named("genres"))
