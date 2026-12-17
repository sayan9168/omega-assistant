package com.omega.assistant.tools

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.omega.assistant.brain.AgentDirectory
import com.omega.assistant.brain.LlmSettings
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/** Opens Android's chooser; Omega never silently posts or sends the text. */
class ShareTextTool(
    private val app: Context,
    private val settings: LlmSettings
) : Tool {
    override val name = "share_text"
    override val description = "Open Android's share chooser for a user-reviewed caption/text and, if selected in Settings, the user's video. Does not publish automatically."
    override val parameterSchema = buildJsonObject {
        put("type", "object")
        putJsonObject("properties") {
            putJsonObject("text") { put("type", "string") }
        }
        put("required", kotlinx.serialization.json.buildJsonArray { add(kotlinx.serialization.json.JsonPrimitive("text")) })
    }

    override suspend fun execute(parameters: JsonObject): ToolResult {
        val text = parameters["text"]?.jsonPrimitive?.contentOrNull.orEmpty()
        if (text.isBlank() || text.length > MAX_SHARE_CHARS) {
            return ToolResult(false, "Share text must be between 1 and $MAX_SHARE_CHARS characters.")
        }
        return try {
            val mediaUri = settings.creatorMediaUri.takeIf {
                settings.agentMode == AgentDirectory.CREATOR && it.isNotBlank()
            }?.let { Uri.parse(it) }
            val mediaMime = settings.creatorMediaMime.takeIf {
                settings.agentMode == AgentDirectory.CREATOR && it.startsWith("video/")
            }
            val send = Intent(Intent.ACTION_SEND).apply {
                type = mediaMime ?: "text/plain"
                putExtra(Intent.EXTRA_TEXT, text)
                if (mediaUri != null && mediaMime != null) {
                    putExtra(Intent.EXTRA_STREAM, mediaUri)
                    clipData = ClipData.newUri(app.contentResolver, "Selected video", mediaUri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val chooser = Intent.createChooser(send, "Review and choose where to share")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            app.startActivity(chooser)
            ToolResult(true, if (mediaUri != null && mediaMime != null) {
                "Opened Android's share chooser with the selected video and caption. Review and publish in the selected app."
            } else {
                "Opened Android's share chooser. Review the text and finish the post in the selected app."
            })
        } catch (_: Exception) {
            ToolResult(false, "Could not open Android's share chooser.")
        }
    }

    companion object {
        const val MAX_SHARE_CHARS = 2_000
    }
}
