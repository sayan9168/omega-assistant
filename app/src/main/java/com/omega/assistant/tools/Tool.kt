package com.omega.assistant.tools

import kotlinx.serialization.json.JsonObject

/** Result of running a [Tool]. Always readable; never throws to the caller. */
data class ToolResult(val success: Boolean, val message: String)

/**
 * A single capability Omega can invoke.
 *
 * Tools are plain Kotlin objects. They receive the application context (never
 * an Activity) and must catch their own errors, returning a readable
 * [ToolResult] instead of crashing.
 */
interface Tool {
    /** Exact name the model must use in `tool_name`. */
    val name: String

    /** One-line description shown to the model in the system prompt. */
    val description: String

    /** JSON Schema describing the `parameters` object for this tool. */
    val parameterSchema: JsonObject

    /** Run the tool. Implementations must never throw. */
    suspend fun execute(parameters: JsonObject): ToolResult
}
