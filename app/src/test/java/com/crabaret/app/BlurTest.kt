package com.crabaret.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class BlurTest {
    /** [expected]: what the JavaScript library the web app uses (blurhash 2.0.5) paints at the two top corners, the middle, near the lower left and the lower right */
    private fun same(hash: String, w: Int, h: Int, expected: String) {
        val p = blurPixels(hash, w, h)!!
        assertEquals(w * h, p.size)
        val at = listOf(0 to 0, w - 1 to 0, w / 2 to h / 2, 1 to h - 1, w - 1 to h - 1)
        expected.split(' ').zip(at).forEach { (colour, place) ->
            val mine = p[place.second * w + place.first]; val theirs = colour.toInt(16)
            assertEquals(0xFF, mine ushr 24)
            for (by in listOf(16, 8, 0)) assertTrue("$place: ${Integer.toHexString(mine)} for $colour", abs((mine shr by and 255) - (theirs shr by and 255)) <= 1)
        }
    }
    @Test fun likeTheReference() {
        // 4 × 5 waves, the hash a Crabaret server makes of one of its test pictures
        same("dxGlY32?wxbul}WDjte;gJfjfQfjnmWpjtfQf7fQfQfQ", 21, 32, "003692 e60081 76807f 00ee80 d0cf6b")
        // One wave, which is one colour, and the most there can be
        same("00IYB[", 4, 4, "a0a294 a0a294 a0a294 a0a294 a0a294")
        same("|pIYB[x5|hs+jss:a_s:a_nA;gWqJSWpNva|WWa|c+bGJlW:N]bGfQbGjtp=bEjuW:fQoKfQj@fQeXn*Wpaza|azjtazfQpYfhjubGa|j@fQj@fQfjo1Wpa|a|a|fQa|fQoyfhjubGa|j@fQj@fQf%o1a|a|fQa|fQa|fQ", 32, 18, "d5ff4e 99ece8 15477a c99e40 a489c6")
        // Not as many across as down
        same("BpIYB[x5|hnA;gWq", 20, 30, "f59752 aa92de 37a27b bfb14d e4aad5")
        same("sjIYB[m@d2ubeXt~fj", 9, 16, "aef99d aef99d a12d94 939e8c 939e8c")
    }
    @Test fun nothingFromWhatIsNoHash() {
        assertNotNull(blurPixels("00IYB[", 1, 1))
        // Empty, too short, too long, another length than the first digit says
        for (s in listOf("", "00IYB", "00IYB[0", "BpIYB[", "null")) assertNull(s, blurPixels(s, 8, 8))
        // Letters that are no digits
        for (s in listOf("00IYB ", "00IYBä", "00IY\"[", "\\0IYB[")) assertNull(s, blurPixels(s, 8, 8))
        // Ten waves down, and a colour above white
        assertNull(blurPixels("}0IYB[" + "fQ".repeat(9), 8, 8))
        assertNull(blurPixels("00~~~~", 8, 8))
        assertNull(blurPixels("00IYB[", 0, 8))
    }
    @Test fun shapeOfThePicture() {
        assertEquals(21 to 32, blurSize(2f / 3)); assertEquals(32 to 18, blurSize(16f / 9)); assertEquals(32 to 32, blurSize(1f)); assertEquals(32 to 1, blurSize(1000f))
    }
}
