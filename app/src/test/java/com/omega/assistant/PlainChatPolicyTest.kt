package com.omega.assistant

import com.omega.assistant.brain.AgentDirectory
import com.omega.assistant.brain.PlainChatPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlainChatPolicyTest {
    @Test
    fun `answers identity and courtesy questions immediately`() {
        assertEquals("I'm Omega, your on-device assistant.", PlainChatPolicy.instantReply("What is your name?"))
        assertEquals("I'm ready to help. What would you like to do?", PlainChatPolicy.instantReply("How are you?"))
        assertEquals("You're welcome.", PlainChatPolicy.instantReply("Thanks!"))
        assertEquals("আমার নাম Omega। আমি আপনার ফোনের সহায়ক।", PlainChatPolicy.instantReply("তোমার নাম কি?"))
    }

    @Test
    fun `routine questions use the short mobile prompt`() {
        assertTrue(PlainChatPolicy.isPlainChat("What is your name?", AgentDirectory.GENERAL))
        assertTrue(PlainChatPolicy.isPlainChat("Explain photosynthesis simply", AgentDirectory.GENERAL))
        assertFalse(PlainChatPolicy.isPlainChat("Open settings", AgentDirectory.GENERAL))
        assertFalse(PlainChatPolicy.isPlainChat("Call my mother", AgentDirectory.GENERAL))
        assertFalse(PlainChatPolicy.isPlainChat("What permissions does this app have?", AgentDirectory.PRIVACY))
    }
}
