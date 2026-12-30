package com.crabaret.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ShellTest {
    private fun room(width: Float, height: Float = 800f) = Frame(width, height).room
    @Test fun `the width alone decides about the navigation`() {
        listOf(320f to Room.NARROW, 411f to Room.NARROW, 599.9f to Room.NARROW, 600f to Room.MIDDLE, 891f to Room.MIDDLE, 1199f to Room.MIDDLE, 1200f to Room.WIDE, 1920f to Room.WIDE).forEach { (w, r) -> assertEquals("$w", r, room(w)) }
        // On its side or upright: the same width gives the same
        assertEquals(room(700f, 300f), room(700f, 1400f)); assertEquals(room(500f, 300f), room(500f, 1400f))
    }
    @Test fun `a list stands beside its page from 840`() { assertFalse(Frame(839f, 400f).pair); assertTrue(Frame(840f, 400f).pair); assertTrue(Frame(1280f, 600f).pair) }
    @Test fun `only the height makes a window low`() { assertTrue(Frame(891f, 411f).low); assertTrue(Frame(411f, 400f).low); assertFalse(Frame(411f, 891f).low); assertFalse(Frame(1280f, 591f).low) }
    @Test fun `the letter of somebody without a picture`() { assertEquals("A", initial(" anna")); assertEquals("É", initial("élan")); assertEquals("😀", initial("😀x")); assertEquals("?", initial("  ")) }

    @Test fun `only a light theme needs a dark strip on the rail, and only beside a picture`() { assertTrue(darkStrip(art = true, dark = false)); assertFalse(darkStrip(art = true, dark = true)); assertFalse(darkStrip(art = false, dark = false)); assertFalse(darkStrip(art = false, dark = true)) }

    @Test fun `a video's picture leaves room beside it`() {
        assertEquals(256f, shotWidth(891f, low = true, pair = true), 0f); assertEquals(360f, shotWidth(1280f, low = false, pair = true), 0f)
        assertEquals(168f, shotWidth(600f, low = true, pair = false), 0.1f)
    }

    // ---- settings beside their list
    @Test fun `the arrows to other episodes stand below the back button`() {
        // A high header: a little above the middle, as before
        assertEquals(148.8f, arrowTop(420f, 33f), 0.01f); assertEquals(100.8f, arrowTop(300f, 33f), 0.01f)
        // A low header, or a tall status bar: under the button, which ends 50 below the bar
        assertEquals(91f, arrowTop(210f, 33f), 0.01f); assertEquals(116f, arrowTop(300f, 58f), 0.01f)
    }
    private fun Nav.where() = page.let { if (it is SettingPage) it.section.name else it::class.simpleName }
    @Test fun `in a narrow window the settings are pages on pages`() { val n = Nav()
        n.settings(); assertEquals("SettingsPage", n.where()); n.choose(Section.Playback); assertEquals("Playback", n.where()); assertFalse(n.top)
        n.back(); assertEquals("SettingsPage", n.where()); n.back(); assertEquals("HomePage", n.where()); assertFalse(n.deep) }
    @Test fun `beside the list a choice takes the place of the one before, and back leaves both`() { val n = Nav().apply { pair = true }
        n.settings(); assertEquals(Section.Profile, n.section); n.choose(Section.Playback); n.choose(Section.Users); assertEquals(Section.Users, n.section); assertTrue(n.top)
        n.open(SettingPage(Section.Person)); assertEquals(Section.Users, n.section); assertFalse(n.top); n.back(); assertEquals("Users", n.where())
        n.back(); assertEquals("HomePage", n.where()) }
    @Test fun `one page of the settings opened by itself also has the list`() { val n = Nav().apply { pair = true }
        n.settings(Section.Profile); assertEquals("Profile", n.where()); n.settings(Section.About); assertEquals("About", n.where()); n.choose(Section.Display); assertEquals(Section.Display, n.section); n.back(); assertFalse(n.deep) }
    @Test fun `the settings are one screen with all of their pages, and nothing else is`() { val n = Nav(); assertFalse(n.setting); n.settings(); assertTrue(n.setting); n.choose(Section.Users); n.open(SettingPage(Section.Person)); assertTrue(n.setting)
        n.back(); n.back(); n.back(); assertFalse(n.setting); n.open(DetailsPage("a", null)); assertFalse(n.setting) }
    @Test fun `finding a title by hand is a screen of its own, left one step at a time`() { for (wide in listOf(false, true)) { val n = Nav().apply { pair = wide }; val d = DetailsPage("a", null); n.open(d); assertFalse(n.whole)
        val find = Finding(item(org.json.JSONObject("{\"Id\":\"a\",\"Name\":\"A\",\"Type\":\"Movie\"}")), d)
        val steps = listOf(IdentifyPage(find), IdentifyPage(find, true), IdentifyPage(find, chosen = org.json.JSONObject())); steps.forEach { n.open(it); assertTrue(n.whole); assertFalse(n.setting) }
        steps.reversed().forEach { assertSame(it, n.page); n.pair = !n.pair; assertSame(it, n.page); n.back() }
        assertSame(d, n.page); assertFalse(n.whole) } }
    @Test fun `the settings are a screen of their own too`() { val n = Nav(); n.settings(); assertTrue(n.whole); n.choose(Section.Users); assertTrue(n.whole); n.back(); n.back(); assertFalse(n.whole) }
    @Test fun `episodes that did not come say why until they are asked for again`() = kotlinx.coroutines.runBlocking { val p = DetailsPage("a", null)
        p.episodes { throw java.io.IOException() }; val why = p.lost; assertTrue(why != null); assertEquals(why, p.problem)
        // Something else on the page that loads well does not take the reason away
        p.load { }; assertNull(p.problem); assertEquals(why, p.lost)
        p.episodes { assertNull(p.lost); emptyList() }; assertNull(p.lost); assertEquals(emptyList<Item>(), p.episodes)
        // Episodes that are there already stay, and the trouble is only said
        p.episodes { throw java.io.IOException() }; assertNull(p.lost); assertEquals(why, p.problem) }
    @Test fun `back goes from a page to the list and then to where one came from`() { val n = Nav(); n.choose(2); val d = DetailsPage("a", null); n.open(d)
        n.settings(Section.Profile); assertTrue(n.setting); n.back(); assertEquals("SettingsPage", n.where()); assertTrue(n.setting); n.back(); assertSame(d, n.page); assertEquals(2, n.tab); assertFalse(n.setting) }
    @Test fun `turning the window inside the settings changes nothing`() { val n = Nav(); n.settings(); n.choose(Section.Users); val p = n.page; n.pair = true; assertSame(p, n.page); assertTrue(n.top); n.pair = false; assertSame(p, n.page); n.back(); assertEquals("SettingsPage", n.where()) }
    @Test fun `a page that was left for good is no longer held`() { val n = Nav(); val d = DetailsPage("a", null); n.open(d); n.settings(); assertTrue(d in n); assertTrue(n.tabs[0] in n); n.back(); n.back(); assertFalse(d in n); assertTrue(n.tabs[0] in n) }
    @Test fun `opening the settings twice does not pile them up`() { val n = Nav(); n.settings(); n.choose(Section.Users); n.settings(); n.back(); assertFalse(n.deep) }
    @Test fun `what was typed and not saved is gone when the settings are opened again`() { val n = Nav().apply { pair = true }
        n.settings(); n.menu!!.first.typed["name"] = "half"; n.choose(Section.Users); n.choose(Section.Profile); assertEquals("half", n.menu!!.first.typed["name"]); n.back(); n.settings(); assertTrue(n.menu!!.first.typed.isEmpty()) }
    @Test fun `each tab keeps its own pages`() { val n = Nav(); n.choose(1); n.settings(); n.choose(2); assertEquals("SearchPage", n.where()); n.choose(1); assertEquals("SettingsPage", n.where()); n.choose(1); assertEquals("LibrariesPage", n.where()) }
    @Test fun `stepping to the next one takes the place of the page, so back goes to where one came from`() { val n = Nav(); val season = SeasonPage("s", "1", null); n.open(season); n.open(DetailsPage("a", null))
        val b = DetailsPage("b", null); n.swap(b); assertSame(b, n.page); n.back(); assertSame(season, n.page); n.swap(SeasonPage("s", "2", null)); n.back(); assertFalse(n.deep) }
}
