package com.crabaret.app

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * The two numbers that say whether app and server understand each other. The server has two of its own, in /Crabaret/Version.
 *
 * [API]: the server this app was built for. Raise it when the app begins to use something that servers did not have before.
 * An older server still works then, with that thing missing.
 *
 * [NEEDS]: the oldest server this app can work with. Raise it only when the app can no longer do without something newer,
 * or no longer knows an old way. People with older servers then get the web version, so do it as seldom as possible.
 *
 * 1: Crabaret Server 0.2.0, which does not say its number. 2: 0.3.0.
 */
const val API = 2
const val NEEDS = 1

/** From this number on, a Crabaret server takes home video, music video and mixed libraries (0.6.0). Apart from [API]: raising
 *  that would tell the people of every older server that something is missing. */
const val KINDS_API = 3

/** [OTHER]: not a Crabaret server, so there is nothing to compare. [BEHIND]: works, with some things missing. */
enum class Fit { UNKNOWN, OTHER, FINE, BEHIND, OLD_APP, OLD_SERVER;
    val bad get() = this == OLD_APP || this == OLD_SERVER }

/** Explains what works between which versions */
const val LEARN = "https://github.com/bee-zed/crabaret/blob/main/docs/versions.md"
const val CRABARET = "Crabaret"

/** What kind of server it is. [name]: Crabaret, Jellyfin, or empty for others. [version] is empty for Crabaret Server 0.2.0, which does not say it. The numbers are only Crabaret's. */
data class Kind(val name: String, val version: String, val api: Int = 0, val oldest: Int = 0, val platform: String = "") {
    val ours get() = name == CRABARET
    val fit get() = when { !ours -> Fit.OTHER; oldest > API -> Fit.OLD_APP; api < NEEDS -> Fit.OLD_SERVER; api < API -> Fit.BEHIND; else -> Fit.FINE }
    val label get() = if (name.isEmpty()) "Unknown server" else if (ours && version.isEmpty()) "Crabaret, older than 0.3" else "$name $version".trim()
    fun json(): JSONObject = JSONObject().put("name", name).put("version", version).put("api", api).put("oldest", oldest).put("platform", platform)
    companion object { fun of(o: JSONObject) = Kind(o.optString("name"), o.optString("version"), o.optInt("api"), o.optInt("oldest"), o.optString("platform")) }
}

/** Whether this app and the chosen server understand each other. The last answer is kept, so that a start does not wait for the network. */
object Match {
    private lateinit var prefs: SharedPreferences
    var server by mutableStateOf<Kind?>(null); private set
    /** The person has chosen the web version for this server in this version of it */
    var web by mutableStateOf(false); private set
    /** The first question to a server, or to one that did not fit the last time: the screens wait for it a moment */
    var waiting by mutableStateOf(false); private set
    /** Shown once for each version of a server: some things are missing */
    var note by mutableStateOf(false); private set
    val fit get() = server?.fit ?: Fit.UNKNOWN
    private val one = Mutex()

    fun begin(c: Context) { prefs = c.getSharedPreferences("match", Context.MODE_PRIVATE)
        if (prefs.getString("address", "") == Server.address) {
            server = try { prefs.getString("kind", null)?.let { Kind.of(JSONObject(it)) } } catch (_: JSONException) { null }
            web = fit.bad && prefs.getString("web", null) == server?.version }
        waiting = Server.address.isNotEmpty() && (fit == Fit.UNKNOWN || fit.bad) }
    /** Another server was chosen, or none */
    fun fresh() { server = null; web = false; note = false; prefs.edit().clear().apply(); waiting = Server.address.isNotEmpty(); if (waiting) look() }
    fun web(on: Boolean) { web = on; prefs.edit().apply { if (on) putString("web", server?.version) else remove("web") }.apply() }
    fun read() { note = false }

    /** Asks the server, at each start and when a person wants it. No answer changes nothing: a network that fails says nothing about versions. */
    fun look() { if (Server.address.isEmpty()) return
        always.launch(Dispatchers.Main) { delay(3000); waiting = false }
        always.launch(Dispatchers.Main) { check() } }
    /** False: the server did not answer */
    suspend fun check(): Boolean = one.withLock {
        val at = Server.address; val a = withContext(Dispatchers.IO) { ask(at) }
        if (at != Server.address) return@withLock false
        if (a != null) keep(at, a); waiting = false; a != null
    }
    private fun keep(at: String, s: Kind) {
        val newer = s.version != server?.version; server = s; Known.kind(at, s); if (newer || !fit.bad) web = false
        val told = "$at ${s.version} ${s.api}"
        prefs.edit().putString("address", at).putString("kind", s.json().toString()).apply {
            if (!web) remove("web")
            if (fit == Fit.BEHIND && prefs.getString("told", "") != told) { note = true; putString("told", told) } else if (fit != Fit.BEHIND) note = false
        }.apply()
        if (!fit.bad) Web.clear()
    }

    /** Asks a server what it is, without a sign-in. Null: nothing certain. Takes a few seconds at most for each of three questions. */
    fun ask(at: String): Kind? {
        val v = plain("$at/Crabaret/Version") ?: return null
        if (v.first == 200) return try { val o = JSONObject(v.second); val api = o.get("Api") as? Int; val oldest = o.get("OldestApi") as? Int; if (api == null || oldest == null) null else Kind(CRABARET, o.optString("Version").take(40), api, oldest, o.optString("Platform")) } catch (_: JSONException) { null }
        if (v.first !in MISSING) return null
        val w = plain("$at/Crabaret/Welcome") ?: return null
        if (w.first == 200) return try { JSONObject(w.second).getBoolean("HasAdministrator"); Kind(CRABARET, "", 1, 1) } catch (_: JSONException) { null }
        if (w.first !in MISSING) return null
        // Only now: a Crabaret server answers this too, with the Jellyfin version whose way of talking it follows
        val i = plain("$at/System/Info/Public") ?: return null
        return if (i.first == 200) try { val o = JSONObject(i.second); if (o.optString("ProductName").startsWith("Jellyfin")) Kind("Jellyfin", o.optString("Version").take(40)) else Kind("", "") } catch (_: JSONException) { null } else null
    }
    /** Crabaret Server 0.2.0 answers 401 for whatever it does not know, others 404 */
    private val MISSING = setOf(401, 403, 404, 405)
    /** Without the person's sign-in: a server that refuses this question must not sign them out */
    private fun plain(url: String): Pair<Int, String>? = try {
        val c = URL(url).openConnection() as HttpURLConnection
        try { c.connectTimeout = 4000; c.readTimeout = 6000; c.setRequestProperty("Accept", "application/json"); val n = c.responseCode
            n to if (n == 200) c.inputStream.use { i -> val b = ByteArray(8192); var k = 0; while (k < b.size) { val r = i.read(b, k, b.size - k); if (r < 0) break; k += r }; String(b, 0, k) } else "" } finally { c.disconnect() }
    } catch (_: IOException) { null }
}
