package com.omega.assistant.safety

import com.omega.assistant.brain.ActionType
import com.omega.assistant.service.ScreenTextSafety
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** Result of a code-side safety check. */
data class WhitelistDecision(val allowed: Boolean, val reason: String = "")

/**
 * Code-enforced allowlist, checked before EVERY tool invocation.
 *
 * The model never grants itself new capabilities. Unknown tools/actions,
 * malformed parameters, non-http(s) URLs and out-of-range values are refused
 * before a tool implementation is called.
 */
object ActionWhitelist {
    private val allowedTools = setOf(
        "launch_intent", "flashlight", "get_screen_context", "accessibility_click",
        "accessibility_input", "accessibility_scroll", "accessibility_swipe", "press_back", "press_home",
        "share_text", "schedule_share", "get_app_privacy_summary"
    )

    fun check(actionType: String, toolName: String?, parameters: JsonObject): WhitelistDecision {
        if (actionType != ActionType.LOCAL_TOOL) {
            return WhitelistDecision(false, "Only local_tool actions may call a local tool.")
        }
        val name = toolName ?: return WhitelistDecision(false, "The model did not specify a tool.")
        if (name !in allowedTools) return WhitelistDecision(false, "The tool '$name' is not allowed.")

        return when (name) {
            "launch_intent" -> checkLaunch(parameters)
            "flashlight" -> if (parameters.boolean("on") != null) {
                WhitelistDecision(true)
            } else WhitelistDecision(false, "Flashlight requires a Boolean 'on' parameter.")
            "get_screen_context" -> if (parameters.isEmpty()) WhitelistDecision(true)
                else WhitelistDecision(false, "$name does not accept parameters.")
            "accessibility_click" -> if (parameters.int("node_id") != null) WhitelistDecision(true)
                else WhitelistDecision(false, "accessibility_click needs an integer node_id.")
            "accessibility_input" -> {
                val text = parameters.string("text")
                when {
                    parameters.int("node_id") == null || text.isNullOrBlank() ->
                        WhitelistDecision(false, "accessibility_input needs node_id and non-empty text.")
                    !ScreenTextSafety.mayType(text) ->
                        WhitelistDecision(false, "Omega will not type passwords, OTPs, card numbers, or other sensitive values.")
                    else -> WhitelistDecision(true)
                }
            }
            "accessibility_scroll" -> if (parameters.string("direction") in setOf("up", "down")) WhitelistDecision(true)
                else WhitelistDecision(false, "Scroll direction must be up or down.")
            "accessibility_swipe" -> if (parameters.string("direction") in setOf("left", "right", "up", "down")) WhitelistDecision(true)
                else WhitelistDecision(false, "Swipe direction must be left, right, up, or down.")
            "press_back", "press_home" -> if (parameters.isEmpty()) {
                WhitelistDecision(true)
            } else WhitelistDecision(false, "$name does not accept parameters.")
            "share_text" -> checkShareText(parameters)
            "schedule_share" -> checkScheduledShare(parameters)
            "get_app_privacy_summary" -> if (parameters.isEmpty()) WhitelistDecision(true)
                else WhitelistDecision(false, "The app privacy summary tool takes no parameters.")
            else -> WhitelistDecision(false, "The tool '$name' is not allowed.")
        }
    }

    /** Sensitive tools always need a human confirmation, even if the model said local_tool. */
    fun requiresConfirmation(toolName: String?, parameters: JsonObject): Boolean =
        (toolName == "launch_intent" && parameters.string("action")?.lowercase()?.let { it in setOf("dial", "open_url", "set_alarm") } == true) ||
            toolName == "accessibility_click" || toolName == "accessibility_input" ||
            toolName == "share_text" || toolName == "schedule_share" ||
            toolName == "get_app_privacy_summary"

    /** Confirmation preference can relax only low-impact actions, never sensitive ones. */
    fun requiresHumanApproval(
        forceConfirmation: Boolean,
        autoSafeActions: Boolean,
        toolName: String?,
        parameters: JsonObject
    ): Boolean =
        forceConfirmation || requiresConfirmation(toolName, parameters) || !autoSafeActions

    private fun checkShareText(parameters: JsonObject): WhitelistDecision {
        val text = parameters.string("text")
        return if (!text.isNullOrBlank() && text.length <= 2_000 && ScreenTextSafety.mayType(text)) {
            WhitelistDecision(true)
        } else WhitelistDecision(false, "Share text is empty, too long, or appears to contain sensitive information.")
    }

    private fun checkScheduledShare(parameters: JsonObject): WhitelistDecision {
        val text = parameters.string("text")
        val scheduledAt = parameters.string("scheduled_at")
        return if (!text.isNullOrBlank() && text.length <= 2_000 && ScreenTextSafety.mayType(text) &&
            !scheduledAt.isNullOrBlank() && ShareSchedulePolicy.triggerAtMillis(scheduledAt) != null) {
            WhitelistDecision(true)
        } else WhitelistDecision(false, "Scheduled share needs safe text and a reminder 1 minute to 7 days from now.")
    }

    private fun checkLaunch(parameters: JsonObject): WhitelistDecision {
        val action = parameters.string("action")?.lowercase()
            ?: return WhitelistDecision(false, "launch_intent needs an action.")
        return when (action) {
            "open_app" -> if (!parameters.string("package").isNullOrBlank() ||
                !parameters.string("name").isNullOrBlank()) WhitelistDecision(true)
                else WhitelistDecision(false, "open_app needs a package or app name.")
            "set_alarm" -> {
                val hour = parameters.int("hour")
                val minute = parameters.int("minute") ?: 0
                if (hour != null && hour in 0..23 && minute in 0..59) WhitelistDecision(true)
                else WhitelistDecision(false, "Alarm time must be hour 0–23 and minute 0–59.")
            }
            "open_url" -> {
                val url = parameters.string("url")
                    ?: return WhitelistDecision(false, "open_url needs a URL.")
                val parsed = runCatching { java.net.URI(url) }.getOrNull()
                if (parsed != null && parsed.scheme in setOf("http", "https") && !parsed.host.isNullOrBlank()) {
                    WhitelistDecision(true)
                } else WhitelistDecision(false, "Only complete http(s) URLs are allowed.")
            }
            "dial" -> {
                val number = parameters.string("number")
                if (number == null || number.matches(Regex("[+0-9*#,; -]{0,32}"))) {
                    WhitelistDecision(true)
                } else WhitelistDecision(false, "Dial screen accepts only a phone number.")
            }
            else -> WhitelistDecision(false, "launch_intent action '$action' is not allowed.")
        }
    }

    private fun JsonObject.string(key: String): String? =
        this[key]?.let { value -> runCatching { value.jsonPrimitive.contentOrNull }.getOrNull() }

    private fun JsonObject.int(key: String): Int? = string(key)?.toIntOrNull()

    private fun JsonObject.boolean(key: String): Boolean? =
        string(key)?.toBooleanStrictOrNull()
}
