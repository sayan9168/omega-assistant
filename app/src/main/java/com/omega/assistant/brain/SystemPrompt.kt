package com.omega.assistant.brain

import android.content.Context

/**
 * Loads `assets/omega_system_prompt.txt` and fills the current allowlisted tool list.
 */
object SystemPrompt {

    private const val ASSET = "omega_system_prompt.txt"
    private const val PLACEHOLDER = "{{TOOLS_INJECTED_BY_APP}}"

    private const val NO_TOOLS_YET = "No tools are available yet. Use respond_text for plain chat."

    fun load(context: Context, toolsText: String = NO_TOOLS_YET): String =
        try {
            val raw = context.applicationContext.assets
                .open(ASSET)
                .bufferedReader()
                .use { it.readText() }
            raw.replace(PLACEHOLDER, toolsText)
        } catch (error: Exception) {
            // Never crash if the asset is missing: use a minimal safe prompt.
            """
            You are Omega. Reply with ONE JSON object and nothing else:
            {"reasoning":"","action_type":"respond_text","tool_name":null,"parameters":{},"say":"..."}
            Keep "say" short. Reply in the user's language. Never read out secrets.
            """.trimIndent()
        }
}
