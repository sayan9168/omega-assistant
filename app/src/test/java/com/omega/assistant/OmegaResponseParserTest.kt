package com.omega.assistant

import com.omega.assistant.brain.ActionType
import com.omega.assistant.brain.OmegaParseException
import com.omega.assistant.brain.OmegaResponseParser
import com.omega.assistant.brain.completionEndpoint
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** JVM unit tests for the strict Phase 2 JSON parser. */
class OmegaResponseParserTest {

    private val validJson =
        """{"reasoning":"just chatting","action_type":"respond_text","tool_name":null,"parameters":{},"say":"Hi there"}"""

    @Test
    fun validJson_parsesAllFields() {
        val response = OmegaResponseParser.parse(validJson)
        assertEquals("just chatting", response.reasoning)
        assertEquals(ActionType.RESPOND_TEXT, response.actionType)
        assertNull(response.toolName)
        assertEquals("Hi there", response.say)
        assertTrue(response.parameters.isEmpty())
    }

    @Test
    fun fencedJson_parses() {
        val fenced = "```json\n$validJson\n```"
        assertEquals(
            ActionType.RESPOND_TEXT,
            OmegaResponseParser.parse(fenced).actionType
        )
    }

    @Test
    fun plainFence_parses() {
        val fenced = "```\n$validJson\n```"
        assertEquals(
            "Hi there",
            OmegaResponseParser.parse(fenced).say
        )
    }

    @Test
    fun surroundingProse_isTolerated() {
        val prose = "Here is my answer:\n$validJson\nThanks!"
        assertEquals(
            ActionType.RESPOND_TEXT,
            OmegaResponseParser.parse(prose).actionType
        )
    }

    @Test
    fun invalidJson_throwsReadableException() {
        assertThrows(OmegaParseException::class.java) {
            OmegaResponseParser.parse("this is not json at all")
        }
    }

    @Test
    fun missingActionType_throws() {
        val missing = """{"reasoning":"x","tool_name":null,"parameters":{},"say":"hi"}"""
        assertThrows(OmegaParseException::class.java) {
            OmegaResponseParser.parse(missing)
        }
    }

    @Test
    fun badActionType_throws() {
        val bad = """{"reasoning":"x","action_type":"delete_everything","tool_name":null,"parameters":{},"say":"hi"}"""
        assertThrows(OmegaParseException::class.java) {
            OmegaResponseParser.parse(bad)
        }
    }

    @Test
    fun allFourActionTypes_areAccepted() {
        for (type in ActionType.VALID) {
            val raw = """{"reasoning":"x","action_type":"$type","tool_name":null,"parameters":{},"say":"hi"}"""
            assertEquals(type, OmegaResponseParser.parse(raw).actionType)
        }
    }

    @Test
    fun toolRequest_parsesParametersButIsOnlyData() {
        val raw = """{"reasoning":"turn on light","action_type":"local_tool","tool_name":"flashlight","parameters":{"on":true},"say":"Done"}"""
        val response = OmegaResponseParser.parse(raw)
        assertEquals("flashlight", response.toolName)
        assertEquals("true", response.parameters["on"]?.jsonPrimitive?.content)
    }

    @Test
    fun nullSay_isAllowed() {
        val raw = """{"reasoning":"x","action_type":"respond_text","tool_name":null,"parameters":{},"say":null}"""
        assertNull(OmegaResponseParser.parse(raw).say)
    }
}

/** JVM unit tests for the pure endpoint builder. */
class CompletionEndpointTest {

    @Test
    fun rootAppendsChatCompletions() {
        assertEquals(
            "https://api.openai.com/v1/chat/completions",
            completionEndpoint("https://api.openai.com/v1")
        )
    }

    @Test
    fun trailingSlashIsNormalised() {
        assertEquals(
            "https://api.openai.com/v1/chat/completions",
            completionEndpoint("  https://api.openai.com/v1/  ")
        )
    }

    @Test
    fun fullEndpointIsKept() {
        assertEquals(
            "https://api.openai.com/v1/chat/completions",
            completionEndpoint("https://api.openai.com/v1/chat/completions")
        )
    }

    @Test
    fun emptyBaseUrlThrows() {
        assertThrows(IllegalArgumentException::class.java) {
            completionEndpoint("   ")
        }
    }

    @Test
    fun cleartextAndEmbeddedCredentialsAreRejected() {
        assertThrows(IllegalArgumentException::class.java) {
            completionEndpoint("http://api.example/v1")
        }
        assertThrows(IllegalArgumentException::class.java) {
            completionEndpoint("https://secret@api.example/v1")
        }
    }
}
