package com.omega.assistant.brain

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

/**
 * The strict JSON shape the model must return.
 *
 * `actionType` is intentionally required (no default) so a reply missing it
 * fails parsing. The other fields are lenient because the model may legitimately
 * return `null` for a tool name or for `say`.
 */
@Serializable
data class OmegaResponse(
    @SerialName("reasoning") val reasoning: String = "",
    @SerialName("action_type") val actionType: String,
    @SerialName("tool_name") val toolName: String? = null,
    @SerialName("parameters") val parameters: JsonObject = JsonObject(emptyMap()),
    @SerialName("say") val say: String? = null
)

/** The only action types Omega is allowed to act on. */
object ActionType {
    const val LOCAL_TOOL = "local_tool"
    const val CLOUD_API = "cloud_api"
    const val CONFIRM_USER = "confirm_user"
    const val RESPOND_TEXT = "respond_text"

    val VALID = setOf(LOCAL_TOOL, CLOUD_API, CONFIRM_USER, RESPOND_TEXT)
}

/** The model returned something that is not a valid Omega reply. */
class OmegaParseException(message: String) : Exception(message)

object OmegaResponseParser {

    private val json = Json { ignoreUnknownKeys = true }

    /**
     * Parse a raw model reply into [OmegaResponse].
     * Throws [OmegaParseException] on malformed JSON, a missing `action_type`,
     * or an `action_type` outside [ActionType.VALID]. Never crashes the caller.
     */
    fun parse(raw: String): OmegaResponse {
        val response = try {
            json.decodeFromString<OmegaResponse>(stripFences(raw))
        } catch (error: Exception) {
            throw OmegaParseException("not valid JSON")
        }
        if (response.actionType !in ActionType.VALID) {
            throw OmegaParseException("invalid action_type '${response.actionType}'")
        }
        return response
    }

    /**
     * Tolerate ```json ... ``` fences (and a plain ``` fence), plus stray prose
     * wrapped around the object. Returns just the JSON text.
     */
    fun stripFences(raw: String): String {
        var text = raw.trim()

        if (text.startsWith("```")) {
            // Drop the opening fence line, whatever language tag it carries.
            val newline = text.indexOf('\n')
            text = if (newline >= 0) text.substring(newline + 1) else text.removePrefix("```")
            val closing = text.lastIndexOf("```")
            if (closing >= 0) text = text.substring(0, closing)
            text = text.trim()
        }

        // Some models add a sentence before/after the object: keep the braces.
        val start = text.indexOf('{')
        val end = text.lastIndexOf('}')
        return if (start >= 0 && end > start) text.substring(start, end + 1) else text
    }
}
