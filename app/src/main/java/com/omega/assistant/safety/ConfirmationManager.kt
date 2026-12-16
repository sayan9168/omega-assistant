package com.omega.assistant.safety

import kotlinx.serialization.json.JsonObject

/** A tool call waiting for a user's explicit approval. */
data class PendingConfirmation(
    val toolName: String,
    val parameters: JsonObject,
    val question: String
)

/** Whether the user's response explicitly approved a pending action. */
enum class ConfirmationResult { APPROVED, DENIED, NO_PENDING }

/**
 * Holds at most one pending sensitive action. Confirmation is deliberately
 * strict: only an exact, case-insensitive "yes" approves it. Silence, timeout,
 * cancellation, "yeah", or any other text means NO.
 */
class ConfirmationManager {
    var pending: PendingConfirmation? = null
        private set

    fun request(toolName: String, parameters: JsonObject, question: String) {
        pending = PendingConfirmation(toolName, parameters, question)
    }

    fun answer(answer: String?): ConfirmationResult {
        if (pending == null) return ConfirmationResult.NO_PENDING
        val approved = answer?.trim()?.equals("yes", ignoreCase = true) == true
        pending = null
        return if (approved) ConfirmationResult.APPROVED else ConfirmationResult.DENIED
    }

    /** Dialog dismissed, timeout, or app backgrounded: fail closed. */
    fun cancel() {
        pending = null
    }
}
