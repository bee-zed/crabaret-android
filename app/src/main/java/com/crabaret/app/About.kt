package com.crabaret.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

private const val SOURCE = "https://github.com/bee-zed/crabaret"

/** How the person who looks after the server gets a newer one */
private fun howTo(platform: String) = when (platform) {
    "android" -> "On the phone that runs the server, open Crabaret Server and look for updates under Settings. Or install the newest version from $SOURCE/releases."
    "windows", "linux" -> "On the computer that runs the server, install the newest version from $SOURCE/releases. With Docker: make the newest image and start it again."
    else -> "Install the newest Crabaret Server from $SOURCE/releases, on the phone or computer that runs it."
}
/** What the two versions mean for the person, or nothing when all is well */
fun mismatch(): String? = when (Match.fit) {
    Fit.BEHIND, Fit.OLD_SERVER -> "This server is older than the app. Some things may not work as well as they should."
    Fit.OLD_APP -> "This app is older than the server. Some things may not work as well as they should."
    else -> null
}
@Composable
fun Learn(modifier: Modifier = Modifier) { val c = LocalContext.current; Text("Learn more", modifier.tap { browse(c, LEARN) }.padding(vertical = 12.dp), weight = 600, color = Ui.accent) }

/** App and server do not understand each other */
@Composable
fun Unfit() { val s = Match.server; val app = Match.fit == Fit.OLD_APP
    Front(if (app) "This app is too old for the server" else "The server is too old for this app", "${Server.name}: ${s?.label ?: CRABARET}. This app: ${BuildConfig.VERSION_NAME}.") {
    val c = LocalContext.current; var how by remember { mutableStateOf(false) }; var busy by remember { mutableStateOf(false) }; var said by remember { mutableStateOf<String?>(null) }; val run = rememberCoroutineScope(); val able = remember { Web.able() }
    Text((if (app) "The server needs a newer version of this app." else "This app needs a newer version of the server.") + " Until then you can use the server's web version" + if (able) " here." else ". This phone's web view is missing or too old, so it opens in your browser.", leading = 1.4f)
    Learn(); Spacer(Modifier.height(8.dp))
    Button(if (able) "Open the web version" else "Open the web version in the browser", Modifier.fillMaxWidth()) { if (able) Match.web(true) else browse(c, "${Server.address}/web/") }
    Spacer(Modifier.height(10.dp))
    if (!how) Button(if (app) "Update this app" else "How to update the server", Modifier.fillMaxWidth(), main = false) { how = true }
    else Column(Modifier.fillMaxWidth().clip(Ui.panel).background(Ui.surface).padding(16.dp)) { if (app) Updates.Now() else Text(howTo(s?.platform.orEmpty()), leading = 1.4f) }
    Spacer(Modifier.height(10.dp))
    Button(if (busy) "Checking" else "Check again", Modifier.fillMaxWidth(), main = false, on = !busy) { busy = true; said = null; run.launch { val answered = Match.check(); busy = false; said = if (answered) "Nothing has changed yet." else "The server does not answer." } }
    said?.let { Text(it, Modifier.padding(top = 10.dp).semantics { liveRegion = LiveRegionMode.Polite }, 14.sp, color = Ui.muted) }
    Another()
} }

/** One quiet line above the tabs. A newer app comes first: with it the rest may be solved. */
@Composable
fun Notes(nav: Nav) { val c = LocalContext.current; val new = Updates.note
    if (new != null) Strip(new, "See", { Updates.close(); nav.settings(Section.About) }, Updates::close)
    else if (Match.note) Strip("This server is older than the app. Some things are missing until it is updated.", "Learn more", { Match.read(); browse(c, LEARN) }, Match::read) }
@Composable
fun Strip(s: String, more: String, does: () -> Unit, close: () -> Unit) = Row(Modifier.fillMaxWidth().background(Ui.raised).padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
    Text(s, Modifier.weight(1f).padding(vertical = 10.dp).semantics { liveRegion = LiveRegionMode.Polite }, 14.sp, leading = 1.3f)
    if (more.isNotEmpty()) Box(Modifier.heightIn(min = 48.dp).tap(does = does).padding(horizontal = 12.dp), Alignment.Center) { Text(more, size = 14.sp, weight = 600, color = Ui.accent) }
    IconButton(Icons.close, "Close this note", color = Ui.muted, size = 18.dp, does = close)
}

@Composable
fun About(nav: Nav) { val c = LocalContext.current
    LaunchedEffect(Unit) { Match.look() }; val kind = Match.server; val wrong = mismatch()
    Group("Versions") {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) { Text("App", size = 16.sp, weight = 500); Text(BuildConfig.VERSION_NAME, size = 14.sp, color = Ui.muted) }
        Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) { Text("Server", size = 16.sp, weight = 500); Text(kind?.label ?: "Not known", size = 14.sp, color = Ui.muted); Text("${Server.name}, ${Server.address.substringAfter("://")}", size = 14.sp, color = Ui.muted, leading = 1.35f)
            if (kind?.name == "Jellyfin") Text("Settings that only a Crabaret server has are left out.", Modifier.padding(top = 4.dp), 14.sp, color = Ui.muted, leading = 1.35f) }
        if (wrong != null) Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp)) { Text(wrong, leading = 1.35f); Learn() }
    }
    Group("Updates") { Updates.Switch(); Column(Modifier.padding(16.dp)) { Updates.Box() } }
    Group("Crabaret") {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) { Text("An app for films and series from a server of your own. A separate project, not made or endorsed by the Jellyfin team.", size = 14.sp, color = Ui.muted, leading = 1.35f) }
        Entry("Source code", SOURCE.substringAfter("://")) { browse(c, SOURCE) }
        Entry("Licence", "GNU General Public License, version 2 or later. The finished app is shared under version 3.") { nav.open(SettingPage(Section.Licence, JSONObject().put("name", "GNU General Public License 3").put("file", "LICENSE-GPL-3"))) }
        Entry("Version 2 of the licence") { nav.open(SettingPage(Section.Licence, JSONObject().put("name", "GNU General Public License 2").put("file", "LICENSE"))) }
        Entry("Parts by others", "Their makers and licences") { nav.open(SettingPage(Section.Parts)) }
    }
}
/** Made while the app is built, from what is really in it (app/build.gradle) */
@Composable
fun Parts(nav: Nav) { val c = LocalContext.current; val all = remember { JSONArray(c.assets.open("parts.json").use { it.readBytes().decodeToString() }).objects() }
    Text("This app contains these parts. Thank you to all who make them.", Modifier.padding(top = 8.dp), color = Ui.muted)
    all.forEach { p -> Group(p.text("name")) {
        val parts = p.optJSONArray("parts"); val names = List(parts?.length() ?: 0) { parts!!.getString(it) }
        Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) { Text("Copyright ${p.text("by")}", size = 14.sp, leading = 1.35f); if (p.text("notice").isNotEmpty()) Text(p.text("notice"), size = 14.sp, color = Ui.muted, leading = 1.35f)
            if (names.isNotEmpty()) Text(names.joinToString(", "), Modifier.padding(top = 4.dp), 13.sp, color = Ui.faint, leading = 1.35f) }
        Entry(p.text("licence")) { nav.open(SettingPage(Section.Licence, JSONObject().put("name", p.text("licence")).put("file", p.text("file")))) }
    } } }
@Composable
fun Licence(file: String) { val c = LocalContext.current; val t = remember(file) { c.assets.open("licences/$file.txt").use { it.readBytes().decodeToString() }.split(Regex("\n\\s*\n")).map { p -> p.trim().replace(Regex("\\s*\n\\s*"), " ") }.filter { it.isNotEmpty() } }
    t.forEach { Text(it, Modifier.padding(top = 12.dp), 14.sp, color = Ui.muted, leading = 1.45f) } }
