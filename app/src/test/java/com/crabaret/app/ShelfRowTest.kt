package com.crabaret.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShelfRowTest {
    @Test fun `a row goes back to its start only when another title is first in it`() {
        assertTrue(fromStart("old", "just watched")); assertTrue(fromStart(null, "first")); assertTrue(fromStart("last", null))
        assertFalse(fromStart("same", "same")); assertFalse(fromStart(null, null))
    }
}
