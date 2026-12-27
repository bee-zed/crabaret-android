package com.crabaret.app

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TracksTest {
    private fun a(i: Int, l: String, d: Boolean = false, title: String = "", ch: Int = 2) = Stream(i, l, d, false, false, true, title, ch, "aac")
    private fun s(i: Int, l: String, d: Boolean = false, f: Boolean = false, e: Boolean = false, t: Boolean = true, title: String = "", hearing: Boolean = false) = Stream(i, l, d, f, e, t, title, 0, "subrip", hearing)
    private fun json(l: List<Stream>, kind: String) = l.map { JSONObject().put("Type", kind).put("Index", it.index).put("Language", it.language).put("IsDefault", it.isDefault).put("IsForced", it.forced).put("IsExternal", it.external).put("IsTextSubtitleStream", it.text).put("Title", it.title).put("Channels", it.channels).put("Codec", it.codec).put("IsHearingImpaired", it.hearing) }
    private fun film(sounds: List<Stream>, words: List<Stream> = emptyList()) = json(sounds, "Audio") + json(words, "Subtitle")
    private fun ours(vararg c: Triple<String, Int, Boolean>) = JSONObject().put("TrackChoices", JSONObject().apply { c.forEach { (k, n, x) -> put(k, JSONObject().put("Index", n).put("Carried", x)) } })
    private fun jelly(sound: Int?, words: Int?) = JSONObject().apply { if (sound != null) put("DefaultAudioStreamIndex", sound); if (words != null) put("DefaultSubtitleStreamIndex", words) }
    private fun Pair<Start, Start>.at() = first.index to second.index

    @Test fun `languages have several names`() { assertEquals(listOf("deu", "deu", "deu", "", "eng"), listOf("de", "ger", "deu", "und", "en-US").map(::language)) }

    @Test fun `another file, another order`() {
        val swa = a(2, "swa"); assertEquals(1, alike(listOf(a(1, "sw"), a(2, "eng", true)), swa)?.index); assertNull(alike(listOf(a(2, "eng", true), a(3, "fra")), swa)); assertNull(alike(emptyList(), swa))
    }
    @Test fun `forced and external ones are kinds of their own`() {
        val all = listOf(s(3, "swa", f = true), s(4, "swa"), s(5, "swa", e = true), s(6, "swa", title = "SDH", hearing = true))
        assertEquals(listOf(4, 3, 5, 6), listOf(s(9, "swa"), s(9, "swa", f = true), s(9, "swa", e = true), s(9, "swa", title = "SDH", hearing = true)).map { alike(all, it)?.index })
        assertNull(alike(all.take(1), s(9, "swa"))); assertEquals(4, alike(all.take(2), s(9, "swa", e = true))?.index)
    }
    @Test fun `title and channels decide between equals`() {
        val all = listOf(a(1, "eng", title = "Commentary"), a(2, "eng", ch = 2), a(3, "eng", ch = 6)); assertEquals(listOf(3, 2, 1), listOf(a(9, "eng", ch = 6), a(9, "eng"), a(9, "eng", title = "Director's commentary")).map { alike(all, it)?.index })
        assertNull(alike(all.take(1), a(9, "eng")))
    }
    @Test fun `without a language only a name is good enough`() { val all = listOf(a(1, ""), a(2, "und", title = "Live")); assertNull(alike(all, a(1, ""))); assertEquals(2, alike(all, a(1, "", title = "Live"))?.index) }

    @Test fun `own choice, then the episode before, then the settings`() {
        val e2 = listOf(a(1, "fra"), a(2, "swa"), a(3, "eng", true)); val swa = Choice(a(2, "swa")); val usual = { 3 }
        assertEquals(Start(3, null), start(e2, null, null, usual))
        assertEquals(Start(2, Choice(e2[1], true), true), start(e2, null, swa, usual))
        assertEquals(Start(1, Choice(e2[0])), start(e2, Choice(e2[0]), swa, usual))
        // Carried over some time ago: what is chosen now counts more, but alone it still holds
        assertEquals(2, start(e2, Choice(e2[0], true), swa, usual).index); assertEquals(1, start(e2, Choice(e2[0], true), null, usual).index)
        assertEquals(Start(-1, Choice(null, true), true), start(e2, null, Choice(null), usual))
    }
    @Test fun `an episode without the language does not end it`() {
        val one = start(listOf(a(1, "eng", true)), null, Choice(a(2, "swa"))) { -1 }; assertEquals(-1 to false, one.index to one.tell)
        assertEquals(1, start(listOf(a(1, "swa"), a(2, "eng", true)), null, one.choice) { -1 }.index)
    }
    @Test fun `our server says what is remembered`() {
        val f = film(listOf(a(1, "eng", true), a(2, "swa")), listOf(s(3, "eng", d = true), s(4, "swa")))
        assertEquals(-1 to 3, begin(ours(), f, Likes(), false).at()); assertEquals(2 to -1, begin(ours(Triple("Audio", 2, false), Triple("Subtitle", -1, false)), f, Likes(), false).at())
        // A picture is not in the list yet, but it is what the person chose
        assertEquals(9, begin(ours(Triple("Subtitle", 9, false)), f, Likes(), false).second.index)
        // The usual subtitles follow the sound that is really heard
        assertEquals(-1 to 3, Likes(words = "eng", mode = "Smart").let { l -> begin(ours(), f, l, false).second.index to begin(ours(Triple("Audio", 2, false)), f, l, false).second.index })
    }
    @Test fun `switched off, nothing is carried over`() {
        val f = film(listOf(a(1, "eng", true), a(2, "swa")), listOf(s(3, "eng", d = true))); val before = Choice(a(2, "swa")) to Choice(null)
        assertEquals(2 to -1, begin(ours(), f, Likes(), false, before).at()); assertEquals(-1 to 3, begin(ours(), f, Likes(keepSound = false, keepWords = false), false, before).at())
    }
    @Test fun `a Jellyfin server only says what it would play`() {
        val f = film(listOf(a(1, "eng", true), a(2, "swa")), listOf(s(3, "eng", d = true), s(4, "swa"), s(5, "swa", t = false))); val swa = Choice(a(9, "swa")) to Choice(s(9, "swa"))
        assertEquals(2 to 4, begin(jelly(2, 4), f, Likes(), true).at()); assertEquals(2, begin(jelly(2, 4), f, Likes(), true).first.choice?.index)
        // The same as the settings lead to: nobody has to have chosen it, so the episode before counts
        assertEquals(null to null, begin(jelly(1, 3), f, Likes(), true).let { it.first.choice to it.second.choice }); assertEquals(2 to 4, begin(jelly(1, 3), f, Likes(), true, swa).at())
        assertEquals("off", -1, begin(jelly(1, -1), f, Likes(), true).second.index); assertEquals("nothing said", 3, begin(jelly(1, null), f, Likes(), true).second.index)
        assertEquals("pictures", 3, begin(jelly(1, 5), f, Likes(), true).second.index); assertEquals("original language", -1, begin(jelly(2, 3), f, Likes(sound = "OriginalLanguage"), true).first.index)
        // Another kind of server: its defaults are only those of the file
        assertEquals(-1 to 3, begin(jelly(2, 4), f, Likes(), false).at())
    }
    @Test fun `the settings alone`() {
        val f = listOf(a(1, "eng", true), a(2, "ger"), a(3, "fr")); assertEquals(listOf(-1, 1, 2, 3), listOf(chooseSound(f, "", true), chooseSound(f, "deu", true), chooseSound(f, "deu", false), chooseSound(f, "fra", false)))
        val w = listOf(s(4, "eng"), s(5, "eng", f = true), s(6, "swa", d = true, t = false)); assertEquals(listOf(5, 4, 5, -1, 4), listOf("Default", "Always", "OnlyForced", "None", "Smart").map { chooseWords(w, "eng", it, "fra") }); assertEquals(5, chooseWords(w, "eng", "Smart", "eng"))
    }
}
