package com.crabaret.app

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OrderTest {
    /** An episode "season.number"; [played] and [at] say how far it was watched */
    private fun e(season: Int, n: Int, played: Boolean = false, at: Long = 0) = item(JSONObject().put("Id", "$season.$n").put("Type", "Episode").put("IndexNumber", n).put("ParentIndexNumber", season)
        .put("UserData", JSONObject().put("Played", played).put("PlaybackPositionTicks", at)))
    private fun s(n: Int) = item(JSONObject().put("Id", "s$n").put("Type", "Season").apply { if (n >= 0) put("IndexNumber", n) })
    private fun ids(l: List<Item>) = l.joinToString(" ") { it.id }

    @Test fun specialsComeLast() {
        assertEquals("s1 s2 s10 s-1 s0", ids(seasonsInOrder(listOf(s(0), s(10), s(-1), s(2), s(1)))))
        assertEquals("1.1 1.2 2.1 10.1 0.1", ids(inOrder(listOf(e(0, 1), e(10, 1), e(2, 1), e(1, 2), e(1, 1)))))
    }
    @Test fun beforeAndAfterAcrossSeasons() {
        val all = inOrder(listOf(e(0, 1), e(1, 1), e(1, 2), e(2, 1)))
        assertEquals("1.2" to "0.1", around(all, "2.1").let { it.first?.id to it.second?.id })
        assertEquals(null to "1.2", around(all, "1.1").let { it.first?.id to it.second?.id })
        assertNull(around(all, "0.1").second); assertNull(around(all, "?").first)
    }
    private fun start(vararg l: Item, next: Item? = null) = startOf(inOrder(l.toList()), next)?.id
    @Test fun whatStarts() {
        assertNull(start()); assertEquals("1.1", start(e(1, 1), e(1, 2), e(0, 1)))
        assertEquals("what the server says", "2.1", start(e(1, 1), e(2, 1), next = e(2, 1)))
        assertEquals("a next one from elsewhere does not count", "1.1", start(e(1, 1), next = e(2, 1)))
        assertEquals("one that was begun", "1.2", start(e(1, 1), e(1, 2, at = 5), e(1, 3)))
        assertEquals("after the last one watched", "1.4", start(e(1, 1), e(1, 2), e(1, 3, true), e(1, 4)))
        assertEquals("one left out, when nothing follows", "1.1", start(e(1, 1), e(1, 2, true)))
        assertEquals("watched to the end: from the first, not the specials", "1.1", start(e(1, 1, true), e(1, 2, true), e(0, 1)))
        assertEquals("only specials", "0.2", start(e(0, 1, true), e(0, 2)))
    }
}
