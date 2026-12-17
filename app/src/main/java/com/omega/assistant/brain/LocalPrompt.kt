package com.omega.assistant.brain

/** Format the shared system rules and conversation for a local text-generation model. */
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
