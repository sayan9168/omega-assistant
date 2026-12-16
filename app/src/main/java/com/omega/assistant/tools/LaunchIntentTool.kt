package com.omega.assistant.tools

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.AlarmClock
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/** Standard-intent actions: launch app, set alarm, open URL, or show dial screen. */
class LaunchIntentTool(private val app: Context) : Tool {
    override val name = "launch_intent"
    override val description =
        "Open an app by package/name, set an alarm, open an http(s) URL, or show the phone dial screen."
    override val parameterSchema: JsonObject = buildJsonObject {
        put("type", "object")
        putJsonObject("properties") {
            putJsonObject("action") { put("type", "string"); put("enum", kotlinx.serialization.json.buildJsonArray { listOf("open_app", "set_alarm", "open_url", "dial").forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) } }) }
            putJsonObject("name") { put("type", "string") }
            putJsonObject("package") { put("type", "string") }
            putJsonObject("hour") { put("type", "integer") }
            putJsonObject("minute") { put("type", "integer") }
            putJsonObject("label") { put("type", "string") }
            putJsonObject("url") { put("type", "string") }
            putJsonObject("number") { put("type", "string") }
        }
        put("required", kotlinx.serialization.json.buildJsonArray { add(kotlinx.serialization.json.JsonPrimitive("action")) })
    }

    override suspend fun execute(parameters: JsonObject): ToolResult = try {
        when (parameters.string("action")?.lowercase()) {
            "open_app" -> openApp(parameters)
            "set_alarm" -> setAlarm(parameters)
            "open_url" -> openUrl(parameters)
            "dial" -> dial(parameters)
            else -> ToolResult(false, "Choose action: open_app, set_alarm, open_url, or dial.")
        }
    } catch (error: Exception) {
        ToolResult(false, "Could not perform that action: ${error.localizedMessage ?: "unsupported"}")
    }

    private fun openApp(parameters: JsonObject): ToolResult {
        val requested = parameters.string("package")?.trim().orEmpty()
            .ifBlank { parameters.string("name")?.trim().orEmpty() }
        if (requested.isBlank()) return ToolResult(false, "Tell me the app name or package.")

        val packageName = if (requested.contains('.')) {
            requested
        } else {
            // Package visibility is limited on Android 11+. This finds visible
            // launcher apps only; users can always use the exact package name.
            @Suppress("DEPRECATION")
            app.packageManager.getInstalledApplications(0)
                .firstOrNull { info ->
                    app.packageManager.getApplicationLabel(info).toString()
                        .equals(requested, ignoreCase = true)
                }?.packageName ?: return ToolResult(false, "I couldn't find the app '$requested'. Try its package name.")
        }

        val launch = app.packageManager.getLaunchIntentForPackage(packageName)
            ?: return ToolResult(false, "I couldn't open '$requested'. Check the app name or package.")
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        app.startActivity(launch)
        return ToolResult(true, "Opened $requested.")
    }

    private fun setAlarm(parameters: JsonObject): ToolResult {
        val hour = parameters.int("hour") ?: return ToolResult(false, "Alarm needs an hour (0 to 23).")
        val minute = parameters.int("minute") ?: 0
        if (hour !in 0..23 || minute !in 0..59) {
            return ToolResult(false, "Alarm time is invalid. Use hour 0–23 and minute 0–59.")
        }
        val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            putExtra(AlarmClock.EXTRA_HOUR, hour)
            putExtra(AlarmClock.EXTRA_MINUTES, minute)
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
            parameters.string("label")?.takeIf { it.isNotBlank() }
                ?.let { putExtra(AlarmClock.EXTRA_MESSAGE, it) }
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (intent.resolveActivity(app.packageManager) == null) {
            return ToolResult(false, "No alarm app is available on this device.")
        }
        app.startActivity(intent)
        return ToolResult(true, "Opened the alarm app for ${"%02d:%02d".format(hour, minute)}. Confirm the alarm there.")
    }

    private fun openUrl(parameters: JsonObject): ToolResult {
        val raw = parameters.string("url")?.trim().orEmpty()
        val uri = runCatching { Uri.parse(raw) }.getOrNull()
            ?: return ToolResult(false, "That URL is invalid.")
        if (uri.scheme !in setOf("http", "https") || uri.host.isNullOrBlank()) {
            return ToolResult(false, "Only complete http:// or https:// URLs can be opened.")
        }
        val intent = Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (intent.resolveActivity(app.packageManager) == null) {
            return ToolResult(false, "No browser is available to open that URL.")
        }
        app.startActivity(intent)
        return ToolResult(true, "Opened the URL in your browser.")
    }

    private fun dial(parameters: JsonObject): ToolResult {
        val number = parameters.string("number")?.trim().orEmpty()
        val uri = if (number.isBlank()) Uri.parse("tel:") else Uri.fromParts("tel", number, null)
        val intent = Intent(Intent.ACTION_DIAL, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (intent.resolveActivity(app.packageManager) == null) {
            return ToolResult(false, "No phone dialer is available.")
        }
        app.startActivity(intent)
        return ToolResult(true, "Opened the dial screen. You must tap Call yourself.")
    }

    private fun JsonObject.string(key: String): String? =
        this[key]?.jsonPrimitive?.contentOrNull

    private fun JsonObject.int(key: String): Int? =
        this[key]?.jsonPrimitive?.contentOrNull?.toIntOrNull()
}
