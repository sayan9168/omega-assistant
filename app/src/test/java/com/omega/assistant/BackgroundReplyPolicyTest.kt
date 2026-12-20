package com.omega.assistant

import com.omega.assistant.brain.OmegaResponse
import com.omega.assistant.service.BackgroundReplyPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BackgroundReplyPolicyTest {
    @Test
    fun `speaks plain model text but never permits a tool request`() {
        assertEquals(
            "The answer is ready.",
            BackgroundReplyPolicy.speakableText(
                OmegaResponse(actionType = "respond_text", say = "The answer is ready.")
            )
        )
        assertNull(
            BackgroundReplyPolicy.speakableText(
                OmegaResponse(actionType = "local_tool", toolName = "launch_intent")
            )
        )
        assertNull(
            BackgroundReplyPolicy.speakableText(
                OmegaResponse(actionType = "confirm_user", toolName = "share_text")
            )
        )
    }

    @Test
    fun `redacts likely numeric secrets from spoken output`() {
        assertEquals(
            "Your code is [REDACTED].",
            BackgroundReplyPolicy.speakableText(
                OmegaResponse(actionType = "respond_text", say = "Your code is 123456.")
            )
        )
    }
}
