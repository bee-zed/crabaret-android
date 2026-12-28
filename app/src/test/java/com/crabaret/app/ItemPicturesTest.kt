package com.crabaret.app

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ItemPicturesTest {
    private fun o(vararg l: Pair<String, Any>) = JSONObject().apply { l.forEach { put(it.first, it.second) } }
    private fun list(s: String) = JSONArray().put(s)

    @Test fun itsOwnPictures() {
        val i = item(o("Id" to "f", "Type" to "Movie", "ImageTags" to o("Primary" to "p", "Thumb" to "t", "Logo" to "l"), "BackdropImageTags" to list("b"),
            "ImageBlurHashes" to o("Primary" to o("p" to "P"), "Backdrop" to o("b" to "B"), "Thumb" to o("t" to "T"), "Logo" to o("l" to "L"))))
        assertEquals(Art("/Items/f/Images/Primary?tag=p", "P", 2f / 3), i.primary)
        assertEquals(Art("/Items/f/Images/Backdrop?tag=b", "B"), i.backdrop)
        assertEquals(Art("/Items/f/Images/Thumb?tag=t", "T"), i.thumb)
        assertNull("a logo is see-through", i.logo!!.blur)
    }
    @Test fun thoseOfTheSeriesAndTheParent() {
        val i = item(o("Id" to "e", "Type" to "Episode", "SeriesId" to "s", "SeriesPrimaryImageTag" to "sp", "ImageTags" to o("Primary" to "ep"),
            "ParentBackdropItemId" to "s", "ParentBackdropImageTags" to list("sb"), "ParentThumbItemId" to "s", "ParentThumbImageTag" to "st",
            "ImageBlurHashes" to o("Primary" to o("sp" to "SP", "ep" to "EP"), "Backdrop" to o("sb" to "SB"), "Thumb" to o("st" to "ST"))))
        assertEquals(Art("/Items/s/Images/Primary?tag=sp", "SP", 2f / 3), i.poster)
        assertEquals("a frame", Art("/Items/e/Images/Primary?tag=ep", "EP", 16f / 9), i.wide)
        assertEquals(Art("/Items/s/Images/Backdrop?tag=sb", "SB"), i.backdrop)
        assertEquals(Art("/Items/s/Images/Thumb?tag=st", "ST"), i.thumb)
    }
    @Test fun byTagAndOnlyWhenSent() {
        // The hash goes by the tag as the server wrote it, not as it stands in the address
        assertEquals(Art("/Items/a/Images/Primary?tag=x+y%26", "H", 0.5f), item(o("Id" to "a", "ImageTags" to o("Primary" to "x y&"), "PrimaryImageAspectRatio" to 0.5, "ImageBlurHashes" to o("Primary" to o("x y&" to "H")))).primary)
        assertNull(item(o("Id" to "a", "ImageTags" to o("Primary" to "new"), "ImageBlurHashes" to o("Primary" to o("old" to "H")))).primary!!.blur)
        // An older server
        assertNull(item(o("Id" to "a", "ImageTags" to o("Primary" to "p"))).primary!!.blur)
        assertEquals(16f / 9, item(o("Id" to "v", "Type" to "CollectionFolder", "ImageTags" to o("Primary" to "p"))).primary!!.shape)
    }
}
