package com.crabaret.app

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.security.MessageDigest

/** Says what the newest versions are. A test build can ask somewhere else (-PtestUpdates), the app that is given out cannot. */
private const val LATEST = "https://github.com/bee-zed/crabaret/releases/latest/download/latest.json"
private const val DAY = 24 * 3600_000L

/** A newer version of this app, as latest.json describes it */
private class Release(val version: String, val code: Long, val url: String, val size: Long, val sha: String, val notes: String)
/** Something is wrong with what came, and [message] says it to the person */
private class Refused(message: String) : IOException(message)

/** Finding, fetching and handing over a newer version of this app. Nothing is installed without a press here and another one in Android's own question. */
object Updates {
    private lateinit var app: Context; private lateinit var prefs: SharedPreferences
    private val source = BuildConfig.UPDATES.ifEmpty { LATEST }
    /** Looks by itself, once a day at most */
    var daily by mutableStateOf(true); private set
    private var newer by mutableStateOf<Release?>(null)
    private var seen by mutableStateOf("")
    private var said by mutableStateOf<String?>(null); private var bad by mutableStateOf(false)
    private var looking by mutableStateOf(false)
    /** How much has come, of [Release.size]; -1: nothing is being fetched */
    private var got by mutableLongStateOf(-1L)
    private var job: Job? = null
    /** For the list of settings */
    val word get() = newer?.let { "Version ${it.version} is available" } ?: ""
    /** A quiet note, until it is closed */
    val note get() = newer?.takeIf { it.version != seen }?.let { "Version ${it.version} of this app is available" }

    fun begin(c: Context) { app = c.applicationContext; prefs = c.getSharedPreferences("updates", Context.MODE_PRIVATE)
        daily = prefs.getBoolean("daily", true); seen = prefs.getString("seen", "")!!; newer = try { prefs.getString("newer", null)?.let(::read) } catch (_: Refused) { null }
        if (newer == null) file().delete() }
    fun daily(on: Boolean) { daily = on; prefs.edit().putBoolean("daily", on).apply(); if (on) start() }
    fun close() { seen = newer?.version ?: return; prefs.edit().putString("seen", seen).apply() }
    /** The app has come to the front. A look that finds nothing says nothing. */
    fun start() { val now = System.currentTimeMillis(); val last = prefs.getLong("asked", 0)
        if (daily && !looking && (now - last >= DAY || last > now)) look(false) }

    private fun look(asked: Boolean) { if (looking || job?.isActive == true) return; looking = true; if (asked) said = null
        prefs.edit().putLong("asked", System.currentTimeMillis()).apply()
        always.launch(Dispatchers.Main) {
            try { val t = withContext(Dispatchers.IO) { fetch(source) { i, _ -> text(i) } }; val r = read(t); newer = r; prefs.edit().apply { if (r == null) remove("newer") else putString("newer", t) }.apply()
                if (asked && r == null) tell("This is the newest version.", false)
            } catch (e: Refused) { if (asked) tell(e.message!!) } catch (_: IOException) { if (asked) tell("Cannot reach the page with the updates. Is there an internet connection?") } finally { looking = false } } }
    private fun tell(s: String, wrong: Boolean = true) { said = s; bad = wrong }
    private fun text(i: InputStream): String { val b = ByteArray(65_536); var n = 0; while (n < b.size) { val r = i.read(b, n, b.size - n); if (r < 0) break; n += r }; return String(b, 0, n) }

    /** Null: this version is the newest one */
    private fun read(t: String): Release? = try {
        val o = JSONObject(t); val f = o.getJSONObject("files").optJSONObject("client-android") ?: throw Refused(NONE)
        val r = Release(o.getString("version"), f.getLong("versionCode"), f.getString("url"), f.getLong("size"), f.getString("sha256").lowercase(), o.optString("notes"))
        if (!Regex("[0-9A-Za-z.+-]{1,30}").matches(r.version) || !Regex("[0-9a-f]{64}").matches(r.sha) || r.size !in 1..300_000_000L || !mine(r.url)) throw Refused("The information about updates is not valid.")
        r.takeIf { it.code > BuildConfig.VERSION_CODE }
    } catch (_: JSONException) { throw Refused("The information about updates is not valid.") }

    /** Only files of this project's own releases */
    private fun mine(url: String): Boolean {
        if (BuildConfig.UPDATES.isNotEmpty()) return url.startsWith(BuildConfig.UPDATES.substringBeforeLast('/') + "/")
        val u = try { URI(url) } catch (_: java.net.URISyntaxException) { return false }
        return safe(u) && u.host == "github.com" && ".." !in url && Regex("/bee-zed/crabaret/releases/[A-Za-z0-9._/-]+").matches(u.rawPath ?: "")
    }
    private fun safe(u: URI) = u.scheme == "https" && u.rawUserInfo == null && (u.port == -1 || u.port == 443)
    /** GitHub keeps the files elsewhere and sends one there */
    private fun near(u: URI) = BuildConfig.UPDATES.isNotEmpty() || safe(u) && (u.host == "github.com" || u.host?.endsWith(".githubusercontent.com") == true)
    /** Each step is looked at before it is taken. Nothing about the person, the phone or the server goes along. */
    private inline fun <T> fetch(from: String, use: (InputStream, Long) -> T): T {
        if (!mine(from)) throw Refused("The address of the update is not one of this project.")
        var u = URI(from)
        repeat(6) {
            if (!near(u)) throw Refused("The update leads to an address that is not allowed.")
            val c = URL(u.toString()).openConnection() as HttpURLConnection
            try { c.instanceFollowRedirects = false; c.connectTimeout = 10_000; c.readTimeout = 20_000; c.setRequestProperty("User-Agent", "Crabaret"); c.setRequestProperty("Accept-Encoding", "identity")
                when (c.responseCode) {
                    200 -> return c.inputStream.use { use(it, c.contentLengthLong) }
                    301, 302, 303, 307, 308 -> u = try { u.resolve(c.getHeaderField("Location") ?: throw Refused(NONE)) } catch (_: IllegalArgumentException) { throw Refused(NONE) }
                    404, 410 -> throw Refused(NONE)
                    else -> throw Refused("The page with the updates had a problem (${c.responseCode}).")
                } } finally { c.disconnect() }
        }
        throw Refused("The update leads to too many other addresses.")
    }
    private const val NONE = "No information about updates was found."

    private fun file() = File(app.cacheDir, "update.apk")
    private fun fit(f: File, r: Release): Boolean { if (f.length() != r.size) return false; val d = MessageDigest.getInstance("SHA-256"); f.inputStream().use { i -> val b = ByteArray(65_536); while (true) { val n = i.read(b); if (n < 0) break; d.update(b, 0, n) } }; return d.digest().joinToString("") { "%02x".format(it) } == r.sha }

    private fun get(r: Release) { if (job?.isActive == true) return; said = null; got = 0
        job = always.launch(Dispatchers.Main) {
            try { withContext(Dispatchers.IO) { val f = file()
                    if (!(f.exists() && fit(f, r))) { f.delete()
                        fetch(r.url) { i, long -> if (long >= 0 && long != r.size) throw Refused("The file does not have the size it should have. Nothing was installed.")
                            f.outputStream().use { o -> val b = ByteArray(65_536); var n = 0L; while (true) { coroutineContext.ensureActive(); val k = i.read(b); if (k < 0) break; n += k; if (n > r.size) throw Refused("The file does not have the size it should have. Nothing was installed."); o.write(b, 0, k); val m = n; if (m == r.size || m - got > 40_000) got = m } } }
                        if (!fit(f, r)) throw Refused("The file is not the one that was announced. Nothing was installed.") }
                    check(f, r); hand(f, r) }
            } catch (e: CancellationException) { file().delete(); throw e
            } catch (e: Refused) { file().delete(); tell(e.message!!) } catch (_: IOException) { file().delete(); tell("The download did not finish. Is there an internet connection, and enough space?") } catch (_: SecurityException) { tell("This phone does not allow installing.") } finally { got = -1 } } }
    private fun stop() { job?.cancel(); job = null; got = -1; tell("The download was cancelled.", false) }

    /** It must be this app, newer, and signed with the same key. Android looks at the last two again. */
    private fun check(f: File, r: Release) {
        val m = app.packageManager; val p = info { m.getPackageArchiveInfo(f.path, it) } ?: throw Refused("The file is not an app. Nothing was installed.")
        if (p.packageName != app.packageName) throw Refused("The file is another app. Nothing was installed.")
        val code = if (Build.VERSION.SDK_INT >= 28) p.longVersionCode else @Suppress("DEPRECATION") p.versionCode.toLong()
        if (code != r.code || code <= BuildConfig.VERSION_CODE) throw Refused("The file is not the version that was announced. Nothing was installed.")
        val own = signers(info { m.getPackageInfo(app.packageName, it) }); if (own.isEmpty() || signers(p) != own) throw Refused("The file is not signed by the makers of this app. Nothing was installed.")
    }
    /** Some phones do not give the certificates of a file in the new way, so the old one is asked as well */
    @Suppress("DEPRECATION")
    private fun info(ask: (Int) -> PackageInfo?): PackageInfo? = (if (Build.VERSION.SDK_INT >= 28) ask(PackageManager.GET_SIGNING_CERTIFICATES)?.takeIf { it.signingInfo?.apkContentsSigners?.isNotEmpty() == true } else null) ?: ask(PackageManager.GET_SIGNATURES)
    @Suppress("DEPRECATION")
    private fun signers(p: PackageInfo?): Set<String> = ((if (Build.VERSION.SDK_INT >= 28) p?.signingInfo?.apkContentsSigners else null) ?: p?.signatures).orEmpty().filterNotNull().map { it.toCharsString() }.toSet()

    /** To Android's installer, which asks the person */
    private suspend fun hand(f: File, r: Release) {
        val i = app.packageManager.packageInstaller; i.mySessions.forEach { try { i.abandonSession(it.sessionId) } catch (_: SecurityException) {} }
        val p = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply { setAppPackageName(app.packageName); setSize(r.size); if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED) }
        val id = i.createSession(p); val what = "${app.packageName}.INSTALLED"
        withContext(Dispatchers.Main) { ContextCompat.registerReceiver(app, object : BroadcastReceiver() {
            override fun onReceive(c: Context, a: Intent) { if (a.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1) != id) return
                val s = a.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
                if (s == PackageInstaller.STATUS_PENDING_USER_ACTION) { @Suppress("DEPRECATION") a.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)?.let { app.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }; return }
                app.unregisterReceiver(this)
                when (s) { PackageInstaller.STATUS_SUCCESS -> {}; PackageInstaller.STATUS_FAILURE_ABORTED -> tell("The update was not installed.", false); PackageInstaller.STATUS_FAILURE_STORAGE -> tell("There is not enough space on this phone."); else -> tell("Android did not install the update. You can try again.") } }
        }, IntentFilter(what), ContextCompat.RECEIVER_NOT_EXPORTED) }
        try { i.openSession(id).use { s -> s.openWrite("app", 0, r.size).use { o -> f.inputStream().use { it.copyTo(o) }; s.fsync(o) }
            s.commit(PendingIntent.getBroadcast(app, id, Intent(what).setPackage(app.packageName), PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0).intentSender) }
        } catch (e: IOException) { i.abandonSession(id); throw e }
    }

    /** All about updates: on the page About, and where this app is too old for a server */
    @Composable
    fun Box() { val c = LocalContext.current; val r = newer
        // Android's setting may have changed while the person was there
        var allowed by remember { mutableStateOf(c.packageManager.canRequestPackageInstalls()) }; androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_RESUME) { allowed = c.packageManager.canRequestPackageInstalls() }
        // Whoever reads it here needs no note about it any more
        LaunchedEffect(r) { if (r != null) close() }
        Column(Modifier.fillMaxWidth()) {
            if (r != null) { Text("Version ${r.version} is available, ${"%.1f".format(r.size / 1e6)} MB. You have ${BuildConfig.VERSION_NAME}.", leading = 1.4f)
                if (notes(r) != null) Text("What is new", Modifier.tap { notes(r)?.let { browse(c, it) } }.padding(vertical = 12.dp), weight = 600, color = Ui.accent) else Spacer(Modifier.height(12.dp))
                if (got >= 0) { val part = (got.toFloat() / r.size).coerceIn(0f, 1f)
                    Box(Modifier.fillMaxWidth().height(6.dp).clip(Ui.pill).background(Ui.tonal).semantics { progressBarRangeInfo = ProgressBarRangeInfo(part, 0f..1f) }) { Box(Modifier.fillMaxWidth(part).fillMaxHeight().background(Ui.accent)) }
                    Text(if (got >= r.size) "Checking the file" else "%.1f of %.1f MB".format(got / 1e6, r.size / 1e6), Modifier.padding(top = 8.dp, bottom = 12.dp), 14.sp, color = Ui.muted); if (got < r.size) Button("Cancel", main = false) { stop() }
                } else if (!allowed) { Text("Android must first allow this app to install apps. It is only used for updates of Crabaret, after you press the button here and confirm it once more. You can take it back afterwards.", color = Ui.muted, leading = 1.4f); Spacer(Modifier.height(12.dp))
                    Button("Open Android's setting", Modifier.broad()) { try { c.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${c.packageName}"))) } catch (_: android.content.ActivityNotFoundException) { tell("Look in the phone's settings for \"Install unknown apps\".") } }
                } else Button("Download and install", Modifier.broad()) { get(r) }
            } else Button(if (looking) "Looking" else "Check now", main = false, on = !looking) { look(true) }
            said?.let { Text(it, Modifier.padding(top = 12.dp).semantics { liveRegion = LiveRegionMode.Polite }, color = if (bad) Ui.negative else Ui.positive, leading = 1.4f) }
        }
    }
    private fun notes(r: Release) = r.notes.takeIf { mine(it) }
    /** The switch for looking by itself; nothing where a store does it */
    @Composable
    fun Switch() = Toggle("Check for updates", "Once a day at most, while the app is open. It only asks GitHub which version is the newest. Nothing is installed without you.", daily) { daily(it) }
    /** Where this app is too old for a server: looks at once */
    @Composable
    fun Now() { LaunchedEffect(Unit) { if (newer == null) look(true) }; Box() }
}
