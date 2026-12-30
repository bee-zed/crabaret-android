package com.crabaret.app

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.SocketTimeoutException
import java.net.URL
import java.net.URLEncoder
import java.util.UUID
import kotlin.math.abs

class App : Application() {
    override fun onCreate() { super.onCreate(); Device.begin(this); Known.begin(this); Server.begin(this); Pictures.begin(this); Kept.begin(this); Match.begin(this); Web.begin(this); Updates.begin(this) }
}

/** Lives as long as the app, for messages that must arrive after a screen has closed */
val always = CoroutineScope(SupervisorJob() + Dispatchers.IO)

/** [said]: what is wrong, when the server explains it in words */
class ServerError(val code: Int, body: String) : IOException("$code") {
    val said = try { JSONObject(body).optString("error") } catch (_: org.json.JSONException) { body.trim().trim('"').takeIf { (code in 400..429 || code in 502..504 && it.endsWith(".")) && it.length < 200 && !it.startsWith("<") && !it.startsWith("[") && !it.startsWith("{") && it != "Error processing request." } ?: "" }
}
/** What belongs to this phone and not to the person */
object Device {
    private lateinit var prefs: SharedPreferences
    var theme by mutableStateOf("dark"); private set
    /** The size films start in, as the number of lines; 0 is Auto */
    var quality by mutableIntStateOf(0); private set
    /** The most that kept pictures may take, in millions of bytes */
    var pictures by mutableIntStateOf(120); private set
    fun begin(c: Context) { prefs = c.getSharedPreferences("device", Context.MODE_PRIVATE); theme = prefs.getString("theme", "dark")!!; pictures = prefs.getInt("pictures", 120); quality = prefs.getInt("size", when (prefs.getLong("quality", 0)) { 4_000_000L -> 720; 1_500_000L -> 480; 700_000L -> 360; else -> 0 }); outside = prefs.getBoolean("outside", false); gestures = prefs.getBoolean("gestures", true); direction = prefs.getString("direction", "film")!!; left = prefs.getBoolean("left", false); if (prefs.contains("turned")) prefs.edit().remove("turned").apply(); leave = prefs.getString("leave", "window")!!; dark = prefs.getBoolean("dark", false); places = Places.of(prefs.getString("buttons", "")!!, firstPlaces) }
    /** Films open in another app instead of our own player */
    var outside by mutableStateOf(false); private set
    /** Brightness and volume by moving a finger up or down over the film */
    var gestures by mutableStateOf(true); private set
    fun outside(on: Boolean) { outside = on; prefs.edit().putBoolean("outside", on).apply() }
    fun gestures(on: Boolean) { gestures = on; prefs.edit().putBoolean("gestures", on).apply() }
    /** How a film opens: "film" (a wide one sideways, a tall one upright), "phone" (as the phone is held), "up" or "side".
     *  Until 0.3.0 there was a button that kept the picture as it was, for all films. What it kept was meant for one moment, so it is not taken over. */
    var direction by mutableStateOf("film"); private set
    fun direction(s: String) { direction = s; prefs.edit().putString("direction", s).apply() }
    /** The player shows the time that is left instead of the length of the film */
    var left by mutableStateOf(false); private set
    fun left(on: Boolean) { left = on; prefs.edit().putBoolean("left", on).apply() }
    /** What happens when the person leaves a film for another app: "window", "sound" or "pause" */
    var leave by mutableStateOf("window"); private set
    /** The sound goes on when the screen is switched off */
    var dark by mutableStateOf(false); private set
    fun leave(s: String) { leave = s; prefs.edit().putString("leave", s).apply() }
    /** The buttons under the film, as the person has arranged them. As long as nobody has, nothing is kept, so that a later order of ours counts. */
    var places by mutableStateOf(firstPlaces); private set
    fun places(p: Places) { places = p; prefs.edit().apply { if (p == firstPlaces) remove("buttons") else putString("buttons", "$p") }.apply() }
    fun dark(on: Boolean) { dark = on; prefs.edit().putBoolean("dark", on).apply() }
    /** The film another app is playing, and its length */
    fun playing(id: String, ticks: Long) = prefs.edit().putString("playing", id).putLong("length", ticks).apply()
    fun playing() = prefs.getString("playing", "")!! to prefs.getLong("length", 0)
    fun theme(s: String) { theme = s; prefs.edit().putString("theme", s).apply() }
    fun quality(n: Int) { quality = n; prefs.edit().putInt("size", n).apply() }
    fun pictures(mb: Int) { pictures = mb; prefs.edit().putInt("pictures", mb).apply(); Pictures.trim() }
}
data class Found(val address: String, val name: String, val id: String)

/** The ports in a list with commas. What is no port is left out. */
fun ports(list: String) = list.split(',').mapNotNull { it.trim().toIntOrNull()?.takeIf { p -> p in 1..65535 } }

/** The one server this app is signed in to. It speaks the Jellyfin API. */
object Server {
    private lateinit var prefs: SharedPreferences
    var address by mutableStateOf(""); private set
    var name by mutableStateOf(""); private set
    var token by mutableStateOf(""); private set
    @Volatile var userId = ""; private set
    /** The server's own id; empty while it is not known, and then nothing of it is kept */
    @Volatile var serverId = ""; private set
    /** Whose pages may be kept and shown */
    fun owner(): Owner? = if (token.isEmpty() || serverId.isEmpty() || userId.isEmpty()) null else Owner(serverId, userId)
    /** What the person signs in with */
    var userName by mutableStateOf(""); private set
    /** What others see. On a Jellyfin server both are one name. */
    val shown get() = me?.text("Name")?.ifEmpty { null } ?: userName
    /** Whether the server keeps the username apart from the name */
    val names get() = me?.has("Username") == true
    private fun login(u: JSONObject) = u.text("Username").ifEmpty { u.text("Name") }
    /** The signed-in person as the server knows them, with their settings and rights. Kept, so that a film can start before it is asked again. */
    var me by mutableStateOf<JSONObject?>(null); private set
    val admin get() = me?.optJSONObject("Policy")?.optBoolean("IsAdministrator") == true
    fun setting(k: String) = me?.optJSONObject("Configuration")?.text(k) ?: ""
    fun setting(k: String, other: Boolean) = me?.optJSONObject("Configuration")?.optBoolean(k, other) ?: other
    val autoNext get() = setting("EnableNextEpisodeAutoPlay", true)
    /** Goes up when the folders of the server have changed */
    var library by mutableIntStateOf(0)
    /** The folders the home screen shows, to see later whether an administrator has changed them for this person */
    var shared: List<String>? = null
    suspend fun compare() { val (t, was) = token to (shared ?: return); val now = list("/UserViews?userId=$userId").map { it.id }; if (t == token && now != was) { Kept.drop(owner()); library++; changes++ } }
    /** Goes up when something was watched or marked, so that screens load again, and what is kept of them goes */
    var changes: Int get() = turns.intValue; set(n) { turns.intValue = n; Kept.changed() }
    private val turns = mutableIntStateOf(0)
    val deviceId get() = prefs.getString("device", "")!!

    fun begin(c: Context) {
        prefs = c.getSharedPreferences("server", Context.MODE_PRIVATE)
        if (deviceId.isEmpty()) prefs.edit().putString("device", UUID.randomUUID().toString().replace("-", "")).apply()
        address = prefs.getString("address", "")!!; name = prefs.getString("name", "")!!; token = prefs.getString("token", "")!!
        userId = prefs.getString("user", "")!!; userName = prefs.getString("userName", "")!!
        me = try { prefs.getString("me", null)?.let { JSONObject(it) } } catch (_: org.json.JSONException) { null }
        // Versions up to 0.5.1 kept the id only in the list of servers
        serverId = prefs.getString("serverId", "")!!.ifEmpty { Known.all.firstOrNull { it.address == address }?.id.orEmpty() }
    }
    private fun save() = prefs.edit().putString("address", address).putString("name", name).putString("token", token).putString("serverId", serverId).putString("user", userId).putString("userName", userName).putString("me", me?.toString()).remove("autoNext").apply()

    // Headers may only hold plain characters
    private fun plain(s: String) = s.filter { it.code in 32..126 && it != '"' && it != ',' }.ifBlank { "Android" }
    fun header(): String = "MediaBrowser Client=\"Crabaret\", Device=\"${plain(Build.MODEL)}\", DeviceId=\"$deviceId\", Version=\"${BuildConfig.VERSION_NAME}\"" + if (token.isEmpty()) "" else ", Token=\"$token\""

    private fun call(method: String, url: String, body: JSONObject?, wait: Int): String {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.requestMethod = method; c.connectTimeout = minOf(wait, 8000); c.readTimeout = wait
            c.setRequestProperty("Authorization", header()); c.setRequestProperty("Accept", "application/json")
            if (body != null) { c.doOutput = true; c.setRequestProperty("Content-Type", "application/json"); c.outputStream.use { it.write(body.toString().toByteArray()) } }
            val code = c.responseCode
            val text = (if (code < 400) c.inputStream else c.errorStream)?.use { it.readBytes().decodeToString() } ?: ""
            if (code >= 400) throw ServerError(code, text)
            return text
        } finally { c.disconnect() }
    }
    private suspend fun ask(method: String, path: String, body: JSONObject? = null, wait: Int = 20_000): String = withContext(Dispatchers.IO) {
        val with = token
        try { call(method, address + path, body, wait) } catch (e: ServerError) {
            // Signed out from somewhere else, or the password was changed
            if (e.code == 401 && with.isNotEmpty() && with == token) withContext(Dispatchers.Main) { forget() }
            throw e
        }
    }
    suspend fun text(path: String): String = ask("GET", path)
    suspend fun get(path: String) = JSONObject(ask("GET", path))
    suspend fun list(path: String): List<Item> { val t = ask("GET", path); return items(if (t.startsWith("[")) JSONArray(t) else JSONObject(t).optJSONArray("Items")) }
    suspend fun post(path: String, body: JSONObject? = JSONObject(), wait: Int = 20_000): String = ask("POST", path, body, wait)
    /** Asks for the person's settings, which other apps may have changed */
    suspend fun look() { val t = token; val o = get("/Users/Me"); if (t == token) {
        // Other rights may mean that other titles are allowed
        val was = me?.optJSONObject("Policy")?.toString(); val other = was != null && was != o.optJSONObject("Policy")?.toString()
        me = o; userName = login(o); if (serverId.isEmpty()) serverId = o.text("ServerId"); save()
        // Also what is on the screens is fetched again
        if (other) { Kept.drop(owner()); library++; changes++ } } }
    /** Changes the one name a person has on a Jellyfin server, which wants everything about the person at once */
    suspend fun rename(to: String) { val o = get("/Users/Me"); post("/Users?userId=$userId", o.put("Name", to)) }
    private val one = Mutex()
    /** Changes one setting of the person. The server takes all of them at once, so they are read again just before. */
    suspend fun set(k: String, v: Any) = one.withLock { val t = token; val o = get("/Users/Me"); post("/Users/Configuration?userId=$userId", o.getJSONObject("Configuration").put(k, v)); if (t == token) { me = o; save() } }
    /** The server has a new name, or answers at another port. Behind another address (a proxy) the port is not ours to change. */
    fun moved(to: String, from: Int, port: Int) { name = to; if (from != port && address.endsWith(":$from")) address = address.removeSuffix(":$from") + ":$port"; save(); Known.now(address, name) }
    /** Whether this address can be read without a sign-in */
    suspend fun open(url: String) = withContext(Dispatchers.IO) { try { val c = URL(url).openConnection() as HttpURLConnection; try { c.connectTimeout = 4000; c.readTimeout = 8000; c.responseCode == 200 } finally { c.disconnect() } } catch (_: IOException) { false } }
    suspend fun awake() = withContext(Dispatchers.IO) { hello(address, 2000) != null }
    /** The number the server is known by, which the web app wants to have */
    suspend fun identity() = withContext(Dispatchers.IO) { hello(address)?.id }
    suspend fun meet(at: String) = withContext(Dispatchers.IO) { hello(at) }
    suspend fun delete(path: String): String = ask("DELETE", path)

    private fun hello(at: String, wait: Int = 4000): Found? = try {
        val o = JSONObject(call("GET", "$at/System/Info/Public", null, wait)); if (o.has("Id")) Found(at, o.optString("ServerName", at), o.getString("Id")) else null
    } catch (_: Exception) { null }

    /** Asks the home network, and this phone itself: it may be the server. Each is told as soon as it answers, and may be told more than once. */
    suspend fun search(tell: suspend (Found) -> Unit): Unit = withContext(Dispatchers.IO) { coroutineScope {
        PORTS.forEach { launch { hello("http://127.0.0.1:$it", 1500)?.let { found -> tell(found) } } }
        launch {
            try { DatagramSocket().use { s ->
                s.broadcast = true; s.soTimeout = 400
                val q = "Who is JellyfinServer?".toByteArray()
                val to = NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp && !it.isLoopback }.flatMap { it.interfaceAddresses }.mapNotNull { it.broadcast } + InetAddress.getByName("255.255.255.255")
                val end = System.currentTimeMillis() + 2500; var again = 0L; val b = ByteArray(2048)
                while (System.currentTimeMillis() < end) {
                    if (System.currentTimeMillis() >= again) { again = System.currentTimeMillis() + 1000; to.distinct().forEach { try { s.send(DatagramPacket(q, q.size, it, BuildConfig.DISCOVERY)) } catch (_: IOException) {} } }
                    val p = DatagramPacket(b, b.size)
                    try { s.receive(p); val o = JSONObject(String(b, 0, p.length)); tell(Found(o.getString("Address").trimEnd('/'), o.getString("Name"), o.getString("Id"))) } catch (_: SocketTimeoutException) {} catch (_: org.json.JSONException) {}
                }
            } } catch (_: IOException) {}
        }
    } }

    /** Where a server is looked for on this phone, and at an address typed without a port: Crabaret's own and Jellyfin's. A test app can be built with others. */
    private val PORTS = ports(BuildConfig.PORTS)
    /** An address typed by a person: the start and the port may be missing */
    suspend fun find(typed: String): Found? = withContext(Dispatchers.IO) {
        val t = typed.trim().trimEnd('/').removeSuffix("/web")
        if (t.isEmpty()) return@withContext null
        val full = if (t.contains("://")) t else "http://$t"
        val bare = !Regex(":\\d+$").containsMatchIn(full.substringAfter("://").substringBefore('/'))
        // Our own port, then the one of Jellyfin and of Crabaret up to 0.4.1. All are asked at once; the first in this order that answers counts.
        val tries = buildList { if (bare && full.startsWith("http://")) PORTS.forEach { add("$full:$it") }; add(full); if (!t.contains("://")) add("https://$t") }
        // Not in this scope, which would wait for the silent ones too
        val asked = tries.map { CoroutineScope(Dispatchers.IO).async { hello(it, 5000) } }
        asked.firstNotNullOfOrNull { it.await() }
    }
    fun choose(f: Found) { Known.use(f); if (f.address != address) userName = ""; address = f.address; name = f.name; serverId = f.id; token = ""; userId = ""; save(); Match.fresh() }
    suspend fun signIn(user: String, password: String) {
        val o = JSONObject(ask("POST", "/Users/AuthenticateByName", JSONObject().put("Username", user).put("Pw", password)))
        val u = o.getJSONObject("User")
        userId = u.getString("Id"); userName = login(u); me = u; serverId = o.text("ServerId").ifEmpty { serverId }
        token = o.getString("AccessToken"); save()
        // Another server may answer at this address by now
        val at = address; always.launch(Dispatchers.Main) { withContext(Dispatchers.IO) { hello(at) }?.let { if (at == address && token.isNotEmpty()) { name = it.name; if (serverId.isEmpty()) serverId = it.id; save() } } }
    }
    /** What the server allows somebody without an account; null when it does not say, as other servers and older ones do */
    suspend fun welcome(): Welcome? = try { val o = JSONObject(ask("GET", "/Crabaret/Welcome")); Welcome(o.getBoolean("HasAdministrator"), o.getBoolean("MaySetUp"), o.getBoolean("MaySignUp")) } catch (_: IOException) { null } catch (_: org.json.JSONException) { null }
    /** Makes an account, or ([first]) the first one, which looks after the server. True: it must wait until an administrator lets it in. */
    suspend fun join(first: Boolean, user: String, password: String, name: String, mail: String): Boolean {
        val a = ask("POST", if (first) "/Crabaret/SetUp" else "/Crabaret/SignUp", JSONObject().put("Username", user).put("Password", password).apply { if (name.isNotEmpty()) put("Name", name); if (mail.isNotEmpty()) put("Email", mail) })
        return try { JSONObject(a).optBoolean("Waiting") } catch (_: org.json.JSONException) { false } }
    fun signOut() {
        val (t, a) = token to address
        val h = header()
        forget()
        always.launchQuietly { val c = URL("$a/Sessions/Logout").openConnection() as HttpURLConnection; try { c.requestMethod = "POST"; c.connectTimeout = 5000; c.readTimeout = 5000; c.setRequestProperty("Authorization", h); if (t.isNotEmpty()) c.responseCode } finally { c.disconnect() } }
    }
    private fun forget() { Film.now?.close(); Marked.close(); Kept.drop(owner()); Pictures.drop(); token = ""; userId = ""; me = null; shared = null; Hub.forget(); save(); Web.clear() }
    fun leave() { if (token.isNotEmpty()) signOut(); address = ""; name = ""; userName = ""; save(); Web.clear(); Match.fresh() }
}
data class Welcome(val ready: Boolean, val setUp: Boolean, val signUp: Boolean)
fun CoroutineScope.launchQuietly(work: suspend () -> Unit) = launch { try { work() } catch (_: IOException) {} catch (_: org.json.JSONException) {} }
/** For the last word about a film: a connection that has rested for long may be dead without the phone knowing, and a lost message would leave the converter taken */
fun CoroutineScope.insist(work: suspend () -> Unit) = launch { for (n in 1..4) { try { work(); return@launch } catch (e: ServerError) { return@launch } catch (e: IOException) { kotlinx.coroutines.delay(700L * n) } } }
fun code(s: String): String = URLEncoder.encode(s, "UTF-8")

data class Person(val name: String, val role: String)
/** A picture to ask the server for. [blur] is its BlurHash, if the server sends one, and [shape] its width by height: both are for what is shown until the picture is there. */
data class Art(val path: String, val blur: String? = null, val shape: Float = 16f / 9)
data class Item(
    val id: String, val name: String, val type: String, val year: Int, val rating: Double, val official: String, val ticks: Long, val overview: String, val tagline: String, val genres: List<String>,
    val seriesId: String, val seriesName: String, val seasonId: String, val index: Int, val season: Int, val collection: String, val people: List<Person>,
    val primary: Art?, val backdrop: Art?, val logo: Art?, val thumb: Art?, val seriesPoster: Art?,
    val position: Long, val percent: Float, val played: Boolean, val favorite: Boolean, val unplayed: Int, val height: Int, val shape: Float, val seasonName: String = "",
    /** A folder: how many videos lie below it, however deep; -1: the server did not say */
    val videos: Int = -1,
    /** A music video */
    val artists: String = "", val album: String = "",
) {
    /** A home video or a music video: its pictures are wide, never a poster */
    val isVideo get() = type == "Video" || type == "MusicVideo"
    val isEpisode get() = type == "Episode"
    val isFolder get() = type == "Series" || type == "Season" || type == "CollectionFolder" || type == "Folder"
    val poster get() = if (isEpisode) seriesPoster ?: primary else primary ?: seriesPoster
    /** A wide picture: a frame of the episode, or the film's scenery */
    val wide get() = if (isEpisode) primary ?: thumb ?: backdrop else thumb ?: backdrop ?: primary
    val number get() = if (season >= 0 && index >= 0) "S$season E$index" else if (index >= 0) "Episode $index" else ""
}
fun JSONObject.text(k: String) = if (isNull(k)) "" else optString(k)
private fun JSONArray?.all(): List<JSONObject> = if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }
fun items(a: JSONArray?): List<Item> = a.all().map(::item)
/** Width by height, as far as the server knows; 0: it does not say. Some servers say how a film from a phone is turned. */
fun shape(o: JSONObject): Float { val w = o.optInt("Width"); val h = o.optInt("Height"); return if (w <= 0 || h <= 0) 0f else if (abs(o.optInt("Rotation")) % 180 == 90) h.toFloat() / w else w.toFloat() / h }
fun item(o: JSONObject): Item {
    val id = o.getString("Id"); val tags = o.optJSONObject("ImageTags") ?: JSONObject(); val u = o.optJSONObject("UserData") ?: JSONObject()
    // The BlurHashes are told by kind and tag, also those of the series' and the parent's pictures. A logo gets none: a BlurHash has no
    // see-through parts, and would paint a box where only the lettering belongs.
    val blurs = o.optJSONObject("ImageBlurHashes")
    fun picture(of: String, kind: String, tag: String, shape: Float = 16f / 9) = if (of.isEmpty() || tag.isEmpty()) null else Art("/Items/$of/Images/$kind?tag=${code(tag)}", if (kind == "Logo") null else blurs?.optJSONObject(kind)?.text(tag)?.ifEmpty { null }, shape)
    val type = o.text("Type"); val ratio = o.optDouble("PrimaryImageAspectRatio", 0.0).toFloat()
    // An item's own main picture is a poster, but wide for an episode, a home or music video and a library
    val main = if (ratio > 0) ratio else if (type in listOf("Episode", "CollectionFolder", "UserView", "Video", "MusicVideo")) 16f / 9 else 2f / 3
    val own = o.optJSONArray("BackdropImageTags")?.optString(0) ?: ""; val parent = o.optJSONArray("ParentBackdropImageTags")?.optString(0) ?: ""
    val series = o.text("SeriesId")
    val video = o.optJSONArray("MediaStreams").all().firstOrNull { it.optString("Type") == "Video" }
    return Item(
        id, o.text("Name"), type, o.optInt("ProductionYear"), o.optDouble("CommunityRating", 0.0), o.text("OfficialRating"), o.optLong("RunTimeTicks"), o.text("Overview"), o.optJSONArray("Taglines")?.optString(0) ?: "",
        o.optJSONArray("Genres")?.let { g -> (0 until g.length()).map { g.getString(it) } } ?: emptyList(), series, o.text("SeriesName"), o.text("SeasonId"), o.optInt("IndexNumber", -1), o.optInt("ParentIndexNumber", -1), o.text("CollectionType"),
        o.optJSONArray("People").all().map { Person(it.text("Name"), it.text("Role").ifEmpty { it.text("Type") }) }.distinctBy { it.name },
        picture(id, "Primary", tags.text("Primary"), main), picture(id, "Backdrop", own) ?: picture(o.text("ParentBackdropItemId"), "Backdrop", parent), picture(id, "Logo", tags.text("Logo")) ?: picture(o.text("ParentLogoItemId"), "Logo", o.text("ParentLogoImageTag")),
        picture(id, "Thumb", tags.text("Thumb")) ?: picture(o.text("ParentThumbItemId"), "Thumb", o.text("ParentThumbImageTag")), picture(series, "Primary", o.text("SeriesPrimaryImageTag"), 2f / 3),
        u.optLong("PlaybackPositionTicks"), u.optDouble("PlayedPercentage", 0.0).toFloat(), u.optBoolean("Played"), u.optBoolean("IsFavorite"), u.optInt("UnplayedItemCount"), video?.optInt("Height") ?: 0, shape(video ?: o), o.text("SeasonName"),
        if (o.has("RecursiveItemCount")) o.optInt("RecursiveItemCount") else -1,
        o.optJSONArray("Artists")?.let { a -> (0 until a.length()).map { a.optString(it) }.filter { it.isNotEmpty() }.joinToString(", ") }.orEmpty().ifEmpty { o.text("AlbumArtist") }, o.text("Album"),
    )
}
fun JSONArray?.objects() = all()
/** 1 h 42 min */
fun length(ticks: Long): String { val m = ((ticks / 10_000_000 + 30) / 60).toInt(); return when { ticks <= 0 -> ""; m < 1 -> "1 min"; m < 60 -> "$m min"; m % 60 == 0 -> "${m / 60} h"; else -> "${m / 60} h ${m % 60} min" } }
/** What to tell a person when something went wrong */
fun words(e: Throwable): String = when {
    e is ServerError && e.said.isNotEmpty() -> e.said
    e is ServerError && e.code == 401 -> "Please sign in again."
    e is ServerError && e.code == 404 -> "This is no longer on the server."
    e is ServerError && e.code == 403 -> "Your account is not allowed to do this."
    e is ServerError -> "The server had a problem (${e.code})."
    e is SocketTimeoutException -> "The server takes too long to answer."
    e is IOException -> "Cannot reach the server. Is it on, and are you on the same Wi-Fi?"
    else -> "Something went wrong."
}
