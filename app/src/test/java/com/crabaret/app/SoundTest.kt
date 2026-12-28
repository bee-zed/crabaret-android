package com.crabaret.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.ByteArrayOutputStream

class SoundTest {
    private fun two(n: Int) = byteArrayOf(n.toByte(), (n shr 8).toByte())
    private fun four(n: Int) = two(n) + two(n shr 16)
    private fun piece(name: String, body: ByteArray) = name.toByteArray() + four(body.size) + body + ByteArray(body.size and 1)
    private fun list(kind: String, vararg parts: ByteArray) = piece("LIST", parts.fold(kind.toByteArray()) { a, b -> a + b })
    private fun stream(kind: String, form: ByteArray) = list("strl", piece("strh", kind.toByteArray() + ByteArray(52)), piece("strf", form))
    private val picture = stream("vids", ByteArray(40))
    private fun sound(tag: Int, channels: Int) = stream("auds", two(tag) + two(channels) + ByteArray(14))
    /** The long form, as FFmpeg writes it for more than two channels */
    private fun long(real: Int, channels: Int) = stream("auds", two(0xFFFE) + two(channels) + ByteArray(20) + two(real) + ByteArray(14))
    private fun avi(vararg streams: ByteArray) = piece("RIFF", "AVI ".toByteArray() + list("hdrl", piece("avih", ByteArray(56)), *streams) + piece("JUNK", ByteArray(7)) + list("movi", ByteArray(100)))

    @Test fun `the sound an AVI declares`() {
        assertEquals(listOf(Declared(0x2000, 6)), aviSounds(avi(picture, long(0x2000, 6))))
        assertEquals(listOf(Declared(0x55, 2), Declared(0x2001, 6)), aviSounds(avi(picture, sound(0x55, 2), sound(0x2001, 6))))
        assertEquals(emptyList<Declared>(), aviSounds(avi(picture)))
    }
    @Test fun `other files and broken ones declare nothing`() {
        val whole = avi(picture, long(0x2000, 6))
        for (n in 0 until whole.size) aviSounds(whole.copyOf(n))
        assertEquals(emptyList<Declared>(), aviSounds(whole.copyOf(60))); assertEquals(emptyList<Declared>(), aviSounds(ByteArray(500)))
        assertEquals(emptyList<Declared>(), aviSounds("RIFF".toByteArray() + four(-1) + "AVI LIST".toByteArray() + four(-1) + "hdrl".toByteArray() + ByteArrayOutputStream().apply { write(ByteArray(40) { -1 }) }.toByteArray()))
    }

    private fun a(i: Int, codec: String, channels: Int) = Stream(i, "eng", false, false, false, true, "", channels, codec)
    private val words = "This film's sound cannot be played here"
    @Test fun `nothing is said when sound plays, or when the film has none`() {
        assertNull(noSound(true, 1, listOf(a(1, "ac3", 6)), 1, listOf(Declared(0x2000, 6))))
        assertNull(noSound(false, 0, emptyList(), -1, emptyList()))
    }
    @Test fun `each way of knowing that there is sound is enough`() {
        assertEquals("$words.", noSound(false, 1, emptyList(), -1, emptyList()))
        assertEquals("$words (AC3 5.1).", noSound(false, 0, listOf(a(1, "ac3", 6)), -1, emptyList()))
        assertEquals("$words (AC3 5.1).", noSound(false, 0, emptyList(), -1, listOf(Declared(0x2000, 6))))
    }
    @Test fun `the format of the wanted track is named, if it is known`() {
        assertEquals("$words (TRUEHD 7.1).", noSound(false, 0, listOf(a(1, "aac", 2), a(2, "truehd", 8)), 2, emptyList()))
        assertEquals("$words (AAC).", noSound(false, 0, listOf(a(1, "aac", 2)), 9, emptyList()))
        assertEquals("$words.", noSound(false, 0, listOf(a(1, "", 6)), 1, emptyList()))
        assertEquals("$words.", noSound(false, 0, emptyList(), -1, listOf(Declared(0x1234, 6))))
    }
}
