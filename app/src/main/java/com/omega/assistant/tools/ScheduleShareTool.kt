package com.omega.assistant.tools

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationManagerCompat
import com.omega.assistant.brain.AgentDirectory
import com.omega.assistant.brain.LlmSettings
import com.omega.assistant.safety.ShareSchedulePolicy
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import java.time.LocalDateTime

/** Schedules a local reminder whose tap opens Android's share chooser. */
class ScheduleShareTool(
    private val app: Context,
    private val settings: LlmSettings
) : Tool {
    override val name = "schedule_share"
    override val description = "Schedule a reminder to review and share text plus the selected video, if any, at a local date/time (ISO-8601). It never publishes automatically."
    override val parameterSchema = buildJsonObject {
        put("type", "object")
        putJsonObject("properties") {
            putJsonObject("text") { put("type", "string") }
            putJsonObject("scheduled_at") {
                put("type", "string")
                put("description", "ISO-8601 local date/time, for example 2026-12-20T19:00:00")
            }
        }
        put("required", kotlinx.serialization.json.buildJsonArray {
            add(kotlinx.serialization.json.JsonPrimitive("text"))
            add(kotlinx.serialization.json.JsonPrimitive("scheduled_at"))
        })
    }

    override suspend fun execute(parameters: JsonObject): ToolResult {
        val text = parameters["text"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val scheduledAt = parameters["scheduled_at"]?.jsonPrimitive?.contentOrNull.orEmpty()
        if (text.isBlank() || text.length > ShareTextTool.MAX_SHARE_CHARS) {
            return ToolResult(false, "Scheduled share text must be between 1 and ${ShareTextTool.MAX_SHARE_CHARS} characters.")
        }
        val triggerAt = ShareSchedulePolicy.triggerAtMillis(scheduledAt)
            ?: return ToolResult(false, "Choose a local date/time between 1 minute and 7 days from now.")
        val mediaUri = settings.creatorMediaUri.takeIf {
            settings.agentMode == AgentDirectory.CREATOR && it.isNotBlank()
        }.orEmpty()
        val mediaMime = settings.creatorMediaMime.takeIf {
            settings.agentMode == AgentDirectory.CREATOR && it.startsWith("video/")
        }.orEmpty()
        if (!NotificationManagerCompat.from(app).areNotificationsEnabled()) {
            return ToolResult(false, "Allow Omega notifications before scheduling a share reminder.")
        }

        return try {
            val alarm = app.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val requestCode = (System.nanoTime().toInt() and 0x7fffffff).coerceAtLeast(1)
            val intent = Intent(app, ScheduledShareReceiver::class.java).apply {
                putExtra(ScheduledShareReceiver.EXTRA_TEXT, text)
                putExtra(ScheduledShareReceiver.EXTRA_REQUEST_CODE, requestCode)
                putExtra(ScheduledShareReceiver.EXTRA_MEDIA_URI, mediaUri)
                putExtra(ScheduledShareReceiver.EXTRA_MEDIA_MIME, mediaMime)
            }
            val pending = PendingIntent.getBroadcast(
                app,
                requestCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pending)
            val displayTime = runCatching { LocalDateTime.parse(scheduledAt).toString() }.getOrDefault(scheduledAt)
            val hasVideo = mediaUri.isNotBlank() && mediaMime.isNotBlank()
            ToolResult(true, "${if (hasVideo) "Video share" else "Share"} reminder scheduled for $displayTime local time. Tap its notification to review and choose an app; Omega will not auto-publish.")
        } catch (_: Exception) {
            ToolResult(false, "Could not schedule the share reminder on this device.")
        }
    }
}
