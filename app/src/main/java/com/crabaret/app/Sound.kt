package com.crabaret.app

/** A sound track as a file's own header names it: the format's number and how many channels */
data class Declared(val tag: Int, val channels: Int)

/** The sound tracks an AVI's header declares, from the start of the file. The player passes over kinds it does not know,
 *  and our server does not look inside an AVI: without this nobody would know that the film has sound. Empty for every other file. */
fun aviSounds(head: ByteArray): List<Declared> {
    fun name(at: Int) = String(head, at, 4, Charsets.ISO_8859_1)
    fun two(at: Int) = (head[at].toInt() and 255) or (head[at + 1].toInt() and 255 shl 8)
    fun four(at: Int) = two(at).toLong() or (two(at + 2).toLong() shl 16)
    if (head.size < 12 || name(0) != "RIFF" || name(8) != "AVI ") return emptyList()
    val found = mutableListOf<Declared>()
    /** The pieces between [from] and [to]; a piece is a name, a length and so many bytes, rounded up to an even number */
    fun walk(from: Int, to: Int) {
        var at = from; var sound = false
        while (at + 8 <= to) {
            val length = four(at + 4); val body = at + 8; val end = minOf(body + length, to.toLong()).toInt()
            when (name(at)) {
                "LIST" -> if (body + 4 <= end && name(body).let { it == "hdrl" || it == "strl" }) walk(body + 4, end)
                "strh" -> sound = body + 4 <= end && name(body) == "auds"
                "strf" -> if (sound && body + 4 <= end) {
                    // The long form of the header says the real number further on
                    val tag = two(body); found += Declared(if (tag == 0xFFFE && body + 26 <= end) two(body + 24) else tag, two(body + 2))
                }
            }
            val next = body + length + (length and 1); if (next > to) break; at = next.toInt()
        }
    }
    walk(12, head.size)
    return found
}

private val TAGS = mapOf(0x01 to "PCM", 0x50 to "MP2", 0x55 to "MP3", 0xFF to "AAC", 0x161 to "WMA", 0x162 to "WMA Pro", 0x2000 to "AC3", 0x2001 to "DTS")

private fun named(format: String?, channels: Int) = listOfNotNull(format, when (channels) { 6 -> "5.1"; 8 -> "7.1"; else -> null }.takeIf { format != null }).joinToString(" ")

/** What to tell when a film has sound and none of it plays; null when there is nothing to say. That a film has sound is known from any one of:
 *  the player found tracks but takes none ([inPlayer]: how many), the server lists some ([listed]), or the file's header declares some ([declared]).
 *  A film nobody knows sound of is taken to have none. [chosen]: the server's number of the wanted track. */
fun noSound(playing: Boolean, inPlayer: Int, listed: List<Stream>, chosen: Int, declared: List<Declared>): String? {
    if (playing || inPlayer == 0 && listed.isEmpty() && declared.isEmpty()) return null
    val format = (listed.firstOrNull { it.index == chosen } ?: listed.firstOrNull())?.let { named(it.codec.uppercase(java.util.Locale.ROOT).ifEmpty { null }, it.channels) }.orEmpty()
        .ifEmpty { declared.firstOrNull()?.let { named(TAGS[it.tag], it.channels) }.orEmpty() }
    return "This film's sound cannot be played here" + (if (format.isEmpty()) "." else " ($format).")
}
