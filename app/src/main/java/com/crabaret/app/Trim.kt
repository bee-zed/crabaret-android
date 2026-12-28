package com.crabaret.app

// ---- what is deleted of what is kept on the phone: pictures, and pages

private const val DAY = 86_400_000L
/** What was not used for so long is deleted */
const val UNUSED = 30 * DAY

/** A kept file. [used]: when it was last used, in milliseconds since 1970. */
data class Stored(val name: String, val size: Long, val used: Long)

/** The names of the files to delete: those not used for [UNUSED], and then the longest unused until the rest fits in [limit] bytes */
fun evict(all: List<Stored>, limit: Long, now: Long): List<String> {
    var fits = 0L
    return all.sortedByDescending { it.used }.filter { f -> now - f.used > UNUSED || run { fits += f.size; fits > limit } }.map { it.name }
}
