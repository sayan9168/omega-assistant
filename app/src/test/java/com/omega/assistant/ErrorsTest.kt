package com.omega.assistant

import com.omega.assistant.util.readableError
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Phase 0 JVM smoke tests. There is no business logic yet, but these prove the
 * `testDebugUnitTest` wiring on CI compiles and runs real unit tests.
 */
class ErrorsTest {

    @Test
    fun readableError_usesThrowableMessage() {
        assertEquals("disk full", readableError(IllegalStateException("disk full")))
    }

    @Test
    fun readableError_trimsWhitespace() {
        assertEquals("no match", readableError(RuntimeException("  no match  ")))
    }

    @Test
    fun readableError_fallsBackWhenNoMessage() {
        assertEquals("unknown error", readableError(RuntimeException()))
    }

    @Test
    fun readableError_fallsBackOnBlankMessage() {
        assertEquals("unknown error", readableError(RuntimeException("   ")))
    }

    @Test
    fun readableError_usesCustomFallback() {
        assertEquals("try again", readableError(RuntimeException(), "try again"))
    }
}
