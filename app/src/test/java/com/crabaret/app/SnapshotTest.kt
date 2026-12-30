package com.crabaret.app

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

class SnapshotTest {
    private val full = Item(
        "id", "Name", "Episode", 2024, 7.3, "12", 123_456_789L, "Overview \"quoted\"", "Tagline", listOf("Drama", "Comedy"),
        "series", "Series", "season", 4, 2, "tvshows", listOf(Person("A", "B")),
        Art("/p", "blur", 0.6666667f), Art("/b"), null, Art("/t"), Art("/s", null, 2f / 3),
        50L, 12.345f, true, true, 3, 1080, 1.7777778f, "Season 2", 7, "One, Two", "Album",
    )
    private fun film(id: String) = full.copy(id = id, name = id)
    /** Through text, as through a file */
    private fun again(o: JSONObject) = JSONObject(o.toString())

    @Test fun `a title comes back as it was`() {
        assertEquals(full, read(again(write(full))))
        val bare = item(JSONObject("""{"Id":"x"}"""))
        assertEquals(bare, read(again(write(bare))))
    }
    @Test fun `rows come back as they were`() {
        val rows = listOf(Shelf("New", listOf(full), false, film("lib")), Shelf("Top", listOf(full), true, of = "row-top", more = "a=b"))
        assertEquals(rows, again(JSONObject().putShelves("rows", rows)).shelves("rows"))
    }
    @Test fun `the parts of Home come back as they were`() {
        val p = HomeParts(listOf(film("lib")), listOf(film("r")), emptyList(), listOf(film("l")), mapOf("lib" to listOf(film("n"))), mapOf("lib" to listOf(film("n"), film("m"))), listOf("Drama" to listOf(film("g"))))
        assertEquals(p, parts(again(write(p))))
        assertEquals(listOf("Continue watching", "My favourites", "New in lib", "More from lib", "Drama"), mainShelves(p).map { it.name })
        // What is new is not shown a second time
        assertEquals(listOf("m"), mainShelves(p)[3].items.map { it.id })
    }
    @Test fun `a chance order from before a mark is not kept`() {
        assertEquals("next", toKeep("shown", 2, "next", 2, now = 2))
        assertEquals("shown", toKeep("shown", 2, "next", 1, now = 2))
        assertEquals("shown", toKeep("shown", 2, null, -1, now = 2))
        assertEquals(null, toKeep("shown", 1, "next", 1, now = 2))
    }
    @Test fun `a list is newer than what was kept`() {
        val kept = full.copy(position = 10, played = false, favorite = false, unplayed = 2, overview = "All of it")
        val listed = full.copy(position = 0, percent = 0f, played = true, favorite = true, unplayed = 0, overview = "")
        assertEquals(listed.copy(overview = "All of it"), withState(kept, listed))
        assertEquals(kept, withState(kept, null))
        assertEquals(kept, withState(kept, film("other")))
    }
}
