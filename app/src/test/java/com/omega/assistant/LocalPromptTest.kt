package com.omega.assistant

import com.omega.assistant.brain.ChatTurn
import com.omega.assistant.brain.buildGgufUserPrompt
import com.omega.assistant.brain.buildLocalPlainTextPrompt
import com.omega.assistant.brain.buildLocalPrompt
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalPromptTest {
    @Test
    fun `local prompt includes system rules and ordered conversation`() {
        val prompt = buildLocalPrompt(
            "Return a validated Omega JSON response.",
            listOf(
                ChatTurn("user", "First request"),
                ChatTurn("assistant", "First reply")
            ),
            "Current request"
        )

        assertTrue(prompt.indexOf("System instructions:") < prompt.indexOf("Conversation:"))
        assertTrue(prompt.indexOf("First request") < prompt.indexOf("First reply"))
        assertTrue(prompt.indexOf("First reply") < prompt.indexOf("Current request"))
        assertTrue(prompt.endsWith("Return only the JSON object required by the system instructions."))
    }

    @Test
    fun `plain chat prompt asks for direct text and keeps context compact`() {
        val prompt = buildLocalPlainTextPrompt(
            "Answer briefly in plain text.",
            listOf(ChatTurn("user", "Previous question"), ChatTurn("assistant", "Previous answer")),
            "Current question"
        )

        assertTrue(prompt.contains("Answer briefly in plain text."))
        assertTrue(prompt.contains("Previous question"))
        assertTrue(prompt.contains("Current question"))
        assertTrue(prompt.endsWith("Assistant:"))
        assertTrue(!prompt.contains("JSON object"))
    }

    @Test
    fun `unknown history roles are formatted as user data`() {
        val prompt = buildLocalPrompt("rules", listOf(ChatTurn("system", "history text")), "now")

        assertTrue(prompt.contains("User: history text"))
    }

    @Test
    fun `GGUF prompt keeps only recent conversation and current request`() {
        val prompt = buildGgufUserPrompt(
            listOf(
                ChatTurn("user", "oldest"),
                ChatTurn("assistant", "reply one"),
                ChatTurn("user", "request two"),
                ChatTurn("assistant", "reply two"),
                ChatTurn("user", "request three")
            ),
            "now"
        )

        assertTrue(prompt.contains("Assistant: reply one"))
        assertTrue(prompt.contains("User: request three"))
        assertTrue(prompt.contains("Current user request:"))
        assertTrue(prompt.endsWith("now"))
        assertTrue(!prompt.contains("oldest"))
    }
}
