package com.omega.assistant

import com.omega.assistant.brain.LocalThreadPolicy
import org.junit.Assert.assertEquals
import org.junit.Test

class LocalLlmThreadPolicyTest {
    @Test
    fun `inference threads follow available cores and cap at six`() {
        assertEquals(1, LocalThreadPolicy.inferenceThreads(1))
        assertEquals(4, LocalThreadPolicy.inferenceThreads(4))
        assertEquals(5, LocalThreadPolicy.inferenceThreads(5))
        assertEquals(6, LocalThreadPolicy.inferenceThreads(8))
    }
}
