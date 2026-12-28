package com.crabaret.app

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.util.concurrent.Executors

// ---- what the screens showed last, kept so that they open at once. Android may delete it at any time.

/** The list of libraries holds nothing of what a person watched, so it stays when something changes */
private const val LIBRARIES = "libraries"
/** The ids of the person's folders as last seen */
private const val VIEWS = "views"

object Kept {
    private lateinit var pages: Pages
    /** One after the other, in the order asked: a page written late must not come after the clearing */
    private val disk = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
    private val now get() = System.currentTimeMillis()

    fun begin(c: Context) { pages = Pages(File(c.cacheDir, "pages")); val who = Server.owner(); always.launch(disk) { pages.only(who); pages.trim(now) } }

    /** Goes up with each drop, also with those that no change goes with, as when a film begins */
    @Volatile private var turn = 0
    fun ticket(): Ticket? = Server.owner()?.let { Ticket(it, Server.changes, turn) }
    private fun Ticket.holds() = this == ticket()

    suspend fun read(key: String): JSONObject? { if (!::pages.isInitialized) return null; val who = Server.owner() ?: return null; return withContext(disk) { pages.read(who, key, now)?.takeIf { who == Server.owner() } } }
    /** [body] is made on another thread, so it may only use what does not change */
    /** A page that cannot be written down, as with a number no JSON can hold, is not kept: nothing here may end the app. */
    fun put(t: Ticket?, key: String, body: () -> JSONObject) { if (t == null || !::pages.isInitialized) return; always.launch(disk) { if (t.holds()) try { pages.write(t.who, key, body(), now) } catch (_: JSONException) {} } }
    suspend fun has(key: String): Boolean { val who = Server.owner() ?: return false; return ::pages.isInitialized && withContext(disk) { pages.has(who, key) } }
    fun forget(key: String) { val who = Server.owner() ?: return; if (::pages.isInitialized) always.launch(disk) { pages.forget(who, key) } }

    /** Something was watched, marked or changed: what was kept before must not be shown after it */
    fun changed(renew: Boolean = true) { turn++; val who = Server.owner() ?: return; if (!::pages.isInitialized) return
        always.launch(disk) { pages.drop(who, listOf(LIBRARIES, VIEWS)) }
        // Home may not be in sight and fetch itself, as after a film. It is opened first the next time.
        renewal?.cancel(); if (renew) renewal = always.launch(Dispatchers.Main) { delay(3000); if (!has("home")) renewHome() } }
    private var renewal: Job? = null
    /** The folders of the person, as the server says now. When they are not those of before, nothing kept of them may be shown again. */
    fun folders(t: Ticket?, ids: List<String>) { if (t == null || !::pages.isInitialized) return
        always.launch(disk) { if (t.who != Server.owner()) return@launch
            val all = JSONArray(ids.sorted()).toString()
            if (pages.read(t.who, VIEWS, now)?.optString("ids").let { it != null && it != all }) pages.drop(t.who)
            pages.write(t.who, VIEWS, JSONObject().put("ids", all), now) } }
    /** Signed out, or the person's rights have changed */
    fun drop(who: Owner?) { turn++; if (who != null && ::pages.isInitialized) always.launch(disk) { pages.drop(who) } }
    fun dropServer(id: String) { if (id.isNotEmpty() && ::pages.isInitialized) always.launch(disk) { pages.dropServer(id) } }

    suspend fun used(): Long = if (!::pages.isInitialized) 0 else withContext(disk) { pages.used() }
    suspend fun clear() { turn++; if (::pages.isInitialized) withContext(disk) { pages.clear() } }
}
