package com.crabaret.app

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

// The rows a Crabaret server proposes for the home screen, from 0.5.0 (GET /Crabaret/Home/Rows). The server chooses them, so
// that the web app and this one show the same. Here is only the reading of its answer, apart from the screen so that it can be tested.

/** Whether this server may be asked for its rows. Crabaret 0.2.0 must not be: it answers 401 to what it does not know, which
 *  would sign the person out. 0.3 and 0.4 answer 404, which is harmless. */
fun proposes(k: Kind?) = k != null && k.ours && k.api >= 2

/** The rows of an answer, as shelves. Whatever cannot be read is left out, down to nothing at all: these rows are extra, and must never be in the way. */
fun rows(answer: String): List<Shelf> = try {
    // Twice the same row or the same title in a row would stop the lists on the screen
    JSONObject(answer).optJSONArray("Rows").objects().mapNotNull(::row).distinctBy { it.of }
} catch (_: JSONException) { emptyList() }

private fun row(o: JSONObject): Shelf? {
    val id = o.text("Id"); val title = o.text("Title")
    val all = o.optJSONArray("Items").objects().mapNotNull { try { item(it) } catch (_: JSONException) { null } }.distinctBy { it.id }
    if (id.isEmpty() || title.isEmpty() || all.isEmpty()) return null
    // The mark keeps a server's row apart from the app's own rows of the same name
    return Shelf(title, all, false, of = "row-$id", more = query(o.optJSONObject("More")))
}

/** What the app adds to a list itself */
private val OWN = setOf("userid", "fields", "startindex", "limit")

/** "More" of a row as the query of an address, or null when it cannot be said whole: half a filter would list other things than the row's */
private fun query(more: JSONObject?): String? {
    if (more == null) return null
    return more.keys().asSequence().toList().sorted().filterNot { more.isNull(it) || it.lowercase() in OWN }.map { k ->
        val v = more.get(k); if (v is JSONObject || v is JSONArray) return null
        "${code(k)}=${code(v.toString())}"
    }.joinToString("&").ifEmpty { null }
}

/** The server knows nothing of the "Because you watched" rows. A row of its own that would only show what those show is left out. */
fun unrepeated(rows: List<Shelf>, because: List<Shelf>): List<Shelf> {
    val shown = because.flatMap { it.items }.map { it.id }.toSet()
    return rows.filterNot { r -> r.items.all { it.id in shown } }
}
