package com.omega.assistant

import com.omega.assistant.util.RecognizerErrors
import com.omega.assistant.util.echoReply
import com.omega.assistant.util.recognizerErrorMessage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** JVM unit tests for the pure Phase 1 text helpers. */
class VoiceTextTest {

    @Test
    fun echoReply_includesTranscript() {
        assertEquals("Omega heard: hello", echoReply("hello"))
    }

    @Test
    fun echoReply_trimsWhitespace() {
        assertEquals("Omega heard: namaskar", echoReply("  namaskar  "))
    }

    @Test
    fun recognizerError_noMatch_isReadable() {
        assertTrue(recognizerErrorMessage(RecognizerErrors.NO_MATCH).contains("catch"))
    }

    @Test
    fun recognizerError_timeout_isReadable() {
        assertTrue(recognizerErrorMessage(RecognizerErrors.SPEECH_TIMEOUT).contains("speech"))
    }

    @Test
    fun recognizerError_busy_isReadable() {
        assertTrue(recognizerErrorMessage(RecognizerErrors.RECOGNIZER_BUSY).contains("busy"))
    }

    @Test
    fun recognizerError_networkAndNetworkTimeoutAreReadable() {
        for (code in listOf(RecognizerErrors.NETWORK, RecognizerErrors.NETWORK_TIMEOUT)) {
            assertTrue(
                "code $code should mention network",
                recognizerErrorMessage(code).contains("network")
            )
        }
    }

    @Test
    fun recognizerError_permissionIsReadable() {
        assertTrue(
            recognizerErrorMessage(RecognizerErrors.INSUFFICIENT_PERMISSIONS)
                .contains("permission")
        )
    }

    @Test
    fun recognizerError_allKnownCodesAreNonBlank() {
        for (code in 1..9) {
            assertTrue("code $code was blank", recognizerErrorMessage(code).isNotBlank())
        }
    }

    @Test
    fun recognizerError_unknownCodeStillGivesReadableMessage() {
        val message = recognizerErrorMessage(999)
        assertTrue(message.contains("999"))
        assertTrue(message.contains("try again"))
    }
}
