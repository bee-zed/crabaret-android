package com.crabaret.app

import androidx.annotation.OptIn
import androidx.media3.common.ParserException
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSourceException
import java.io.EOFException

const val DAMAGED = "This film's file is damaged or incomplete."

/** The fault lies in the file: not in the network, and not in what this phone can play */
@OptIn(UnstableApi::class)
fun damaged(code: Int, cause: Throwable?): Boolean {
    if (code == PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED || code == PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED) return true
    val causes = generateSequence(cause) { it.cause }.take(8).toList()
    // The file points at places past its own end. Over HTTP the server refuses that, and the reason lies under its refusal.
    if (code == PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE || causes.any { it is DataSourceException && it.reason == PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE }) return true
    for (e in causes) {
        // What went wrong while the bytes came over the network comes first: there an early end is the connection's fault
        if (e is DataSourceException) return false
        // The player's reader ran out of file in the middle of something. It reports this as a fault of input and output.
        if (e is EOFException || e is ParserException && e.contentIsMalformed) return true
    }
    return false
}

/** What to tell the viewer when the player gives up */
fun failure(code: Int, cause: Throwable?, converted: Boolean): String = when {
    damaged(code, cause) -> DAMAGED
    code == PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS -> if (converted) "The server could not convert this film." else "The server could not send this film."
    code in 2000..2999 -> "The connection to the server was lost."
    else -> "This phone cannot play this film."
}
