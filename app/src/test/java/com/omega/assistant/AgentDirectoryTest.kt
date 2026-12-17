package com.omega.assistant

import com.omega.assistant.brain.AgentDirectory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentDirectoryTest {
    @Test
    fun `all specialist profiles have unique ids and useful instructions`() {
        assertEquals(AgentDirectory.profiles.size, AgentDirectory.profiles.map { it.id }.toSet().size)
        assertTrue(AgentDirectory.profiles.any { it.id == AgentDirectory.PRIVACY })
        assertTrue(AgentDirectory.profiles.any { it.id == AgentDirectory.CREATOR })
        assertTrue(AgentDirectory.profiles.all { it.instruction.isNotBlank() })
    }

    @Test
    fun `unknown profile safely resolves to general`() {
        assertEquals(AgentDirectory.GENERAL, AgentDirectory.resolve("missing").id)
    }
}
