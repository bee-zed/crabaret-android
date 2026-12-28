package com.crabaret.app

import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.security.MessageDigest

// ---- the files of kept pages: one folder for each server, in it one for each person, in it one file for each page

/** Whose pages: the server's own id and the person's id on it */
data class Owner(val server: String, val user: String)

/** Taken before the server is asked. [changes]: how often something was watched or marked; [turn]: how often what was kept has been dropped.
 *  The answer is only kept when all of it is still so. */
data class Ticket(val who: Owner, val changes: Int, val turn: Int)

/** Raise when what is written changes its meaning: files of another number are not read */
private const val FORMAT = 1
/** Text takes little: room for the pages of many titles */
private const val ROOM = 5_000_000L

fun hash(s: String) = MessageDigest.getInstance("SHA-1").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }

/** Ids and names go into the file names as hashes only, and into the file as they are, to be compared when it is read.
 *  [now] is in milliseconds since 1970. Nothing here fails: the phone may delete these files at any time. */
class Pages(private val dir: File, private val room: Long = ROOM) {
    private fun server(id: String) = File(dir, hash(id))
    private fun folder(a: Owner) = File(server(a.server), hash(a.user))
    private fun file(a: Owner, key: String) = File(folder(a), hash(key))

    fun write(a: Owner, key: String, body: JSONObject, now: Long) {
        try {
            folder(a).mkdirs()
            val part = File(folder(a), hash(key) + ".part")
            part.writeText(JSONObject().put("format", FORMAT).put("server", a.server).put("user", a.user).put("key", key).put("at", now).put("body", body).toString())
            part.setLastModified(now)
            if (!part.renameTo(file(a, key))) part.delete()
            trim(now)
        } catch (_: IOException) {} catch (_: JSONException) {}
    }
    /** Null: nothing is kept. A file that is damaged, of another format, of somebody else or older than 30 days is deleted. */
    fun read(a: Owner, key: String, now: Long): JSONObject? {
        val f = file(a, key)
        if (!f.isFile) return null
        val body = try {
            val o = JSONObject(f.readText())
            if (o.getInt("format") != FORMAT || o.getString("server") != a.server || o.getString("user") != a.user || o.getString("key") != key || now - o.getLong("at") > UNUSED) null else o.getJSONObject("body")
        } catch (_: IOException) { null } catch (_: JSONException) { null }
        if (body == null) f.delete()
        return body
    }
    fun has(a: Owner, key: String) = file(a, key).isFile
    fun forget(a: Owner, key: String) { file(a, key).delete() }
    /** All pages of this person but those named */
    fun drop(a: Owner, but: List<String> = emptyList()) { val stay = but.map(::hash).toSet(); folder(a).listFiles().orEmpty().filter { it.name !in stay }.forEach { it.delete() } }
    fun dropServer(id: String) { server(id).deleteRecursively() }
    /** All but the pages of [a]; null: everything. For an app that was closed before it had cleared away. */
    fun only(a: Owner?) {
        dir.listFiles().orEmpty().forEach { s ->
            if (a == null || s != server(a.server)) s.deleteRecursively()
            else s.listFiles().orEmpty().filter { it != folder(a) }.forEach { it.deleteRecursively() }
        }
    }
    private fun files() = dir.walkBottomUp().filter { it.isFile }.toList()
    fun used(): Long = files().sumOf { it.length() }
    fun clear() { dir.deleteRecursively() }
    fun trim(now: Long) { val all = files(); evict(all.map { Stored(it.path, it.length(), it.lastModified()) }, room, now).forEach { File(it).delete() } }
}
