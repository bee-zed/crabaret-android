package com.crabaret.app

import android.app.PictureInPictureParams
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.os.Bundle
import android.util.Rational
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitVerticalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.verticalDrag
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

@OptIn(UnstableApi::class)
class PlayerActivity : ComponentActivity() {
    /** What plays. It goes on by itself when this screen is gone, if the person wants that. */
    private lateinit var film: Film
    private var locked by mutableStateOf(false); private var small by mutableStateOf(false)

    override fun onCreate(saved: Bundle?) {
        super.onCreate(saved); enableEdgeToEdge()
        window.attributes = window.attributes.apply { layoutInDisplayCutoutMode = if (android.os.Build.VERSION.SDK_INT >= 28) WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES else 0 }
        WindowCompat.getInsetsController(window, window.decorView).apply { systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE; hide(WindowInsetsCompat.Type.systemBars()) }
        // Without a film in the question (from the notification) or with a screen that comes back: the one that plays already
        val id = intent.getStringExtra("id"); val now = Film.now
        film = if (now != null && (id == null || saved != null)) now else if (id == null) return finish() else Film.get(this)
        screen?.takeIf { it !== this }?.let { it.given = true; it.finish() }; screen = this
        if (id != null && !(now != null && saved != null)) { if (saved == null) begin(id, intent) else film.start(id, -1, intent.getFloatExtra("shape", 0f)) }
        direct()
        setContent { Framed { Screen() } }
    }
    override fun onNewIntent(i: Intent) { super.onNewIntent(i); val id = i.getStringExtra("id") ?: return; setIntent(i); begin(id, i) }
    /** Resuming what plays already, in the small window for example, goes on there: the place the page knows is older */
    private fun begin(id: String, i: Intent) { val from = i.getLongExtra("from", 0); if (film.item?.id != id) { film.hand = ""; film.filled = false }
        if (from > 0 && film.item?.id == id && film.player.playbackState != Player.STATE_ENDED) film.player.play() else film.start(id, from, i.getFloatExtra("shape", 0f)) }
    /** Another player screen has taken the film over: this one goes without stopping it */
    private var given = false
    private val floats by lazy { packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_PICTURE_IN_PICTURE) }
    private fun frame() { if (floats && Device.leave == "window") setPictureInPictureParams(frameNow()) }
    private fun frameNow(): PictureInPictureParams { val r = if (film.shape > 0) film.shape.coerceIn(0.45f, 2.3f) else 1.78f
        return PictureInPictureParams.Builder().setAspectRatio(Rational((r * 1000).toInt(), 1000)).apply { if (android.os.Build.VERSION.SDK_INT >= 31) setAutoEnterEnabled(film.playing && Device.leave == "window") }.build() }
    private fun float() { try { enterPictureInPictureMode(frameNow()) } catch (_: IllegalStateException) { film.note = "This phone does not allow a small window now." } }
    override fun onUserLeaveHint() { super.onUserLeaveHint(); if (android.os.Build.VERSION.SDK_INT < 31 && film.playing && floats && Device.leave == "window") float() }
    override fun onPictureInPictureModeChanged(on: Boolean, c: Configuration) { super.onPictureInPictureModeChanged(on, c); small = on; direct(); if (light >= 0) shine(if (on) -1f else light) }

    /** Which way up the screen is: as the person turned it, else as the settings say. Upright and sideways hold whatever the phone's sensor or its own rotation lock say; sideways goes both ways round.
     *  A film without a known shape, and a square one, leaves the screen as it is. */
    private fun direct() { if (small || !::film.isInitialized) return
        requestedOrientation = when (film.hand.ifEmpty { Device.direction }) { "up" -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT; "side" -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE; "phone" -> ActivityInfo.SCREEN_ORIENTATION_FULL_USER
            else -> if (film.wide) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE else if (film.tall) ActivityInfo.SCREEN_ORIENTATION_PORTRAIT else return } }
    /** [upright]: how the screen is now */
    private fun turn(upright: Boolean) { if (isInMultiWindowMode) film.note = "The picture cannot be turned while two apps share the screen." else { film.hand = if (upright) "side" else "up"; direct() } }
    /** The way that shows the whole picture as large as possible, and back. True: something has changed. */
    private fun widest(upright: Boolean): Boolean { film.filled = false; if (film.wide || film.tall && !upright) { turn(upright); return !isInMultiWindowMode }
        film.note = "The picture is as large as it can be without cutting it off."; return false }

    /** Hands the film to another app, from where it is, and closes this player */
    private fun elsewhere() { val i = film.item ?: return; Outside.open(this, i, film.here() * MS); finish() }

    // ---- brightness and volume, by moving a finger up or down

    /** 0 to 1, as the eye sees it; -1: as the phone has it. It belongs to this window, so the phone's own brightness is back when the player closes. */
    private var light = -1f
    private fun shine(f: Float) { window.attributes = window.attributes.apply { screenBrightness = if (f < 0) WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE else maxOf(f * f, 0.004f) } }
    private fun brightness() = if (light >= 0) light else sqrt((android.provider.Settings.System.getInt(contentResolver, android.provider.Settings.System.SCREEN_BRIGHTNESS, 128) / 255f).coerceIn(0f, 1f))
    private val sounding by lazy { getSystemService(AUDIO_SERVICE) as android.media.AudioManager }
    private val loudest by lazy { sounding.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC) }
    private fun volume() = sounding.getStreamVolume(android.media.AudioManager.STREAM_MUSIC).toFloat() / loudest
    private fun volume(f: Float) { val n = (f * loudest).roundToInt(); if (n != sounding.getStreamVolume(android.media.AudioManager.STREAM_MUSIC)) sounding.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, n, 0) }

    override fun onStart() { super.onStart(); if (::film.isInitialized) film.shown() }
    override fun onStop() { super.onStop(); if (given || !::film.isInitialized) return
        val lit = (getSystemService(POWER_SERVICE) as android.os.PowerManager).isInteractive
        // The small window was closed by hand, not by the screen going dark
        if (small && lit) finish() else film.hidden(if (lit) Device.leave == "sound" else Device.dark) }
    override fun finish() { if (!given && ::film.isInitialized) film.close(); super.finish() }
    override fun onDestroy() { if (screen === this) screen = null; if (isFinishing && !given && ::film.isInitialized) film.close(); super.onDestroy() }
    /** The one player screen. A small window has a place of its own among the open apps, so the phone would put a second one beside it. */
    private companion object { var screen: PlayerActivity? = null }

    // ---- what is on the screen

    @Composable
    private fun Screen() = with(film) {
        LaunchedEffect(Film.now) { if (Film.now !== film) finish() }
        LaunchedEffect(shape, hand, Device.direction) { direct() }
        LaunchedEffect(playing, loading) { val on = playing || loading; if (on) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); if (small || playing) frame() }
        LaunchedEffect(shape) { if (small || playing) frame() }
        var shown by remember { mutableStateOf(true) }; var menu by remember { mutableStateOf("") }; var touched by remember { mutableIntStateOf(0) }; var at by remember { mutableLongStateOf(0L) }; var drag by remember { mutableStateOf<Float?>(null) }; var seeing by remember { mutableStateOf(false) }; var long by remember { mutableLongStateOf(0L) }; var ends by remember { mutableStateOf("") }
        // Brightness (true) or volume, and how much; shown while a finger changes it and a moment longer
        var level by remember { mutableStateOf<Pair<Boolean, Float>?>(null) }; var held by remember { mutableStateOf(false) }; val edges = WindowInsets.systemGestures
        LaunchedEffect(level, held) { if (!held && level != null) { delay(700); level = null } }
        LaunchedEffect(Unit) { while (true) { at = if (hop != null) here() else player.currentPosition; long = maxOf(player.duration, (item?.ticks ?: 0) / MS); ends = if (long > 0) ends(long - (drag?.let { (it * long).toLong() } ?: at)) else ""; delay(250) } }
        LaunchedEffect(shown, playing, touched, menu, drag == null, hop, Hint.name) { if (shown && playing && menu.isEmpty() && drag == null && Hint.name == null) { delay(3500); shown = false } }
        LaunchedEffect(note) { if (note != null) { delay(5000); note = null } }
        BackHandler(menu.isNotEmpty()) { menu = "" }
        // The settings lie over the film, which waits meanwhile and goes on after them
        val pages = remember { Nav() }; var resume by remember { mutableStateOf(false) }
        BackHandler(pages.deep) { pages.back() }
        LaunchedEffect(pages.deep, loading) { if (pages.deep) { if (player.playWhenReady) { resume = true; player.pause() } } else if (resume) { resume = false; player.play() } }
        BackHandler(locked && problem == null) { shown = true; touched++ }
        BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black)) {
            /** Room for everything in one row, as on a phone that lies on its side */
            val roomy = maxWidth >= 600.dp; val upright = maxHeight > maxWidth
            val sheet = maxHeight * 0.72f; val rim = if (roomy) 24.dp else 14.dp
            /** The buttons under the film, as many as there is room for beside the time it ends; the others are under "More" */
            val cut = WindowInsets.displayCutout.asPaddingValues(); val density = LocalDensity.current; val pen = rememberTextMeasurer(cacheSize = 2)
            val beside = if (roomy && ends.isNotEmpty()) with(density) { pen.measure(ends.replace(Regex("[0-9]"), "0"), TextStyle(fontSize = 13.sp, fontWeight = FontWeight(600), fontFamily = Ui.font)).size.width.toDp() } + 12.dp else 0.dp
            val room = maxWidth - cut.calculateLeftPadding(LayoutDirection.Ltr) - cut.calculateRightPadding(LayoutDirection.Ltr) - rim * 2 - minOf(beside, maxWidth / 2)
            val open: (String) -> Unit = { if (it == "Settings") pages.open(SettingPage(Section.Playback)) else menu = it }
            val able = Device.places.shown.mapNotNull { deed(it, upright, { shown = false }, open) }; val stand = fits(room.value, 48f)
            val under = able.take(stand); val rest = able.drop(stand) + Device.places.more.mapNotNull { deed(it, upright, { shown = false }, open) }
            AndroidView({ c -> PlayerView(c).apply { useController = false; player = film.player; setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER); subtitleView?.apply { setApplyEmbeddedStyles(true); setStyle(CaptionStyleCompat(android.graphics.Color.WHITE, 0, 0, CaptionStyleCompat.EDGE_TYPE_OUTLINE, android.graphics.Color.BLACK, null)) } } }, Modifier.fillMaxSize(), onRelease = { it.player = null }, update = { it.subtitleView?.apply { if (roomy) setFractionalTextSize(0.058f) else setFixedTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 17f) }; it.resizeMode = if (filled) AspectRatioFrameLayout.RESIZE_MODE_ZOOM else AspectRatioFrameLayout.RESIZE_MODE_FIT })
            if (small) return@BoxWithConstraints
            val starting = loading && !started && problem == null
            if (pages.deep) { Box(Modifier.fillMaxSize().background(Ui.ground).displayCutoutPadding().pointerInput(Unit) { detectTapGestures { } }, Alignment.TopCenter) { Box(Modifier.widthIn(max = 640.dp)) { key(pages.page) { (pages.page as? SettingPage)?.let { Setting(it, pages) } } } }; return@BoxWithConstraints }
            Box(Modifier.fillMaxSize().pointerInput(Unit) { awaitEachGesture {
                    awaitFirstDown(); val p = (waitForUpOrCancellation() ?: return@awaitEachGesture).also { it.consume() }.position
                    fun side(x: Float) = if (x < size.width * 0.4f) false else if (x > size.width * 0.6f) true else null
                    // As long as the sign of a jump can be seen, one tap is enough to go further
                    if (!locked && side(p.x).let { it != null && it == hop?.on }) { jump(side(p.x)!!); return@awaitEachGesture }
                    val again = withTimeoutOrNull(viewConfiguration.doubleTapTimeoutMillis) { awaitFirstDown() }
                    val q = again?.let { waitForUpOrCancellation() }?.also { it.consume() }?.position ?: run { shown = !shown; return@awaitEachGesture }
                    val on = side(q.x); if (locked || !started) shown = true else if (on != null) jump(on) else if (player.isPlaying) player.pause() else player.play() } }
                .pointerInput(Unit) { awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false); val (x, y) = down.position; val rim = 32.dp.toPx()
                    // The rims belong to the phone: back, home and the bars that are pulled in
                    val free = x > maxOf(rim, edges.getLeft(this, androidx.compose.ui.unit.LayoutDirection.Ltr).toFloat()) && x < size.width - maxOf(rim, edges.getRight(this, androidx.compose.ui.unit.LayoutDirection.Ltr).toFloat()) && y > maxOf(rim, edges.getTop(this).toFloat()) && y < size.height - maxOf(rim, edges.getBottom(this).toFloat())
                    if (!free || locked || !Device.gestures || !started || problem != null) return@awaitEachGesture
                    val first = awaitVerticalTouchSlopOrCancellation(down.id) { c, _ -> val d = c.position - down.position; if (abs(d.y) > abs(d.x)) c.consume() } ?: return@awaitEachGesture
                    val bright = x < size.width / 2; if (!bright && sounding.isVolumeFixed) return@awaitEachGesture
                    var last = first.position.y; var much = if (bright) brightness() else volume(); held = true; level = bright to much
                    try { verticalDrag(down.id) { c ->
                        much = (much + (last - c.position.y) / (size.height * 0.75f)).coerceIn(0f, 1f); last = c.position.y; c.consume()
                        if (bright) { light = much; shine(much) } else volume(much); level = bright to if (bright) much else volume()
                    } } finally { held = false }
                } }.semantics { contentDescription = "Film. Tap for controls" })
            AnimatedVisibility(shown && locked && problem == null, Modifier.align(Alignment.BottomCenter).padding(bottom = 28.dp), enter = fadeIn(), exit = fadeOut()) { Button("Unlock", icon = Icons.unlock) { locked = false; touched++ } }
            AnimatedVisibility(shown && !locked || problem != null, Modifier.fillMaxSize(), fadeIn(), fadeOut()) { Box(Modifier.fillMaxSize().background(if (seeing) Color.Transparent else Color(0x59000000))) {
                Box(Modifier.fillMaxWidth().height(110.dp).background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color(0xB3000000), Color.Transparent))))
                Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(150.dp).background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color.Transparent, Color(0xCC000000)))))
                Row(Modifier.displayCutoutPadding().padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) { IconButton(Icons.back, "Back") { finish() }; Column { Text(title(), size = 17.sp, weight = 700, lines = 1, leading = 1.3f); item?.takeIf { it.isEpisode }?.let { Text(it.name, size = 14.sp, color = Color(0xD9FFFFFF), lines = 1, leading = 1.3f) } } }
                if (problem == null && !starting && !seeing) Row(Modifier.align(Alignment.Center), Arrangement.spacedBy(if (roomy) 28.dp else 8.dp), Alignment.CenterVertically) {
                    val series = item?.isEpisode == true
                    if (series) IconButton(Icons.previous, "Previous episode", size = 32.dp, place = if (roomy) 60.dp else 48.dp, on = previous != null) { go(previous) }
                    Skip(Icons.rewind, "Back 10 seconds") { jump(false); touched++ }
                    if (loading && hop == null) Box(Modifier.size(72.dp), Alignment.Center) { Waiting(size = 48.dp) } else IconButton(if (playing) Icons.pause else Icons.play, if (playing) "Pause" else "Play", color = Ui.onPrimary, ground = Ui.primary, size = 34.dp, place = 72.dp) { if (player.isPlaying) player.pause() else player.play(); touched++ }
                    Skip(Icons.forward, "Forward 10 seconds") { jump(true); touched++ }
                    if (series) IconButton(Icons.skip, "Next episode", size = 32.dp, place = if (roomy) 60.dp else 48.dp, on = next != null) { go(next) }
                }
                if (problem == null && !starting) Column(Modifier.align(Alignment.BottomCenter).displayCutoutPadding().padding(horizontal = rim, vertical = if (roomy) 8.dp else 18.dp)) {
                    val part = drag ?: if (long > 0) (at.toFloat() / long).coerceIn(0f, 1f) else 0f
                    val accent = Ui.accent; val spot = (part * long).toLong()
                    // Where the finger is
                    if (drag != null) { val t = (part * long).toLong(); Text(listOfNotNull(clock(t), chapter(t)).joinToString("  "), Modifier.align(Alignment.CenterHorizontally).padding(bottom = 6.dp).clip(Ui.pill).background(Ui.glass).padding(horizontal = 16.dp, vertical = 7.dp), 15.sp, 600, lines = 1) }
                    if (!roomy) Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.Bottom) { Text(clock(spot), size = 13.sp, weight = 600); Ends(ends, Modifier.weight(1f).padding(horizontal = 10.dp), androidx.compose.ui.text.style.TextAlign.Center); Length(long, spot, true) { touched++ } }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (roomy) Text(clock(spot), size = 13.sp, weight = 600)
                        Box(Modifier.weight(1f).padding(horizontal = if (roomy) 14.dp else 8.dp).height(44.dp)
                            .pointerInput(Unit) { detectTapGestures { p -> seek((p.x / size.width * long).toLong()); touched++ } }
                            .pointerInput(Unit) { detectHorizontalDragGestures({ drag = (it.x / size.width).coerceIn(0f, 1f); seeing = drag((drag!! * long).toLong()) }, { drag?.let { d -> at = (d * long).toLong(); drop(at) }; drag = null; seeing = false }, { drop(null); drag = null; seeing = false }) { c, _ -> drag = (c.position.x / size.width).coerceIn(0f, 1f); if (seeing) drag((drag!! * long).toLong()) } }
                            .semantics { contentDescription = "Position"; progressBarRangeInfo = ProgressBarRangeInfo(part, 0f..1f); setProgress { seek((it * long).toLong()); true } }
                            .drawBehind { val h = 4.dp.toPx(); val y = (size.height - h) / 2; val r = CornerRadius(h); val b = if (long > 0) (player.bufferedPosition.toFloat() / long).coerceIn(0f, 1f) else 0f
                                drawRoundRect(Color(0x4DFFFFFF), Offset(0f, y), Size(size.width, h), r); drawRoundRect(Color(0x66FFFFFF), Offset(0f, y), Size(size.width * b, h), r); drawRoundRect(accent, Offset(0f, y), Size(size.width * part, h), r)
                                // A gap in the line where a chapter begins
                                if (long > 0) chapters.forEach { (t, _) -> if (t in 1 until long) drawRect(Color.Black, Offset(size.width * t / long - 1.5.dp.toPx(), y - 1.dp.toPx()), Size(3.dp.toPx(), h + 2.dp.toPx())) }
                                drawCircle(Color.White, (if (drag != null) 10 else 7).dp.toPx(), Offset(size.width * part, size.height / 2)) })
                        if (roomy) Length(long, spot, false) { touched++ }
                    }
                    Row(Modifier.fillMaxWidth(), if (roomy || under.size < 3) Arrangement.End else Arrangement.SpaceBetween, Alignment.CenterVertically) {
                        if (roomy) Ends(ends, Modifier.weight(1f))
                        under.forEach { d -> IconButton(d.icon, d.name, Modifier.semantics { d.state?.let { stateDescription = it } }, d.color ?: Ui.text) { d.does(); touched++ } }
                        IconButton(Icons.more, "More") { menu = "More" }
                    }
                }
            } }
            if (starting) Column(Modifier.align(Alignment.Center).widthIn(max = 400.dp).padding(horizontal = 24.dp).clip(Ui.panel).background(Ui.surface).padding(horizontal = 26.dp, vertical = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                var slow by remember { mutableStateOf(false) }; LaunchedEffect(Unit) { delay(8000); slow = true }
                Waiting(size = 34.dp); if (item != null) Text(title(), Modifier.padding(top = 12.dp), 17.sp, 700, lines = 2, leading = 1.3f, align = androidx.compose.ui.text.style.TextAlign.Center)
                Text(if (slow) "This takes longer than usual. The server may be converting the film." else "Starting…", Modifier.padding(top = 4.dp).semantics { liveRegion = LiveRegionMode.Polite }, 14.sp, color = Ui.muted, leading = 1.35f, align = androidx.compose.ui.text.style.TextAlign.Center)
                Spacer(Modifier.height(14.dp)); Button("Cancel", main = false) { finish() }
            } else if (loading && !seeing && problem == null && hop == null && !(shown && !locked)) Waiting(Modifier.align(Alignment.Center), 48.dp)
            Leap(hop, if (shown && !locked && !roomy) (-96).dp else 0.dp)
            level?.let { (bright, f) -> Row(Modifier.align(Alignment.TopCenter).padding(top = 18.dp).clip(Ui.pill).background(Ui.glass).padding(horizontal = 16.dp, vertical = 9.dp).semantics(true) { contentDescription = "${if (bright) "Brightness" else "Volume"} ${(f * 100).roundToInt()} percent" }, verticalAlignment = Alignment.CenterVertically) {
                Icon(if (bright) Icons.sun else Icons.sound, 20.dp); Spacer(Modifier.width(12.dp)); Box(Modifier.size(120.dp, 4.dp).clip(Ui.pill).background(Color(0x4DFFFFFF))) { Box(Modifier.fillMaxHeight().fillMaxWidth(f).background(Ui.accent)) }
            } }
            // That the sound is missing is said for a while when it is found, and again whenever the controls are there
            mute?.let { words -> var fresh by remember(words) { mutableStateOf(true) }; LaunchedEffect(words, started) { if (started) { delay(10_000); fresh = false } }
                if (note == null && problem == null && !starting && menu.isEmpty() && (fresh || shown)) Silent(words, roomy, !locked && item != null, Modifier.align(Alignment.TopCenter).displayCutoutPadding().padding(start = 14.dp, end = 14.dp, top = 68.dp)) }
            note?.let { Text(it, Modifier.align(Alignment.TopCenter).displayCutoutPadding().padding(start = 14.dp, end = 14.dp, top = 68.dp).clip(Ui.pill).background(Ui.glass).padding(horizontal = 18.dp, vertical = 10.dp), 14.sp, 600) }
            problem?.let { Column(Modifier.align(Alignment.Center).widthIn(max = 460.dp).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) { Text(it, size = 17.sp, weight = 600, align = androidx.compose.ui.text.style.TextAlign.Center); Spacer(Modifier.height(18.dp)); Button("Try again") { tried = false; broken = false; open(here(), item == null) }
                if (it == DAMAGED && item != null) { Spacer(Modifier.height(10.dp)); Button("Open in another app", icon = Icons.outside, main = false) { elsewhere() } } } }
            if (menu.isNotEmpty()) {
                Box(Modifier.fillMaxSize().background(Color(0x8F000000)).pointerInput(Unit) { detectTapGestures { menu = "" } })
                Column((if (roomy) Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(340.dp) else Modifier.align(Alignment.BottomCenter).fillMaxWidth().heightIn(max = sheet).clip(Ui.sheet)).background(Ui.surface).pointerInput(Unit) { detectTapGestures { } }.then(if (roomy) Modifier.displayCutoutPadding() else Modifier).verticalScroll(rememberScrollState()).padding(vertical = 18.dp)) {
                    Text(menu, Modifier.padding(horizontal = 22.dp, vertical = 8.dp), 20.sp, 700)
                    when (menu) {
                        "More" -> { if (rest.isEmpty()) Text("Every button stands under the film.", Modifier.padding(horizontal = 22.dp, vertical = 8.dp), color = Ui.muted)
                            rest.forEach { d -> Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).tap { menu = ""; d.does(); touched++ }.padding(horizontal = 22.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) { Icon(d.icon, 22.dp, d.color ?: Ui.text); Spacer(Modifier.width(16.dp)); Text(d.name, Modifier.weight(1f), leading = 1.3f); d.state?.let { Spacer(Modifier.width(12.dp)); Text(it, size = 14.sp, weight = 600, color = d.color ?: Ui.muted, leading = 1.3f) } } } }
                        "Subtitles" -> { Choice("Off", word < 0) { menu = ""; read(-1) }; words.forEach { t -> Choice(t.name, t.index == word) { menu = ""; read(t.index) } } }
                        "Chapters" -> { val now = chapters.indexOfLast { it.first <= at }; chapters.forEachIndexed { n, (t, s) -> Choice(s, n == now, clock(t)) { menu = ""; seek(t); at = t } } }
                        "Audio track" -> sounds.forEach { t -> Choice(t.name, t.index == sound) { menu = ""; hear(t.index) } }
                        "Sleep timer" -> { val end = "At the end of this ${if (item?.isEpisode == true) "episode" else "film"}"
                            val left = minutes()
                            Text(if (sleep > 0) "Stops in $left min." else if (sleep == AT_END) "Stops at the end." else "The film stops by itself and your place is kept.", Modifier.padding(horizontal = 22.dp).padding(bottom = 8.dp), 14.sp, color = Ui.muted, leading = 1.35f)
                            Choice("Off", sleep == 0L) { menu = ""; sleep(0) }; Choice(end, sleep == AT_END) { menu = ""; sleep(AT_END) }
                            listOf(5L, 15L, 30L, 45L, 60L, 90L).forEach { n -> Choice("$n minutes", false) { menu = ""; sleep(n) } } }
                        "Speed" -> speeds.forEach { (n, s) -> Choice(s, n == speed) { menu = ""; speed = n; player.setPlaybackSpeed(n) } }
                        else -> { val all = choices(); all.forEach { (n, s) -> Choice(s, n == quality) { menu = ""; choose(n) } }; if (all.size == 1) Text(if (full in 1..360) "This film is already small." else "The server cannot make a smaller version of this film.", Modifier.padding(horizontal = 22.dp, vertical = 8.dp), 14.sp, color = Ui.muted) }
                    }
                }
            }
        }
    }
    @Composable
    private fun Silent(words: String, roomy: Boolean, offer: Boolean, modifier: Modifier) {
        val box = modifier.clip(Ui.panel).background(Ui.glass).padding(horizontal = 18.dp, vertical = 8.dp).semantics { liveRegion = LiveRegionMode.Polite }
        @Composable
        fun Say(modifier: Modifier = Modifier) = Text(words, modifier, 14.sp, 600, leading = 1.35f, align = androidx.compose.ui.text.style.TextAlign.Center)
        @Composable
        fun Other() { if (offer) Button("Open in another app", icon = Icons.outside, main = false) { elsewhere() } }
        if (roomy) Row(box, Arrangement.spacedBy(14.dp), Alignment.CenterVertically) { Say(Modifier.weight(1f, false)); Other() }
        else Column(box, Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) { Say(); Other() }
    }
    /** The sign of a jump, on the side it goes to. It keeps its last words while it fades. */
    @Composable
    private fun BoxScope.Leap(h: Hop?, lift: Dp) { var last by remember { mutableStateOf<Hop?>(null) }; if (h != null) SideEffect { last = h }
        for (on in listOf(false, true)) AnimatedVisibility(h?.on == on, Modifier.align(if (on) Alignment.CenterEnd else Alignment.CenterStart), fadeIn(androidx.compose.animation.core.tween(60)), fadeOut()) { val s = h?.takeIf { it.on == on } ?: last ?: return@AnimatedVisibility
            Box(Modifier.fillMaxHeight().fillMaxWidth(0.4f).background(androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(Color(0x3DFFFFFF), Color.Transparent).let { if (on) it.reversed() else it })).displayCutoutPadding(), Alignment.Center) {
                Row(Modifier.offset(y = lift).clip(Ui.pill).background(Ui.glass).padding(horizontal = 16.dp, vertical = 11.dp).semantics(true) { liveRegion = LiveRegionMode.Assertive; contentDescription = s.spoken }, verticalAlignment = Alignment.CenterVertically) {
                    if (!on) { Icon(Icons.sooner, 22.dp); Spacer(Modifier.width(8.dp)) }; Text(s.words, size = 18.sp, weight = 700, lines = 1, leading = 1.2f); if (on) { Spacer(Modifier.width(8.dp)); Icon(Icons.later, 22.dp) } } } } }
    private fun minutes() = if (film.sleep > 0) maxOf(1, (film.sleep - android.os.SystemClock.elapsedRealtime() + 59_999) / 60_000) else 0
    /** A button of the player with what it does now. [state]: what it is set to, when that is not the usual. */
    private class Deed(val icon: androidx.compose.ui.graphics.vector.ImageVector, val name: String, val color: Color? = null, val state: String? = null, val does: () -> Unit)
    /** Null: there is nothing to do with it in this film */
    @Composable
    private fun deed(key: String, upright: Boolean, hide: () -> Unit, open: (String) -> Unit): Deed? = with(film) { val lit = Ui.accent; when (key) {
        "words" -> if (words.isEmpty()) null else Deed(Icons.words, "Subtitles", lit.takeIf { word >= 0 }, words.firstOrNull { it.index == word }?.name) { open("Subtitles") }
        "sound" -> if (sounds.size < 2) null else Deed(Icons.music, "Audio track", state = sounds.firstOrNull { it.index == sound }?.name) { open("Audio track") }
        "quality" -> Deed(Icons.quality, "Quality", lit.takeIf { quality > 0 }, if (quality > 0) "${quality}p" else null) { open("Quality") }
        "turn" -> Deed(Icons.turn, if (upright) "Turn the picture sideways" else "Turn the picture upright") { turn(upright) }
        "lock" -> Deed(Icons.lock, "Lock the screen against touches") { locked = true }
        "speed" -> Deed(Icons.speed, "Speed", lit.takeIf { speed != 1f }, if (speed != 1f) speeds.firstOrNull { it.first == speed }?.second else null) { open("Speed") }
        "chapters" -> if (chapters.isEmpty()) null else Deed(Icons.chapters, "Chapters") { open("Chapters") }
        "sleep" -> Deed(Icons.moon, "Sleep timer", lit.takeIf { sleep != 0L }, if (sleep > 0) "${minutes()} min" else if (sleep == AT_END) "At the end" else null) { open("Sleep timer") }
        "heart" -> item?.let { Deed(if (it.favorite) Icons.heartOn else Icons.heart, if (it.favorite) "Remove from favourites" else "Add to favourites", if (it.favorite) Ui.negative else null) { favourite() } }
        "window" -> if (!floats) null else Deed(Icons.window, "Small window") { float() }
        // Already as large as possible: the button leads back
        "full" -> { val whole = wide && !upright; Deed(if (whole) Icons.fullOff else Icons.full, if (whole) "Leave full screen" else "Full screen") { if (widest(upright)) hide() } }
        "zoom" -> Deed(Icons.zoom, if (filled) "Show the whole picture" else "Zoom to fill, cuts off the edges", lit.takeIf { filled }, if (filled) "On" else null) { filled = !filled }
        "settings" -> Deed(Icons.gear, "Settings") { open("Settings") }
        else -> null
    } }
    /** When the film is over, if it goes on from here at this speed. While it stands still, that moves on with the clock. */
    private fun ends(left: Long) = "Ends at " + android.text.format.DateFormat.getTimeFormat(this).format(java.util.Date(System.currentTimeMillis() + (left / film.speed).toLong()))
    @Composable
    private fun Ends(s: String, modifier: Modifier, align: androidx.compose.ui.text.style.TextAlign = androidx.compose.ui.text.style.TextAlign.Start) = Text(s, modifier, 13.sp, 600, color = Color(0xD9FFFFFF), lines = 2, leading = 1.3f, align = align)
    /** The length of the film, or what is left of it; a tap changes between the two */
    @Composable
    private fun Length(long: Long, at: Long, low: Boolean, tapped: () -> Unit) { val left = Device.left; val s = clock(if (left) (long / 1000 - at / 1000) * 1000 else long)
        Box(Modifier.sizeIn(minWidth = 56.dp, minHeight = 48.dp).tap(if (left) "Show the length" else "Show the time left") { Device.left(!left); tapped() }.semantics(true) { contentDescription = if (left) "Time left $s" else "Length $s" }, if (low) Alignment.BottomEnd else Alignment.CenterEnd) { Text(if (left) "-$s" else s, size = 13.sp, weight = 600) } }
    @Composable
    private fun Skip(i: androidx.compose.ui.graphics.vector.ImageVector, words: String, does: () -> Unit) = Box(Modifier.hint(words).size(64.dp).tap(shape = Ui.pill, does = does).semantics { contentDescription = words }, Alignment.Center) { Icon(i, 44.dp); Text("10", Modifier.padding(top = 2.dp), with(LocalDensity.current) { 11.dp.toSp() }, 700, leading = 1f) }
    @Composable
    private fun Choice(s: String, on: Boolean, front: String = "", does: () -> Unit) = Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).tap(does = does).padding(horizontal = 22.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) { if (front.isNotEmpty()) Text(front, Modifier.widthIn(min = 64.dp), 14.sp, color = Ui.muted); Text(s, Modifier.weight(1f), weight = if (on) 700 else 400, lines = 2, leading = 1.3f); if (on) Icon(Icons.check, 20.dp, Ui.accent, "Chosen") }
}
fun clock(ms: Long): String { val s = maxOf(ms, 0) / 1000; return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60) }
