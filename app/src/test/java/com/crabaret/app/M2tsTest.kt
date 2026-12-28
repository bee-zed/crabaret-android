package com.crabaret.app

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

class M2tsTest {
    /** Bare packets, and the same with 4 bytes in front of each */
    private val bare = ByteArray(100 * 188) { if (it % 188 == 0) 0x47 else (it % 251).toByte() }
    private val file = ByteArrayOutputStream().also { o -> for (n in 0 until 100) { o.write(byteArrayOf(9, 8, 7, 6)); o.write(bare, n * 188, 188) } }.toByteArray()

    /** As a network does it: never more than [most] bytes at once */
    private fun source(data: ByteArray, from: Long, most: Int): (ByteArray, Int, Int) -> Int { val s = ByteArrayInputStream(data).apply { skip(from) }; return { b, o, l -> s.read(b, o, minOf(l, most)) } }
    private fun all(p: Packets, size: Int): ByteArray { val o = ByteArrayOutputStream(); val b = ByteArray(size + 3); while (true) { val n = p.read(b, 3, size); if (n < 0) break; assertTrue(n > 0); o.write(b, 3, n) }; return o.toByteArray() }

    @Test fun `the four bytes before each packet are left out, from every place`() {
        for (place in listOf(0, 1, 187, 188, 189, 375, 376, 5000, bare.size - 1, bare.size)) for (most in listOf(1, 3, 191, 4096, 1 shl 20)) for (size in listOf(1, 187, 188, 1000, 65536)) {
            val start = M2ts.inFile(place.toLong()); val p = Packets(source(file, start, most), start).apply { strip = true }
            assertArrayEquals("from $place, $most at once, read $size", bare.copyOfRange(place, bare.size), all(p, size))
        }
    }
    @Test fun `what was looked at is read again`() {
        for (strip in listOf(true, false)) { val p = Packets(source(file, 0, 100), 0); assertArrayEquals(file.copyOf(M2ts.LOOK), p.look(M2ts.LOOK)); p.strip = strip; assertArrayEquals(if (strip) bare else file, all(p, 1000)) }
        assertArrayEquals(file.copyOf(10), all(Packets(source(file.copyOf(10), 0, 4), 0).apply { look(M2ts.LOOK) }, 100))
    }
    @Test fun `only the long packets are taken for M2TS`() {
        assertTrue(M2ts.fits(file.copyOf(M2ts.LOOK))); assertFalse(M2ts.fits(bare.copyOf(2000))); assertFalse(M2ts.fits(file.copyOf(M2ts.LOOK - 1))); assertFalse(M2ts.fits(ByteArray(2000)))
    }
    @Test fun `places and lengths`() {
        assertEquals(listOf(0L, 5L, 191L, 192L, 197L), listOf(0L, 1L, 187L, 188L, 189L).map { M2ts.inFile(it) })
        assertEquals(bare.size.toLong(), M2ts.bare(file.size.toLong())); assertEquals(188L, M2ts.bare(192 + 3)); assertEquals(189L, M2ts.bare(192 + 5)); assertEquals(M2ts.inFile(bare.size.toLong()), file.size.toLong())
    }
}
