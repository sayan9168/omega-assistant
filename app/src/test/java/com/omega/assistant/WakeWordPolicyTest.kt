package com.omega.assistant

import com.omega.assistant.service.RecognitionBackoff
import com.omega.assistant.service.WakeWordMatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WakeWordMatcherTest {
    @Test fun recognizesPhraseCaseInsensitively() {
        assertTrue(WakeWordMatcher.matches(listOf("Hey Omega")))
        assertTrue(WakeWordMatcher.matches(listOf("Please, HEY OMEGA, listen")))
        assertTrue(WakeWordMatcher.matches(listOf("hey...omega")))
    }

    @Test fun ignoresUnrelatedOrPartialPhrases() {
        assertFalse(WakeWordMatcher.matches(null))
        assertFalse(WakeWordMatcher.matches(emptyList()))
        assertFalse(WakeWordMatcher.matches(listOf("Hey assistant")))
        assertFalse(WakeWordMatcher.matches(listOf("Heyomegal")))
        assertFalse(WakeWordMatcher.matches(listOf("Omega, hey")))
    }

    @Test fun checksAllRecognitionAlternatives() {
        assertTrue(WakeWordMatcher.matches(listOf("noise", "Hey Omega")))
    }

    @Test fun recognizesBengaliAndHindiTranscriptions() {
        assertTrue(WakeWordMatcher.matches(listOf("হেই ওমেগা")))
        assertTrue(WakeWordMatcher.matches(listOf("হে, ওমেগা")))
        assertTrue(WakeWordMatcher.matches(listOf("हे ओमेगा")))
    }
}

class RecognitionBackoffTest {
    @Test fun doublesAndCapsDelay() {
        val backoff = RecognitionBackoff(initialDelayMs = 100, maximumDelayMs = 350)
        assertEquals(100L, backoff.nextDelayMs())
        assertEquals(200L, backoff.nextDelayMs())
        assertEquals(350L, backoff.nextDelayMs())
        assertEquals(350L, backoff.nextDelayMs())
    }

    @Test fun successfulRecognitionResetsDelay() {
        val backoff = RecognitionBackoff(initialDelayMs = 100, maximumDelayMs = 1_000)
        backoff.nextDelayMs()
        backoff.nextDelayMs()
        assertEquals(400L, backoff.nextDelayMs())
        backoff.reset()
        assertEquals(100L, backoff.nextDelayMs())
    }

    @Test fun invalidMaximumIsClampedToMaximum() {
        val backoff = RecognitionBackoff(initialDelayMs = 500, maximumDelayMs = 200)
        assertEquals(200L, backoff.nextDelayMs())
    }
}
