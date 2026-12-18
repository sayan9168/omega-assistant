package com.omega.assistant.service

/** Small, deterministic replies for common greetings while the app UI is closed. */
internal object BackgroundGreeting {
    private val bengaliScript = Regex("[\\u0980-\\u09FF]")
    fun replyTo(text: String): String? {
        val normalized = text.lowercase()
            .replace(Regex("[^\\p{L}\\p{M}\\p{N}]+"), " ")
            .trim()
        val first = normalized.split(Regex("\\s+")).firstOrNull() ?: return null
        return when {
            first in setOf("হ্যালো", "হাই", "নমস্কার") -> "হ্যালো! ওমেগা শুনছে। কীভাবে সাহায্য করতে পারি?"
            first in setOf("नमस्ते", "हैलो", "नमस्कार") -> "नमस्ते! ओमेगा सुन रहा है। मैं आपकी कैसे मदद कर सकता हूँ?"
            first in setOf("hello", "hi", "hey", "namaste", "nomoskar") ->
                if (bengaliScript.containsMatchIn(text)) "হ্যালো! ওমেগা শুনছে। কীভাবে সাহায্য করতে পারি?"
                else "Hello! Omega is here. What can I help you with?"
            else -> null
        }
    }
}
