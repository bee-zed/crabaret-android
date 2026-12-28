package com.crabaret.app

import androidx.compose.runtime.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

// ---- marking what a page shows

/** Shown at once, and taken back when the server did not accept it. It goes on when the person leaves the page.
 *  [which]: the episodes of the page that change with [id]. */
fun Watching.watched(id: String, on: Boolean, which: (Item) -> Boolean) {
    if (id in marking) return; marking += id; problem = null; said = ""; touched++; pending++
    val own = item?.takeIf { it.id == id }; val old = episodes?.filter(which)?.associateBy { it.id }.orEmpty()
    fun Item.seen() = copy(played = on, position = 0, percent = 0f, unplayed = if (on) 0 else unplayed)
    if (own != null) item = own.seen(); episodes = episodes?.map { if (which(it)) it.seen() else it }
    always.launch(Dispatchers.Main) { try { if (on) Server.post("/UserPlayedItems/$id?userId=${Server.userId}", null) else Server.delete("/UserPlayedItems/$id?userId=${Server.userId}"); Server.changes++ }
        catch (e: java.io.IOException) { if (own != null) item = own; episodes = episodes?.map { old[it.id] ?: it }; problem = words(e) } finally { marking -= id; pending-- } }
}
/** The heart of what the page is about: shown at once, and taken back when the server did not accept it, as in the player */
fun Watching.favourite(on: Boolean) { val i = item ?: return; item = i.copy(favorite = on); problem = null; touched++; pending++
    always.launch(Dispatchers.Main) { try { val path = "/UserFavoriteItems/${i.id}?userId=${Server.userId}"; if (on) Server.post(path, null) else Server.delete(path); Server.changes++ }
        catch (e: java.io.IOException) { if (item?.id == i.id) item = item?.copy(favorite = !on); problem = words(e) } finally { pending-- } } }

/** Asks for something of the page that holds what a person marks. An answer from before a mark would take it back, so it is asked again. */
suspend fun <T> Watching.unmarked(work: suspend () -> T): T {
    while (true) { snapshotFlow { pending }.first { it == 0 }; val was = touched; val r = work(); if (was == touched) return r }
}

/** Marking a whole series or season asks first when it changes more than 3 episodes */
class Asking(private val page: Watching) {
    var sure by mutableStateOf<Triple<String, String, () -> Unit>?>(null)
    /** [scope]: the episodes it is about, null when they are not known */
    fun all(id: String, name: String, on: Boolean, scope: List<Item>?, which: (Item) -> Boolean) {
        val does = { page.watched(id, on, which) }
        if (scope != null && scope.count { it.played != on || it.position > 0 } <= 3) does()
        else sure = Triple(if (on) "Mark all of $name as watched?" else "Mark all of $name as not watched?", if (on) "Where you stopped in its episodes is forgotten." else "Which episodes you have watched, and where you stopped, is forgotten.", does)
    }
}
@Composable
fun rememberAsking(page: Watching): Asking {
    val a = remember(page) { Asking(page) }
    a.sure?.let { (title, text, does) -> Sure(title, text, "Mark all", { a.sure = null }) { a.sure = null; does() } }
    return a
}
