package com.crabaret.app

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.ActivityInfo
import android.net.Uri
import android.view.View
import android.view.ViewGroup
import android.webkit.ConsoleMessage
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.ServiceWorkerClient
import android.webkit.ServiceWorkerController
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.File
import java.security.MessageDigest

/** The server's own web app inside this one, for when the two do not understand each other. What it keeps on the phone is ours to clear. */
object Web {
    private lateinit var app: Context; private lateinit var prefs: SharedPreferences
    /** The web app needs at least this version of Android's web view; with an older one the browser does better */
    private const val OLDEST = 105
    private var wiping: Job? = null

    fun begin(c: Context) { app = c.applicationContext; prefs = c.getSharedPreferences("web", Context.MODE_PRIVATE)
        // What could not be cleared while the page was still there
        if (prefs.getBoolean("wipe", false)) { File(app.dataDir, "app_webview").deleteRecursively(); File(app.cacheDir, "WebView").deleteRecursively(); prefs.edit().remove("wipe").apply() } }
    /** Whether this phone can show it inside the app. Asked without loading the web view. */
    fun able(): Boolean = try { (WebView.getCurrentWebViewPackage()?.versionName?.substringBefore('.')?.toIntOrNull() ?: 0) >= OLDEST } catch (_: RuntimeException) { false }

    /** The sign-in is handed over once. If the person signs in there as somebody else, that stays. */
    fun given(token: String): Boolean = prefs.getString("given", "") == mark(token)
    fun give(token: String) = prefs.edit().putString("given", mark(token)).apply()
    private fun mark(t: String) = MessageDigest.getInstance("SHA-256").digest(t.toByteArray()).joinToString("") { "%02x".format(it) }.take(16)
    suspend fun ready() { wiping?.join(); prefs.edit().putBoolean("used", true).apply() }

    /** After signing out, with another server, and when it is no longer needed: nothing of the person stays there */
    fun clear() { if (!prefs.getBoolean("used", false)) return
        prefs.edit().remove("used").remove("given").putBoolean("wipe", true).apply()
        // A moment later, when the page itself is gone and cannot write any more
        wiping = always.launch(Dispatchers.Main) { delay(400)
            try { WebStorage.getInstance().deleteAllData(); CookieManager.getInstance().apply { removeAllCookies(null); flush() }; WebView(app).apply { clearCache(true); destroy() } } catch (_: RuntimeException) {} } }
}

/** One page of the server, and nothing else: other addresses are neither loaded nor followed here */
@SuppressLint("SetJavaScriptEnabled")
private class Browser(private val a: Activity, private val address: String, private val hide: (View?) -> Unit) {
    private val home = "$address/web/"; private val own = Uri.parse(address)
    var back by mutableStateOf(false); private set
    var problem by mutableStateOf<String?>(null); private set
    var loading by mutableStateOf(true); private set
    var gone by mutableStateOf(false); private set
    var full by mutableStateOf<View?>(null); private set
    private var end: WebChromeClient.CustomViewCallback? = null
    /** What runs when the empty first page is there */
    private var first: (() -> Unit)? = null; private var clean = false
    val view = WebView(a)

    private fun port(u: Uri) = if (u.port > 0) u.port else if (u.scheme == "https") 443 else 80
    private fun ours(u: Uri) = u.scheme.equals(own.scheme, true) && u.host.equals(own.host, true) && port(u) == port(own)
    private fun refuse(u: Uri) = if ((u.scheme == "http" || u.scheme == "https") && !ours(u)) WebResourceResponse("text/plain", "utf-8", 403, "Not from this server", emptyMap(), ByteArrayInputStream(ByteArray(0))) else null

    init {
        if (BuildConfig.TEST) WebView.setWebContentsDebuggingEnabled(true)
        // Without this the page's own heights (100vh) are 0, and the web player shows no controls
        view.layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        view.setBackgroundColor(0xFF0B0C0E.toInt())
        view.settings.apply { javaScriptEnabled = true; domStorageEnabled = true; allowFileAccess = false; allowContentAccess = false; setGeolocationEnabled(false); mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            // The page asks the server before it plays, and by then the person's tap no longer counts
            mediaPlaybackRequiresUserGesture = false }
        CookieManager.getInstance().setAcceptThirdPartyCookies(view, false)
        ServiceWorkerController.getInstance().apply { serviceWorkerWebSettings.apply { allowFileAccess = false; allowContentAccess = false }; setServiceWorkerClient(object : ServiceWorkerClient() { override fun shouldInterceptRequest(r: WebResourceRequest) = refuse(r.url) }) }
        view.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(v: WebView, r: WebResourceRequest) = refuse(r.url)
            override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest): Boolean { val u = r.url; if (ours(u)) return false
                // Only what the person pressed, and only web pages: no address may start another app by itself
                if (r.isForMainFrame && r.hasGesture() && (u.scheme == "https" || u.scheme == "http")) browse(a, u.toString())
                return true }
            override fun doUpdateVisitedHistory(v: WebView, url: String?, again: Boolean) { back = v.canGoBack() }
            override fun onPageFinished(v: WebView, url: String?) { val f = first; if (f != null) { first = null; f(); return }
                if (!clean) { clean = true; v.clearHistory(); see(60) }; back = v.canGoBack() }
            override fun onReceivedError(v: WebView, r: WebResourceRequest, e: WebResourceError) { if (r.isForMainFrame) { problem = "Cannot reach the server. Is it on, and are you on the same Wi-Fi?"; loading = false } }
            override fun onReceivedHttpError(v: WebView, r: WebResourceRequest, e: WebResourceResponse) { if (r.isForMainFrame) { problem = if (e.statusCode in 400..499) "This server has no web version." else "The server had a problem (${e.statusCode})."; loading = false } }
            override fun onRenderProcessGone(v: WebView, d: RenderProcessGoneDetail): Boolean { leaveFull(); gone = true; return true }
        }
        view.webChromeClient = object : WebChromeClient() {
            override fun onShowCustomView(v: View, c: CustomViewCallback) { if (full != null) { c.onCustomViewHidden(); return }; full = v; end = c; hide(v) }
            override fun onHideCustomView() { full = null; end = null; hide(null) }
            // The page writes addresses to its log, and those can hold the sign-in. They must not reach the phone's log.
            override fun onConsoleMessage(m: ConsoleMessage) = true
        }
        view.setDownloadListener { _, _, _, _, _ -> android.widget.Toast.makeText(a, "Downloads do not work here. Open the server's web app in a browser for that.", android.widget.Toast.LENGTH_LONG).show() }
    }
    /** The web app needs some seconds after it has loaded until it shows something: until then our own sign of life stays */
    private fun see(left: Int) { if (!loading || closed) return
        view.evaluateJavascript("document.body?document.body.innerText.trim().length:0") { n -> if (closed) return@evaluateJavascript; if (left == 0 || (n.toIntOrNull() ?: 0) > 0) loading = false else view.postDelayed({ see(left - 1) }, 250) } }
    private var closed = false
    fun leaveFull() { val e = end; full = null; end = null; hide(null); e?.onCustomViewHidden() }

    /** Opens the web app, signed in as here if it was not before. The sign-in goes from hand to hand on an empty page of the same origin, never in an address. */
    suspend fun open() { Web.ready(); problem = null; loading = true; clean = false
        val token = Server.token; val id = if (token.isEmpty() || Web.given(token)) null else Server.identity()
        if (id == null) { view.loadUrl(home); return }
        // The form the web app keeps its servers in: jellyfin-web/src/lib/jellyfin-apiclient/connectionManager.js
        val entry = JSONObject().put("Id", id).put("Name", Server.name).put("ManualAddress", address).put("manualAddressOnly", true).put("LastConnectionMode", 2).put("DateLastAccessed", System.currentTimeMillis()).put("UserId", Server.userId).put("AccessToken", token)
        val text = JSONObject.quote(JSONObject().put("Servers", JSONArray().put(entry)).toString())
        val origin = JSONObject.quote("${own.scheme}://${own.host}" + if (own.port > 0 && own.port != (if (own.scheme == "https") 443 else 80)) ":${own.port}" else "")
        first = { view.evaluateJavascript("(function(){if(location.origin.toLowerCase()!==$origin.toLowerCase())return false;localStorage.setItem('jellyfin_credentials',$text);return true})()") { ok -> if (ok == "true") Web.give(token); view.loadUrl(home) } }
        view.loadDataWithBaseURL(home, "<!doctype html><title></title>", "text/html", "utf-8", null)
    }
    fun rest() { view.evaluateJavascript("document.querySelectorAll('video,audio').forEach(function(v){v.pause()})", null); view.onPause() }
    fun wake() = view.onResume()
    fun close() { closed = true; leaveFull(); (view.parent as? ViewGroup)?.removeView(view); if (!gone) view.stopLoading(); view.destroy() }
}
fun browse(c: Context, url: String) { try { c.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } catch (_: android.content.ActivityNotFoundException) { android.widget.Toast.makeText(c, "This phone has no browser.", android.widget.Toast.LENGTH_LONG).show() } }

/** The web version, with a bar that says why it is here and leads back */
@Composable
fun WebVersion() {
    val a = LocalActivity.current ?: return; var round by remember { mutableIntStateOf(0) }
    val bars = remember { WindowCompat.getInsetsController(a.window, a.window.decorView) }
    fun full(v: View?) { a.requestedOrientation = if (v != null) ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR else ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        bars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE; if (v != null) bars.hide(WindowInsetsCompat.Type.systemBars()) else bars.show(WindowInsetsCompat.Type.systemBars()) }
    // Null: the phone's web view does not start after all
    val b = remember(round) { try { Browser(a, Server.address, ::full) } catch (_: RuntimeException) { null } }
    if (b == null) { LaunchedEffect(Unit) { browse(a, "${Server.address}/web/"); Match.web(false) }; return }
    DisposableEffect(b) { onDispose { b.close() } }
    LaunchedEffect(b) { Film.now?.close(); b.open() }
    // The page crashed, for example because the phone needed the memory: a new one
    LaunchedEffect(b.gone) { if (b.gone) round++ }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { b.rest() }; LifecycleEventEffect(Lifecycle.Event.ON_START) { b.wake() }
    val run = rememberCoroutineScope(); val shown = b.full
    BackHandler(b.back && shown == null) { b.view.goBack() }; BackHandler(shown != null) { b.leaveFull() }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            Row(Modifier.fillMaxWidth().background(Ui.surface).padding(start = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(if (Match.fit == Fit.OLD_APP) "Web version, because this app is too old for the server" else "Web version, because the server is too old for this app", Modifier.weight(1f).padding(vertical = 8.dp), 13.sp, color = Ui.muted, leading = 1.3f)
                Box(Modifier.heightIn(min = 48.dp).tap { Match.web(false) }.padding(horizontal = 14.dp), Alignment.Center) { Text("Options", size = 14.sp, weight = 600, color = Ui.accent) }
            }
            Box(Modifier.fillMaxWidth().weight(1f)) {
                key(b) { AndroidView({ b.view }, Modifier.fillMaxSize()) }
                val e = b.problem
                if (e != null) Column(Modifier.fillMaxSize().background(Ui.ground).padding(24.dp), Arrangement.Center, Alignment.CenterHorizontally) { Text(e, color = Ui.muted, align = TextAlign.Center); Spacer(Modifier.height(16.dp)); Button("Try again", main = false) { run.launch { b.open() } } }
                else if (b.loading) Box(Modifier.fillMaxSize().background(Ui.ground), Alignment.Center) { Waiting() }
            }
        }
        if (shown != null) key(shown) { AndroidView({ (shown.parent as? ViewGroup)?.removeView(shown); shown.keepScreenOn = true; shown }, Modifier.fillMaxSize().background(Color.Black)) }
    }
}
