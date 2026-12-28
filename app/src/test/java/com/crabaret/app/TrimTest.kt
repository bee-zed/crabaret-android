package com.crabaret.app

import org.junit.Assert.assertEquals
import org.junit.Test

class TrimTest {
    private val now = 1_000 * UNUSED
    private fun f(name: String, size: Long, ago: Long) = Stored(name, size, now - ago)

    @Test fun `under the limit nothing goes`() = assertEquals(emptyList<String>(), evict(listOf(f("a", 40, 1), f("b", 60, 2)), 100, now))
    @Test fun `over the limit the longest unused go first`() {
        val all = listOf(f("old", 50, 300), f("new", 50, 100), f("middle", 50, 200))
        assertEquals(listOf("old"), evict(all, 100, now))
        assertEquals(listOf("middle", "old"), evict(all, 99, now))
        assertEquals(listOf("new", "middle", "old"), evict(all, 0, now))
    }
    @Test fun `what was not used for 30 days goes, even with room left`() {
        assertEquals(30L * 24 * 60 * 60 * 1000, UNUSED)
        assertEquals(listOf("over"), evict(listOf(f("just", 1, UNUSED), f("over", 1, UNUSED + 1)), 100, now))
    }
    @Test fun `what has expired takes no room from the rest`() = assertEquals(listOf("gone"), evict(listOf(f("kept", 100, 1), f("gone", 100, UNUSED * 2)), 100, now))
}
