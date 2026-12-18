package com.omega.assistant.service

/** Small, deterministic replies for common greetings while the app UI is closed. */
internal object BackgroundGreeting {
    fun replyTo(text: String): String? {
        val normalized = text.lowercase()
            .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
            .trim()
        val first = normalized.split(Regex("\\s+")).firstOrNull() ?: return null
        return when (first) {
            "hello", "hi", "hey", "namaste" -> "Hello! Omega is here. What can I help you with?"
            else -> null
        }
    }
}
