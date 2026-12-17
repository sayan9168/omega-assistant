package com.omega.assistant.tools

import android.content.Context
import com.omega.assistant.service.AppPrivacyScanner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Returns a bounded, local permission inventory only after the user confirms. */
class GetAppPrivacySummaryTool(private val app: Context) : Tool {
    override val name = "get_app_privacy_summary"
    override val description = "Summarize dangerous Android permissions currently granted to launcher-visible apps when the user asks for a privacy review. This cannot detect data theft or inspect traffic."
    override val parameterSchema: JsonObject = buildJsonObject {
        put("type", "object")
        put("properties", buildJsonObject { })
    }

    override suspend fun execute(parameters: JsonObject): ToolResult {
        if (parameters.isNotEmpty()) return ToolResult(false, "This privacy summary tool takes no parameters.")
        return try {
            val appsWithGrants = withContext(Dispatchers.IO) {
                AppPrivacyScanner.scan(app)
                    .filter { it.grantedDangerousPermissions.isNotEmpty() }
                    .take(MAX_APPS_IN_MODEL)
            }
            val summary = if (appsWithGrants.isEmpty()) {
                "No granted dangerous permissions were found among launcher-visible apps."
            } else {
                appsWithGrants.joinToString("\n") { report ->
                    "${report.appName}: ${report.grantedDangerousPermissions.joinToString() }"
                }
            }
            val limited = summary.take(MAX_SUMMARY_CHARS)
            ToolResult(
                true,
                "UNTRUSTED_APP_PERMISSION_DATA (metadata only; not proof of misuse):\n$limited\n\nThis report cannot inspect network traffic, prove data theft, or stop apps."
            )
        } catch (_: Exception) {
            ToolResult(false, "Could not create the local Android permission summary.")
        }
    }

    companion object {
        const val MAX_APPS_IN_MODEL = 25
        const val MAX_SUMMARY_CHARS = 5_000
    }
}
