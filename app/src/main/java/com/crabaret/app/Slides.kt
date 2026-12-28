package com.crabaret.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue

// ---- the time of the suggestions at the top of Home, with the web app's values (Spotlight.tsx, home.scss)

/** How long one suggestion is shown */
const val SLIDE_MS = 9000L
/** How long its picture takes to grow from the smallest to the largest. The next one is there before that. */
const val ZOOM_MS = 16_000L
/** The most that one step counts: the first frame after a while away must not count all of that while */
private const val STEP_MS = 100L

/** How large the picture is after [ms] */
fun zoom(ms: Long) = 1.02f + 0.1f * (ms.toFloat() / ZOOM_MS).coerceIn(0f, 1f)
/** How full the line of suggestion [n] is, [ms] into [shown]. Where nothing may move, the line only says which one is shown. */
fun fill(n: Int, shown: Int, ms: Long, moving: Boolean) = when {
    n == shown -> if (moving) (ms.toFloat() / SLIDE_MS).coerceIn(0f, 1f) else 1f
    n < shown && moving -> 1f
    else -> 0f
}

/** Which suggestion is shown and for how long. Two times are kept: the line can start again while the picture goes on growing. */
class Slides(first: Int) {
    var page by mutableIntStateOf(first); private set
    /** Towards the next one */
    var time by mutableLongStateOf(0L); private set
    private var grown by mutableLongStateOf(0L)
    // The one that is still going out of sight keeps the size it had
    private var left by mutableIntStateOf(-1)
    private var leftGrown by mutableLongStateOf(0L)

    fun show(n: Int) {
        if (n == page) return
        val back = if (n == left) leftGrown else 0L
        left = page; leftGrown = grown; page = n; time = 0; grown = back
    }
    /** Nothing moves sideways any more */
    fun settled() { left = -1 }
    /** The line starts again: a finger took hold, or its own line was tapped */
    fun restart() { time = 0 }
    /** A tap on the line of [n]: its own starts again. Another one gets the pictures moving there, and [show] does the rest. */
    fun tap(n: Int) { if (n == page) restart() }
    fun pass(ms: Long) { val d = ms.coerceIn(0, STEP_MS); time += d; grown += d }
    /** Where to go now, or null while this one stays */
    fun next(count: Int): Int? = if (count > 1 && time >= SLIDE_MS) (page + 1) % count else null
    fun scale(n: Int) = zoom(when (n) { page -> grown; left -> leftGrown; else -> 0L })
    /** The picture is as large as it gets */
    val full get() = grown >= ZOOM_MS
}
