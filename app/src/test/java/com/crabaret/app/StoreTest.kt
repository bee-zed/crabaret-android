package com.crabaret.app

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class StoreTest {
    @get:Rule val temp = TemporaryFolder()
    private val now = 1_000 * UNUSED
    private val ann = Owner("server-a", "ann"); private val ben = Owner("server-a", "ben"); private val far = Owner("server-b", "ann")
    private val dir by lazy { temp.newFolder() }
    private val pages by lazy { Pages(dir) }
    private fun body(s: String) = JSONObject().put("s", s)
    private fun read(a: Owner, key: String = "home", at: Long = now) = pages.read(a, key, at)?.getString("s")
    private fun only() = dir.walk().filter { it.isFile }.single()

    @Test fun `each server and person has their own`() {
        pages.write(ann, "home", body("A"), now); pages.write(ben, "home", body("B"), now); pages.write(far, "home", body("F"), now)
        assertEquals("A", read(ann)); assertEquals("B", read(ben)); assertEquals("F", read(far))
        assertNull(read(Owner("server-c", "ann"))); assertNull(read(ann, "details|1"))
    }
    @Test fun `ids and keys cannot leave the folder`() {
        val odd = Owner("../../x", "/etc"); pages.write(odd, "../up", body("o"), now)
        assertEquals("o", read(odd, "../up")); assertTrue(only().canonicalPath.startsWith(dir.canonicalPath))
    }
    @Test fun `expires after 30 days`() {
        pages.write(ann, "home", body("A"), now)
        assertEquals("A", read(ann, at = now + UNUSED)); assertNull(read(ann, at = now + UNUSED + 1)); assertFalse(pages.has(ann, "home"))
    }
    @Test fun `a damaged file is ignored and deleted`() {
        listOf("", "not json", "{\"format\":1", "{}", "[]").forEach { bad ->
            pages.write(ann, "home", body("A"), now); only().writeText(bad)
            assertNull(bad, read(ann)); assertFalse(pages.has(ann, "home"))
        }
    }
    @Test fun `a file of another format is ignored`() {
        pages.write(ann, "home", body("A"), now); only().writeText(only().readText().replace("\"format\":1", "\"format\":0"))
        assertNull(read(ann))
    }
    @Test fun `a file moved to another person is not theirs`() {
        pages.write(ann, "home", body("A"), now); val f = only()
        pages.write(ben, "home", body("B"), now)
        val other = dir.walk().first { it.isFile && it.readText().contains("\"ben\"") }
        f.copyTo(other, overwrite = true)
        assertNull(read(ben))
    }
    @Test fun `signing out clears only that account`() {
        listOf(ann, ben, far).forEach { pages.write(it, "home", body(it.user), now); pages.write(it, "libraries", body("l"), now) }
        pages.drop(ann)
        assertNull(read(ann)); assertNull(read(ann, "libraries")); assertEquals("ben", read(ben)); assertEquals("ann", read(far))
    }
    @Test fun `removing a server clears its pages only`() {
        pages.write(ann, "home", body("A"), now); pages.write(far, "home", body("F"), now); pages.dropServer("server-a")
        assertNull(read(ann)); assertEquals("F", read(far))
    }
    @Test fun `at a start only the signed in account stays`() {
        listOf(ann, ben, far).forEach { pages.write(it, "home", body("x"), now) }
        pages.only(ann); assertEquals("x", read(ann)); assertNull(read(ben)); assertNull(read(far))
        pages.only(null); assertNull(read(ann))
    }
    @Test fun `some can be spared`() {
        pages.write(ann, "home", body("A"), now); pages.write(ann, "libraries", body("l"), now)
        pages.drop(ann, listOf("libraries")); assertNull(read(ann)); assertEquals("l", read(ann, "libraries"))
    }
    @Test fun `over the room the oldest go`() {
        val small = Pages(dir, room = 700)
        val long = "x".repeat(200)
        small.write(ann, "1", body(long), now - 3000); small.write(ann, "2", body(long), now - 2000); small.write(ann, "3", body(long), now - 1000)
        assertFalse(small.has(ann, "1")); assertTrue(small.has(ann, "2")); assertTrue(small.has(ann, "3"))
        assertTrue(small.used() <= 700)
    }
    @Test fun `works when the phone has deleted the folder`() {
        pages.write(ann, "home", body("A"), now); dir.deleteRecursively()
        assertNull(read(ann)); assertEquals(0, pages.used()); pages.drop(ann); pages.only(ann)
        pages.write(ann, "home", body("B"), now); assertEquals("B", read(ann))
    }
    @Test fun `an answer is not kept after a change, a drop or a sign-out`() {
        val asked = Ticket(ann, 3, 7)
        assertEquals(asked, Ticket(ann, 3, 7))
        listOf(Ticket(ann, 4, 7), Ticket(ann, 3, 8), Ticket(ben, 3, 7), Ticket(far, 3, 7), null).forEach { assertFalse("$it", asked == it) }
    }
}
