package com.crabaret.app

import androidx.media3.common.ParserException
import androidx.media3.common.PlaybackException as P
import androidx.media3.datasource.DataSourceException
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.EOFException
import java.io.IOException
import java.net.ConnectException

class FailureTest {
    private val lost = "The connection to the server was lost."
    private val cannot = "This phone cannot play this film."
    private fun told(code: Int, cause: Throwable? = null, converted: Boolean = false) = failure(code, cause, converted)

    @Test fun `a file that ends in the middle of something is damaged`() {
        assertEquals(DAMAGED, told(P.ERROR_CODE_IO_UNSPECIFIED, EOFException()))
        assertEquals(DAMAGED, told(P.ERROR_CODE_IO_UNSPECIFIED, IOException(EOFException())))
        assertEquals(DAMAGED, told(P.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE, DataSourceException(P.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE)))
    }
    @Test fun `a place past the end of the file, as the server refuses it`() {
        // The player's shape for HTTP 416: a refusal with the reason under it
        val refused = DataSourceException(DataSourceException(P.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE), P.ERROR_CODE_IO_BAD_HTTP_STATUS)
        assertEquals(DAMAGED, told(P.ERROR_CODE_IO_BAD_HTTP_STATUS, refused))
        assertEquals("The server could not send this film.", told(P.ERROR_CODE_IO_BAD_HTTP_STATUS, DataSourceException(P.ERROR_CODE_IO_BAD_HTTP_STATUS)))
    }
    @Test fun `what cannot be read in the file is damage`() {
        assertEquals(DAMAGED, told(P.ERROR_CODE_PARSING_CONTAINER_MALFORMED, ParserException.createForMalformedContainer("x", null)))
        assertEquals(DAMAGED, told(P.ERROR_CODE_PARSING_MANIFEST_MALFORMED, ParserException.createForMalformedManifest("x", null)))
        assertEquals(DAMAGED, told(P.ERROR_CODE_IO_UNSPECIFIED, ParserException.createForMalformedContainer("x", null)))
    }
    @Test fun `a kind of file the phone does not know is not damage`() {
        for (code in listOf(P.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED, P.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED)) assertEquals(cannot, told(code, ParserException.createForUnsupportedContainerFeature("x")))
        for (code in listOf(P.ERROR_CODE_DECODER_INIT_FAILED, P.ERROR_CODE_DECODING_FAILED, P.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED, P.ERROR_CODE_AUDIO_TRACK_INIT_FAILED, P.ERROR_CODE_UNSPECIFIED)) assertEquals(cannot, told(code))
    }
    @Test fun `the network's faults stay the network's`() {
        for (code in listOf(P.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED, P.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT, P.ERROR_CODE_IO_UNSPECIFIED)) {
            assertEquals(lost, told(code, DataSourceException(ConnectException(), code)))
            // An answer that breaks off is not a damaged file
            assertEquals(lost, told(code, DataSourceException(EOFException(), code)))
        }
    }
    @Test fun `the server's answers`() {
        assertEquals("The server could not send this film.", told(P.ERROR_CODE_IO_BAD_HTTP_STATUS))
        assertEquals("The server could not convert this film.", told(P.ERROR_CODE_IO_BAD_HTTP_STATUS, converted = true))
    }
}
