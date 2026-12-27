package com.crabaret.app

import org.json.JSONObject
import java.util.Locale

/** What matters about a sound track or subtitles when one is chosen */
data class Stream(val index: Int, val language: String, val isDefault: Boolean, val forced: Boolean, val external: Boolean, val text: Boolean = true, val title: String = "", val channels: Int = 0, val codec: String = "", val hearing: Boolean = false)

/** Files name one language in several ways: de, deu, ger */
fun language(s: String): String {
    val c = s.lowercase(Locale.ROOT).substringBefore('-')
    val three = if (c.length == 2) try { Locale.forLanguageTag(c).isO3Language } catch (_: java.util.MissingResourceException) { c } else c
    return when (three) { "alb" -> "sqi"; "arm" -> "hye"; "baq" -> "eus"; "bur" -> "mya"; "chi" -> "zho"; "cze" -> "ces"; "dut" -> "nld"; "fre" -> "fra"; "geo" -> "kat"; "ger" -> "deu"; "gre" -> "ell"; "ice" -> "isl"; "mac" -> "mkd"; "mao" -> "mri"; "may" -> "msa"; "per" -> "fas"; "rum" -> "ron"; "slo" -> "slk"; "tib" -> "bod"; "wel" -> "cym"; "und", "unknown", "undetermined", "mul", "zxx" -> ""; else -> three }
}
/** The sound to start with, or -1 to leave it to the server */
fun chooseSound(all: List<Stream>, wish: String, standard: Boolean): Int {
    // "OriginalLanguage" is a wish only a Jellyfin server can answer
    if (wish.isEmpty() || wish == "OriginalLanguage" || all.isEmpty()) return -1
    val own = all.sortedWith(compareByDescending<Stream> { language(it.language) == language(wish) }.thenByDescending { it.isDefault })
    return (if (standard) own.firstOrNull { it.isDefault } else null)?.index ?: own.first().index
}
/** The subtitles to start with, or -1 for none. The same rules as a Jellyfin server has. */
fun chooseWords(all: List<Stream>, wish: String, mode: String, heard: String): Int {
    val any = wish.isEmpty(); fun fits(s: Stream) = any || language(s.language) == language(wish)
    // Subtitles that are pictures would make the server convert the film: only a person chooses those
    val v = all.filter { it.text }.sortedWith(compareByDescending<Stream> { it.external }.thenByDescending { it.isDefault }.thenByDescending { !it.forced && fits(it) }.thenByDescending { it.forced && fits(it) }.thenByDescending { it.forced })
    fun forced() = v.filter { it.forced && (fits(it) || language(it.language).isEmpty()) }.maxByOrNull { fits(it) }
    return when (mode) {
        "None" -> null
        "Smart" -> if (any || language(heard) != language(wish)) v.firstOrNull(::fits) else forced()
        "Always" -> v.firstOrNull { !it.forced && fits(it) } ?: forced()
        "OnlyForced" -> forced()
        else -> v.firstOrNull { it.external || it.isDefault || it.forced }
    }?.index ?: -1
}
/** What a person has chosen to hear or read. [track]: null means no subtitles. [carried]: chosen for an episode before this one. */
data class Choice(val track: Stream?, val carried: Boolean = false) { val index get() = track?.index ?: -1 }
/** Somebody who talks about the film is not another version of its sound */
private fun aside(s: Stream) = s.title.lowercase(Locale.ROOT).let { t -> listOf("comment", "kommentar", "coment", "descri").any { it in t } }
/** The track of another file that is most like this one: by language and kind, never by its number. Without a language only one of the same name is good enough. */
fun alike(all: List<Stream>, t: Stream): Stream? { val l = language(t.language)
    return all.filter { language(it.language) == l && it.forced == t.forced && aside(it) == aside(t) && (l.isNotEmpty() || t.title.isNotEmpty() && it.title == t.title) }
        .maxWithOrNull(compareBy({ it.external == t.external }, { it.hearing == t.hearing }, { it.title == t.title }, { it.channels == t.channels }, { it.codec == t.codec }, { it.isDefault }, { -it.index })) }

/** What to begin with. [choice]: what goes on to the next episode, also when this one does not have it. [tell]: the server is to keep it for this one too. */
data class Start(val index: Int, val choice: Choice?, val tell: Boolean = false)
/** Chosen for this very film or episode, then for the one before, then by the settings */
fun start(all: List<Stream>, kept: Choice?, before: Choice?, usual: () -> Int): Start {
    if (kept != null && !kept.carried) return Start(kept.index, kept)
    if (before != null) { val t = before.track?.let { alike(all, it) }; if (t != null || before.track == null) return Start(t?.index ?: -1, Choice(t, true), true) }
    return if (kept != null) Start(kept.index, kept) else Start(usual(), before)
}
/** The person's settings that matter here */
data class Likes(val sound: String = "", val standard: Boolean = true, val words: String = "", val mode: String = "Default", val keepSound: Boolean = true, val keepWords: Boolean = true)
fun likes() = Likes(Server.setting("AudioLanguagePreference"), Server.setting("PlayDefaultAudioTrack", true), Server.setting("SubtitleLanguagePreference"), Server.setting("SubtitleMode").ifEmpty { "Default" }, Server.setting("RememberAudioSelections", true), Server.setting("RememberSubtitleSelections", true))

fun tracks(streams: List<JSONObject>, kind: String) = streams.filter { it.optString("Type") == kind }.map { Stream(it.optInt("Index"), it.text("Language"), it.optBoolean("IsDefault"), it.optBoolean("IsForced"), it.optBoolean("IsExternal"), it.optBoolean("IsTextSubtitleStream", true), it.text("Title"), it.optInt("Channels"), it.text("Codec"), it.optBoolean("IsHearingImpaired")) }
/** What the server remembers. A Crabaret server says it in a field of its own. A [jellyfin] server only says what it would play: when that is not what the settings lead to ([usual]), it is remembered.
 *  Subtitles that are pictures are left out there, because nobody can tell whether a person wanted them. */
private fun kept(source: JSONObject?, kind: String, all: List<Stream>, jellyfin: Boolean, usual: () -> Int): Choice? {
    val own = source?.optJSONObject("TrackChoices"); val key = "Default${kind}StreamIndex"
    if (own != null) { val c = own.optJSONObject(kind) ?: return null; val n = c.optInt("Index", -1); return Choice(if (n < 0) null else all.firstOrNull { it.index == n } ?: Stream(n, "", false, false, false, false), c.optBoolean("Carried")) }
    if (!jellyfin || source == null || source.isNull(key)) return null
    val n = source.optInt(key, -1); if (n < 0) return if (kind == "Subtitle") Choice(null) else null
    return all.firstOrNull { it.index == n && it.text }?.takeIf { usual() != n }?.let { Choice(it) }
}
/** Sound and subtitles for a film. [before]: what the person chose in the episode before it. */
fun begin(source: JSONObject?, streams: List<JSONObject>, like: Likes, jellyfin: Boolean, before: Pair<Choice?, Choice?> = null to null): Pair<Start, Start> {
    val sounds = tracks(streams, "Audio"); val words = tracks(streams, "Subtitle"); val first = sounds.firstOrNull { it.isDefault } ?: sounds.firstOrNull()
    val usual = chooseSound(sounds, like.sound, like.standard)
    // The wish for the original language only the server understands: what it says cannot be compared with anything
    val sound = start(sounds, if (jellyfin && like.sound == "OriginalLanguage") null else kept(source, "Audio", sounds, jellyfin) { if (usual >= 0) usual else first?.index ?: -1 }, before.first.takeIf { like.keepSound }) { usual }
    val heard = sounds.firstOrNull { it.index == sound.index } ?: first
    val other = { chooseWords(words, like.words, like.mode, heard?.language ?: "") }
    return sound to start(words, kept(source, "Subtitle", words, jellyfin, other), before.second.takeIf { like.keepWords }, other)
}
