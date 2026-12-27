package com.crabaret.app

// ---- the order of a series, and what starts next

/** Seasons by number; those without one follow, and specials (season 0) come last */
private fun rank(season: Int) = when (season) { 0 -> Int.MAX_VALUE; -1 -> Int.MAX_VALUE - 1; else -> season }
fun seasonsInOrder(all: List<Item>) = all.sortedBy { rank(it.index) }
/** Episodes as they are watched */
fun inOrder(all: List<Item>) = all.sortedWith(compareBy<Item> { rank(it.season) }.thenBy { if (it.index < 0) Int.MAX_VALUE else it.index })
/** The one before and the one after [id]; null at the ends, or when it is not in the list */
fun around(all: List<Item>, id: String): Pair<Item?, Item?> { val n = all.indexOfFirst { it.id == id }; return if (n < 0) null to null else all.getOrNull(n - 1) to all.getOrNull(n + 1) }
/** The episode the main button of a series or of a season starts. [all]: its episodes in order; [next]: what the server says comes next in the series.
 *  Specials do not count, unless there is nothing else. */
fun startOf(all: List<Item>, next: Item? = null): Item? {
    all.firstOrNull { it.id == next?.id }?.let { return it }
    val l = all.filter { it.season != 0 }.ifEmpty { all }
    val last = l.indexOfLast { it.played }
    return l.firstOrNull { it.position > 0 } ?: l.drop(last + 1).firstOrNull { !it.played } ?: l.firstOrNull { !it.played } ?: l.firstOrNull()
}
