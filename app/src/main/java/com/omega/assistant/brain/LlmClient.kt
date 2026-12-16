package com.omega.assistant.brain

/** One conversation turn sent to the model. `role` is "user" or "assistant". */
data class ChatTurn(val role: String, val content: String)

/**
 * A failure that is safe to show to the user.
 * Messages are written by hand and never contain the API key or raw headers.
 */
class LlmException(message: String) : Exception(message)

/**
 * Phase 2 abstraction. [CloudLlm] is the HTTP implementation; Phase 6 can add
 * an on-device LocalLlm behind the same interface without changing the UI.
 */
interface LlmClient {
    /**
     * Ask the model for a reply and return a validated [OmegaResponse].
     * Implementations must catch transport/parse errors and throw [LlmException]
     * with a short, readable message.
     */
    suspend fun complete(
        systemPrompt: String,
        history: List<ChatTurn>,
        userText: String
    ): OmegaResponse
}
