package com.omega.assistant.service

import com.omega.assistant.brain.ActionType
import com.omega.assistant.brain.OmegaResponse

/** A service reply may speak plain text only; every model-requested tool is declined. */
internal object BackgroundReplyPolicy {
    fun speakableText(response: OmegaResponse): String? {
        if (response.actionType != ActionType.RESPOND_TEXT) return null
        return response.say?.takeIf { it.isNotBlank() }
            ?.let(ScreenTextSafety::sanitizeModelReply)
            ?.takeIf { it.isNotBlank() }
    }
}
