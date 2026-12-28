package com.crabaret.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PasswordTest {
    private val short = "Use a password of at least 4 characters."
    @Test fun `a password has at least 4 characters`() { assertEquals(short, passwordProblem("abc")); assertEquals(short, passwordProblem("", "")); assertNull(passwordProblem("abcd")) }
    @Test fun `typed twice, it must be the same, and too short is said first`() { assertNull(passwordProblem("abcd", "abcd")); assertEquals("Password and password confirmation must match.", passwordProblem("abcd", "abce")); assertEquals(short, passwordProblem("abc", "x")) }
}
