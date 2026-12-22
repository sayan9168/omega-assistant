package com.omega.assistant.brain

/** Format the shared system rules and conversation for a local text-generation model. */
internal fun buildGgufUserPrompt(history: List<ChatTurn>, userText: String): String = buildString {
    append("Conversation so far:\n")
    history.takeLast(MAX_GGUF_HISTORY_TURNS).forEach { turn ->
        append(if (turn.role == "assistant") "Assistant" else "User")
        append(": ")
        append(turn.content.take(MAX_GGUF_HISTORY_CHARS_PER_TURN))
        append('\n')
    }
    append("Current user request:\n")
    append(userText.take(MAX_GGUF_USER_CHARS))
}

internal fun buildLocalPlainTextPrompt(
    systemPrompt: String,
    history: List<ChatTurn>,
    userText: String
): String = buildString {
    append("System instructions:\n")
    append(systemPrompt)
    append("\n\nRecent conversation:\n")
    history.takeLast(MAX_GGUF_HISTORY_TURNS).forEach { turn ->
        append(if (turn.role == "assistant") "Assistant" else "User")
        append(": ")
        append(turn.content.take(MAX_GGUF_HISTORY_CHARS_PER_TURN))
        append('\n')
    }
    append("User: ")
    append(userText.take(MAX_GGUF_USER_CHARS))
    append("\nAssistant:")
}

private const val MAX_GGUF_HISTORY_TURNS = 4
private const val MAX_GGUF_HISTORY_CHARS_PER_TURN = 900
private const val MAX_GGUF_USER_CHARS = 2_000

internal fun buildLocalPrompt(
    systemPrompt: String,
    history: List<ChatTurn>,
    userText: String
): String = buildString {
    append("System instructions:\n")
    append(systemPrompt)
    append("\n\nConversation:\n")
    history.forEach { turn ->
        append(if (turn.role == "assistant") "Assistant" else "User")
        append(": ")
        append(turn.content)
        append('\n')
    }
    append("User: ")
    append(userText)
    append("\nAssistant: Return only the JSON object required by the system instructions.")
}
