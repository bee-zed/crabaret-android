package com.crabaret.app

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import java.io.ByteArrayOutputStream

/** M2TS and MTS films (camcorders, Blu-ray) have 4 bytes of time before each transport packet of 188 bytes. The player only reads the bare packets. */
object M2ts {
    const val PACKET = 188; const val LONG = 192
    /** So much of the start of a file tells which kind it is: five packets */
    const val LOOK = 4 * LONG + 5
    fun fits(head: ByteArray) = head.size >= LOOK && (0..4).all { head[4 + it * LONG] == 0x47.toByte() }
    /** Where in the file to start reading for a place among the bare packets. At the start of a packet its 4 bytes are read along, so that the end stays the end. */
    fun inFile(plain: Long) = plain / PACKET * LONG + (plain % PACKET).let { if (it == 0L) 0 else it + 4 }
    /** How many bytes of bare packets a file of this length holds */
    fun bare(length: Long) = length / LONG * PACKET + (length % LONG - 4).coerceAtLeast(0)
}

/** Reads a file from the place [at], and leaves out the 4 bytes before each packet when [strip] says so */
class Packets(private val from: (ByteArray, Int, Int) -> Int, private var at: Long) {
    var strip = false
    private val held = ByteArray(32 * M2ts.LONG); private var have = 0; private var next = 0
    /** The first bytes, without using them up: [read] gives them again */
    fun look(n: Int): ByteArray { while (have < n) { val r = from(held, have, n - have); if (r <= 0) break; have += r }; return held.copyOf(have) }
    fun read(to: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (!strip && next == have) return from(to, offset, length)
        var n = 0
        while (n < length) {
            if (next == have) { if (n > 0) break; val r = from(held, 0, held.size); if (r < 0) return r; have = r; next = 0; continue }
            val into = (at % M2ts.LONG).toInt()
            val skip = strip && into < 4
            val k = if (skip) minOf(4 - into, have - next) else minOf(if (strip) M2ts.LONG - into else length, have - next, length - n)
            if (!skip) { held.copyInto(to, offset + n, next, next + k); n += k }
            next += k; at += k
        }
        return n
    }
}

/** So much of the start of a film's file is kept, to read what its header says */
private const val HEAD = 256 * 1024

/** What the player reads through. Only the film's own file is looked at; subtitles and converted pieces pass as they are. */
@OptIn(UnstableApi::class)
class FilmData(private val from: DataSource.Factory) : DataSource.Factory {
    private class Film(val address: String) { @Volatile var m2ts: Boolean? = null; val head = ByteArrayOutputStream() }
    @Volatile private var film: Film? = null
    /** The address of the film's file, or null when the server converts it */
    fun film(address: String?) { film = address?.let { Film(it) } }
    /** The first bytes of the film's file, as far as the player has read them in one go from the start */
    fun head(): ByteArray = film?.head?.toByteArray() ?: ByteArray(0)
    override fun createDataSource(): DataSource = Source(from.createDataSource())

    private inner class Source(private val http: DataSource) : DataSource {
        private var packets: Packets? = null
        /** Set while the film's file is read from its start */
        private var head: ByteArrayOutputStream? = null
        override fun open(spec: DataSpec): Long {
            packets = null; head = null
            val f = film?.takeIf { it.address == spec.uri.toString() && spec.length == C.LENGTH_UNSET.toLong() }
            // The player always begins a film at its start, so what kind it is is known before the first jump
            if (spec.position == 0L) head = f?.head?.apply { reset() }
            if (f == null || f.m2ts == false || f.m2ts == null && spec.position != 0L) return http.open(spec)
            val long = f.m2ts == true
            val start = if (long) M2ts.inFile(spec.position) else 0
            val length = http.open(if (start == spec.position) spec else spec.buildUpon().setPosition(start).build())
            val p = Packets(http::read, start)
            if (!long) f.m2ts = M2ts.fits(p.look(M2ts.LOOK))
            p.strip = f.m2ts == true; packets = p
            return if (!p.strip || length == C.LENGTH_UNSET.toLong()) length else M2ts.bare(start + length) - spec.position
        }
        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            val n = packets?.read(buffer, offset, length) ?: http.read(buffer, offset, length)
            head?.let { if (n > 0) it.write(buffer, offset, minOf(n, HEAD - it.size())); if (it.size() >= HEAD) head = null }
            return n
        }
        override fun addTransferListener(l: TransferListener) = http.addTransferListener(l)
        override fun getUri(): Uri? = http.uri
        override fun getResponseHeaders(): Map<String, List<String>> = http.responseHeaders
        override fun close() { packets = null; head = null; http.close() }
    }
}
