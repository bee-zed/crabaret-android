package com.crabaret.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SlidesTest {
    private fun Slides.run(ms: Long) = repeat((ms / 100).toInt()) { pass(100) }
    private fun lines(s: Slides, count: Int = 3, moving: Boolean = true) = List(count) { fill(it, s.page, s.time, moving) }

    @Test fun `earlier lines are full, the shown one fills, later ones are empty`() {
        val s = Slides(1); assertEquals(listOf(1f, 0f, 0f), lines(s)); s.run(4500); assertEquals(listOf(1f, 0.5f, 0f), lines(s)); s.run(9000); assertEquals(listOf(1f, 1f, 0f), lines(s))
    }
    @Test fun `where nothing may move the lines only say which one is shown`() { val s = Slides(1); s.run(4500); assertEquals(listOf(0f, 1f, 0f), lines(s, moving = false)) }
    @Test fun `the picture grows slowly as in the web app`() {
        assertEquals(1.02f, zoom(0), 1e-5f); assertEquals(1.07625f, zoom(SLIDE_MS), 1e-5f); assertEquals(1.12f, zoom(ZOOM_MS), 1e-5f); assertEquals(1.12f, zoom(60_000), 1e-5f)
    }
    @Test fun `the next one comes after its time, and after the last the first`() {
        val s = Slides(0); s.run(SLIDE_MS - 100); assertNull(s.next(3)); s.run(100); assertEquals(1, s.next(3))
        s.show(2); assertNull(s.next(3)); s.run(SLIDE_MS); assertEquals(0, s.next(3))
    }
    @Test fun `one suggestion alone stays, and its picture stops growing`() { val s = Slides(0); s.run(ZOOM_MS - 100); assertFalse(s.full); s.run(100); assertTrue(s.full); assertNull(s.next(1)) }
    @Test fun `a long gap between two frames counts only a little`() { val s = Slides(0); s.pass(3_600_000); assertEquals(100L, s.time); s.pass(-5); assertEquals(100L, s.time) }
    @Test fun `a tap on another line moves there and its time starts anew`() {
        val s = Slides(0); s.run(5000); s.tap(2); assertEquals(5000L, s.time); s.show(2); assertEquals(2, s.page); assertEquals(0L, s.time); assertEquals(listOf(1f, 1f, 0f), lines(s))
    }
    @Test fun `a tap on its own line starts the time anew and leaves the picture as it is`() {
        val s = Slides(1); s.run(5000); val size = s.scale(1); s.tap(1); assertEquals(0L, s.time); assertEquals(size, s.scale(1), 0f)
    }
    @Test fun `the picture that goes keeps its size until nothing moves`() {
        val s = Slides(0); s.run(5000); val size = s.scale(0); s.show(1); assertEquals(size, s.scale(0), 0f); assertEquals(zoom(0), s.scale(1), 0f); s.settled(); assertEquals(zoom(0), s.scale(0), 0f)
    }
    @Test fun `a finger that goes past the half and back leaves the picture as it was`() {
        val s = Slides(0); s.run(5000); val size = s.scale(0); s.show(1); s.show(0); assertEquals(size, s.scale(0), 0f); assertEquals(0L, s.time)
    }
    @Test fun `of two, the first one starts small again when its turn comes back`() { val s = Slides(0); s.run(SLIDE_MS); s.show(1); s.settled(); s.run(SLIDE_MS); s.show(0); assertEquals(zoom(0), s.scale(0), 0f) }
}
