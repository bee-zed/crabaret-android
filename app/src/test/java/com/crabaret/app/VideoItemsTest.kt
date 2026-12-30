package com.crabaret.app

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoItemsTest {
    private fun of(json: String) = item(JSONObject(json))

    @Test fun `home and music videos have wide pictures`() {
        for (type in listOf("Video", "MusicVideo")) { val v = of("""{"Id":"v","Type":"$type","ImageTags":{"Primary":"t"}}""")
            assertTrue(v.isVideo); assertEquals(16f / 9, v.primary!!.shape) }
        assertFalse(of("""{"Id":"m","Type":"Movie"}""").isVideo)
    }
    @Test fun `a music video says who made it and on what`() {
        val v = of("""{"Id":"v","Type":"MusicVideo","Artists":["One","Two"],"AlbumArtist":"Three","Album":"Record"}""")
        assertEquals("One, Two", v.artists); assertEquals("Record", v.album)
        assertEquals("Three", of("""{"Id":"v","Type":"MusicVideo","Artists":[],"AlbumArtist":"Three"}""").artists)
        val bare = of("""{"Id":"v","Type":"MusicVideo"}"""); assertEquals("", bare.artists); assertEquals("", bare.album)
    }
    @Test fun `a folder says how many videos lie below it, if the server does`() {
        assertEquals(4, of("""{"Id":"f","Type":"Folder","RecursiveItemCount":4,"ChildCount":2}""").videos)
        assertEquals(0, of("""{"Id":"f","Type":"Folder","RecursiveItemCount":0}""").videos)
        assertEquals(-1, of("""{"Id":"f","Type":"Folder","ChildCount":2}""").videos)
    }
    @Test fun `a page kept by an older version is still read`() {
        val old = write(of("""{"Id":"v","Type":"Movie"}""")).apply { remove("videos"); remove("artists"); remove("album") }
        assertEquals(of("""{"Id":"v","Type":"Movie"}"""), read(old))
    }
}
