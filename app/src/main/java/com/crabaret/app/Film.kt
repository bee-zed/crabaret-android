package com.crabaret.app

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingSimpleBasePlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException

const val MS = 10_000L // ticks in a millisecond
/** So long a film may load without a picture before the viewer is told that it does not come */
private const val PATIENCE = 60_000L
/** Where to start: the place the server has kept */
private const val FROM_LAST = -1L
private val BACK = intArrayOf(Player.COMMAND_SEEK_TO_PREVIOUS, Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM); private val ON = intArrayOf(Player.COMMAND_SEEK_TO_NEXT, Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
data class Track(val index: Int, val name: String)
/** Quality: the number of lines; 0 is Auto, the original */
val qualities = listOf(0 to "Auto", 720 to "720p", 480 to "480p", 360 to "360p")
/** What to ask of a server for each smaller size, in bits a second: it chooses the size by this */
private val rates = mapOf(720 to 4_000_000L, 480 to 2_000_000L, 360 to 1_000_000L)
/** Wide films have fewer lines than their name says: 1920 by 800 is 1080p */
private fun lines(w: Int, h: Int) = maxOf(h, (w * 9 + 8) / 16)

val speeds = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f).map { it to if (it == 1f) "Normal" else "${"$it".removeSuffix(".0")}×" }

private val PICTURES = setOf(MimeTypes.APPLICATION_PGS, MimeTypes.APPLICATION_VOBSUB)
const val AT_END = -1L
private const val FADE = 8_000L
/** So long after the last tap the sign of a jump stays, and another tap still adds to it */
private const val SEEN = 1_100L
/** So long a film may stand still without a screen before it is closed, and the server's converter is free again.
    After ten minutes Android takes the notification's protection away, and with the battery saver on also the network, so it must be over before that. */
private const val FORGOTTEN = 560_000L

/** The film that plays: the player, what the server was asked, and where the person is. It does not belong to a screen, so that the sound can go on without one. [PlayerActivity] shows it. */
@OptIn(UnstableApi::class)
class Film private constructor(private val c: Context) : Player.Listener {
    companion object {
        /** There is one at a time, or none */
        var now by mutableStateOf<Film?>(null); private set
        /** Closed, but still telling the server. There can be only one session, so a new film does not wait for it. */
        private var leaving: Film? = null
        fun get(c: Context) = now ?: run { leaving?.bye?.invoke(); Film(c.applicationContext).also { now = it } }
    }
    private val scope = MainScope()
    var item by mutableStateOf<Item?>(null)
    var next by mutableStateOf<Item?>(null); var previous by mutableStateOf<Item?>(null)
    var sounds by mutableStateOf<List<Track>>(emptyList()); var words by mutableStateOf<List<Track>>(emptyList())
    var sound by mutableIntStateOf(-1); var word by mutableIntStateOf(-1); var quality by mutableIntStateOf(0); private var wanted = Device.quality
    var playing by mutableStateOf(false); var loading by mutableStateOf(true); var problem by mutableStateOf<String?>(null); var note by mutableStateOf<String?>(null)
    /** The film has sound and none of it plays: what to say about it, as long as that is so */
    var mute by mutableStateOf<String?>(null); private set
    /** Width by height of the picture as it is seen; 0: not known yet. First what the server says, then what the player finds. */
    var shape by mutableFloatStateOf(0f); private set
    val wide get() = shape > 1.05f; val tall get() = shape > 0f && shape < 0.95f
    /** Which way the person has turned the picture: "up", "side", or not at all. It holds for the episodes after this one too, until the player closes. */
    var hand by mutableStateOf("")
    /** The edges are cut off, so that the picture fills the screen */
    var filled by mutableStateOf(false)
    /** The size of the film; the sizes it comes in, when there are several; and whether the server can make smaller ones */
    var full by mutableIntStateOf(0); var sizes by mutableStateOf<List<Int>>(emptyList()); var makes by mutableStateOf(true)
    /** Where each chapter begins, in milliseconds, and its name; empty when there are fewer than two */
    var chapters by mutableStateOf<List<Pair<Long, String>>>(emptyList()); private set
    fun chapter(at: Long) = chapters.lastOrNull { it.first <= at }?.second
    var speed by mutableFloatStateOf(1f)
    private var id = ""; private var ticket = ""; private var converted = false; var tried = false
    /** The file seemed damaged, and the server was then asked to convert it: if that does not help either, the damage is what to say */
    var broken = false; var started by mutableStateOf(false); private var ended = false
    /** The server makes the pieces of this film while it is watched. A jump makes it start again, so it is asked once, when the finger is lifted. */
    private var live = false
    private var origin = 0L
    /** When the film is to stop: a moment by the clock that runs since the phone was started; [AT_END]: when this one is over; 0: never */
    var sleep by mutableLongStateOf(0L); private set
    private var sleeping: Job? = null
    /** Which of the picture subtitles inside the film is wanted, counted from 0; -1: none of them */
    private var drawn = -1
    /** What the person has chosen, here or in an episode before. It is not always what plays: this episode may not have it. [says]: the server is to keep it for this film. */
    private var ear: Choice? = null; private var eye: Choice? = null; private var saysEar = false; private var saysEye = false
    /** Something was chosen that the server has not heard yet. It is told when it plays, so that a track this phone cannot play is not kept. */
    private var unsaid = false
    /** The way back when the tracks that were remembered, or just chosen, cannot be played here */
    private var retreat: (() -> Unit)? = null
    private fun retreat(s: Int, w: Int, a: Choice?, b: Choice?, says: Pair<Boolean, Boolean>, why: String) { retreat = { sound = s; word = w; ear = a; eye = b; saysEar = says.first; saysEye = says.second; note = why } }
    private fun retreat(why: String) = retreat(sound, word, ear, eye, saysEar to saysEye, why)
    /** Subtitles that had to go because the server converts the film; they come back with the original */
    private var lost = -1
    private var soundTracks = emptyList<Stream>(); private var wordTracks = emptyList<Stream>()
    private var opening: Job? = null; private var waiting: Job? = null
    /** Where the film is to start, as long as the player does not have it yet: until then its own position is 0, or that of the film before */
    private var place = 0L; private var loaded = false
    fun here() = if (!loaded) place else if (going) hop?.to ?: player.currentPosition else player.currentPosition
    /** A jump of ten seconds, or several added up, as long as its sign can be seen. [going]: the film itself has not been moved yet. */
    var hop by mutableStateOf<Hop?>(null); private set
    private var going = false; private var hopping: Job? = null
    /** Quick jumps become one: the film moves when no other follows. A server that makes the pieces meanwhile would begin again for each. */
    fun jump(on: Boolean) { if (!loaded || !started) return
        val long = maxOf(player.duration, (item?.ticks ?: 0) / MS); val h = hop(hop, on, here(), if (long > 0) long - 1000 else Long.MAX_VALUE); hop = h; if (!h.stuck) going = true
        val wait = if (live) 700L else 400L; hopping?.cancel(); hopping = scope.launch { delay(wait); if (going) { going = false; player.seekTo(h.to) }; delay(SEEN - wait); hop = null } }
    /** To a place somebody pointed at */
    fun seek(to: Long) { landed(); player.seekTo(to) }
    private fun landed() { hopping?.cancel(); going = false; hop = null }
    /** Whether a screen shows the film; if none does, whether it may go on all the same */
    private var seen = true; private var onward = false; private var still = 0L
    // A film that is converted while it is watched needs some seconds before its first piece is there
    private val http = DefaultHttpDataSource.Factory().setConnectTimeoutMs(10_000).setReadTimeoutMs(30_000).setDefaultRequestProperties(mapOf("Authorization" to Server.header()))
    private val data = FilmData(http)
    val player: ExoPlayer = ExoPlayer.Builder(c).setMediaSourceFactory(DefaultMediaSourceFactory(data).setLoadErrorHandlingPolicy(DefaultLoadErrorHandlingPolicy(6)))
        .setLoadControl(DefaultLoadControl.Builder().setBufferDurationsMs(30_000, 60_000, 1000, 2000).build()).setWakeMode(C.WAKE_MODE_NETWORK)
        .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true).setHandleAudioBecomingNoisy(true).setSeekBackIncrementMs(10_000).setSeekForwardIncrementMs(10_000).build()
    private val keys = Keys(player)
    val session: MediaSession = MediaSession.Builder(c, keys).setSessionActivity(PendingIntent.getActivity(c, 0, Intent(c, PlayerActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE))
        .setMediaButtonPreferences(listOf(key(false), key(true))).build()
    private fun key(on: Boolean) = CommandButton.Builder(if (on) CommandButton.ICON_SKIP_FORWARD_10 else CommandButton.ICON_SKIP_BACK_10).setDisplayName(if (on) "Forward 10 seconds" else "Back 10 seconds").setPlayerCommand(if (on) Player.COMMAND_SEEK_FORWARD else Player.COMMAND_SEEK_BACK).setSlots(if (on) CommandButton.SLOT_FORWARD_SECONDARY else CommandButton.SLOT_BACK_SECONDARY).build()
    /** Between two episodes the player does not keep the phone awake */
    private val awake = (c.getSystemService(Context.POWER_SERVICE) as PowerManager).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "crabaret:next").apply { setReferenceCounted(false) }
    /** The last message to the server that is still on its way */
    var last: Job? = null; private set

    init {
        player.addListener(this)
        scope.launch { while (true) { delay(10_000); if (started && player.isPlaying) report("/Progress"); val t = SystemClock.elapsedRealtime()
            if (seen || player.isPlaying || opening?.isActive == true) still = 0 else if (still == 0L) still = t else if (t - still > FORGOTTEN) close() } }
    }
    fun shown() { seen = true; onward = false; picture(true) }
    /** No screen shows the film any more. [on]: the sound goes on; the picture is not decoded, which saves the battery. */
    fun hidden(on: Boolean) { seen = false; onward = on; if (!on) player.pause(); picture(false) }
    private fun picture(on: Boolean) { player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, !on).build() }
    /** The end of it: the place is kept, the converter given back, the notification goes */
    fun close() { if (now !== this) return; finishReport(); now = null; scope.cancel(); waiting?.cancel(); if (awake.isHeld) awake.release()
        player.removeListener(this); player.pause()
        // Without the session the app counts as idle at once, and with the battery saver on its network is gone, so the last word goes first
        val end = { if (leaving === this) leaving = null; if (!gone) { gone = true; session.release(); player.release(); PlayerService.stop(last) } }
        leaving = this; bye = end; always.launch(Dispatchers.Main) { withTimeoutOrNull(6000) { last?.join() }; end() } }
    private var gone = false; private var bye: (() -> Unit)? = null

    /** [on]: the next episode, so what was chosen for this one goes along */
    fun start(film: String, from: Long, size: Float = 0f, on: Boolean = false) { finishReport(); if (!on) { ear = null; eye = null }; saysEar = false; saysEye = false; unsaid = false; retreat = null; lost = -1; id = film; shape = size; item = null; near(null, null); chapters = emptyList(); full = 0; sizes = emptyList(); makes = true; sound = -1; word = -1; quality = wanted; tried = false; broken = false; ended = false; open(if (from < 0) FROM_LAST else from / MS, true) }
    private fun near(before: Item?, after: Item?) { previous = before; next = after; keys.changed() }
    /** Another episode, from where it was left. Never the start of the one that plays now. */
    fun go(to: Item?) { if (to != null) start(to.id, -1, to.shape, true) }


    /** Asks the server how to play the film, then plays it from this place (in milliseconds; [FROM_LAST]: where the person left it) */
    fun open(from: Long, fresh: Boolean = false) {
        opening?.cancel(); loading = true; problem = null; mute = null; landed(); place = maxOf(from, 0); loaded = false; free()
        if (lost >= 0) { if (word < 0) word = lost; lost = -1 }
        // Lets go of the video chip: when the server is on this phone, it may need it to convert
        player.stop()
        if (!seen) awake.acquire(PATIENCE)
        opening = scope.launch { try {
            if (fresh) { val me = async { try { Server.look() } catch (_: IOException) {} catch (_: JSONException) {} }; val o = Server.get("/Items/$id?userId=${Server.userId}"); val i = item(o); me.await()
                val streams = o.optJSONArray("MediaStreams").objects(); val source = o.optJSONArray("MediaSources").objects().firstOrNull(); val like = likes(); val before = ear to eye
                // Our server does not look at the languages a person prefers, so the choice is made here
                val (s, w) = begin(source, streams, like, jellyfin, before); sound = s.index; word = w.index; ear = s.choice; eye = w.choice; saysEar = s.tell; saysEye = w.tell
                val usual = begin(null, streams, like, false).let { (a, b) -> (if (a.index >= 0) a.index else tracks(streams, "Audio").let { l -> l.firstOrNull { it.isDefault } ?: l.firstOrNull() }?.index ?: -1) to b.index }; if ((s.choice != null || w.choice != null) && usual != sound to word) retreat(usual.first, usual.second, ear, eye, false to false, "What you chose last time cannot be played here."); item = i; if (i.shape > 0) shape = i.shape; chapters = o.optJSONArray("Chapters").objects().map { it.optLong("StartPositionTicks") / MS to it.text("Name") }.takeIf { it.size > 1 }.orEmpty(); o.optJSONArray("MediaStreams").objects().firstOrNull { it.optString("Type") == "Video" }?.let { full = lines(it.optInt("Width"), it.optInt("Height")) }; if (from == FROM_LAST) place = i.position / MS
                if (i.isEpisode) launch { try { val l = Server.list("/Shows/${i.seriesId}/Episodes?userId=${Server.userId}&adjacentTo=${i.id}"); val n = l.indexOfFirst { it.id == i.id }; if (n >= 0) near(l.getOrNull(n - 1), l.getOrNull(n + 1)) } catch (_: IOException) {} catch (_: JSONException) {} } }
            val body = JSONObject().put("UserId", Server.userId).put("DeviceProfile", Profile.get()).put("StartTimeTicks", place * MS).put("AutoOpenLiveStream", true).put("SubtitleStreamIndex", word)
            if (sound >= 0) body.put("AudioStreamIndex", sound)
            // A film that is not larger than what is wanted plays as it is
            val less = rates[quality].takeIf { full > quality }; if (less != null) body.put("MaxStreamingBitrate", less)
            var o = plan(body); var s = o.optJSONArray("MediaSources").objects().firstOrNull(); makes = s?.optBoolean("CanConvert", true) ?: true
            // A smaller version is only made when the file itself is refused
            if (tried || less != null && s != null && s.optString("TranscodingUrl").isEmpty()) {
                val p = plan(body.put("EnableDirectPlay", false).put("EnableDirectStream", false)); val t = p.optJSONArray("MediaSources").objects().firstOrNull()
                if (t != null && t.optString("ErrorCode").isEmpty() && p.optString("ErrorCode").isEmpty() && t.optString("TranscodingUrl").isNotEmpty()) { o = p; s = t }
                else if (tried) throw NoWay(p.optString("ErrorCode"), p.optString("ErrorText"))
                else { quality = 0; note = if (p.optString("ErrorCode") == "RateLimitExceeded") "The server is converting a film for somebody else. Playing the original." else "The server has no smaller version. Playing the original." }
            }
            val why = o.optString("ErrorCode"); if (why.isNotEmpty() || s == null) throw NoWay(why, o.optString("ErrorText"))
            val streams = s.optJSONArray("MediaStreams").objects()
            fun tracks(kind: String) = streams.filter { it.optString("Type") == kind }.map { Track(it.optInt("Index"), it.optString("DisplayTitle").ifEmpty { it.optString("Language", "Unknown") }) }
            sounds = tracks("Audio"); words = tracks("Subtitle"); soundTracks = tracks(streams, "Audio"); wordTracks = tracks(streams, "Subtitle")
            // Subtitles that are pictures are only known now
            if (fresh) { val e = eye?.track; val t = e?.let { x -> if (!x.text && x.index == word) wordTracks.firstOrNull { it.index == word } else if (!saysEye && word != x.index) alike(wordTracks.filter { !it.text }, x) else null }
                if (t != null) { if (word != t.index) { word = t.index; saysEye = true; eye = Choice(t, true) } else eye = Choice(t, eye?.carried == true) } }
             if (sound < 0) sound = s.optInt("DefaultAudioStreamIndex", -1)
            ticket = o.optString("PlaySessionId"); val pieces = s.optString("TranscodingUrl"); converted = pieces.isNotEmpty(); live = converted && !Regex("/Videos/[^/?]+/pack/.*").matches(pieces)
            val m = MediaItem.Builder().setMediaMetadata(about())
            val file = "${Server.address}/Videos/$id/stream?static=true&mediaSourceId=${s.optString("Id")}&playSessionId=$ticket"; data.film(file.takeUnless { converted })
            if (converted) m.setUri(Server.address + pieces).setMimeType(MimeTypes.APPLICATION_M3U8) else m.setUri(file)
            val pictures = streams.filter { it.optString("Type") == "Subtitle" && it.optString("DeliveryMethod") == "Embed" }; drawn = pictures.indexOfFirst { it.optInt("Index") == word }
            if (word >= 0 && words.none { it.index == word }) { lost = word; word = -1; note = "These subtitles are pictures inside the film. They cannot be shown when the server converts it." }
            val sub = if (drawn >= 0) "" else streams.firstOrNull { it.optInt("Index") == word && it.optString("Type") == "Subtitle" }?.optString("DeliveryUrl").orEmpty()
            if (sub.isNotEmpty()) m.setSubtitleConfigurations(listOf(MediaItem.SubtitleConfiguration.Builder(Uri.parse(if (sub.startsWith("http")) sub else Server.address + sub)).setMimeType(MimeTypes.TEXT_VTT).setSelectionFlags(C.SELECTION_FLAG_DEFAULT).setId("chosen").build()))
            player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().clearOverrides().setTrackTypeDisabled(C.TRACK_TYPE_TEXT, word < 0).setMaxVideoSize(Int.MAX_VALUE, if (quality > 0) quality else Int.MAX_VALUE).build()
            player.setMediaItem(m.build(), place); loaded = true; player.prepare(); player.playWhenReady = seen || onward
        } catch (e: NoWay) { if (!without()) fail(if (broken) DAMAGED else if (e.text.isNotEmpty()) e.text else if (e.message == "RateLimitExceeded") "This film must be converted for this phone, and the server is busy with somebody else's film. Try again when they have finished." else "This phone cannot play this film, and the server cannot convert it.")
        } catch (e: IOException) { fail(words(e)) } catch (e: JSONException) { fail(words(e)) } finally { if (awake.isHeld) awake.release(); keys.changed() } }
        keys.changed()
    }
    /** How the server wants the film to be played. If the viewer leaves before the answer is there, the converter it promises is given back. */
    private suspend fun plan(body: JSONObject): JSONObject {
        val film = id; val answer = always.async { JSONObject(Server.post("/Items/$film/PlaybackInfo?userId=${Server.userId}", body, 30_000)) }
        try { return answer.await() } catch (e: CancellationException) {
            always.launchQuietly { val o = answer.await(); if (o.optJSONArray("MediaSources").objects().any { it.text("TranscodingUrl").isNotEmpty() }) release(o.text("PlaySessionId")) }; throw e
        }
    }
    private suspend fun release(ticket: String) { if (ticket.isNotEmpty()) Server.delete("/Videos/ActiveEncodings?deviceId=${Server.deviceId}&playSessionId=$ticket") }
    /** Gives the server's converter back */
    private fun free() { if (converted) { val t = ticket; val before = last; last = always.insist { release(t); before?.join() } }; converted = false }
    /** For the lock screen and the notification */
    private fun about(): MediaMetadata { val i = item ?: return MediaMetadata.EMPTY; val b = MediaMetadata.Builder().setTitle(i.name)
        if (i.isEpisode) b.setArtist("${i.seriesName}, ${i.number}"); (i.wide ?: i.poster)?.let { b.setArtworkUri(Uri.parse("${Server.address}${it.path}&maxWidth=640")) }; return b.build() }
    /** The film goes on without the tracks that cannot be played. False: it is not about them. */
    private fun without(): Boolean { val back = retreat ?: return false; retreat = null; back(); lost = -1; tried = false; broken = false; unsaid = false
        waiting?.cancel(); val at = place; opening = null; scope.launch { open(at) }; return true }
    private class NoWay(why: String, val text: String) : Exception(why)
    private fun fail(s: String) { waiting?.cancel(); loading = false; problem = s; player.stop(); free() }
    fun title() = item?.let { if (it.isEpisode) "${it.seriesName}, ${it.number}" else it.name } ?: ""
    /** The finger is on the line, at this place: the film itself shows the picture there. Nothing is made or kept by the server, it only sends a small part of the film.
     *  The next picture is looked for when the last one is there, and the nearest whole picture of the file is taken. False: there are no pictures now. */
    fun drag(at: Long): Boolean { if (live || !loaded || !started) return false
        landed(); if (!player.isScrubbingModeEnabled) { origin = player.currentPosition; player.isScrubbingModeEnabled = true }; player.seekTo(at); return true }
    /** The finger is lifted, or (null) the drag was taken back */
    fun drop(at: Long?) { val back = if (player.isScrubbingModeEnabled) origin else null; player.isScrubbingModeEnabled = false; (at ?: back)?.let { seek(it) } }
    /** Stops everything after so many minutes ([AT_END]: at the end of this film or episode, 0: not at all). The last seconds grow silent. */
    fun sleep(minutes: Long) { sleeping?.cancel(); player.volume = 1f; sleep = if (minutes > 0) SystemClock.elapsedRealtime() + minutes * 60_000 else minutes
        if (minutes > 0) sleeping = scope.launch { while (true) { val left = sleep - SystemClock.elapsedRealtime(); if (left <= 0) break; if (left < FADE) player.volume = left.toFloat() / FADE; delay(if (left < FADE) 200 else minOf(left - FADE + 1, 30_000)) }; close() } }
    /** Chosen by hand. The one that plays already counts too: then somebody wants to keep it. */
    fun hear(n: Int) { val c = Choice(soundTracks.firstOrNull { it.index == n } ?: return); retreat("This audio cannot be played here."); ear = c; saysEar = true; if (n != sound) { unsaid = true; change { sound = n } } else report("/Progress") }
    /** The same for subtitles; -1: none */
    fun read(n: Int) { val c = Choice(if (n < 0) null else wordTracks.firstOrNull { it.index == n } ?: return); retreat("These subtitles cannot be shown here."); eye = c; saysEye = true; lost = -1; if (n != word) { unsaid = true; change { word = n } } else report("/Progress") }
    fun change(work: () -> Unit) { val at = here(); work(); open(at) }

    override fun onPlaybackStateChanged(state: Int) {
        if (state != Player.STATE_IDLE) loading = state == Player.STATE_BUFFERING
        waiting?.cancel()
        if (state == Player.STATE_BUFFERING) waiting = scope.launch { delay(PATIENCE); fail(if (started) "The film has stopped loading. The server may be busy or out of reach." else if (converted) "The film does not start. The server may be too slow to convert it." else "The film does not start. The server may be busy or out of reach.") }
        if (state == Player.STATE_READY && !started) { started = true; report(""); if (seen && (Device.dark || Device.leave == "sound")) PlayerService.start(c) }
        if (state == Player.STATE_READY) { retreat = null; broken = false; if (unsaid) { unsaid = false; report("/Progress") } }
        if (state == Player.STATE_ENDED && !ended) { ended = true; val n = next; if (sleep == AT_END) close() else if (n != null && Server.autoNext) start(n.id, 0, n.shape, true) else close() }
    }
    /** Between two films there is no size for a moment */
    override fun onVideoSizeChanged(v: VideoSize) { if (v.width > 0 && v.height > 0) shape = v.width * v.pixelWidthHeightRatio / v.height }
    override fun onIsPlayingChanged(on: Boolean) { playing = on; if (started && !on && player.playbackState == Player.STATE_READY && !player.isScrubbingModeEnabled) report("/Progress") }
    override fun onPlayerError(e: PlaybackException) {
        val at = player.currentPosition
        // Not a problem of the network: the phone does not manage the film as it is. Ask for a converted one, once.
        val bad = damaged(e.errorCode, e.cause); val network = e.errorCode in 2000..2999 && !bad
        if (!converted && !tried && !network) { tried = true; broken = bad; open(at) } else if ((!network || converted && e.errorCode == PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS) && without()) return else fail(if (broken) DAMAGED else failure(e.errorCode, e.cause, converted))
    }
    override fun onTracksChanged(t: Tracks) {
        val v = several(t); sizes = v?.let { g -> (0 until g.length).filter { g.isTrackSupported(it) }.map { g.getTrackFormat(it).let { f -> lines(f.width, f.height) } }.distinct().sortedDescending() }.orEmpty().takeIf { it.size > 1 }.orEmpty()
        if (sizes.isNotEmpty() && quality > 0 && quality !in sizes) quality = sizes.firstOrNull { it <= quality } ?: sizes.last()
        // The subtitles the person chose, and not others that the film holds as well
        if (word >= 0) { val texts = t.groups.filter { it.type == C.TRACK_TYPE_TEXT }
            val g = if (drawn >= 0) texts.filter { x -> x.getTrackFormat(0).let { f -> if (f.sampleMimeType == MimeTypes.APPLICATION_MEDIA3_CUES) f.codecs else f.sampleMimeType } in PICTURES }.getOrNull(drawn) else texts.firstOrNull { it.getTrackFormat(0).id.orEmpty().endsWith("chosen") }
            if (g != null && !g.isSelected) player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().setOverrideForType(TrackSelectionOverride(g.mediaTrackGroup, 0)).build() }
        if (t.groups.isNotEmpty()) { val g = t.groups.filter { it.type == C.TRACK_TYPE_AUDIO }; mute = noSound(g.any { it.isSelected }, g.size, soundTracks, sound, if (converted) emptyList() else aviSounds(data.head())) }
        // Files hold their sound tracks in the order the server lists them
        if (converted || sounds.size < 2) return
        val g = t.groups.filter { it.type == C.TRACK_TYPE_AUDIO }; val n = sounds.indexOfFirst { it.index == sound }
        if (n in g.indices && !g[n].isSelected && g[n].isSupported) player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().setOverrideForType(TrackSelectionOverride(g[n].mediaTrackGroup, 0)).build()
    }

    private fun several(t: Tracks) = t.groups.firstOrNull { it.type == C.TRACK_TYPE_VIDEO && it.length > 1 }
    /** What can be chosen: the sizes the film really has, or smaller ones the server can make */
    fun choices() = if (sizes.isNotEmpty()) listOf(0 to "Auto") + sizes.map { it to "${it}p" } else qualities.filter { (n, _) -> n == 0 || makes && n < full }
    fun choose(n: Int) {
        wanted = n; if (n == quality) return
        val g = several(player.currentTracks)
        if (sizes.isEmpty() || g == null) return change { quality = n }
        // Already here in this size: the player only turns to it
        quality = n; val p = player.trackSelectionParameters.buildUpon().clearOverridesOfType(C.TRACK_TYPE_VIDEO).setMaxVideoSize(Int.MAX_VALUE, Int.MAX_VALUE)
        if (n > 0) (0 until g.length).filter { g.isTrackSupported(it) && g.getTrackFormat(it).let { f -> lines(f.width, f.height) } == n }.takeIf { it.isNotEmpty() }?.let { p.setOverrideForType(TrackSelectionOverride(g.mediaTrackGroup, it)) }
        player.trackSelectionParameters = p.build()
    }
    private val jellyfin get() = Match.server?.name == "Jellyfin"
    /** What plays, and apart from that what the person has chosen. A Jellyfin server keeps every track it hears of as a choice, so there only a real one is named. */
    private fun tell(body: JSONObject) { val sure = problem == null; val c = JSONObject()
        fun one(kind: String, plays: Int, chosen: Choice?, says: Boolean) { val n = if (says && sure && chosen != null) chosen.index else null
            if (n != null) c.put(kind, JSONObject().put("Index", n).put("Carried", chosen!!.carried)); if (!jellyfin) body.put("${kind}StreamIndex", plays) else if (n != null) body.put("${kind}StreamIndex", n) }
        one("Audio", sound, ear, saysEar); one("Subtitle", word, eye, saysEye); body.put("TrackChoices", c) }
    private fun report(step: String, at: Long = player.currentPosition) {
        val body = JSONObject().put("ItemId", id).put("MediaSourceId", id).put("PlaySessionId", ticket).put("PositionTicks", at * MS).put("IsPaused", !player.isPlaying).put("CanSeek", true).put("PlayMethod", if (converted) "Transcode" else "DirectPlay"); tell(body)
        // Once the server knows that a film has begun, what was kept is out of date, also if the app never hears of its end
        always.launchQuietly { Server.post("/Sessions/Playing$step", body); if (step == "") kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { Kept.changed(renew = false) } }
    }
    /** The last word about a film: where it stopped. It also frees the server's converter. */
    private fun finishReport() {
        if (started) {
            val at = if (ended && player.duration > 0) player.duration else here()
            val body = JSONObject().put("ItemId", id).put("MediaSourceId", id).put("PlaySessionId", ticket).put("PositionTicks", at * MS); tell(body)
            last = always.insist { Server.post("/Sessions/Playing/Stopped", body); kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { Server.changes++ } }
        }
        free(); started = false; ticket = ""
    }

    /** The heart: shown at once, and taken back when the server did not accept it */
    fun favourite() { val i = item ?: return; val on = !i.favorite; item = i.copy(favorite = on)
        scope.launch { val path = "/UserFavoriteItems/${i.id}?userId=${Server.userId}"; try { if (on) Server.post(path, null) else Server.delete(path); Server.changes++ } catch (e: IOException) { if (item?.id == i.id) item = item?.copy(favorite = !on); note = words(e) } } }

    /** What headsets, keyboards, watches and the small window control. "Previous" goes to the episode before, wherever the film is; the player's own way would first go back to the start. */
    private inner class Keys(p: Player) : ForwardingSimpleBasePlayer(p) {
        fun changed() = invalidateState()
        override fun getState(): State { val s = super.getState(); val c = s.availableCommands.buildUpon()
            for (k in BACK) if (previous != null) c.add(k) else c.remove(k); for (k in ON) if (next != null) c.add(k) else c.remove(k)
            val b = s.buildUpon().setAvailableCommands(c.build())
            // Between two episodes the player itself has stopped. For the phone it is still the same playing, or the notification would go.
            if (opening?.isActive == true && !s.timeline.isEmpty) b.setPlayerError(null).setPlaybackState(Player.STATE_BUFFERING).setPlayWhenReady(seen || onward, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
            return b.build() }
        override fun handleSeek(index: Int, at: Long, how: Int): ListenableFuture<*> = when (how) { in BACK -> { go(previous); Futures.immediateVoidFuture() }; in ON -> { go(next); Futures.immediateVoidFuture() }; else -> super.handleSeek(index, at, how) }
    }
}

/** Carries the notification and keeps the app alive while a film plays without a screen */
@OptIn(UnstableApi::class)
class PlayerService : MediaSessionService() {
    companion object {
        private var running: PlayerService? = null
        /** Only asked while the player is on the screen: from the background a phone may refuse it */
        fun start(c: Context) { try { c.startService(Intent(c, PlayerService::class.java)) } catch (_: IllegalStateException) {} }
        /** Stops when the server has heard the last word, unless another film has begun */
        fun stop(last: Job?) { always.launch(Dispatchers.Main) { withTimeoutOrNull(15_000) { last?.join() }; if (Film.now == null) running?.stopSelf() } }
    }
    override fun onCreate() { super.onCreate(); running = this; setMediaNotificationProvider(DefaultMediaNotificationProvider.Builder(this).setChannelName(R.string.playing).build().apply { setSmallIcon(R.drawable.status) }) }
    override fun onStartCommand(i: Intent?, flags: Int, id: Int): Int { super.onStartCommand(i, flags, id); val f = Film.now; if (f == null) nothing() else if (!isSessionAdded(f.session)) addSession(f.session); return START_NOT_STICKY }
    /** Started although no film is there. The phone insists on a notification all the same, or it stops the whole app. */
    private fun nothing() { val m = getSystemService(NOTIFICATION_SERVICE) as android.app.NotificationManager; m.createNotificationChannel(android.app.NotificationChannel("none", getString(R.string.playing), android.app.NotificationManager.IMPORTANCE_LOW))
        try { startForeground(2, android.app.Notification.Builder(this, "none").setSmallIcon(R.drawable.status).build()); stopForeground(STOP_FOREGROUND_REMOVE) } catch (_: IllegalStateException) {}; m.deleteNotificationChannel("none"); stopSelf() }
    override fun onGetSession(who: MediaSession.ControllerInfo) = Film.now?.session
    /** The app was swiped away: that means stop */
    override fun onTaskRemoved(i: Intent?) { val f = Film.now; if (f != null) f.close() else stopSelf() }
    override fun onDestroy() { running = null; super.onDestroy() }
}
