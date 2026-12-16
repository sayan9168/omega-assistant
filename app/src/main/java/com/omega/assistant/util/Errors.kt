package com.omega.assistant.util

/**
 * Turns any throwable into a short, human-readable message.
 *
 * Used instead of printing stack traces into the UI. Global rule: never crash,
 * always show something readable. Never include secrets in thrown messages.
 */
fun readableError(error: Throwable, fallback: String = "unknown error"): String {
    val detail = error.localizedMessage?.trim()
    return if (detail.isNullOrEmpty()) fallback else detail
}
