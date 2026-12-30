package com.crabaret.app

import org.junit.Assert.assertEquals
import org.junit.Test

class PortsTest {
    @Test fun `a list of ports with commas`() {
        assertEquals(listOf(16192, 8096), ports("16192,8096")); assertEquals(listOf(8099), ports("8099")); assertEquals(listOf(8099, 18000), ports(" 8099, 18000 "))
        assertEquals(emptyList<Int>(), ports("")); assertEquals(listOf(8099), ports("x,8099,0,70000,"))
    }
}
