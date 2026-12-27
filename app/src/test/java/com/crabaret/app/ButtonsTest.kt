package com.crabaret.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ButtonsTest {
    private val first = Places(listOf("a", "b", "c"), listOf("x", "y", "z"))
    private fun read(s: String) = "${Places.of(s, first)}"

    @Test fun atFirst() {
        assertEquals(first, Places.of("", first)); assertEquals(first, Places.of("rubbish", first)); assertEquals(first, Places.of("$first", first))
        assertEquals("words,sound,quality,turn,lock|speed,chapters,sleep,heart,window,full,zoom,settings", "$firstPlaces")
        assertEquals(knobs.size, knobs.map { it.key }.toSet().size)
    }
    @Test fun whatIsKeptIsReadAgain() { for (p in listOf(Places(listOf("z", "a"), listOf("y", "c", "x", "b")), Places(emptyList(), listOf("a", "b", "c", "x", "y", "z")), Places(listOf("a", "b", "c", "x", "y", "z"), emptyList()))) assertEquals(p, Places.of("$p", first)) }
    @Test fun namesNobodyKnows() { assertEquals("b,a,c|x,y,z", read("b,old,a,c|gone,x,y,z")); assertEquals("each once", "b,a,c|x,y,z", read("b,a,b,c|x,a,y,z")) }
    /** A button that came with an update stands behind the one it follows at first */
    @Test fun newButtons() {
        assertEquals("c,a,b|z,x,y", read("c,a|z,x")); assertEquals("a,b,c|x,y,z", read("a,b,c|x"))
        assertEquals("a,b,z|c,x,y", read("b,z|c,x,y")); assertEquals("all are new", "$first", read("|"))
    }
    @Test fun moving() {
        assertEquals("b,a,c|x,y,z", "${first.move("a", 1)}"); assertEquals("a,b,c|x,z,y", "${first.move("z", -1)}")
        assertEquals("over the line", "a,b|c,x,y,z", "${first.move("c", 1)}"); assertEquals("a,b,c,x|y,z", "${first.move("x", -1)}")
        assertEquals("no further than the ends", first, first.move("a", -1).move("z", 1)); assertEquals(first, first.move("?", 1))
        assertEquals("a,c|b,x,y,z", "${first.swap("b")}"); assertEquals("a,b,c,y|x,z", "${first.swap("y")}"); assertEquals("a,c,b|x,y,z", "${first.swap("b").swap("b")}")
        var p = first; repeat(6) { p = p.move("a", 1) }; assertEquals("b,c|x,y,z,a", "$p")
    }
    @Test fun room() { assertEquals(5, fits(332f, 48f)); assertEquals(5, fits(288f, 48f)); assertEquals(4, fits(287f, 48f)); assertEquals(0, fits(48f, 48f)); assertEquals(0, fits(-5f, 48f)) }

    private val far = 600_000L
    @Test fun jumpsAddUp() {
        val a = hop(null, true, 60_000, far); assertEquals("+10 s", a.words); assertEquals(70_000, a.to)
        val b = hop(a, true, 60_200, far); val c = hop(b, true, 80_300, far); assertEquals("+30 s", c.words); assertEquals(90_000, c.to); assertEquals("30 seconds forward", c.spoken)
        val d = hop(c, false, 90_000, far); assertEquals("−10 s", d.words); assertEquals(80_000, d.to); assertEquals("10 seconds back", d.spoken); assertEquals("−20 s", hop(d, false, 80_000, far).words)
    }
    @Test fun nearTheEdges() {
        val a = hop(null, false, 4_000, far); assertEquals("−4 s", a.words); assertEquals(0, a.to); assertTrue(!a.stuck); assertEquals("Start", hop(a, false, 0, far).words); assertEquals("Start", hop(null, false, 200, far).words)
        val b = hop(null, true, 596_000, far); assertEquals("+4 s", b.words); assertEquals(far, b.to); assertEquals("End", hop(b, true, far, far).words)
        val c = hop(hop(null, true, 585_000, far), true, 585_000, far); assertEquals("+15 s", c.words)
        assertEquals("behind the last place already", 600_500, hop(null, true, 600_500, far).to)
    }
}
