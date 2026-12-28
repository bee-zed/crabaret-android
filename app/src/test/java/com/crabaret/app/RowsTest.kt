package com.crabaret.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RowsTest {
    /** Cut from an answer of a test server with made-up films */
    private val example = """{ "Rows": [
        { "Id": "top-unseen", "Kind": "TopUnseen", "Subject": null, "Title": "Top rated, not seen yet",
          "Items": [
            { "Id": "a1", "Name": "VC1 Progressive", "Type": "Movie", "CommunityRating": 9.0, "ProductionYear": 2025, "ImageTags": { "Primary": "p1" },
              "ImageBlurHashes": {}, "PrimaryImageAspectRatio": 0.6666666666666666, "UserData": { "IsFavorite": true, "Played": false, "PlaybackPositionTicks": 0 } },
            { "Id": "a2", "Name": "Plain Show", "Type": "Series", "ImageTags": { "Primary": "p2" }, "UserData": { "Played": true, "UnplayedItemCount": 3 } } ],
          "More": { "Filters": "IsUnplayed", "IncludeItemTypes": "Movie,Series", "MinCommunityRating": "0.01", "Recursive": "true", "SortBy": "CommunityRating,SortName" } },
        { "Id": "again", "Kind": "Again", "Subject": null, "Title": "Watch again", "Items": [ { "Id": "a3", "Name": "2012", "Type": "Movie" } ], "More": null } ] }"""

    private fun row(id: String, vararg items: String, more: String = "null", title: String = id) =
        """{"Id":"$id","Title":"$title","Items":[${items.joinToString(",") { """{"Id":"$it","Name":"$it","Type":"Movie"}""" }}],"More":$more}"""
    private fun answer(vararg r: String) = """{"Rows":[${r.joinToString(",")}]}"""
    private fun Shelf.ids() = items.map { it.id }

    @Test fun `the rows and their items`() {
        val (top, again) = rows(example)
        assertEquals("Top rated, not seen yet", top.name); assertFalse(top.wide); assertNull(top.view)
        assertEquals(listOf("a1", "a2"), top.ids())
        assertTrue(top.items[0].favorite); assertEquals("/Items/a1/Images/Primary?tag=p1", top.items[0].primary!!.path)
        assertTrue(top.items[1].played); assertEquals(3, top.items[1].unplayed)
        assertEquals("Filters=IsUnplayed&IncludeItemTypes=Movie%2CSeries&MinCommunityRating=0.01&Recursive=true&SortBy=CommunityRating%2CSortName", top.more)
        assertEquals("Watch again", again.name); assertNull(again.more)
    }
    @Test fun `the values of More are safe in an address`() {
        assertEquals("Genres=Sci-Fi+%26+Fantasy%3D%23%2B", rows(answer(row("g", "a", more = """{"Genres":"Sci-Fi & Fantasy=#+","Years":null}""")))[0].more)
        // What the app adds itself is not taken from the server
        assertEquals("Recursive=true", rows(answer(row("g", "a", more = """{"Recursive":true,"Limit":"5","userId":"x","fields":"y"}""")))[0].more)
        listOf("{}", "\"text\"", "[]", """{"Recursive":"true","Genres":["a"]}""").forEach { assertNull(it, rows(answer(row("g", "a", more = it)))[0].more) }
    }
    @Test fun `a broken answer gives no rows`() {
        listOf("", "<html>Not found</html>", "[]", "null", "{}", """{"Rows":null}""", """{"Rows":"none"}""", """{"Rows":[1,"x",null]}""", """{"Rows":[""", answer())
            .forEach { assertEquals(it, emptyList<Shelf>(), rows(it)) }
    }
    @Test fun `what cannot be shown is left out, and the rest stays`() {
        val got = rows(answer(
            """{"Id":"none","Title":"No items"}""", """{"Id":"empty","Title":"Empty","Items":[]}""", row("untitled", "a", title = ""), row("", "a", title = "No id"),
            """{"Id":"part","Title":"Part","Items":[{"Name":"no id"},5,{"Id":"b","Name":"B"}]}""", row("good", "c")))
        assertEquals(listOf("Part", "good"), got.map { it.name }); assertEquals(listOf("b"), got[0].ids())
    }
    @Test fun `nothing is in a list twice, as the screen cannot take that`() {
        val got = rows(answer(row("x", "a", "b", "a"), row("x", "c")))
        assertEquals(1, got.size); assertEquals(listOf("a", "b"), got[0].ids())
    }
    @Test fun `only a row that repeats and adds nothing is dropped`() {
        val server = rows(answer(row("all", "a", "c"), row("some", "a", "z")))
        val because = listOf(Shelf("Because", rows(answer(row("1", "a", "b")))[0].items, false), Shelf("Because", rows(answer(row("2", "c")))[0].items, false))
        assertEquals(listOf("some"), unrepeated(server, because).map { it.name })
        assertEquals(server, unrepeated(server, emptyList()))
    }
    @Test fun `only a Crabaret server that does not sign out for it is asked`() {
        assertTrue(proposes(Kind("Crabaret", "0.5.0", 2, 1))); assertTrue(proposes(Kind("Crabaret", "0.3.0", 2, 1)))
        assertFalse("0.2.0", proposes(Kind("Crabaret", "", 1, 1))); assertFalse(proposes(Kind("Jellyfin", "10.11.11"))); assertFalse(proposes(Kind("", ""))); assertFalse(proposes(null))
    }
}
