package com.omega.assistant.service

/** Pure wake-word and restart policy so Phase 5 behavior is unit-testable. */
object WakeWordMatcher {
    private val phrase = Regex("\\bhey\\W+omega\\b", RegexOption.IGNORE_CASE)

    /** Accept recognizer variants such as "Hey Omega", "hey, Omega" and punctuation. */
    fun matches(results: Iterable<String>?): Boolean =
        results?.any { phrase.containsMatchIn(it) } == true
}

/** Exponential retry delay prevents rapid recognizer restarts wasting battery. */
class RecognitionBackoff(
    private val initialDelayMs: Long = 1_500L,
    private val maximumDelayMs: Long = 15_000L
) {
    private var nextDelayMs = initialDelayMs.coerceAtMost(maximumDelayMs)

    fun nextDelayMs(): Long {
        val delay = nextDelayMs
        nextDelayMs = (nextDelayMs * 2).coerceAtMost(maximumDelayMs)
        return delay
    }

    /** A successful recognition start resets the backoff. */
    fun reset() {
        nextDelayMs = initialDelayMs.coerceAtMost(maximumDelayMs)
    }
}
