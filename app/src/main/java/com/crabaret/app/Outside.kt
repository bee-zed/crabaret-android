package com.crabaret.app

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResult
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException

private const val TICKS = 10_000L // in a millisecond

/** Playing a film in another app, such as VLC or MX Player */
object Outside {
    private var launcher: ActivityResultLauncher<Intent>? = null
    private var busy = false
    /** To be called while the activity is made: the answer of the other app may come after this one was closed by the phone */
    fun begin(a: ComponentActivity) { launcher = a.registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { back(it) } }

    private class Words(val name: String, val address: String, val wanted: Boolean)
    private class Link(val address: String, val words: List<Words>)
    /** The other app gets an address that opens this one film for twelve hours. The person's own sign-in is never in it. */
    private suspend fun address(i: Item): Link {
        // "Plays everything", so that the server converts nothing for an app it does not know
        val any = JSONObject().put("Name", "Another app").put("MaxStreamingBitrate", 1_000_000_000).put("DirectPlayProfiles", JSONArray().put(JSONObject().put("Type", "Video")))
            .put("TranscodingProfiles", JSONArray().put(JSONObject().put("Type", "Video").put("Protocol", "hls").put("Context", "Streaming").put("Container", "ts"))).put("CodecProfiles", JSONArray()).put("SubtitleProfiles", JSONArray().put(JSONObject().put("Format", "srt").put("Method", "External")))
        val o = JSONObject(Server.post("/Items/${i.id}/PlaybackInfo?userId=${Server.userId}", JSONObject().put("UserId", Server.userId).put("DeviceProfile", any), 30_000))
        val s = o.optJSONArray("MediaSources").objects().firstOrNull() ?: throw ServerError(404, ""); val pieces = s.text("TranscodingUrl")
        // Films in pieces have an address of their own. Addresses of other kinds can hold the sign-in, so they are not used.
        val pack = Regex("/Videos/[^/?]+/pack/.*").matches(pieces); val ticket = o.text("PlaySessionId")
        // Subtitles beside the film. Those inside it the other app finds by itself. The server's own addresses for them hold the sign-in, so ours are made with the ticket.
        val streams = s.optJSONArray("MediaStreams").objects(); val (wanted, kept) = begin(s, streams, likes(), Match.server?.name == "Jellyfin").second
        // One inside the film that the person chose goes along too, because only what goes along can be switched on
        val beside = streams.filter { it.optString("Type") == "Subtitle" && (it.optBoolean("IsExternal") || kept != null && it.optInt("Index") == wanted) && it.optBoolean("IsTextSubtitleStream", true) }
            .map { Words(it.optString("DisplayTitle").ifEmpty { it.optString("Language", "Subtitles") }, "${Server.address}/Videos/${i.id}/${s.text("Id")}/Subtitles/${it.optInt("Index")}/0/Stream.srt?playSessionId=$ticket", it.optInt("Index") == wanted) }
        // An older server gives them only to people who are signed in: then the film goes without
        return Link(if (pack) Server.address + pieces else "${Server.address}/Videos/${i.id}/stream?static=true&mediaSourceId=${s.text("Id")}&playSessionId=$ticket", if (beside.isNotEmpty() && Server.open(beside[0].address)) beside else emptyList())
    }
    fun open(c: Context, i: Item, from: Long) {
        if (busy) return; busy = true
        fun say(s: String) = Toast.makeText(c.applicationContext, s, Toast.LENGTH_LONG).show()
        always.launch(Dispatchers.Main) { try {
            val link = address(i); val name = if (i.isEpisode) "${i.seriesName}, ${i.number}" else i.name
            // "position" and "return_result" are what MX Player and VLC know; others pass over them
            // Always as video: with the type of a list of pieces VLC would play it as music, without a picture, and never say where it stopped
            val ask = Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(link.address), "video/*").putExtra("title", name).putExtra("position", (from / TICKS).toInt()).putExtra("return_result", true)
            if (link.words.isNotEmpty()) { val all = link.words.map { Uri.parse(it.address) }; val on = link.words.firstOrNull { it.wanted }
                // MX Player takes them. VLC 3.6 only takes files on the phone itself.
                ask.putExtra("subs", all.toTypedArray<android.os.Parcelable>()).putExtra("subs.name", link.words.map { it.name }.toTypedArray()); if (on != null) ask.putExtra("subs.enable", arrayOf<android.os.Parcelable>(Uri.parse(on.address))) }
            Device.playing(i.id, i.ticks); launcher?.launch(ask)
        } catch (_: ActivityNotFoundException) { say("No other app on this phone can play films. Install one, such as VLC or MX Player, or choose the built-in player in Settings, Playback.")
        // Asked from the player while the app's first screen is being made again
        } catch (_: IllegalStateException) { say("Open the film's page to open it in another app.")
        } catch (e: IOException) { say(words(e)) } catch (e: JSONException) { say(words(e)) } finally { busy = false } }
    }
    /** Some players say where the person stopped: then the server keeps the place. From others nothing is known. */
    private fun back(r: ActivityResult) {
        val (id, ticks) = Device.playing(); val x = r.data?.extras
        fun ms(k: String) = @Suppress("DEPRECATION") (x?.get(k) as? Number)?.toLong() ?: 0L
        val done = x?.getString("end_by") == "playback_completion"
        val at = if (done) ticks else maxOf(ms("position"), ms("extra_position")) * TICKS
        if (id.isEmpty() || Server.token.isEmpty() || at <= 0 || r.resultCode == Activity.RESULT_CANCELED && !done && x == null) return
        always.launchQuietly { Server.post("/Sessions/Playing/Stopped", JSONObject().put("ItemId", id).put("MediaSourceId", id).put("PositionTicks", at)); kotlinx.coroutines.withContext(Dispatchers.Main) { Server.changes++ } }
    }
}
