package com.crabaret.app

import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SelectionTest {
    private fun it(id: String, type: String = "Episode") = item(JSONObject().put("Id", id).put("Type", type))
    /** A server of two films and a series of three episodes; what is in [broken] cannot be changed */
    private class Fake(val broken: Set<String> = emptySet()) : Keeper {
        val all = mutableMapOf("a" to Was("a", false, 500, 0, ""), "b" to Was("b", true, 0, 2, "2026-01-02T00:00:00Z"), "s1" to Was("s1", false, 0, 0, ""), "s2" to Was("s2", true, 0, 3, "2025-05-05T00:00:00Z"), "s3" to Was("s3", false, 70, 0, ""))
        val marked = mutableListOf<String>()
        override suspend fun state(id: String, type: String) = if (type == "Series") listOf("s1", "s2", "s3").map { all[it]!! } else listOf(all[id]!!)
        override suspend fun mark(id: String, on: Boolean) { if (id in broken) throw java.io.IOException(); marked += id; (if (id == "s") listOf("s1", "s2", "s3") else listOf(id)).forEach { all[it] = Was(it, on, 0, if (on) 1 else 0, "") } }
        override suspend fun restore(w: Was) { if (w.id in broken) throw java.io.IOException(); all[w.id] = w }
    }

    @Test fun selecting() { val s = Selection(); assertFalse(s.on)
        s.begin(it("a")); assertTrue(s.on); assertEquals(setOf("a"), s.picked.keys)
        s.toggle(it("s", "Series")); assertEquals(mapOf("a" to "Episode", "s" to "Series"), s.picked); s.toggle(it("a")); s.toggle(it("s", "Series")); assertTrue("stays open with nothing", s.on && s.picked.isEmpty())
        s.all(listOf(it("a"), it("b"))); assertEquals(2, s.picked.size); s.end(); assertFalse(s.on); assertTrue(s.picked.isEmpty())
        s.begin(); assertTrue(s.on && s.picked.isEmpty())
    }
    @Test fun markingAndUndo() = runBlocking { val k = Fake(); val before = k.all.toMap()
        val r = markAll(k, mapOf("a" to "Movie", "b" to "Movie", "s" to "Series"), true)
        assertEquals("what was watched already is left alone", listOf("a", "s"), k.marked.sorted()); assertEquals("all of a series, as all of it is written to", listOf("a", "s1", "s2", "s3"), r.changed.map { it.id }.sorted()); assertTrue(r.failed.isEmpty())
        assertEquals("3 marked as watched.", told(r))
        assertTrue(putAllBack(k, r.changed).isEmpty()); assertEquals("the places where one stopped too", before, k.all)
    }
    @Test fun someCannotBeMarked() = runBlocking { val k = Fake(setOf("b"))
        val r = markAll(k, mapOf("a" to "Movie", "b" to "Movie"), false)
        assertEquals(setOf("b"), r.failed); assertEquals(listOf("a"), r.changed.map { it.id }); assertEquals("1 marked as not watched. 1 could not be marked.", told(r))
        assertEquals(listOf("a"), putAllBack(Fake(setOf("a")), r.changed).map { it.id })
    }
    @Test fun whatPutsItBack() {
        assertNull(putBack(Was("a", false, 0, 0, "")))
        val o = putBack(Was("a", false, 500, 0, ""))!!; assertEquals(500L, o.getLong("PlaybackPositionTicks")); assertFalse(o.getBoolean("Played")); assertFalse(o.has("LastPlayedDate"))
        assertEquals("2026", putBack(Was("b", true, 0, 2, "2026"))!!.getString("LastPlayedDate"))
        assertEquals(Was("x", true, 9, 2, "d"), was(JSONObject("{\"Id\":\"x\",\"UserData\":{\"Played\":true,\"PlaybackPositionTicks\":9,\"PlayCount\":2,\"LastPlayedDate\":\"d\"}}")))
    }
    @Test fun `what marking a title changes`() {
        assertNull(below("a", "Movie", "u")); assertNull(below("v", "Video", "u")); assertNull(below("v", "MusicVideo", "u"))
        assertEquals("/Shows/s/Episodes?userId=u&isMissing=false", below("s", "Series", "u"))
        // A folder is not a series: its videos are all that lie below it, however deep
        assertEquals("/Items?userId=u&parentId=f&recursive=true&includeItemTypes=Video,MusicVideo", below("f", "Folder", "u"))
        assertTrue(it("f", "Folder").isFolder)
    }
}
