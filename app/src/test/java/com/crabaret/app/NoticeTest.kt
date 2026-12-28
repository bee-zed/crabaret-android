package com.crabaret.app

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.IOException

class NoticeTest {
    private val page = FavouritesPage()
    private fun refresh(content: Boolean, fails: Exception? = null) = runBlocking { page.refresh({ content }) { if (fails != null) throw fails } }
    private fun line(content: Boolean) = notice(page.stale, content)

    @Test fun `kept content and a failed refresh show the line`() {
        refresh(content = true, fails = IOException())
        assertEquals("Cannot reach the server. Is it on, and are you on the same Wi-Fi? Showing what this phone kept.", line(true))
        // Not a second time lower down
        assertNull(page.problem)
    }
    @Test fun `a first load without kept content that fails has no line, but the page's own message`() {
        refresh(content = false, fails = IOException())
        assertNull(line(false)); assertNotNull(page.problem)
    }
    @Test fun `a good refresh takes the line away`() {
        refresh(content = true, fails = IOException()); refresh(content = true)
        assertNull(line(true)); assertNull(page.problem)
    }
    @Test fun `what the server no longer has or allows is not out of reach`() {
        listOf(403, 404).forEach { code -> refresh(content = true, fails = ServerError(code, ""))
            assertNull(line(true)); assertNotNull(page.problem) }
    }
    @Test fun `nothing to show, nothing to say`() { assertNull(notice("why", false)); assertNull(notice(null, true)) }
    @Test fun `episodes that are shown and cannot be fetched again are told at the top`() = runBlocking { val p = DetailsPage("a", null)
        p.episodesAgain { throw IOException() }; assertNull(p.staleList); assertNotNull(p.problem)
        p.episodesAgain { emptyList() }; p.episodesAgain { throw IOException() }; assertNotNull(p.staleList); assertNull(p.problem)
        p.episodesAgain { emptyList() }; assertNull(p.staleList)
    }
    @Test fun `a list of another order or choice does not count as this page's`() {
        val name = "/Items?x&sortBy=SortName&fields=P"; val unwatched = "/Items?x&sortBy=SortName&filters=IsUnplayed&fields=P"
        assertTrue(listed(90, name + "3", name)); assertTrue(listed(0, name + KEPT, name))
        assertFalse(listed(90, name + "3", unwatched)); assertFalse(listed(90, unwatched + "3", name)); assertFalse(listed(-1, "", name))
    }
}
